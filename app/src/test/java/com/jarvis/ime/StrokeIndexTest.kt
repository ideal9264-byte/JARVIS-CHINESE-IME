package com.jarvis.ime

import java.io.StringReader
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class StrokeIndexTest {
    @Test fun exactAndPrefix() {
        val index = StrokeIndex.load(StringReader("---\n一\th\n十\ths\n口\tszh\n中\tszhs\n"))
        assertEquals("一", index.find("h").first())
        assertTrue("十" in index.find("h"))
        assertTrue("中" in index.find("szh"))
        assertTrue(index.find("xyz").isEmpty())
        assertTrue(index.find("").isEmpty())
    }

    @Test fun bundledStrokeDictionary() {
        val file = listOf(File("src/main/assets/stroke.dict.yaml"),
            File("app/src/main/assets/stroke.dict.yaml")).first { it.isFile }
        val index = file.reader().use { StrokeIndex.load(it) }
        assertTrue("一" in index.find("h"))
        assertTrue("中" in index.find("szhs"))
    }
}
