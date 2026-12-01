package com.example.freebook.audio.sync

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.freebook.audio.align.ChapterAlignmentWorker
import com.example.freebook.audio.align.LocalMmsFaPackManager
import com.example.freebook.audio.playback.AudiobookPlaybackService
import com.example.freebook.audio.playback.AudiobookRepository
import com.example.freebook.audio.playback.BookAudiobookBundle
import com.example.freebook.model.ActiveHighlightSource
import com.example.freebook.model.ActiveWordHighlight
import com.example.freebook.model.AlignmentProvider
import com.example.freebook.model.AlignmentStatus
import com.example.freebook.model.AudiobookChapterMapping
import com.example.freebook.model.AudiobookMappingResolver
import com.example.freebook.model.AudiobookPlaybackState
import com.example.freebook.model.AudiobookTrack
import com.example.freebook.model.AudiobookUiState
import com.example.freebook.model.PackedWordTimings
import com.example.freebook.model.SyncAnchor
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

data class AudiobookClipCapture(
    val trackId: String,
    val sourceUri: String,
    val trackTitle: String,
    val clipStartMs: Long,
    val clipEndMs: Long,
    val anchorMs: Long,
    val trackDurationMs: Long,
    val globalOffsetMs: Long,
    val trackClipOffsetMs: Long,
    val bookPageNumberOneBased: Int,
    val bookCharOffset: Int
)

sealed class SyncAnchorResult {
    data class Saved(val audioPositionLabel: String) : SyncAnchorResult()
    data object NoActiveMapping : SyncAnchorResult()
    data class OutOfMappedRange(val mappedRangeLabel: String) : SyncAnchorResult()
}

/**
 * Coordinates Media3 multi-file audiobook playback with the unified [SyncResolver]:
 *
 * - Priority 1 (Word-Aligned via Local MMS-FA or future Cloud Pro): `O(log N)` binary search
 *   into cached [PackedWordTimings] -> feeds the exact same GPU highlight pill used by TTS!
 * - Priority 2 (Free Tier Instant Sync — zero download, zero AI): piecewise linear interpolation
 *   between user [SyncAnchor]s across punctuation-weighted [ChapterWeightDistribution] -> auto-turns
 *   EPUB/PDF pages smoothly right away!
 * - Supports manual scroll detach guard ("Return to Audio"), bidirectional Text -> Audio seeking,
 *   1-tap "Sync Here" anchor calibration, speed control, sleep timer, and Clip capture.
 */
class AudiobookSyncController(
    private val appContext: Context,
    private val repository: AudiobookRepository,
    private val packManager: LocalMmsFaPackManager,
    private val onWillStartPlayback: () -> Unit = {}
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _uiState = MutableStateFlow(AudiobookUiState())
    val uiState: StateFlow<AudiobookUiState> = _uiState.asStateFlow()

    private var activeBook: SyncableBook? = null
    private var currentBundle: BookAudiobookBundle = BookAudiobookBundle()
    private var orderedTracks: List<AudiobookTrack> = emptyList()
    private var trackGlobalOffsetsMs: LongArray = LongArray(0)
    private var totalPlaylistDurationMs: Long = 0L

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var player: Player? = null
    private var ownsDirectExoPlayer: Boolean = false
    private var loadedPlaylistSignature: String = ""

    private var bundleJob: Job? = null
    private var packStatusJob: Job? = null
    private var syncTickerJob: Job? = null
    private var sleepTimerJob: Job? = null

    // Runtime SyncResolver caches keyed by mappingId
    private val packedTimingsCache = HashMap<String, PackedWordTimings>()
    private val weightDistCache = HashMap<String, ChapterWeightDistribution>()
    private val alignmentTimeShiftCache = HashMap<String, Long>()
    private val pendingAnchorWrites = HashMap<String, Pair<Long, List<SyncAnchor>>>()
    private val detachTracker = ManualDetachTracker()
    private var syncEpoch: Long = 0L
    private var anchorWriteSeq: Long = 0L
    private var lastDispatchedWordIdx: Int = -1
    private var lastDispatchedMappingId: String? = null
    private var lastAutoPageIndex: Int = -1
    private var lastAutoCharOffset: Int = -1
    private var lastAutoSegmentIndex: Int = -1
    private var lastAutoIntraPageFraction: Float = -1f
    private var lastProgrammaticSeekMs: Long = 0L
    private var lastCalibratedMappingId: String? = null
    private var lastCalibratedAudioMs: Long = 0L
    private var lastCalibratedWallMs: Long = 0L
    private var highlightSeq: Long = 0L
    private var syncTargetSeq: Long = 0L
    private var lastReaderPageIndex: Int = -1
    private var lastReaderStartChar: Int = -1
    private var lastReaderEndChar: Int = -1

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                onWillStartPlayback()
                startSyncTicker()
            } else {
                saveResumeStateAsync()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            refreshPositionSnapshot()
            maybePrefetchNextChapterAlignment()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refreshPositionSnapshot()
            if (playbackState == Player.STATE_ENDED) {
                _uiState.update { it.copy(isPlaying = false, activeHighlight = null) }
                saveResumeStateAsync()
            }
        }
    }

    init {
        connectToPlaybackService()
        packStatusJob = scope.launch {
            packManager.status.collect { st ->
                _uiState.update {
                    it.copy(
                        isLocalPackInstalled = st.isInstalled,
                        localPackDownloadProgress = st.downloadProgressPercent,
                        statusNotice = st.statusMessage ?: it.statusNotice
                    )
                }
            }
        }
    }

    private fun connectToPlaybackService() {
        val token = SessionToken(appContext, ComponentName(appContext, AudiobookPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                val controller = runCatching { future.get() }.getOrNull()
                if (controller != null) {
                    val previous = player
                    if (previous != null && ownsDirectExoPlayer) {
                        previous.removeListener(playerListener)
                        previous.release()
                        ownsDirectExoPlayer = false
                    }
                    player = controller
                    controller.addListener(playerListener)
                    syncPlaylistIntoPlayer(autoRestoreState = true)
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    private fun ensurePlayerReady(): Player {
        player?.let { return it }
        // Instant local ExoPlayer fallback if MediaSessionService bind hasn't completed yet
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        val exo = ExoPlayer.Builder(appContext)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        exo.addListener(playerListener)
        player = exo
        ownsDirectExoPlayer = true
        return exo
    }

    fun bindBook(syncableBook: SyncableBook?) {
        val newId = syncableBook?.book?.id
        if (activeBook?.book?.id == newId && syncableBook != null) {
            activeBook = syncableBook
            return
        }

        saveResumeStateAsync()
        pause()
        bundleJob?.cancel()
        packedTimingsCache.clear()
        weightDistCache.clear()
        alignmentTimeShiftCache.clear()
        pendingAnchorWrites.clear()
        detachTracker.reset()
        syncEpoch++
        loadedPlaylistSignature = ""
        lastDispatchedWordIdx = -1
        lastDispatchedMappingId = null
        lastAutoPageIndex = -1
        lastAutoCharOffset = -1
        lastAutoSegmentIndex = -1
        lastAutoIntraPageFraction = -1f
        lastCalibratedMappingId = null
        lastCalibratedAudioMs = 0L
        lastCalibratedWallMs = 0L
        activeBook = syncableBook

        if (syncableBook == null) {
            _uiState.value = AudiobookUiState(
                isLocalPackInstalled = packManager.isModelInstalled()
            )
            return
        }

        val bookId = syncableBook.book.id
        _uiState.update {
            it.copy(
                bookId = bookId,
                activeHighlight = null,
                isUserDetachedFromSync = false,
                isLocalPackInstalled = packManager.isModelInstalled()
            )
        }

        bundleJob = scope.launch {
            repository.observeBookBundle(bookId).collect { bundle ->
                val mergedMappings = if (pendingAnchorWrites.isEmpty()) {
                    bundle.mappings
                } else {
                    bundle.mappings.map { m ->
                        val pending = pendingAnchorWrites[m.id]?.second
                        if (pending != null) m.copy(anchors = pending) else m
                    }
                }
                val effectiveBundle = bundle.copy(mappings = mergedMappings)
                currentBundle = effectiveBundle
                rebuildPlaylistOrder(effectiveBundle)
                alignmentTimeShiftCache.clear()
                // Invalidate cached timings/weights for mappings whose alignment updated
                effectiveBundle.alignments.forEach { (mappingId, rec) ->
                    if (rec.status == AlignmentStatus.READY || rec.status == AlignmentStatus.NEEDS_CLOUD_RECOMMENDED) {
                        packedTimingsCache.remove(mappingId)
                    }
                }
                _uiState.update { state ->
                    state.copy(
                        bookId = bookId,
                        groups = effectiveBundle.groups,
                        tracks = orderedTracks,
                        mappings = effectiveBundle.mappings,
                        alignments = effectiveBundle.alignments,
                        totalDurationMs = totalPlaylistDurationMs
                    )
                }
                syncPlaylistIntoPlayer(autoRestoreState = loadedPlaylistSignature.isEmpty())
            }
        }
    }

    fun updateBookHandle(syncableBook: SyncableBook) {
        activeBook = syncableBook
    }

    fun togglePlayPause() {
        if (orderedTracks.isEmpty()) return
        val p = ensurePlayerReady()
        syncPlaylistIntoPlayer(autoRestoreState = false)
        if (p.isPlaying) {
            pause()
        } else {
            onWillStartPlayback()
            p.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)
            p.prepare()
            p.play()
            startSyncTicker()
            maybePrefetchNextChapterAlignment()
        }
    }

    fun pause() {
        player?.pause()
        syncTickerJob?.cancel()
        _uiState.update {
            it.copy(
                isPlaying = false,
                activeHighlight = it.activeHighlight?.copy(isPaused = true)
            )
        }
        saveResumeStateAsync()
    }

    fun stopAndClearHighlight() {
        pause()
        detachTracker.reset()
        _uiState.update {
            it.copy(
                activeHighlight = null,
                isUserDetachedFromSync = false
            )
        }
    }

    fun skipByMs(deltaMs: Long) {
        val p = player ?: return
        if (orderedTracks.isEmpty()) return
        val currentGlobal = computeCurrentGlobalPositionMs(p)
        seekToGlobalPositionMs((currentGlobal + deltaMs).coerceIn(0L, totalPlaylistDurationMs.coerceAtLeast(0L)))
    }

    fun seekToFraction(fraction: Float) {
        if (totalPlaylistDurationMs <= 0L) return
        val target = (totalPlaylistDurationMs * fraction.coerceIn(0f, 1f)).toLong()
        seekToGlobalPositionMs(target)
    }

    fun seekToGlobalPositionMs(globalMs: Long) {
        val p = ensurePlayerReady()
        syncPlaylistIntoPlayer(autoRestoreState = false)
        if (orderedTracks.isEmpty()) return

        val clamped = globalMs.coerceIn(0L, totalPlaylistDurationMs.coerceAtLeast(0L))
        var targetIdx = 0
        for (i in trackGlobalOffsetsMs.indices) {
            if (trackGlobalOffsetsMs[i] <= clamped) {
                targetIdx = i
            } else {
                break
            }
        }
        val offsetInTrack = (clamped - trackGlobalOffsetsMs[targetIdx]).coerceAtLeast(0L)
        syncEpoch++
        lastCalibratedMappingId = null
        if (_uiState.value.followSyncEnabled) {
            detachTracker.reset()
            _uiState.update { it.copy(isUserDetachedFromSync = false) }
        }
        p.seekTo(targetIdx, offsetInTrack)
        lastDispatchedWordIdx = -1
        refreshPositionSnapshot()
        resolveAndDispatchSyncNow(forcePageJump = true)
    }

    fun playTrack(trackId: String, autoPlay: Boolean = true, positionMs: Long = 0L) {
        val idx = orderedTracks.indexOfFirst { it.id == trackId }
        if (idx < 0) return
        val p = ensurePlayerReady()
        syncPlaylistIntoPlayer(autoRestoreState = false)
        syncEpoch++
        lastCalibratedMappingId = null
        if (_uiState.value.followSyncEnabled) {
            detachTracker.reset()
            _uiState.update { it.copy(isUserDetachedFromSync = false) }
        }
        val track = orderedTracks[idx]
        val dur = track.effectiveDurationMs
        val clampedPos = if (dur > 0L) positionMs.coerceIn(0L, dur) else positionMs.coerceAtLeast(0L)
        p.seekTo(idx, clampedPos)
        if (autoPlay) {
            onWillStartPlayback()
            p.playbackParameters = PlaybackParameters(_uiState.value.playbackSpeed)
            p.prepare()
            p.play()
            startSyncTicker()
        }
        lastDispatchedWordIdx = -1
        refreshPositionSnapshot()
        resolveAndDispatchSyncNow(forcePageJump = true)
    }

    fun playGroup(groupId: String, autoPlay: Boolean = true) {
        val firstTrack = orderedTracks.firstOrNull { it.groupId == groupId } ?: return
        playTrack(firstTrack.id, autoPlay)
    }

    fun setPlaybackSpeed(speed: Float) {
        val clamped = speed.coerceIn(0.5f, 3.0f)
        player?.playbackParameters = PlaybackParameters(clamped)
        _uiState.update { it.copy(playbackSpeed = clamped) }
        saveResumeStateAsync()
    }

    fun setFollowSyncEnabled(enabled: Boolean) {
        syncEpoch++
        detachTracker.reset()
        _uiState.update {
            it.copy(
                followSyncEnabled = enabled,
                isUserDetachedFromSync = false
            )
        }
        if (enabled) {
            resolveAndDispatchSyncNow(forcePageJump = true)
        }
        saveResumeStateAsync()
    }

    /**
     * Called when the user manually swipes/scrolls/jumps the book while audiobook is playing.
     * Pauses auto-follow gracefully instead of fighting the user's finger.
     */
    fun onUserManuallyScrolledBook(fromExplicitJump: Boolean = false) {
        val state = _uiState.value
        if (!state.isPlaying || !state.followSyncEnabled) return
        val book = activeBook
        val isAudioCurrentlyVisible = if (book != null) {
            isPositionVisibleInViewport(
                isPdf = book.isPdf,
                audioPageIndex = state.liveAudioPageIndex,
                audioCharOffset = state.liveAudioCharOffset,
                readerPageIndex = lastReaderPageIndex,
                readerStartChar = lastReaderStartChar,
                readerEndChar = lastReaderEndChar
            )
        } else {
            true
        }
        syncEpoch++
        val transitioned = detachTracker.onUserManuallyNavigated(
            isAudioVisibleInKnownViewport = isAudioCurrentlyVisible
        )
        if (transitioned || !state.isUserDetachedFromSync) {
            _uiState.update {
                it.copy(
                    isUserDetachedFromSync = true,
                    activeHighlight = it.activeHighlight?.copy(shouldAutoFollow = false)
                )
            }
        }
    }

    /**
     * Returns true if an active (non-overridden) audiobook mapping covers `(pageIndex, charOffset)`.
     */
    fun hasMappingForPosition(pageIndex: Int, charOffset: Int): Boolean {
        val book = activeBook ?: return false
        if (orderedTracks.isEmpty() || currentBundle.mappings.isEmpty()) return false
        val effectiveMappings = AudiobookMappingResolver.activeMappings(currentBundle.mappings)
        return effectiveMappings.any { m ->
            if (book.isPdf) {
                pageIndex in m.bookStartPageIndex..m.bookEndPageIndex
            } else {
                charOffset in m.bookStartCharOffset..m.bookEndCharOffset
            }
        }
    }

    /**
     * Called when the reader's visible page / character range changes (after a swipe, scroll, or jump).
     * If the user manually navigated BACK onto the page where the audiobook is currently playing,
     * automatically clears [AudiobookUiState.isUserDetachedFromSync] so the return pill hides and sync resumes.
     */
    fun onReaderViewportChanged(
        pageIndex: Int,
        startChar: Int,
        endChar: Int,
        isScrollSettled: Boolean = true
    ) {
        lastReaderPageIndex = pageIndex
        lastReaderStartChar = startChar
        lastReaderEndChar = endChar.coerceAtLeast(startChar)

        val book = activeBook ?: return
        val state = _uiState.value
        if (!detachTracker.isDetached || !state.isPlaying) return
        val isVisible = isPositionVisibleInViewport(
            isPdf = book.isPdf,
            audioPageIndex = state.liveAudioPageIndex,
            audioCharOffset = state.liveAudioCharOffset,
            readerPageIndex = pageIndex,
            readerStartChar = startChar,
            readerEndChar = lastReaderEndChar
        )
        val reattached = detachTracker.onViewportChanged(
            isAudioVisibleInNewViewport = isVisible,
            isScrollSettled = isScrollSettled
        )
        if (reattached) {
            lastAutoPageIndex = state.liveAudioPageIndex
            lastAutoCharOffset = state.liveAudioCharOffset
            _uiState.update {
                it.copy(
                    isUserDetachedFromSync = false,
                    activeHighlight = it.activeHighlight?.copy(shouldAutoFollow = true)
                )
            }
        }
    }

    private fun isPositionVisibleInViewport(
        isPdf: Boolean,
        audioPageIndex: Int,
        audioCharOffset: Int,
        readerPageIndex: Int,
        readerStartChar: Int,
        readerEndChar: Int
    ): Boolean {
        return if (isPdf) {
            audioPageIndex >= 0 && readerPageIndex >= 0 && audioPageIndex == readerPageIndex
        } else {
            audioCharOffset >= 0 && readerStartChar >= 0 &&
                audioCharOffset in readerStartChar..maxOf(readerEndChar, readerStartChar)
        }
    }

    /**
     * Snaps the reader immediately back to the live audiobook word/page ("Return to Audio").
     */
    fun reattachSyncToAudio() {
        syncEpoch++
        detachTracker.reset()
        _uiState.update { it.copy(isUserDetachedFromSync = false, followSyncEnabled = true) }
        lastAutoPageIndex = -1
        lastAutoCharOffset = -1
        lastAutoSegmentIndex = -1
        lastAutoIntraPageFraction = -1f
        resolveAndDispatchSyncNow(forcePageJump = true)
    }

    /**
     * 1-tap "Sync Here" anchor calibration: pins current live audio timestamp to the user's
     * current book position (page/charOffset) inside the active mapped chapter or track.
     *
     * Validates that the user's current visible page falls within the active track's mapped range
     * so calibrating outside the mapped chapter never snaps the reader to another page.
     */
    fun calibrateSyncHere(
        currentPageIndex: Int,
        currentCharOffset: Int,
        currentVisibleEndCharOffset: Int = currentCharOffset
    ): SyncAnchorResult {
        val book = activeBook ?: return SyncAnchorResult.NoActiveMapping
        val p = player ?: return SyncAnchorResult.NoActiveMapping
        val activeIdx = p.currentMediaItemIndex.takeIf { it in orderedTracks.indices }
            ?: return SyncAnchorResult.NoActiveMapping
        val track = orderedTracks[activeIdx]
        val mapping = AudiobookMappingResolver.resolveForTrack(track, currentBundle.mappings)
            ?: return SyncAnchorResult.NoActiveMapping

        val anchorPageIndex: Int
        val anchorCharOffset: Int
        if (book.isPdf) {
            if (currentPageIndex !in mapping.bookStartPageIndex..mapping.bookEndPageIndex) {
                val rangeLabel = "Pages ${mapping.bookStartPageIndex + 1}–${mapping.bookEndPageIndex + 1}"
                return SyncAnchorResult.OutOfMappedRange(rangeLabel)
            }
            anchorPageIndex = currentPageIndex
            anchorCharOffset = 0
        } else {
            val visStart = currentCharOffset.coerceAtLeast(0)
            val visEnd = currentVisibleEndCharOffset.coerceAtLeast(visStart)
            val mapStart = mapping.bookStartCharOffset.coerceAtLeast(0)
            val mapEnd = mapping.bookEndCharOffset.coerceAtLeast(mapStart)
            if (visEnd < mapStart || visStart > mapEnd) {
                val rangeLabel = mapping.bookChapterTitle.ifBlank { "mapped chapter" }
                return SyncAnchorResult.OutOfMappedRange(rangeLabel)
            }
            anchorPageIndex = 0
            anchorCharOffset = visStart.coerceIn(mapStart, mapEnd)
        }

        val chapterAudioMs = if (mapping.isTrackLevel) {
            p.currentPosition.coerceAtLeast(0L)
        } else {
            computeChapterAudioPositionMs(track.groupId, activeIdx, p.currentPosition)
        }

        val newAnchor = SyncAnchor(
            audioMs = chapterAudioMs,
            bookPageIndex = anchorPageIndex,
            bookCharOffset = anchorCharOffset
        )
        val mergedAnchors = SyncAnchor.mergeMonotonic(
            existing = mapping.anchors,
            newAnchor = newAnchor,
            isPdf = book.isPdf
        )

        // Immediately invalidate any in-flight sync coroutine & protect optimistic in-memory anchors
        // from pre-write Room Flow emissions before clearing detach state.
        syncEpoch++
        val writeToken = ++anchorWriteSeq
        pendingAnchorWrites[mapping.id] = writeToken to mergedAnchors
        alignmentTimeShiftCache.remove(mapping.id)

        val updatedMappings = currentBundle.mappings.map { m ->
            if (m.id == mapping.id) m.copy(anchors = mergedAnchors) else m
        }
        currentBundle = currentBundle.copy(mappings = updatedMappings)
        detachTracker.reset()
        lastAutoPageIndex = anchorPageIndex
        lastAutoCharOffset = anchorCharOffset
        lastAutoSegmentIndex = -1
        lastAutoIntraPageFraction = -1f
        lastDispatchedWordIdx = -1
        lastProgrammaticSeekMs = System.currentTimeMillis()
        lastCalibratedMappingId = mapping.id
        lastCalibratedAudioMs = chapterAudioMs
        lastCalibratedWallMs = lastProgrammaticSeekMs
        val timeLabel = formatMs(chapterAudioMs)

        _uiState.update {
            it.copy(
                mappings = updatedMappings,
                isUserDetachedFromSync = false,
                liveAudioPageIndex = anchorPageIndex,
                liveAudioCharOffset = anchorCharOffset,
                statusNotice = "Synced audio ($timeLabel) to current position"
            )
        }

        scope.launch {
            try {
                repository.addSyncAnchor(
                    mappingId = mapping.id,
                    anchor = newAnchor,
                    isPdf = book.isPdf
                )
            } finally {
                if (pendingAnchorWrites[mapping.id]?.first == writeToken) {
                    pendingAnchorWrites.remove(mapping.id)
                }
            }
        }
        return SyncAnchorResult.Saved(timeLabel)
    }

    /**
     * Bidirectional Text -> Audio seek ("Play Audio from Here" / fast double-tap on word):
     * jumps audiobook to exact word millisecond if aligned, or proportional estimate if unaligned.
     * Respects Category > Track mapping precedence.
     * Returns `true` if a mapped audiobook chapter/track matched the tapped book position.
     */
    fun seekAudioToBookPosition(pageIndex: Int, charOffset: Int, startPlaying: Boolean = true): Boolean {
        val book = activeBook ?: return false
        val effectiveMappings = AudiobookMappingResolver.activeMappings(currentBundle.mappings)
        val mapping = effectiveMappings.firstOrNull { m ->
            if (book.isPdf) {
                pageIndex in m.bookStartPageIndex..m.bookEndPageIndex
            } else {
                charOffset in m.bookStartCharOffset..m.bookEndCharOffset
            }
        } ?: return false

        val targetTracks = if (mapping.isTrackLevel) {
            orderedTracks.filter { it.id == mapping.trackId }
        } else {
            orderedTracks.filter { it.groupId == mapping.groupId }
        }
        if (targetTracks.isEmpty()) return false
        val firstGlobalTrackIdx = orderedTracks.indexOfFirst { it.id == targetTracks.first().id }
        if (firstGlobalTrackIdx < 0) return false

        syncEpoch++
        detachTracker.reset()
        lastCalibratedMappingId = null
        _uiState.update { it.copy(isUserDetachedFromSync = false, followSyncEnabled = true) }
        lastProgrammaticSeekMs = System.currentTimeMillis()

        scope.launch {
            val startGlobalMs = trackGlobalOffsetsMs[firstGlobalTrackIdx]
            val scopeDurationMs = targetTracks.sumOf { it.effectiveDurationMs }.coerceAtLeast(1L)

            // 1. Exact ms lookup if word alignment is cached (honoring any user Sync Anchor time shift)
            val timings = getOrLoadTimings(mapping.id)
            val exactChapterMs = if (!timings.isEmpty()) {
                timings.findAudioMsForBookPosition(pageIndex, charOffset)?.let { alignedMs ->
                    val shiftMs = getOrComputeAlignmentTimeShiftMs(mapping, timings)
                    (alignedMs - shiftMs).coerceIn(0L, scopeDurationMs)
                }
            } else {
                null
            }

            val chapterMs = exactChapterMs ?: run {
                // 2. Proportional estimate using weight distribution + anchors
                val dist = getOrBuildWeightDistribution(book, mapping)
                val targetW = dist.weightAtPosition(pageIndex, charOffset)
                val frac = (targetW.toDouble() / dist.totalWeight.toDouble()).coerceIn(0.0, 1.0)
                (frac * scopeDurationMs).toLong()
            }

            seekToGlobalPositionMs(startGlobalMs + chapterMs)
            if (startPlaying && !_uiState.value.isPlaying) {
                togglePlayPause()
            }
        }
        return true
    }

    fun captureAudibleClip(
        currentPageNumberOneBased: Int,
        currentCharOffset: Int
    ): AudiobookClipCapture? {
        if (orderedTracks.isEmpty()) return null
        val p = player
        val idx = p?.currentMediaItemIndex?.takeIf { it in orderedTracks.indices }
            ?: orderedTracks.indexOfFirst { it.id == _uiState.value.activeTrackId }.takeIf { it >= 0 }
            ?: 0
        val track = orderedTracks[idx]
        val globalOffset = trackGlobalOffsetsMs.getOrElse(idx) { 0L }
        val anchorMs = if (p != null && p.currentMediaItemIndex == idx) {
            p.currentPosition.coerceAtLeast(0L)
        } else {
            (_uiState.value.currentPositionMs - globalOffset).coerceAtLeast(0L)
        }
        val playerDur = if (p != null && p.currentMediaItemIndex == idx) {
            p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
        } else {
            0L
        }
        val trackDurationMs = when {
            track.effectiveDurationMs > 0L -> maxOf(track.effectiveDurationMs, anchorMs)
            playerDur > 0L -> maxOf(playerDur, anchorMs)
            else -> anchorMs + AudioClipCalculator.DEFAULT_CLIP_DURATION_MS / 2L
        }
        val (clipStartMs, clipEndMs) = AudioClipCalculator.computeInitialClipRange(
            anchorMs = anchorMs,
            trackDurationMs = trackDurationMs
        )
        val st = _uiState.value
        val isPdfBook = activeBook?.isPdf == true
        val resolvedPageOneBased = if (isPdfBook && st.liveAudioPageIndex >= 0) {
            st.liveAudioPageIndex + 1
        } else {
            currentPageNumberOneBased.coerceAtLeast(1)
        }
        val resolvedCharOffset = if (!isPdfBook && st.liveAudioCharOffset >= 0) {
            st.liveAudioCharOffset
        } else {
            currentCharOffset.coerceAtLeast(0)
        }
        return AudiobookClipCapture(
            trackId = track.id,
            sourceUri = track.sourceUri,
            trackTitle = track.title,
            clipStartMs = clipStartMs,
            clipEndMs = clipEndMs,
            anchorMs = anchorMs,
            trackDurationMs = trackDurationMs,
            globalOffsetMs = globalOffset,
            trackClipOffsetMs = track.clipStartMs.coerceAtLeast(0L),
            bookPageNumberOneBased = resolvedPageOneBased,
            bookCharOffset = resolvedCharOffset
        )
    }

    fun enqueueChapterAlignment(
        mappingId: String,
        provider: AlignmentProvider = AlignmentProvider.LOCAL_MMS_FA,
        priority: Boolean = true
    ) {
        val bookId = activeBook?.book?.id ?: return
        ChapterAlignmentWorker.enqueueChapterAlignment(
            context = appContext,
            bookId = bookId,
            mappingId = mappingId,
            provider = provider,
            isActiveChapterPriority = priority
        )
    }

    fun setSleepTimerMinutes(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        val endTime = System.currentTimeMillis() + minutes * 60_000L
        _uiState.update { it.copy(sleepTimerRemainingMs = minutes * 60_000L) }
        sleepTimerJob = scope.launch {
            while (isActive) {
                val rem = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)
                _uiState.update { it.copy(sleepTimerRemainingMs = if (rem > 0L) rem else null) }
                if (rem <= 0L) {
                    if (_uiState.value.isPlaying) pause()
                    break
                }
                delay(1000L)
            }
        }
    }

    fun release() {
        saveResumeStateAsync()
        syncTickerJob?.cancel()
        sleepTimerJob?.cancel()
        bundleJob?.cancel()
        packStatusJob?.cancel()
        player?.removeListener(playerListener)
        if (ownsDirectExoPlayer) {
            player?.release()
        }
        controllerFuture?.let { MediaController.releaseFuture(it) }
        player = null
        scope.cancel()
    }

    private fun rebuildPlaylistOrder(bundle: BookAudiobookBundle) {
        val groupRank = bundle.groups.mapIndexed { idx, g -> g.id to idx }.toMap()
        orderedTracks = bundle.tracks.sortedWith(
            compareBy<AudiobookTrack> { groupRank[it.groupId] ?: Int.MAX_VALUE }
                .thenBy { it.orderIndex }
        )
        val offsets = LongArray(orderedTracks.size)
        var acc = 0L
        for (i in orderedTracks.indices) {
            offsets[i] = acc
            acc += orderedTracks[i].effectiveDurationMs
        }
        trackGlobalOffsetsMs = offsets
        totalPlaylistDurationMs = acc
    }

    private fun syncPlaylistIntoPlayer(autoRestoreState: Boolean) {
        val p = player ?: return
        val signature = orderedTracks.joinToString("|") {
            "${it.id}:${it.sourceUri}:${it.clipStartMs}:${it.clipEndMs}"
        }
        if (signature == loadedPlaylistSignature) return
        loadedPlaylistSignature = signature

        if (orderedTracks.isEmpty()) {
            p.clearMediaItems()
            return
        }

        val bookTitle = activeBook?.book?.title.orEmpty()
        val items = orderedTracks.map { track ->
            val uri = if (track.sourceUri.startsWith("/")) {
                Uri.fromFile(File(track.sourceUri))
            } else {
                Uri.parse(track.sourceUri)
            }
            val builder = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(uri)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setAlbumTitle(bookTitle)
                        .build()
                )
            if (track.clipEndMs > track.clipStartMs) {
                builder.setClippingConfiguration(
                    MediaItem.ClippingConfiguration.Builder()
                        .setStartPositionMs(track.clipStartMs)
                        .setEndPositionMs(track.clipEndMs)
                        .build()
                )
            }
            builder.build()
        }

        p.setMediaItems(items, /* resetPosition = */ true)
        p.prepare()

        if (autoRestoreState) {
            val bookId = activeBook?.book?.id ?: return
            scope.launch {
                val saved = repository.loadPlaybackState(bookId) ?: return@launch
                _uiState.update {
                    it.copy(
                        playbackSpeed = saved.playbackSpeed,
                        followSyncEnabled = saved.followSyncEnabled
                    )
                }
                p.playbackParameters = PlaybackParameters(saved.playbackSpeed)
                val savedIdx = orderedTracks.indexOfFirst { it.id == saved.lastTrackId }
                if (savedIdx >= 0) {
                    p.seekTo(savedIdx, saved.lastPositionMs.coerceAtLeast(0L))
                }
                refreshPositionSnapshot()
            }
        }
    }

    private fun startSyncTicker() {
        syncTickerJob?.cancel()
        syncTickerJob = scope.launch {
            while (isActive) {
                refreshPositionSnapshot()
                resolveAndDispatchSyncNow(forcePageJump = false)
                delay(40L) // ~25Hz sync clock; GPU animations interpolate smoothly at 60/120Hz!
            }
        }
    }

    private fun refreshPositionSnapshot() {
        val p = player ?: return
        if (orderedTracks.isEmpty()) return
        val idx = p.currentMediaItemIndex.coerceIn(0, orderedTracks.lastIndex)
        val track = orderedTracks[idx]
        val globalPos = computeCurrentGlobalPositionMs(p)
        val chPos = computeChapterAudioPositionMs(track.groupId, idx, p.currentPosition)
        val chDur = orderedTracks
            .filter { it.groupId == track.groupId }
            .sumOf { it.effectiveDurationMs }
            .coerceAtLeast(p.duration.coerceAtLeast(1L))

        _uiState.update {
            it.copy(
                activeTrackId = track.id,
                activeGroupId = track.groupId,
                currentPositionMs = globalPos,
                totalDurationMs = totalPlaylistDurationMs.coerceAtLeast(chDur),
                currentChapterPositionMs = chPos,
                currentChapterDurationMs = chDur
            )
        }
    }

    private fun resolveAndDispatchSyncNow(forcePageJump: Boolean) {
        val state = _uiState.value
        val book = activeBook ?: return
        val p = player ?: return
        if (orderedTracks.isEmpty() || !state.followSyncEnabled) return

        val idx = p.currentMediaItemIndex.takeIf { it in orderedTracks.indices } ?: return
        val track = orderedTracks[idx]
        val initialMapping = AudiobookMappingResolver.resolveForTrack(track, currentBundle.mappings) ?: return
        val rawChapterAudioMs = if (initialMapping.isTrackLevel) {
            p.currentPosition.coerceAtLeast(0L)
        } else {
            computeChapterAudioPositionMs(track.groupId, idx, p.currentPosition)
        }
        val nowWallMs = System.currentTimeMillis()
        // Guard against MediaController local-clock extrapolation adjusting slightly backward
        // right after tapping Sync Anchor, which could dip below a PDF page boundary.
        val chapterAudioMs = if (
            !forcePageJump &&
            initialMapping.id == lastCalibratedMappingId &&
            (nowWallMs - lastCalibratedWallMs) < 1_500L &&
            rawChapterAudioMs < lastCalibratedAudioMs &&
            (lastCalibratedAudioMs - rawChapterAudioMs) <= 400L
        ) {
            lastCalibratedAudioMs
        } else {
            rawChapterAudioMs
        }
        val chapterDurationMs = if (initialMapping.isTrackLevel) {
            track.effectiveDurationMs.coerceAtLeast(p.duration.coerceAtLeast(1L))
        } else {
            orderedTracks
                .filter { it.groupId == track.groupId }
                .sumOf { it.effectiveDurationMs }
                .coerceAtLeast(p.duration.coerceAtLeast(1L))
        }

        val epoch = syncEpoch
        scope.launch {
            val alignRecord = currentBundle.alignments[initialMapping.id]
            val hasWordAlignment = alignRecord != null &&
                (alignRecord.status == AlignmentStatus.READY ||
                    alignRecord.status == AlignmentStatus.NEEDS_CLOUD_RECOMMENDED)

            if (hasWordAlignment) {
                val timings = getOrLoadTimings(initialMapping.id)
                if (epoch != syncEpoch) return@launch
                val mapping = AudiobookMappingResolver.resolveForTrack(track, currentBundle.mappings)
                    ?: return@launch
                if (!timings.isEmpty()) {
                    val shiftMs = getOrComputeAlignmentTimeShiftMs(mapping, timings)
                    val effectiveAudioMs = (chapterAudioMs + shiftMs).coerceAtLeast(0L)
                    val found = timings.findIndexAtAudioMs(effectiveAudioMs)
                    if (found < 0) {
                        // Audio is inside an intro/outro/skipped gap: gently fade out word pill
                        if (_uiState.value.activeHighlight != null) {
                            _uiState.update { it.copy(activeHighlight = null) }
                        }
                        return@launch
                    }

                    val wordStartMs = timings.startMs[found]
                    val wordEndMs = timings.endMs[found].coerceAtLeast(wordStartMs + 60)
                    val wordProgress = ((effectiveAudioMs - wordStartMs).toFloat() / (wordEndMs - wordStartMs).toFloat())
                        .coerceIn(0f, 1f)

                    if (mapping.id != lastDispatchedMappingId || found != lastDispatchedWordIdx || forcePageJump) {
                        lastDispatchedMappingId = mapping.id
                        lastDispatchedWordIdx = found
                        val pageIdx = timings.pageIndices[found]
                        val startChar = timings.startChars[found]
                        val endChar = timings.endChars[found]

                        val isVisible = isPositionVisibleInViewport(
                            isPdf = book.isPdf,
                            audioPageIndex = pageIdx,
                            audioCharOffset = startChar,
                            readerPageIndex = lastReaderPageIndex,
                            readerStartChar = lastReaderStartChar,
                            readerEndChar = lastReaderEndChar
                        )
                        val caughtUpToViewport = detachTracker.onAudioAdvanced(isVisible)
                        val isStillDetached = detachTracker.isDetached
                        val shouldFollowNow = forcePageJump ||
                            (_uiState.value.followSyncEnabled && !isStillDetached && !caughtUpToViewport)
                        val hl = ActiveWordHighlight(
                            source = ActiveHighlightSource.AUDIOBOOK,
                            pageIndex = pageIdx,
                            startCharOffset = startChar,
                            endCharOffset = endChar,
                            estimatedDurationMs = (wordEndMs - wordStartMs).toLong().coerceIn(80L, 900L),
                            progressFraction = wordProgress,
                            isPaused = !p.isPlaying,
                            shouldAutoFollow = shouldFollowNow,
                            isWordAccurate = true,
                            focusRangeStartChar = startChar,
                            focusRangeEndChar = endChar,
                            sequenceId = ++highlightSeq
                        )
                        _uiState.update {
                            it.copy(
                                activeHighlight = hl,
                                liveAudioPageIndex = pageIdx,
                                liveAudioCharOffset = startChar,
                                isUserDetachedFromSync = if (caughtUpToViewport) false else isStillDetached
                            )
                        }
                        if (shouldFollowNow && (forcePageJump || pageIdx != lastAutoPageIndex)) {
                            lastAutoPageIndex = pageIdx
                            lastAutoCharOffset = startChar
                            lastProgrammaticSeekMs = System.currentTimeMillis()
                        }
                        book.seekToPosition(
                            SyncTarget(
                                pageIndex = pageIdx,
                                startCharOffset = startChar,
                                endCharOffset = endChar,
                                highlight = hl,
                                shouldScrollOrTurnPage = shouldFollowNow,
                                isSmoothFollow = !forcePageJump,
                                isExplicitJump = forcePageJump,
                                sequenceId = ++syncTargetSeq
                            )
                        )
                    }
                    return@launch
                }
            }

            // Tier-0 Free Instant Sync: piecewise linear interpolation across Sync Anchors + weighted chapter distribution
            val dist = getOrBuildWeightDistribution(book, initialMapping)
            if (epoch != syncEpoch) return@launch
            val mapping = AudiobookMappingResolver.resolveForTrack(track, currentBundle.mappings)
                ?: return@launch
            val targetWeight = interpolateWeightWithAnchors(
                audioMs = chapterAudioMs,
                chapterDurationMs = chapterDurationMs,
                anchors = mapping.anchors,
                dist = dist
            )
            val resolved = dist.resolveWeightPosition(targetWeight)
            val targetPage = resolved.pageIndex
            val targetChar = resolved.charOffset
            val targetSegIdx = resolved.segmentIndex
            val intraFrac = resolved.intraSegmentFraction

            val prevLivePage = _uiState.value.liveAudioPageIndex
            val prevLiveChar = _uiState.value.liveAudioCharOffset
            val prevIntraFrac = _uiState.value.liveAudioIntraPageFraction
            val livePositionChanged = targetPage != prevLivePage || targetChar != prevLiveChar
            val intraFracChanged = kotlin.math.abs(intraFrac - prevIntraFrac) >= 0.04f
            // Edge-triggered auto-reattach: only fires once the user's viewport was observed away
            // from audio and live audio subsequently crossed into their settled viewport.
            val caughtUpToViewport = if (livePositionChanged) {
                val isVisible = isPositionVisibleInViewport(
                    isPdf = book.isPdf,
                    audioPageIndex = targetPage,
                    audioCharOffset = targetChar,
                    readerPageIndex = lastReaderPageIndex,
                    readerStartChar = lastReaderStartChar,
                    readerEndChar = lastReaderEndChar
                )
                detachTracker.onAudioAdvanced(isVisible)
            } else {
                false
            }
            val isStillDetached = detachTracker.isDetached

            if (livePositionChanged || intraFracChanged || caughtUpToViewport) {
                _uiState.update {
                    it.copy(
                        liveAudioPageIndex = targetPage,
                        liveAudioCharOffset = targetChar,
                        liveAudioIntraPageFraction = intraFrac,
                        isUserDetachedFromSync = if (caughtUpToViewport) false else isStillDetached
                    )
                }
            }

            val shouldFollowNow = forcePageJump || (!isStillDetached && !caughtUpToViewport)
            if (!shouldFollowNow) {
                return@launch
            }

            val jumpInFlight = (System.currentTimeMillis() - lastProgrammaticSeekMs) < 400L
            val changed = if (book.isPdf) {
                targetPage != lastAutoPageIndex ||
                    kotlin.math.abs(intraFrac - lastAutoIntraPageFraction) >= 0.08f
            } else {
                targetSegIdx != lastAutoSegmentIndex ||
                    kotlin.math.abs(targetChar - lastAutoCharOffset) > 120 ||
                    (lastReaderStartChar >= 0 && lastReaderEndChar > lastReaderStartChar &&
                        targetChar !in lastReaderStartChar..lastReaderEndChar && !jumpInFlight)
            }

            if (changed || forcePageJump) {
                lastAutoPageIndex = targetPage
                lastAutoCharOffset = targetChar
                lastAutoSegmentIndex = targetSegIdx
                lastAutoIntraPageFraction = intraFrac
                lastProgrammaticSeekMs = System.currentTimeMillis()
                book.seekToPosition(
                    SyncTarget(
                        pageIndex = targetPage,
                        startCharOffset = targetChar,
                        endCharOffset = targetChar,
                        highlight = null,
                        shouldScrollOrTurnPage = true,
                        isSmoothFollow = !forcePageJump,
                        isExplicitJump = forcePageJump,
                        intraPageFraction = intraFrac,
                        sequenceId = ++syncTargetSeq
                    )
                )
            }
        }
    }

    private fun getOrComputeAlignmentTimeShiftMs(
        mapping: AudiobookChapterMapping,
        timings: PackedWordTimings
    ): Long {
        if (mapping.anchors.isEmpty()) return 0L
        alignmentTimeShiftCache[mapping.id]?.let { return it }
        val computed = resolveAlignmentTimeShiftMs(mapping.anchors, timings)
        alignmentTimeShiftCache[mapping.id] = computed
        return computed
    }

    private fun maybePrefetchNextChapterAlignment() {
        if (!packManager.isModelInstalled()) return
        val state = _uiState.value
        val activeTrackId = state.activeTrackId ?: return
        val activeIdx = orderedTracks.indexOfFirst { it.id == activeTrackId }
        if (activeIdx < 0) return
        val activeTrack = orderedTracks[activeIdx]

        // Lazy alignment: active track/category first (expedited), then next track/category when idle
        val activeMap = AudiobookMappingResolver.resolveForTrack(activeTrack, state.mappings)
        if (activeMap != null) {
            val rec = state.alignments[activeMap.id]
            if (rec == null || rec.status == AlignmentStatus.NONE) {
                enqueueChapterAlignment(activeMap.id, AlignmentProvider.LOCAL_MMS_FA, priority = true)
            }
        }
        val nextTrack = orderedTracks.drop(activeIdx + 1).firstOrNull { candidate ->
            val candidateMap = AudiobookMappingResolver.resolveForTrack(candidate, state.mappings)
            candidateMap != null && candidateMap.id != activeMap?.id
        } ?: return
        val nextMap = AudiobookMappingResolver.resolveForTrack(nextTrack, state.mappings) ?: return
        val nextRec = state.alignments[nextMap.id]
        if (nextRec == null || nextRec.status == AlignmentStatus.NONE) {
            enqueueChapterAlignment(nextMap.id, AlignmentProvider.LOCAL_MMS_FA, priority = false)
        }
    }

    private suspend fun getOrLoadTimings(mappingId: String): PackedWordTimings {
        packedTimingsCache[mappingId]?.let { return it }
        val loaded = repository.loadPackedTimings(mappingId)
        if (!loaded.isEmpty()) {
            packedTimingsCache[mappingId] = loaded
        }
        return loaded
    }

    private suspend fun getOrBuildWeightDistribution(
        book: SyncableBook,
        mapping: AudiobookChapterMapping
    ): ChapterWeightDistribution {
        val key = "${mapping.id}:${mapping.bookStartPageIndex}:${mapping.bookEndPageIndex}:${mapping.bookStartCharOffset}:${mapping.bookEndCharOffset}"
        weightDistCache[key]?.let { return it }
        val built = book.buildWeightDistribution(mapping)
        weightDistCache[key] = built
        return built
    }

    private fun computeCurrentGlobalPositionMs(p: Player): Long {
        val idx = p.currentMediaItemIndex.takeIf { it in trackGlobalOffsetsMs.indices } ?: return 0L
        return (trackGlobalOffsetsMs[idx] + p.currentPosition.coerceAtLeast(0L)).coerceAtLeast(0L)
    }

    private fun computeChapterAudioPositionMs(groupId: String, activeTrackIdx: Int, positionInTrackMs: Long): Long {
        var acc = 0L
        for (i in 0 until activeTrackIdx.coerceAtMost(orderedTracks.size)) {
            if (orderedTracks[i].groupId == groupId) {
                acc += orderedTracks[i].effectiveDurationMs
            }
        }
        return acc + positionInTrackMs.coerceAtLeast(0L)
    }

    private fun saveResumeStateAsync() {
        val bookId = activeBook?.book?.id ?: return
        val p = player ?: return
        val idx = p.currentMediaItemIndex.takeIf { it in orderedTracks.indices } ?: return
        val trackId = orderedTracks[idx].id
        val pos = p.currentPosition.coerceAtLeast(0L)
        val st = _uiState.value
        scope.launch {
            repository.savePlaybackState(
                AudiobookPlaybackState(
                    bookId = bookId,
                    lastTrackId = trackId,
                    lastPositionMs = pos,
                    playbackSpeed = st.playbackSpeed,
                    followSyncEnabled = st.followSyncEnabled,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    companion object {
        private const val ANCHOR_KNOT_JITTER_TOLERANCE_MS = 250L

        /**
         * Piecewise linear interpolation between user Sync Anchors `(0ms -> 0 weight) ... (anchor_i) ... (T -> totalWeight)`.
         * Holds exact anchor weight within ±[ANCHOR_KNOT_JITTER_TOLERANCE_MS] of any knot so tiny
         * MediaController clock corrections never dip 1 weight unit below a PDF page boundary.
         */
        internal fun interpolateWeightWithAnchors(
            audioMs: Long,
            chapterDurationMs: Long,
            anchors: List<SyncAnchor>,
            dist: ChapterWeightDistribution
        ): Int {
            val totalDur = chapterDurationMs.coerceAtLeast(1L)
            val totalW = dist.totalWeight
            val clampedMs = audioMs.coerceIn(0L, totalDur)

            if (anchors.isEmpty()) {
                return ((clampedMs.toDouble() / totalDur.toDouble()) * totalW).toInt().coerceIn(0, totalW)
            }

            var prevTime = 0L
            var prevWeight = 0
            for (a in anchors) {
                val t = a.audioMs.coerceIn(0L, totalDur)
                val w = dist.weightAtPosition(a.bookPageIndex, a.bookCharOffset)
                if (kotlin.math.abs(clampedMs - t) <= ANCHOR_KNOT_JITTER_TOLERANCE_MS) {
                    return w.coerceIn(0, totalW)
                }
                if (clampedMs < t) {
                    val spanT = (t - prevTime).coerceAtLeast(1L)
                    val frac = ((clampedMs - prevTime).toDouble() / spanT.toDouble()).coerceIn(0.0, 1.0)
                    return kotlin.math.round(prevWeight + frac * (w - prevWeight)).toInt().coerceIn(0, totalW)
                }
                if (t >= prevTime && w >= prevWeight) {
                    prevTime = t
                    prevWeight = w
                }
            }

            val tailT = (totalDur - prevTime).coerceAtLeast(1L)
            val frac = ((clampedMs - prevTime).toDouble() / tailT.toDouble()).coerceIn(0.0, 1.0)
            return kotlin.math.round(prevWeight + frac * (totalW - prevWeight)).toInt().coerceIn(0, totalW)
        }

        /**
         * Computes a calibration time-shift (ms) for word-aligned [PackedWordTimings] from the
         * most recent user [SyncAnchor] so Sync Anchor adjusts word-aligned playback instead of
         * being ignored.
         */
        internal fun resolveAlignmentTimeShiftMs(
            anchors: List<SyncAnchor>,
            timings: PackedWordTimings
        ): Long {
            if (anchors.isEmpty() || timings.isEmpty()) return 0L
            val latestAnchor = anchors.maxByOrNull { it.createdAt } ?: return 0L
            val alignedMsAtAnchorBookPos = timings.findAudioMsForBookPosition(
                pageIndex = latestAnchor.bookPageIndex,
                charOffset = latestAnchor.bookCharOffset
            ) ?: return 0L
            return alignedMsAtAnchorBookPos - latestAnchor.audioMs
        }

        fun formatMs(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            val hrs = totalSec / 3600
            val mins = (totalSec % 3600) / 60
            val secs = totalSec % 60
            return if (hrs > 0) {
                String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
            } else {
                String.format(Locale.US, "%d:%02d", mins, secs)
            }
        }
    }
}
