package com.jarvis.ime

import org.junit.Assert.*
import org.junit.Test

class PendingSelectionsTest {
    @Test fun burstsRemainSeparateEvenWhenDecodeIsLate() {
        val q = PendingSelections()
        val words = listOf("ni", "hao", "wo", "men", "jintian", "yiqi", "chifan")
        var raw = ""
        for (word in words) {
            raw += word
            q.request(raw.length)
        }
        for (word in words) {
            assertEquals(word, q.query(raw))
            assertEquals("", q.consume(word.length))
            raw = raw.drop(word.length)
        }
        assertFalse(q.pending)
    }

    @Test fun repeatsAndPartialCommitsPreserveSuffix() {
        val q = PendingSelections()
        repeat(4) { q.request(5) }
        q.request(7)
        assertEquals("", q.consume(2))
        assertEquals("hao", q.query("haowo"))
        assertEquals("  ", q.consume(3))
        assertEquals("wo", q.query("wo"))
        q.clear()
        assertFalse(q.pending)
        assertEquals("xin", q.query("xin"))
    }
}
