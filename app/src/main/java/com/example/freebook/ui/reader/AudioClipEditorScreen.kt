package com.example.freebook.ui.reader

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.freebook.audio.sync.AudioClipCalculator
import com.example.freebook.model.BookAnnotation
import com.example.freebook.ui.components.PauseBarsIcon
import com.example.freebook.ui.components.PlayTriangleIcon
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

private enum class ClipDragMode {
    NONE,
    LEFT_HANDLE,
    RIGHT_HANDLE,
    PLAYHEAD
}

/**
 * Full-screen minimalist Audiobook Clip Editor built directly from the Stitch
 * "Audiobook Clip Editor (Minimalist)" specification and Audible "+Clip" workflow:
 * - Auto-captured ~30s centered window, manually trimmable strictly between 5s and 44s.
 * - Live ExoPlayer preview playback constrained to `[startMs, endMs]`.
 * - Borderless hairline inputs for Clip Name (max 32 chars) and Note.
 */
@Composable
fun AudioClipEditorScreen(
    clip: BookAnnotation,
    bookTitle: String,
    isDarkTheme: Boolean,
    onPauseMainAudio: () -> Unit = {},
    onSave: (clipTitle: String, noteText: String, clipStartMs: Long, clipEndMs: Long) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    BackHandler(onBack = onDismiss)

    val context = LocalContext.current
    val effectiveTrackDurationMs = remember(clip.id, clip.audioTrackDurationMs, clip.audioClipEndMs) {
        if (clip.audioTrackDurationMs > 0L) {
            maxOf(clip.audioTrackDurationMs, clip.audioClipEndMs)
        } else {
            clip.audioClipEndMs + AudioClipCalculator.DEFAULT_CLIP_DURATION_MS / 2L
        }
    }

    var startMs by remember(clip.id) { mutableLongStateOf(clip.audioClipStartMs.coerceAtLeast(0L)) }
    var endMs by remember(clip.id) {
        mutableLongStateOf(
            clip.audioClipEndMs.coerceAtLeast(clip.audioClipStartMs + 1_000L)
        )
    }
    val initialWindow = remember(clip.id) {
        AudioClipCalculator.computeEditorWindow(
            startMs = clip.audioClipStartMs,
            endMs = clip.audioClipEndMs,
            trackDurationMs = effectiveTrackDurationMs
        )
    }
    var windowStartMs by remember(clip.id) { mutableLongStateOf(initialWindow.first) }
    var windowEndMs by remember(clip.id) {
        mutableLongStateOf(initialWindow.second.coerceAtLeast(initialWindow.first + 1_000L))
    }
    var playheadMs by remember(clip.id) {
        mutableLongStateOf(clip.audioAnchorMs.coerceIn(startMs, endMs))
    }

    var clipName by remember(clip.id) {
        mutableStateOf(clip.audioClipTitle.take(AudioClipCalculator.MAX_CLIP_TITLE_LENGTH))
    }
    var clipNote by remember(clip.id) { mutableStateOf(clip.text) }
    var isNameFocused by remember { mutableStateOf(false) }
    var isNoteFocused by remember { mutableStateOf(false) }
    var isPreviewPlaying by remember(clip.id) { mutableStateOf(false) }
    var isPlayerPrepared by remember(clip.id) { mutableStateOf(false) }

    val previewPlayer = remember(clip.id, clip.audioSourceUri) {
        if (clip.audioSourceUri.isBlank()) {
            null
        } else {
            val attrs = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                .build()
            ExoPlayer.Builder(context)
                .setAudioAttributes(attrs, true)
                .build()
        }
    }

    DisposableEffect(previewPlayer) {
        val player = previewPlayer ?: return@DisposableEffect onDispose {}
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPreviewPlaying = isPlaying
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    val latestStartMs by rememberUpdatedState(startMs)
    val latestEndMs by rememberUpdatedState(endMs)
    val latestWindowStartMs by rememberUpdatedState(windowStartMs)
    val latestWindowEndMs by rememberUpdatedState(windowEndMs)
    val latestPlayheadMs by rememberUpdatedState(playheadMs)
    val latestIsPrepared by rememberUpdatedState(isPlayerPrepared)

    LaunchedEffect(isPreviewPlaying, startMs, endMs, previewPlayer) {
        val p = previewPlayer ?: return@LaunchedEffect
        while (isActive && isPreviewPlaying) {
            val trackPos = (p.currentPosition - clip.audioTrackClipOffsetMs).coerceAtLeast(0L)
            if (trackPos >= endMs) {
                p.pause()
                playheadMs = startMs
                p.seekTo(clip.audioTrackClipOffsetMs + startMs)
                isPreviewPlaying = false
                break
            } else {
                playheadMs = trackPos.coerceIn(startMs, endMs)
            }
            delay(33L)
        }
    }

    fun togglePreviewPlayback() {
        val p = previewPlayer ?: return
        if (isPreviewPlaying) {
            p.pause()
            return
        }
        onPauseMainAudio()
        if (!isPlayerPrepared) {
            val uri = if (clip.audioSourceUri.startsWith("/")) {
                Uri.fromFile(File(clip.audioSourceUri))
            } else {
                Uri.parse(clip.audioSourceUri)
            }
            p.setMediaItem(MediaItem.fromUri(uri))
            p.prepare()
            isPlayerPrepared = true
        }
        val targetStart = if (playheadMs >= endMs - 150L || playheadMs < startMs) {
            startMs
        } else {
            playheadMs
        }
        playheadMs = targetStart
        p.seekTo(clip.audioTrackClipOffsetMs + targetStart)
        p.play()
    }

    val bgColor = if (isDarkTheme) Color(0xFF131313) else Color(0xFFFAFAFA)
    val textPrimary = if (isDarkTheme) Color(0xFFE5E2E1) else Color(0xFF18181B)
    val textStrong = if (isDarkTheme) Color.White else Color(0xFF09090B)
    val textMuted = if (isDarkTheme) Color(0xFF8E9193) else Color(0xFF71717A)
    val separatorColor = if (isDarkTheme) Color(0xFF444749) else Color(0xFFD4D4D8)
    val badgeBg = if (isDarkTheme) Color(0xFF353534) else Color(0xFFE4E4E7)
    val badgeText = if (isDarkTheme) Color(0xFFC4C7C9) else Color(0xFF3F3F46)
    val waveDimColor = if (isDarkTheme) Color(0xFF3A3A3C) else Color(0xFFD4D4D8)
    val selectionFill = if (isDarkTheme) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.05f)
    val selectionRing = if (isDarkTheme) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.14f)
    val fieldUnderlineIdle = if (isDarkTheme) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.10f)
    val fieldUnderlineFocus = if (isDarkTheme) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.30f)

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        color = bgColor
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 540.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(top = 12.dp, bottom = 36.dp),
                verticalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                // 1. Top Navigation Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Edit clip",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = textStrong,
                        letterSpacing = (-0.2).sp
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color(0xFFDC2626))
                                .clickable {
                                    previewPlayer?.pause()
                                    onDelete()
                                }
                                .padding(horizontal = 14.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "Delete",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                color = Color.White
                            )
                        }

                        Text(
                            text = "Save",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isDarkTheme) Color(0xFFE0E0E0) else textStrong,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable {
                                    previewPlayer?.pause()
                                    onSave(
                                        clipName.trim().take(AudioClipCalculator.MAX_CLIP_TITLE_LENGTH),
                                        clipNote.trim(),
                                        startMs,
                                        endMs
                                    )
                                }
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // 2. Audiobook & Chapter Info (Unboxed Serif + Sans)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = clip.audioTrackTitle.ifBlank { bookTitle },
                        fontFamily = FontFamily.Serif,
                        fontSize = 20.sp,
                        lineHeight = 26.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = bookTitle,
                        fontSize = 14.sp,
                        color = textMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // 3. Waveform & Trim Scrubber
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = AudioClipCalculator.formatClipTimestamp(clip.audioGlobalOffsetMs + startMs),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = textMuted,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                            Text(
                                text = "—",
                                fontSize = 11.sp,
                                color = separatorColor
                            )
                            Text(
                                text = AudioClipCalculator.formatClipTimestamp(clip.audioGlobalOffsetMs + endMs),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = textStrong,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }

                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(badgeBg)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = AudioClipCalculator.formatClipDurationBadge(endMs - startMs),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                color = badgeText,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }
                    }

                    // Interactive Waveform Scrubber Canvas
                    val seedPhase = remember(clip.audioTrackId) {
                        (clip.audioTrackId.hashCode() and 0xFF) * 0.17f
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .pointerInput(clip.id, effectiveTrackDurationMs) {
                                val touchSlopPx = 30.dp.toPx()
                                awaitEachGesture {
                                    val down = awaitFirstDown(requireUnconsumed = false)
                                    val canvasW = size.width.toFloat().coerceAtLeast(1f)
                                    val wStart = latestWindowStartMs
                                    val wEnd = latestWindowEndMs
                                    val wSpan = (wEnd - wStart).coerceAtLeast(1L).toFloat()

                                    fun msToX(ms: Long): Float =
                                        ((ms - wStart).toFloat() / wSpan) * canvasW

                                    fun xToMs(x: Float): Long {
                                        val frac = (x / canvasW).coerceIn(0f, 1f)
                                        return wStart + (frac * wSpan).toLong()
                                    }

                                    val leftX = msToX(latestStartMs)
                                    val rightX = msToX(latestEndMs)
                                    val distLeft = abs(down.position.x - leftX)
                                    val distRight = abs(down.position.x - rightX)

                                    val mode = when {
                                        distLeft <= touchSlopPx && distLeft <= distRight -> ClipDragMode.LEFT_HANDLE
                                        distRight <= touchSlopPx -> ClipDragMode.RIGHT_HANDLE
                                        down.position.x in (leftX - 8f)..(rightX + 8f) -> ClipDragMode.PLAYHEAD
                                        else -> ClipDragMode.NONE
                                    }

                                    if (mode == ClipDragMode.PLAYHEAD) {
                                        val target = xToMs(down.position.x).coerceIn(latestStartMs, latestEndMs)
                                        playheadMs = target
                                        if (latestIsPrepared) {
                                            previewPlayer?.seekTo(clip.audioTrackClipOffsetMs + target)
                                        }
                                    }

                                    var activePointerId = down.id
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == activePointerId }
                                            ?: event.changes.firstOrNull()
                                            ?: break
                                        activePointerId = change.id
                                        if (!change.pressed) {
                                            change.consume()
                                            break
                                        }
                                        change.consume()

                                        val curMs = xToMs(change.position.x)
                                        when (mode) {
                                            ClipDragMode.LEFT_HANDLE -> {
                                                val newStart = AudioClipCalculator.clampTrimStart(
                                                    proposedStartMs = curMs,
                                                    currentEndMs = latestEndMs,
                                                    trackDurationMs = effectiveTrackDurationMs
                                                )
                                                startMs = newStart
                                                if (latestPlayheadMs < newStart) {
                                                    playheadMs = newStart
                                                    if (latestIsPrepared) {
                                                        previewPlayer?.seekTo(clip.audioTrackClipOffsetMs + newStart)
                                                    }
                                                }
                                            }
                                            ClipDragMode.RIGHT_HANDLE -> {
                                                val newEnd = AudioClipCalculator.clampTrimEnd(
                                                    proposedEndMs = curMs,
                                                    currentStartMs = latestStartMs,
                                                    trackDurationMs = effectiveTrackDurationMs
                                                )
                                                endMs = newEnd
                                                if (latestPlayheadMs > newEnd) {
                                                    playheadMs = newEnd
                                                    if (latestIsPrepared) {
                                                        previewPlayer?.seekTo(clip.audioTrackClipOffsetMs + newEnd)
                                                    }
                                                }
                                            }
                                            ClipDragMode.PLAYHEAD -> {
                                                val target = curMs.coerceIn(latestStartMs, latestEndMs)
                                                playheadMs = target
                                                if (latestIsPrepared) {
                                                    previewPlayer?.seekTo(clip.audioTrackClipOffsetMs + target)
                                                }
                                            }
                                            ClipDragMode.NONE -> Unit
                                        }
                                    }

                                    if (mode == ClipDragMode.LEFT_HANDLE || mode == ClipDragMode.RIGHT_HANDLE) {
                                        val nearEdgeMs = 3_000L
                                        val nearLeftEdge = (latestStartMs - latestWindowStartMs) < nearEdgeMs &&
                                            latestWindowStartMs > 0L
                                        val nearRightEdge = (latestWindowEndMs - latestEndMs) < nearEdgeMs &&
                                            latestWindowEndMs < effectiveTrackDurationMs
                                        if (nearLeftEdge || nearRightEdge) {
                                            val updatedWin = AudioClipCalculator.computeEditorWindow(
                                                startMs = latestStartMs,
                                                endMs = latestEndMs,
                                                trackDurationMs = effectiveTrackDurationMs
                                            )
                                            windowStartMs = updatedWin.first
                                            windowEndMs = updatedWin.second
                                                .coerceAtLeast(updatedWin.first + 1_000L)
                                        }
                                    }
                                }
                            }
                    ) {
                        val canvasW = size.width
                        val canvasH = size.height
                        val wSpan = (windowEndMs - windowStartMs).coerceAtLeast(1L).toFloat()

                        fun msToX(ms: Long): Float =
                            (((ms - windowStartMs).toFloat() / wSpan) * canvasW).coerceIn(0f, canvasW)

                        val leftX = msToX(startMs)
                        val rightX = msToX(endMs).coerceAtLeast(leftX + 12.dp.toPx())
                        val playX = msToX(playheadMs).coerceIn(leftX, rightX)

                        val boxTop = 8.dp.toPx()
                        val boxBottom = canvasH - 4.dp.toPx()
                        val boxHeight = (boxBottom - boxTop).coerceAtLeast(1f)

                        // Selection overlay container
                        drawRoundRect(
                            color = selectionFill,
                            topLeft = Offset(leftX, boxTop),
                            size = Size((rightX - leftX).coerceAtLeast(1f), boxHeight),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        drawRoundRect(
                            color = selectionRing,
                            topLeft = Offset(leftX, boxTop),
                            size = Size((rightX - leftX).coerceAtLeast(1f), boxHeight),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                            style = Stroke(width = 1.dp.toPx())
                        )

                        // Waveform bars across visible window
                        val barCount = 46
                        val stepX = canvasW / barCount.toFloat()
                        val barWidth = 2.dp.toPx()
                        val centerY = boxTop + boxHeight * 0.5f

                        for (i in 0 until barCount) {
                            val barX = (i + 0.5f) * stepX
                            val barMs = windowStartMs + ((barX / canvasW) * wSpan).toLong()
                            val bucket = barMs / 900L
                            val rawAmp = abs(
                                sin(bucket * 0.83f + seedPhase) * 0.55f +
                                    sin(bucket * 1.91f + seedPhase * 2f) * 0.45f
                            ).toFloat().coerceIn(0.22f, 1f)
                            val inSelection = barX in leftX..rightX
                            val played = inSelection && barX <= playX
                            val barMaxH = if (inSelection) boxHeight * 0.68f else boxHeight * 0.42f
                            val barH = (barMaxH * rawAmp).coerceAtLeast(8.dp.toPx())

                            val barColor = when {
                                played -> textStrong.copy(alpha = 0.72f)
                                inSelection -> waveDimColor.copy(alpha = if (isDarkTheme) 0.90f else 1f)
                                else -> waveDimColor.copy(alpha = 0.28f)
                            }
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(barX - barWidth / 2f, centerY - barH / 2f),
                                size = Size(barWidth, barH),
                                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                            )
                        }

                        // Playhead vertical line + top knob
                        val knobRadius = 5.dp.toPx()
                        val playLineW = 1.5.dp.toPx()
                        drawLine(
                            color = textStrong.copy(alpha = 0.92f),
                            start = Offset(playX, boxTop - 2.dp.toPx()),
                            end = Offset(playX, boxBottom),
                            strokeWidth = playLineW
                        )
                        drawCircle(
                            color = textStrong.copy(alpha = 0.28f),
                            radius = knobRadius + 2.5.dp.toPx(),
                            center = Offset(playX, boxTop)
                        )
                        drawCircle(
                            color = textStrong,
                            radius = knobRadius,
                            center = Offset(playX, boxTop)
                        )

                        // Left & Right Trim Handles
                        val handleW = 4.dp.toPx()
                        val handleInset = 4.dp.toPx()
                        val handleH = (boxHeight - handleInset * 2f).coerceAtLeast(8.dp.toPx())
                        drawRoundRect(
                            color = textStrong,
                            topLeft = Offset((leftX - handleW / 2f).coerceAtLeast(0f), boxTop + handleInset),
                            size = Size(handleW, handleH),
                            cornerRadius = CornerRadius(handleW / 2f, handleW / 2f)
                        )
                        drawRoundRect(
                            color = textStrong,
                            topLeft = Offset((rightX - handleW / 2f).coerceAtMost(canvasW - handleW), boxTop + handleInset),
                            size = Size(handleW, handleH),
                            cornerRadius = CornerRadius(handleW / 2f, handleW / 2f)
                        )
                    }

                    // Timeline Markers
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = AudioClipCalculator.formatClipTimestamp(clip.audioGlobalOffsetMs + windowStartMs),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = textMuted,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = "${AudioClipCalculator.formatClipTimestamp(clip.audioGlobalOffsetMs + playheadMs)} (current)",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = textStrong,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                        Text(
                            text = AudioClipCalculator.formatClipTimestamp(clip.audioGlobalOffsetMs + windowEndMs),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = textMuted,
                            style = TextStyle(fontFeatureSettings = "tnum")
                        )
                    }

                    // Centered Play / Pause Micro-Control
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .clickable(enabled = previewPlayer != null) {
                                    togglePreviewPlayback()
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isPreviewPlaying) {
                                PauseBarsIcon(color = textStrong, size = 30.dp)
                            } else {
                                PlayTriangleIcon(color = textStrong, size = 32.dp)
                            }
                        }
                    }
                }

                // 4. Form Input Fields (Borderless Hairline Underlines)
                Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    // Clip Name Input Block
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "CLIP NAME",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    letterSpacing = 0.8.sp,
                                    color = textMuted
                                )
                                Text(
                                    text = " (optional)",
                                    fontSize = 11.sp,
                                    color = separatorColor
                                )
                            }
                            Text(
                                text = "${clipName.length} / ${AudioClipCalculator.MAX_CLIP_TITLE_LENGTH}",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = textMuted,
                                style = TextStyle(fontFeatureSettings = "tnum")
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (clipName.isEmpty()) {
                                Text(
                                    text = "Label your clip so it's easier to find.",
                                    fontSize = 16.sp,
                                    color = textMuted.copy(alpha = 0.55f)
                                )
                            }
                            BasicTextField(
                                value = clipName,
                                onValueChange = { next ->
                                    clipName = next.take(AudioClipCalculator.MAX_CLIP_TITLE_LENGTH)
                                },
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontSize = 16.sp,
                                    color = textPrimary
                                ),
                                cursorBrush = SolidColor(textStrong),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { isNameFocused = it.isFocused }
                            )
                        }

                        HorizontalDivider(
                            color = if (isNameFocused) fieldUnderlineFocus else fieldUnderlineIdle,
                            thickness = 1.dp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }

                    // Note Textarea Block
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "YOUR NOTE",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = 0.8.sp,
                                color = textMuted
                            )
                            Text(
                                text = " (optional)",
                                fontSize = 11.sp,
                                color = separatorColor
                            )
                        }

                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (clipNote.isEmpty()) {
                                Text(
                                    text = "Write a short description of your clip here.",
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    color = textMuted.copy(alpha = 0.55f)
                                )
                            }
                            BasicTextField(
                                value = clipNote,
                                onValueChange = { clipNote = it },
                                minLines = 3,
                                textStyle = TextStyle(
                                    fontSize = 15.sp,
                                    lineHeight = 22.sp,
                                    color = textPrimary.copy(alpha = 0.92f)
                                ),
                                cursorBrush = SolidColor(textStrong),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .onFocusChanged { isNoteFocused = it.isFocused }
                            )
                        }

                        HorizontalDivider(
                            color = if (isNoteFocused) fieldUnderlineFocus else fieldUnderlineIdle,
                            thickness = 1.dp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }
    }
}
