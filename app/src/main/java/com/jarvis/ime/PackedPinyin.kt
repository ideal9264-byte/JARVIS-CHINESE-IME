package com.jarvis.ime

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Read-only views over the APK asset. All buffer access is absolute so lookup
 * from the keyboard, decoder and stroke workers never shares a mutable cursor.
 * A bucket holds length-prefixed records; compare keys even on a hash match.
 */
internal class PackedPinyin(source: ByteBuffer) {
    companion object {
        const val MAGIC = 0x4a504901 // JPI, layout version 1
        const val HEADER = 24
        fun bucket(key: String, mask: Int): Int {
            val hash = key.hashCode()
            return (hash xor (hash ushr 16)) and mask
        }
    }

    private val data = source.slice().asReadOnlyBuffer().order(ByteOrder.BIG_ENDIAN)
    private fun byte(at: Int) = data.get(at).toInt() and 255

    init {
        require(data.limit() >= HEADER && data.getInt(0) == MAGIC && data.getInt(4) == data.limit())
        for (i in 0..3) {
            val start = data.getInt(8 + 4 * i)
            val end = if (i == 3) data.limit() else data.getInt(12 + 4 * i)
            require(start in HEADER until end && end <= data.limit())
            val mask = data.getInt(start)
            require(mask in 0..0x00ffffff && (mask and (mask + 1)) == 0)
            val last = start + 4 * (mask + 2)
            require(last + 4 <= end && data.getInt(start + 4) == last + 4 && data.getInt(last) == end)
        }
    }

    private val exact = data.getInt(8)
    private val mixed = data.getInt(12)
    private val digits = data.getInt(16)
    private val weights = data.getInt(20)

    private fun findValue(table: Int, key: String): Int {
        val slot = table + 4 + 4 * bucket(key, data.getInt(table))
        var offset = data.getInt(slot)
        val limit = data.getInt(slot + 4)
        val wide = table == weights
        while (offset < limit) {
            val size = data.getChar(offset).code
            check(size >= 4 && size <= limit - offset)
            if (key.length == byte(offset + 2)) {
                var pos = offset + 3
                var k = 0
                while (k < key.length) {
                    val ch = if (wide) data.getChar(pos) else byte(pos).toChar()
                    if (key[k] != ch) break
                    k++
                    pos += if (wide) 2 else 1
                }
                if (k == key.length) return pos
            }
            offset += size
        }
        return -1
    }

    fun weight(word: String): Int {
        val at = findValue(weights, word)
        return if (at < 0) 0 else byte(at)
    }

    // Cache only successful public dictionary records, by file position. Never
    // retain a user's typed string or negative lookups in this cache.
    private val recent = object : LinkedHashMap<Int, List<String>>(256, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, List<String>>?) = size > 512
    }

    private fun words(table: Int, key: String): List<String> {
        val start = findValue(table, key)
        if (start < 0) return emptyList()
        synchronized(recent) { recent[start]?.let { return it } }
        var at = start
        val count = byte(at++)
        val result = ArrayList<String>(count)
        repeat(count) {
            val length = byte(at++)
            val chars = CharArray(length)
            for (i in chars.indices) {
                chars[i] = data.getChar(at)
                at += 2
            }
            result.add(String(chars))
        }
        synchronized(recent) { recent[start] = result }
        return result
    }

    fun findExact(key: String) = words(exact, key)
    fun findAbbreviation(key: String) = words(mixed, key)
    fun findDigits(key: String) = words(digits, key)
    fun find(key: String): List<String> {
        val a = findExact(key)
        val b = findAbbreviation(key)
        return if (a.isEmpty()) b else if (b.isEmpty()) a else a + b
    }
}
