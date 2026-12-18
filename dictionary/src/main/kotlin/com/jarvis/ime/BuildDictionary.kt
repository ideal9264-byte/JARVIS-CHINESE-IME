package com.jarvis.ime

import java.io.File
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Offline compiler. The app never parses the full frequency corpus or
 * constructs an in-memory graph of all full, abbreviated and T9 keys. */
fun main(args: Array<String>) {
    val raw = File(args[0])
    val target = File(args[1])
    val index = raw.resolve("phrase_pinyin.txt").reader().use { p ->
        raw.resolve("character_pinyin.txt").reader().use { c ->
            raw.resolve("word_frequency.txt").reader().use { f -> PinyinIndex.load(p, c, f) }
        }
    }
    index.prepareDigits()
    val tables = listOf(index.exact, index.mixed, index.digitEntries)
    val capacity = PackedPinyin.HEADER + tables.sumOf { table ->
        12 + 4 * bucketCount(table.size) + table.entries.sumOf { (key, words) ->
            4 + key.length + words.sumOf { 1 + 2 * it.length }
        }
    } + 12 + 4 * bucketCount(index.frequencies.size) +
        index.frequencies.keys.sumOf { 4 + it.length * 2 }
    val data = ByteBuffer.allocate(capacity)
    data.putInt(PackedPinyin.MAGIC)
    data.position(PackedPinyin.HEADER)
    tables.forEachIndexed { i, table ->
        data.putInt(8 + i * 4, data.position())
        writeTable(data, table.keys, false) { key ->
            val words = table.getValue(key)
            require(words.size <= 255)
            data.put(words.size.toByte())
            for (word in words) {
                require(word.length <= 255)
                data.put(word.length.toByte())
                for (ch in word) data.putChar(ch)
            }
        }
    }
    data.putInt(20, data.position())
    writeTable(data, index.frequencies.keys, true) { word -> data.put(index.weight(word).toByte()) }
    data.putInt(4, data.position())
    data.flip()
    target.parentFile.mkdirs()
    target.outputStream().channel.use { out ->
        while (data.hasRemaining()) out.write(data)
    }

    // Compare every packed record, using the same reader used by the IME.
    val packed = target.inputStream().channel.use { file ->
        PackedPinyin(file.map(FileChannel.MapMode.READ_ONLY, 0, file.size()))
    }
    for ((key, words) in index.exact) check(packed.findExact(key) == words)
    for ((key, words) in index.mixed) check(packed.findAbbreviation(key) == words)
    for ((key, words) in index.digitEntries) check(packed.findDigits(key) == words)
    for (word in index.frequencies.keys) check(packed.weight(word) == index.weight(word))
    println("Packed IME verified: exact=${index.exact.size}, mixed=${index.mixed.size}, " +
        "digits=${index.digitEntries.size}, weights=${index.frequencies.size}, bytes=${target.length()}")
}

private fun bucketCount(keys: Int): Int {
    var size = 1
    while (size * 3 < keys) size *= 2
    return size
}

private fun writeTable(data: ByteBuffer, keys: Set<String>, wide: Boolean, writeValue: (String) -> Unit) {
    val count = bucketCount(keys.size)
    val mask = count - 1
    val groups = arrayOfNulls<MutableList<String>>(count)
    for (key in keys) {
        val bucket = PackedPinyin.bucket(key, mask)
        val group = groups[bucket] ?: ArrayList<String>(4).also { groups[bucket] = it }
        group.add(key)
    }
    data.putInt(mask)
    val offsets = data.position()
    data.position(offsets + 4 * (count + 1))
    groups.forEachIndexed { i, group ->
        data.putInt(offsets + 4 * i, data.position())
        if (group != null) for (key in group) {
            val start = data.position()
            data.putChar(0.toChar())
            require(key.length in 1..255)
            data.put(key.length.toByte())
            for (ch in key) {
                if (wide) data.putChar(ch) else {
                    require(ch.code < 128)
                    data.put(ch.code.toByte())
                }
            }
            writeValue(key)
            val length = data.position() - start
            check(length <= 65535)
            data.putChar(start, length.toChar())
        }
    }
    data.putInt(offsets + 4 * count, data.position())
}
