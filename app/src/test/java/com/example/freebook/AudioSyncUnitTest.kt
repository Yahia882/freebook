package com.example.freebook

import com.example.freebook.audio.playback.AudiobookRepository
import com.example.freebook.audio.sync.AudioClipCalculator
import com.example.freebook.audio.sync.AudiobookSyncController
import com.example.freebook.audio.sync.BookWordTokenizer
import com.example.freebook.audio.sync.ChapterWeightDistribution
import com.example.freebook.audio.sync.EpubSyncableBook
import com.example.freebook.audio.sync.ManualDetachTracker
import com.example.freebook.model.ActiveHighlightSource
import com.example.freebook.model.ActiveWordHighlight
import com.example.freebook.model.Book
import com.example.freebook.model.PackedWordTimings
import com.example.freebook.model.SyncAnchor
import com.example.freebook.ui.reader.ReturnToAudioEdge
import com.example.freebook.ui.reader.computeBottomReturnPillPaddingDp
import com.example.freebook.ui.reader.computeReaderViewportCenterRatio
import com.example.freebook.ui.reader.resolveActiveWordHighlight
import com.example.freebook.ui.reader.resolveReturnToAudioEdge
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioSyncUnitTest {

    @Test
    fun bookWordTokenizer_preservesExactOriginalOffsetsAcrossArabicDiacriticsAndTatweel() {
        val raw = "مَرْحَـبًا بالعالَم"
        val words = BookWordTokenizer.tokenizeSegment(
            rawText = raw,
            pageIndex = 2,
            rawBaseOffset = 100,
            startWordIndex = 0,
            isFromPdf = false
        )

        assertEquals(2, words.size)
        assertEquals(2, words[0].pageIndex)
        assertEquals(100, words[0].startCharOffset)
        assertTrue(words[0].endCharOffset > words[0].startCharOffset)
        assertEquals("مرحبا", words[0].normalizedToken)
        assertEquals("بالعالم", words[1].normalizedToken)
    }

    @Test
    fun bookWordTokenizer_normalizesArabicPdfPresentationFormsAndMapsBackToOriginalIndices() {
        // Presentation forms for "سلام" (FE9B=س, FEDF=ل, FE8E=ا, FEE1=م)
        val rawPdf = "\uFEB3\uFEDF\uFE8E\uFEE1"
        val norm = BookWordTokenizer.normalizeForSpeech(rawPdf, rawBaseOffset = 10, isFromPdf = true)

        assertEquals("سلام", norm.text)
        val mapped = norm.mapSpanToOriginal(0, norm.text.length)
        assertNotNull(mapped)
        assertEquals(10, mapped!!.first)
        assertEquals(14, mapped.second)
    }

    @Test
    fun bookWordTokenizer_splitsLongTextIntoSentenceChunksWithValidBackMappings() {
        val raw = "First sentence ends here. Second sentence follows cleanly! And a third one?"
        val chunks = BookWordTokenizer.splitIntoTtsChunks(
            rawText = raw,
            pageIndex = 0,
            rawBaseOffset = 0,
            isFromPdf = false,
            maxChunkChars = 42
        )

        assertTrue(chunks.size >= 2)
        val firstChunk = chunks.first()
        val mapped = firstChunk.mapRangeToOriginal(0, 5)
        assertNotNull(mapped)
        assertEquals("First", raw.substring(mapped!!.first, mapped.second))
    }

    @Test
    fun packedWordTimings_gzipRoundTripAndBinarySearchLookup() {
        val original = PackedWordTimings(
            wordIndices = intArrayOf(0, 1, 2),
            startMs = intArrayOf(1000, 1500, 3000),
            endMs = intArrayOf(1400, 1900, 3500),
            pageIndices = intArrayOf(0, 0, 1),
            startChars = intArrayOf(0, 6, 0),
            endChars = intArrayOf(5, 12, 4)
        )

        val bytes = original.toGzipBytes()
        val restored = PackedWordTimings.fromGzipBytes(bytes)

        assertEquals(3, restored.size)
        assertEquals(-1, restored.findIndexAtAudioMs(500L))
        assertEquals(0, restored.findIndexAtAudioMs(1200L))
        assertEquals(1, restored.findIndexAtAudioMs(1600L))
        // Unmatched silent gap (>450ms past word 1 end at 1900ms, before word 2 start at 3000ms)
        assertEquals(-1, restored.findIndexAtAudioMs(2600L))
        assertEquals(2, restored.findIndexAtAudioMs(3200L))

        // Reverse lookup (Text -> Audio)
        assertEquals(3000L, restored.findAudioMsForBookPosition(pageIndex = 1, charOffset = 2))
    }

    @Test
    fun chapterWeightDistribution_resolvesWeightedPdfPagesMonotonically() {
        val dist = ChapterWeightDistribution(
            isPdf = true,
            isScannedFallback = false,
            startPageIndex = 10,
            endPageIndex = 12,
            startCharOffset = 0,
            endCharOffset = 0,
            cumulativeWeights = intArrayOf(300, 650, 1000),
            segmentPositions = intArrayOf(10, 11, 12)
        )

        assertEquals(10 to 0, dist.resolveWeightToPosition(150))
        assertEquals(11 to 0, dist.resolveWeightToPosition(500))
        assertEquals(12 to 0, dist.resolveWeightToPosition(900))

        // Critical Sync Anchor invariant: pinning an anchor on page N must resolve back to page N,
        // never off-by-one back to the previous page N - 1!
        assertEquals(10 to 0, dist.resolveWeightToPosition(dist.weightAtPosition(10, 0)))
        assertEquals(11 to 0, dist.resolveWeightToPosition(dist.weightAtPosition(11, 0)))
        assertEquals(12 to 0, dist.resolveWeightToPosition(dist.weightAtPosition(12, 0)))
    }

    @Test
    fun chapterWeightDistribution_epubSyncAnchorRoundTripsExactMidSegmentCharOffset() {
        val dist = ChapterWeightDistribution(
            isPdf = false,
            isScannedFallback = false,
            startPageIndex = 0,
            endPageIndex = 0,
            startCharOffset = 1000,
            endCharOffset = 2000,
            cumulativeWeights = intArrayOf(250, 600, 1000),
            segmentPositions = intArrayOf(1000, 1300, 1650)
        )

        // Exact segment boundary
        val boundaryWeight = dist.weightAtPosition(0, 1300)
        assertEquals(0 to 1300, dist.resolveWeightToPosition(boundaryWeight))

        // Mid-segment char offset (must stay on current page/offset instead of jumping backward)
        val midWeight = dist.weightAtPosition(0, 1520)
        val (_, resolvedMid) = dist.resolveWeightToPosition(midWeight)
        assertTrue("Expected resolved char ($resolvedMid) near 1520", kotlin.math.abs(resolvedMid - 1520) <= 5)
    }

    @Test
    fun syncAnchor_mergeMonotonicPrunesConflictingStaleAnchors() {
        val existing = listOf(
            SyncAnchor(audioMs = 10_000L, bookPageIndex = 12, bookCharOffset = 0),
            SyncAnchor(audioMs = 40_000L, bookPageIndex = 18, bookCharOffset = 0)
        )
        // Re-anchoring at 25s on page 10 invalidates the earlier (10s -> p12) anchor while keeping (40s -> p18)
        val merged = SyncAnchor.mergeMonotonic(
            existing = existing,
            newAnchor = SyncAnchor(audioMs = 25_000L, bookPageIndex = 10, bookCharOffset = 0),
            isPdf = true
        )
        assertEquals(listOf(25_000L to 10, 40_000L to 18), merged.map { it.audioMs to it.bookPageIndex })
    }

    @Test
    fun audiobookRepository_naturalSortOrdersChaptersNumerically() {
        val unsorted = listOf("Chapter 10.mp3", "Chapter 2.mp3", "Chapter 1.mp3", "Chapter 11.mp3")
        val sorted = unsorted.sortedWith { a, b -> AudiobookRepository.compareNatural(a, b) }
        assertEquals(
            listOf("Chapter 1.mp3", "Chapter 2.mp3", "Chapter 10.mp3", "Chapter 11.mp3"),
            sorted
        )
    }

    @Test
    fun ttsSpeechChunk_findSpokenWordStartMapsMidWordTapToWordBeginning() {
        val raw = "The quick brown fox jumps over the lazy dog."
        val chunks = BookWordTokenizer.splitIntoTtsChunks(
            rawText = raw,
            pageIndex = 0,
            rawBaseOffset = 0,
            isFromPdf = false
        )
        assertEquals(1, chunks.size)
        val chunk = chunks.first()
        // Tap on 'o' inside "brown" (index 12 -> word "brown" starts at index 10)
        val wordStart = chunk.findSpokenWordStartForOriginalOffset(12)
        assertEquals(10, wordStart)
        assertTrue(chunk.spokenText.substring(wordStart).startsWith("brown"))
    }

    @Test
    fun epubSyncableBook_loadTtsChunksAlwaysCoversFullBookRegardlessOfStartOffset() = runBlocking {
        val fullText = buildString {
            append("Chapter 1 opens the story with an introduction.\n\n")
            append("Chapter 2 develops the characters and setting.\n\n")
            append("Chapter 3 reaches the turning point.\n\n")
            append("Chapter 4 builds the climax.\n\n")
            append("Chapter 5 concludes the entire book cleanly.")
        }
        val book = Book(
            id = "test_epub_1",
            title = "Five Chapter Test",
            author = "Author",
            bookFilePath = "",
            textContentFilePath = ""
        )
        val syncable = EpubSyncableBook(
            book = book,
            canonicalBookText = fullText,
            tocEntries = emptyList(),
            onSeekAndHighlight = {}
        )

        val chapter5Offset = fullText.indexOf("Chapter 5")
        assertTrue(chapter5Offset > 100)

        // Even when starting in Chapter 5, returned chunks MUST still start at Chapter 1 (offset 0)
        // so scrubber, skip-back, and word jumps can freely access all 4 preceding chapters!
        val chunks = syncable.loadTtsChunksForUnit(unitIndex = 0, startCharOffset = chapter5Offset)
        assertTrue(chunks.size >= 5)
        assertEquals(0, chunks.first().docStartChar)
        assertTrue(chunks.first().spokenText.startsWith("Chapter 1"))
        assertTrue(chunks.last().spokenText.contains("Chapter 5"))
    }

    @Test
    fun resolveReturnToAudioEdge_switchesSidesAndAutoHidesWhenReturningToPlayingPage() {
        // Paginated PDF (LTR): audio on page 5
        assertEquals(
            ReturnToAudioEdge.LEFT,
            resolveReturnToAudioEdge(
                isPdf = true, isVerticalScroll = false, isRtl = false,
                readerPageIndex = 7, readerStartChar = 0, readerEndChar = 0,
                audioPageIndex = 5, audioCharOffset = 0
            )
        )
        assertEquals(
            ReturnToAudioEdge.RIGHT,
            resolveReturnToAudioEdge(
                isPdf = true, isVerticalScroll = false, isRtl = false,
                readerPageIndex = 3, readerStartChar = 0, readerEndChar = 0,
                audioPageIndex = 5, audioCharOffset = 0
            )
        )
        // Manually swiped back to page 5 -> pill must hide (null)
        assertNull(
            resolveReturnToAudioEdge(
                isPdf = true, isVerticalScroll = false, isRtl = false,
                readerPageIndex = 5, readerStartChar = 0, readerEndChar = 0,
                audioPageIndex = 5, audioCharOffset = 0
            )
        )

        // Paginated RTL: earlier page is to the RIGHT, later page is to the LEFT
        assertEquals(
            ReturnToAudioEdge.RIGHT,
            resolveReturnToAudioEdge(
                isPdf = true, isVerticalScroll = false, isRtl = true,
                readerPageIndex = 7, readerStartChar = 0, readerEndChar = 0,
                audioPageIndex = 5, audioCharOffset = 0
            )
        )
        assertEquals(
            ReturnToAudioEdge.LEFT,
            resolveReturnToAudioEdge(
                isPdf = true, isVerticalScroll = false, isRtl = true,
                readerPageIndex = 3, readerStartChar = 0, readerEndChar = 0,
                audioPageIndex = 5, audioCharOffset = 0
            )
        )

        // Scrolling EPUB: visible viewport [2000..2800]
        assertEquals(
            ReturnToAudioEdge.TOP,
            resolveReturnToAudioEdge(
                isPdf = false, isVerticalScroll = true, isRtl = false,
                readerPageIndex = 0, readerStartChar = 2000, readerEndChar = 2800,
                audioPageIndex = 0, audioCharOffset = 1500
            )
        )
        assertEquals(
            ReturnToAudioEdge.BOTTOM,
            resolveReturnToAudioEdge(
                isPdf = false, isVerticalScroll = true, isRtl = false,
                readerPageIndex = 0, readerStartChar = 2000, readerEndChar = 2800,
                audioPageIndex = 0, audioCharOffset = 3400
            )
        )
        // Scrolled back onto the playing passage [2000..2800] -> pill hides (null)
        assertNull(
            resolveReturnToAudioEdge(
                isPdf = false, isVerticalScroll = true, isRtl = false,
                readerPageIndex = 0, readerStartChar = 2000, readerEndChar = 2800,
                audioPageIndex = 0, audioCharOffset = 2350
            )
        )
    }

    @Test
    fun manualDetachTracker_ignoresStaleReadingPageTicksUntilPostSwipeViewportSettles() {
        val tracker = ManualDetachTracker()

        // 1. User swipes 1 page away from the reading page: detach starts while viewport is still stale
        assertTrue(tracker.onUserManuallyNavigated(isAudioVisibleInKnownViewport = true))
        assertTrue(tracker.isDetached)
        assertTrue(tracker.pendingPostDetachViewport)

        // 2. Audio/TTS ticks during the 230ms CSS swipe transition still see the stale reading page
        //    and MUST NOT falsely clear detach.
        assertFalse(tracker.onAudioAdvanced(isNewAudioVisibleInKnownViewport = true))
        assertTrue(tracker.isDetached)

        // 3. Post-swipe locator arrives for the adjacent page (1 page away, audio not visible)
        assertFalse(tracker.onViewportChanged(isAudioVisibleInNewViewport = false, isScrollSettled = true))
        assertTrue(tracker.isDetached)
        assertFalse(tracker.pendingPostDetachViewport)
        assertTrue(tracker.hasObservedViewportAway)

        // 4. Audio still on previous page -> stays detached
        assertFalse(tracker.onAudioAdvanced(isNewAudioVisibleInKnownViewport = false))
        assertTrue(tracker.isDetached)

        // 5. Audio naturally crosses into the user's settled page -> auto-reattaches
        assertTrue(tracker.onAudioAdvanced(isNewAudioVisibleInKnownViewport = true))
        assertFalse(tracker.isDetached)

        // 6. Detach again, go away, then user manually swipes back onto the reading page
        assertTrue(tracker.onUserManuallyNavigated(isAudioVisibleInKnownViewport = true))
        assertFalse(tracker.onViewportChanged(isAudioVisibleInNewViewport = false, isScrollSettled = true))
        assertFalse(tracker.onUserManuallyNavigated(isAudioVisibleInKnownViewport = false))
        assertTrue(tracker.onViewportChanged(isAudioVisibleInNewViewport = true, isScrollSettled = true))
        assertFalse(tracker.isDetached)

        // 7. Mid-scroll on the reading page stays detached while actively dragging, then re-attaches if settled on same page
        assertTrue(tracker.onUserManuallyNavigated(isAudioVisibleInKnownViewport = true))
        assertFalse(tracker.onViewportChanged(isAudioVisibleInNewViewport = true, isScrollSettled = false))
        assertTrue(tracker.isDetached)
        assertTrue(tracker.onViewportChanged(isAudioVisibleInNewViewport = true, isScrollSettled = true))
        assertFalse(tracker.isDetached)
    }

    @Test
    fun interpolateWeightWithAnchors_holdsPdfPageAcrossClockJitterAroundAnchor() {
        val dist = ChapterWeightDistribution(
            isPdf = true,
            isScannedFallback = false,
            startPageIndex = 10,
            endPageIndex = 12,
            startCharOffset = 0,
            endCharOffset = 0,
            cumulativeWeights = intArrayOf(300, 650, 1000),
            segmentPositions = intArrayOf(10, 11, 12)
        )
        val anchors = listOf(SyncAnchor(audioMs = 60_000L, bookPageIndex = 11, bookCharOffset = 0))

        // Exact anchor timestamp and ±250ms MediaController jitter must stay on page 11
        for (sampleMs in listOf(59_750L, 59_950L, 60_000L, 60_150L, 60_250L)) {
            val w = AudiobookSyncController.interpolateWeightWithAnchors(
                audioMs = sampleMs,
                chapterDurationMs = 120_000L,
                anchors = anchors,
                dist = dist
            )
            assertEquals("Expected page 11 at ${sampleMs}ms", 11 to 0, dist.resolveWeightToPosition(w))
        }

        // Genuinely scrubbing earlier than the jitter window smoothly resolves back to page 10
        val earlierWeight = AudiobookSyncController.interpolateWeightWithAnchors(
            audioMs = 30_000L,
            chapterDurationMs = 120_000L,
            anchors = anchors,
            dist = dist
        )
        assertEquals(10 to 0, dist.resolveWeightToPosition(earlierWeight))
    }

    @Test
    fun resolveAlignmentTimeShiftMs_calibratesWordAlignedTimingsToUserAnchor() {
        val timings = PackedWordTimings(
            wordIndices = intArrayOf(0, 1, 2),
            startMs = intArrayOf(10_000, 60_000, 90_000),
            endMs = intArrayOf(10_400, 60_500, 90_500),
            pageIndices = intArrayOf(10, 11, 12),
            startChars = intArrayOf(0, 0, 0),
            endChars = intArrayOf(5, 5, 5)
        )

        // No anchors -> zero shift
        assertEquals(0L, AudiobookSyncController.resolveAlignmentTimeShiftMs(emptyList(), timings))

        // Real audio is at 65s when the narrator starts page 11 (which timings had at 60s) -> -5s shift
        val anchors = listOf(SyncAnchor(audioMs = 65_000L, bookPageIndex = 11, bookCharOffset = 0, createdAt = 1L))
        val shiftMs = AudiobookSyncController.resolveAlignmentTimeShiftMs(anchors, timings)
        assertEquals(-5_000L, shiftMs)
        assertEquals(1, timings.findIndexAtAudioMs(65_000L + shiftMs))
    }

    @Test
    fun chapterWeightDistribution_resolveWeightPositionReturnsIntraSegmentFraction() {
        val pdfDist = ChapterWeightDistribution(
            isPdf = true,
            isScannedFallback = false,
            startPageIndex = 10,
            endPageIndex = 12,
            startCharOffset = 0,
            endCharOffset = 0,
            cumulativeWeights = intArrayOf(200, 600, 1000),
            segmentPositions = intArrayOf(10, 11, 12)
        )
        val pdfMid = pdfDist.resolveWeightPosition(400)
        assertEquals(11, pdfMid.pageIndex)
        assertEquals(1, pdfMid.segmentIndex)
        assertEquals(0.5f, pdfMid.intraSegmentFraction, 0.01f)

        val epubDist = ChapterWeightDistribution(
            isPdf = false,
            isScannedFallback = false,
            startPageIndex = 0,
            endPageIndex = 0,
            startCharOffset = 1000,
            endCharOffset = 2000,
            cumulativeWeights = intArrayOf(300, 700, 1000),
            segmentPositions = intArrayOf(1000, 1300, 1650)
        )
        val epubMid = epubDist.resolveWeightPosition(500)
        assertEquals(1, epubMid.segmentIndex)
        assertEquals(0.5f, epubMid.intraSegmentFraction, 0.01f)
        assertTrue(epubMid.charOffset in 1470..1480)
    }

    @Test
    fun resolveReturnToAudioEdge_doesNotHidePillOnPreviousPageLastWordBeforePageBreak() {
        // User is on page N+1 [2000..2800]; audio/TTS is still on the last word of page N (char 1995)
        assertEquals(
            ReturnToAudioEdge.LEFT,
            resolveReturnToAudioEdge(
                isPdf = false, isVerticalScroll = false, isRtl = false,
                readerPageIndex = 0, readerStartChar = 2000, readerEndChar = 2800,
                audioPageIndex = 0, audioCharOffset = 1995
            )
        )
        // Once audio actually crosses into [2000..2800], pill hides
        assertNull(
            resolveReturnToAudioEdge(
                isPdf = false, isVerticalScroll = false, isRtl = false,
                readerPageIndex = 0, readerStartChar = 2000, readerEndChar = 2800,
                audioPageIndex = 0, audioCharOffset = 2000
            )
        )
    }

    @Test
    fun resolveActiveWordHighlight_prefersPlayingEngineOverPausedHighlight() {
        val pausedTts = ActiveWordHighlight(
            source = ActiveHighlightSource.TTS,
            pageIndex = 1,
            startCharOffset = 10,
            endCharOffset = 15,
            wordText = "tts",
            isPaused = true,
            shouldAutoFollow = false,
            sequenceId = 1L
        )
        val playingAudio = ActiveWordHighlight(
            source = ActiveHighlightSource.AUDIOBOOK,
            pageIndex = 4,
            startCharOffset = 120,
            endCharOffset = 126,
            wordText = "audio",
            isPaused = false,
            shouldAutoFollow = true,
            sequenceId = 2L
        )

        // Playing audiobook must win over a stale paused TTS highlight
        assertEquals(
            playingAudio,
            resolveActiveWordHighlight(
                ttsHighlight = pausedTts,
                isTtsPlaying = false,
                audiobookHighlight = playingAudio,
                isAudiobookPlaying = true
            )
        )

        val playingTts = pausedTts.copy(isPaused = false, shouldAutoFollow = true)
        val pausedAudio = playingAudio.copy(isPaused = true, shouldAutoFollow = false)

        // Playing TTS must win over a paused audiobook highlight
        assertEquals(
            playingTts,
            resolveActiveWordHighlight(
                ttsHighlight = playingTts,
                isTtsPlaying = true,
                audiobookHighlight = pausedAudio,
                isAudiobookPlaying = false
            )
        )

        // When neither is playing, falls back cleanly
        assertEquals(
            pausedTts,
            resolveActiveWordHighlight(
                ttsHighlight = pausedTts,
                isTtsPlaying = false,
                audiobookHighlight = pausedAudio,
                isAudiobookPlaying = false
            )
        )
        assertEquals(
            pausedAudio,
            resolveActiveWordHighlight(
                ttsHighlight = null,
                isTtsPlaying = false,
                audiobookHighlight = pausedAudio,
                isAudiobookPlaying = false
            )
        )
    }

    @Test
    fun computeBottomReturnPillPaddingDp_tracksDockHeightAndClampsOnShortScreens() {
        // HUD hidden -> fixed distraction-free clearance
        assertEquals(
            44f,
            computeBottomReturnPillPaddingDp(
                isHudVisible = false,
                bottomDockHeightDp = 270f,
                viewportHeightDp = 800f
            ),
            0.01f
        )

        // Collapsed dock (~106dp) -> 106 + 12 = 118dp
        assertEquals(
            118f,
            computeBottomReturnPillPaddingDp(
                isHudVisible = true,
                bottomDockHeightDp = 106f,
                viewportHeightDp = 800f
            ),
            0.01f
        )

        // Expanded Audio dock (~270dp) -> 270 + 12 = 282dp
        assertEquals(
            282f,
            computeBottomReturnPillPaddingDp(
                isHudVisible = true,
                bottomDockHeightDp = 270f,
                viewportHeightDp = 800f
            ),
            0.01f
        )

        // Short landscape viewport (360dp) clamps below top clearance: 360 - 56 - 56 = 248dp
        assertEquals(
            248f,
            computeBottomReturnPillPaddingDp(
                isHudVisible = true,
                bottomDockHeightDp = 270f,
                viewportHeightDp = 360f
            ),
            0.01f
        )
    }

    @Test
    fun computeReaderViewportCenterRatio_centersUnobstructedAreaAndClamps() {
        // HUD hidden -> dead center
        assertEquals(
            0.50f,
            computeReaderViewportCenterRatio(
                viewportHeightPx = 800,
                bottomDockHeightPx = 270,
                isHudVisible = false
            ),
            0.001f
        )

        // Collapsed dock: ((800 - 106) * 0.5) / 800 = 0.43375
        assertEquals(
            0.43375f,
            computeReaderViewportCenterRatio(
                viewportHeightPx = 800,
                bottomDockHeightPx = 106,
                isHudVisible = true
            ),
            0.001f
        )

        // Expanded audio dock on 800px height: (530 * 0.5)/800 = 0.33125 -> clamped to 0.34f
        assertEquals(
            0.34f,
            computeReaderViewportCenterRatio(
                viewportHeightPx = 800,
                bottomDockHeightPx = 270,
                isHudVisible = true
            ),
            0.001f
        )

        // Tablet 1200px height with 270px expanded dock: (930 * 0.5)/1200 = 0.3875f
        assertEquals(
            0.3875f,
            computeReaderViewportCenterRatio(
                viewportHeightPx = 1200,
                bottomDockHeightPx = 270,
                isHudVisible = true
            ),
            0.001f
        )
    }

    @Test
    fun audioClipCalculator_centers30sClipAndClampsAtTrackBoundaries() {
        // Mid-track: 30s window centered on anchorMs (anchor - 15s .. anchor + 15s)
        assertEquals(
            45_000L to 75_000L,
            AudioClipCalculator.computeInitialClipRange(anchorMs = 60_000L, trackDurationMs = 300_000L)
        )

        // Near start (5s into track): shifts right so full 30s (0s .. 30s) is captured
        assertEquals(
            0L to 30_000L,
            AudioClipCalculator.computeInitialClipRange(anchorMs = 5_000L, trackDurationMs = 300_000L)
        )

        // Near end (295s of 300s): shifts left so full 30s (270s .. 300s) is captured
        assertEquals(
            270_000L to 300_000L,
            AudioClipCalculator.computeInitialClipRange(anchorMs = 295_000L, trackDurationMs = 300_000L)
        )

        // Short track (< 30s): clamps cleanly to entire track duration
        assertEquals(
            0L to 18_000L,
            AudioClipCalculator.computeInitialClipRange(anchorMs = 9_000L, trackDurationMs = 18_000L)
        )
    }

    @Test
    fun audioClipCalculator_enforces5To44SecondTrimRange() {
        val trackDur = 120_000L

        // Left handle dragged past right-5s -> clamped to at least 5s duration (75_000 - 5_000 = 70_000)
        assertEquals(
            70_000L,
            AudioClipCalculator.clampTrimStart(proposedStartMs = 74_000L, currentEndMs = 75_000L, trackDurationMs = trackDur)
        )
        // Left handle dragged beyond 44s max -> clamped to 75_000 - 44_000 = 31_000
        assertEquals(
            31_000L,
            AudioClipCalculator.clampTrimStart(proposedStartMs = 10_000L, currentEndMs = 75_000L, trackDurationMs = trackDur)
        )

        // Right handle dragged below 5s min -> clamped to 45_000 + 5_000 = 50_000
        assertEquals(
            50_000L,
            AudioClipCalculator.clampTrimEnd(proposedEndMs = 46_000L, currentStartMs = 45_000L, trackDurationMs = trackDur)
        )
        // Right handle dragged past 44s max -> clamped to 45_000 + 44_000 = 89_000
        assertEquals(
            89_000L,
            AudioClipCalculator.clampTrimEnd(proposedEndMs = 110_000L, currentStartMs = 45_000L, trackDurationMs = trackDur)
        )
    }

    @Test
    fun audioClipCalculator_computesEditorWindowAndFormatsTimestamps() {
        assertEquals("00:05:30", AudioClipCalculator.formatClipTimestamp(330_000L))
        assertEquals("05:38:01", AudioClipCalculator.formatClipTimestamp((5 * 3600 + 38 * 60 + 1) * 1000L))
        assertEquals("0:30 clip", AudioClipCalculator.formatClipDurationBadge(30_000L))
        assertEquals("0:44 clip", AudioClipCalculator.formatClipDurationBadge(44_000L))

        val (winStart, winEnd) = AudioClipCalculator.computeEditorWindow(
            startMs = 45_000L,
            endMs = 75_000L,
            trackDurationMs = 300_000L
        )
        assertTrue(winStart <= 45_000L && winEnd >= 75_000L)
        assertEquals(30_000L to 90_000L, winStart to winEnd)
    }
}
