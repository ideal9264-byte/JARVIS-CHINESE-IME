package com.jarvis.ime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClipboardRetentionTest {
    @Test fun expiresAtExactlyTwentyFourHours() {
        val copiedAt = 1_000L
        val ttl = ClipboardRetention.TTL_MS
        assertEquals(1L, ClipboardRetention.remainingMs(copiedAt, false, copiedAt + ttl - 1))
        assertEquals(0L, ClipboardRetention.remainingMs(copiedAt, false, copiedAt + ttl))
        assertEquals(0L, ClipboardRetention.remainingMs(copiedAt, false, copiedAt + ttl + 1))
    }

    @Test fun pinnedItemsAndClockRollback() {
        assertNull(ClipboardRetention.remainingMs(1L, true, Long.MAX_VALUE))
        assertEquals(0L, ClipboardRetention.remainingMs(2_000L, false, 1_000L))
        assertEquals(0L, ClipboardRetention.remainingMs(0L, false, 1_000L))
        assertNull(ClipboardRetention.remainingMs(2_000L, true, 1_000L))
    }
}
