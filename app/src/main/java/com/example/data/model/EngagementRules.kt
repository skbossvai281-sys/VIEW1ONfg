package com.example.data.model

/**
 * Pure verification policy for 100% Original Views on VIEW1ON.
 *
 * Rules:
 * - Feed scrolling / impressions NEVER count as views.
 * - Video creator watching their own video NEVER counts as a view.
 * - Viewer must accumulate real active playback time (paused/buffering/seeking does not count)
 *   meeting the minimum watch threshold before a single unique view per (videoId, viewerUid) is recorded.
 */
object EngagementWatchPolicy {
    const val STANDARD_MIN_WATCH_MS = 5_000L
    const val SHORT_MIN_WATCH_MS = 3_000L
    const val ULTRA_SHORT_FLOOR_MS = 2_000L

    fun requiredWatchTimeMs(videoDurationMs: Long, isShort: Boolean = false): Long {
        if (videoDurationMs <= 0L) {
            return if (isShort) SHORT_MIN_WATCH_MS else STANDARD_MIN_WATCH_MS
        }
        val halfDuration = videoDurationMs / 2L
        return when {
            videoDurationMs <= 10_000L -> {
                maxOf(ULTRA_SHORT_FLOOR_MS, halfDuration).coerceAtMost(videoDurationMs)
            }
            isShort -> minOf(SHORT_MIN_WATCH_MS, halfDuration).coerceAtLeast(ULTRA_SHORT_FLOOR_MS)
            else -> STANDARD_MIN_WATCH_MS
        }
    }

    fun isEligibleForOriginalView(
        viewerUid: String,
        ownerUid: String,
        accumulatedActivePlaybackMs: Long,
        videoDurationMs: Long,
        isShort: Boolean
    ): Boolean {
        if (viewerUid.isBlank() || ownerUid.isBlank()) return false
        if (viewerUid == ownerUid) return false
        val minRequired = requiredWatchTimeMs(videoDurationMs, isShort)
        return accumulatedActivePlaybackMs >= minRequired
    }
}

/**
 * Tracks real active playback milliseconds (only while player is actively playing)
 * and ensures at most one view verification attempt per video session.
 */
class ActivePlaybackAccumulator(
    private val videoId: String,
    private val ownerUid: String,
    private val viewerUid: String,
    private val isShort: Boolean
) {
    var accumulatedPlayMs: Long = 0L
        private set

    var hasSubmittedView: Boolean = false
        private set

    fun onActivePlayTick(deltaMs: Long, videoDurationMs: Long): Boolean {
        if (hasSubmittedView || deltaMs <= 0L) return false
        accumulatedPlayMs += deltaMs.coerceAtMost(2_000L)
        if (EngagementWatchPolicy.isEligibleForOriginalView(
                viewerUid = viewerUid,
                ownerUid = ownerUid,
                accumulatedActivePlaybackMs = accumulatedPlayMs,
                videoDurationMs = videoDurationMs,
                isShort = isShort
            )
        ) {
            hasSubmittedView = true
            return true
        }
        return false
    }

    fun videoId(): String = videoId
}
