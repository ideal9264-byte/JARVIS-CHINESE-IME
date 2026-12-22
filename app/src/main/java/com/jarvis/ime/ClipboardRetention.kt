package com.jarvis.ime

/** A pinned item never expires; a future timestamp (clock rollback) is not retained. */
internal object ClipboardRetention {
    const val TTL_MS = 86_400_000L
    fun remainingMs(copiedAt: Long, pinned: Boolean, now: Long): Long? {
        if (pinned) return null
        if (copiedAt <= 0L || copiedAt > now) return 0L
        return (TTL_MS - (now - copiedAt)).coerceAtLeast(0L)
    }
}
