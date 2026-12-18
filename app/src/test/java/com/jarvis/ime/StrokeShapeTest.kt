package com.jarvis.ime

import java.io.StringReader
import org.junit.Assert.*
import org.junit.Test

class StrokeShapeTest {
    @Test fun straightStrokesFoldsAndShortDots() {
        fun classify(vararg xy: Int) = StrokeShape.classify(xy.toList().chunked(2).map {
            StrokeShape.Point(it[0].toFloat(), it[1].toFloat())
        }, 6f)
        assertEquals('h', classify(0, 50, 40, 48, 90, 46))
        assertEquals('s', classify(40, 10, 41, 95))
        assertEquals('p', classify(100, 0, 50, 70))
        assertEquals('n', classify(42, 30, 80, 100))
        assertEquals('n', classify(17, 23, 17, 23))
        assertEquals('z', classify(0, 0, 90, 0, 90, 90))
        assertNull(StrokeShape.classify(emptyList(), 6f))
    }

    @Test fun topEightyPreserveTheReferenceOrderWithMultipleReadings() {
        val codes = listOf("h", "hp", "hsh", "hsp", "hspz", "hspnn", "s", "ph")
        val rows = (0..899).map { i ->
            val ch = (0x4e00 + i % 509).toChar().toString()
            ch to codes[i % codes.size]
        }
        val index = StrokeIndex.load(StringReader(rows.joinToString("\n") { it.first + "\t" + it.second }))
        fun weight(w: String) = w[0].code % 44
        for (query in listOf("h", "hs", "hsp", "s", "p")) {
            val expected = rows.filter { it.second.startsWith(query) }.sortedWith(
                compareByDescending<Pair<String, String>> {
                    (if (it.second == query) 1000 else 0) + weight(it.first) * 5 - it.second.length
                }.thenBy { it.second.length }.thenBy { it.first }
            ).map { it.first }.distinct().take(80)
            assertEquals(expected, index.find(query, ::weight))
        }
    }

    @Test fun forcedBoundaryCannotJoinSyllablesIntoAnotherWord() {
        val composer = PinyinComposer(mapOf("xian" to listOf("先"), "xi" to listOf("西"), "an" to listOf("安")))
        assertEquals("先", composer.choices("xian").first().text)
        val split = composer.choices("xi'an")
        assertEquals(PinyinComposer.Choice("西安", 5), split.first())
        assertTrue(PinyinComposer.Choice("西", 3) in split)
        assertEquals("xi'an", split.last().text)
        assertEquals(PinyinComposer.Choice("西", 3), composer.choices("xi'").first())
    }
}
