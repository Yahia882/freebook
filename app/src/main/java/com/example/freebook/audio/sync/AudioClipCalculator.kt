package com.example.freebook.audio.sync

import java.util.Locale
import kotlin.math.roundToLong

/**
 * Pure Audible-style clip range, trim constraint (5s to 44s), editor timeline window,
 * and timestamp formatting utilities.
 */
object AudioClipCalculator {
    const val DEFAULT_CLIP_DURATION_MS = 30_000L
    const val MIN_CLIP_DURATION_MS = 5_000L
    const val MAX_CLIP_DURATION_MS = 44_000L
    const val EDITOR_WINDOW_DURATION_MS = 60_000L
    const val MAX_CLIP_TITLE_LENGTH = 32

    /**
     * Captures a 30-second window centered on [anchorMs] (`[anchorMs - 15s, anchorMs + 15s]`),
     * shifting cleanly when near the start or end of a track, and clamping to `[0, trackDurationMs]`
     * if the track is shorter than 30 seconds.
     */
    fun computeInitialClipRange(
        anchorMs: Long,
        trackDurationMs: Long
    ): Pair<Long, Long> {
        val safeDur = trackDurationMs.coerceAtLeast(0L)
        if (safeDur <= 0L) {
            val clampedAnchor = anchorMs.coerceAtLeast(0L)
            val start = (clampedAnchor - DEFAULT_CLIP_DURATION_MS / 2L).coerceAtLeast(0L)
            return start to (start + DEFAULT_CLIP_DURATION_MS)
        }
        if (safeDur <= DEFAULT_CLIP_DURATION_MS) {
            return 0L to safeDur
        }
        val clampedAnchor = anchorMs.coerceIn(0L, safeDur)
        val half = DEFAULT_CLIP_DURATION_MS / 2L
        var start = clampedAnchor - half
        var end = start + DEFAULT_CLIP_DURATION_MS
        if (start < 0L) {
            start = 0L
            end = DEFAULT_CLIP_DURATION_MS
        } else if (end > safeDur) {
            end = safeDur
            start = (safeDur - DEFAULT_CLIP_DURATION_MS).coerceAtLeast(0L)
        }
        return start to end
    }

    /**
     * Enforces the Audible 5s–44s clip duration constraint when dragging the left trim handle.
     */
    fun clampTrimStart(
        proposedStartMs: Long,
        currentEndMs: Long,
        trackDurationMs: Long
    ): Long {
        val safeEnd = if (trackDurationMs > 0L) {
            currentEndMs.coerceIn(0L, trackDurationMs)
        } else {
            currentEndMs.coerceAtLeast(0L)
        }
        val effectiveMinDur = if (trackDurationMs in 1L until MIN_CLIP_DURATION_MS) {
            trackDurationMs
        } else {
            MIN_CLIP_DURATION_MS
        }
        val maxStart = (safeEnd - effectiveMinDur).coerceAtLeast(0L)
        val minStart = (safeEnd - MAX_CLIP_DURATION_MS).coerceAtLeast(0L)
        return proposedStartMs.coerceIn(minStart, maxStart.coerceAtLeast(minStart))
    }

    /**
     * Enforces the Audible 5s–44s clip duration constraint when dragging the right trim handle.
     */
    fun clampTrimEnd(
        proposedEndMs: Long,
        currentStartMs: Long,
        trackDurationMs: Long
    ): Long {
        val safeStart = currentStartMs.coerceAtLeast(0L)
        val upperBound = if (trackDurationMs > 0L) {
            trackDurationMs
        } else {
            safeStart + MAX_CLIP_DURATION_MS
        }
        val effectiveMinDur = if (trackDurationMs in 1L until MIN_CLIP_DURATION_MS) {
            (upperBound - safeStart).coerceAtLeast(1L)
        } else {
            MIN_CLIP_DURATION_MS
        }
        val minEnd = (safeStart + effectiveMinDur).coerceAtMost(upperBound)
        val maxEnd = (safeStart + MAX_CLIP_DURATION_MS).coerceAtMost(upperBound)
        return proposedEndMs.coerceIn(minEnd, maxEnd.coerceAtLeast(minEnd))
    }

    /**
     * Computes a visible scrubber window `[windowStartMs, windowEndMs]` centered around
     * `[startMs, endMs]` so trim handles stay comfortably reachable without overflowing track bounds.
     */
    fun computeEditorWindow(
        startMs: Long,
        endMs: Long,
        trackDurationMs: Long,
        windowDurationMs: Long = EDITOR_WINDOW_DURATION_MS
    ): Pair<Long, Long> {
        val safeEnd = endMs.coerceAtLeast(startMs)
        val effectiveTrackDur = if (trackDurationMs > 0L) {
            maxOf(trackDurationMs, safeEnd)
        } else {
            safeEnd + 15_000L
        }
        val effectiveWindow = maxOf(windowDurationMs, (safeEnd - startMs) + 12_000L)
        if (effectiveTrackDur <= effectiveWindow) {
            return 0L to effectiveTrackDur
        }
        val center = (startMs + safeEnd) / 2L
        var winStart = center - effectiveWindow / 2L
        var winEnd = winStart + effectiveWindow
        if (winStart < 0L) {
            winStart = 0L
            winEnd = effectiveWindow
        } else if (winEnd > effectiveTrackDur) {
            winEnd = effectiveTrackDur
            winStart = (effectiveTrackDur - effectiveWindow).coerceAtLeast(0L)
        }
        return winStart to winEnd
    }

    fun formatClipTimestamp(ms: Long): String {
        val totalSeconds = (ms.coerceAtLeast(0L) / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, seconds)
    }

    fun formatClipDurationBadge(durationMs: Long): String {
        val totalSeconds = (durationMs.coerceAtLeast(0L).toDouble() / 1000.0).roundToLong()
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d clip", minutes, seconds)
    }
}
