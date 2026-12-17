package com.jarvis.ime

import java.io.Reader
import java.text.Normalizer
import java.util.Locale

/** In-memory offline index. All keys are actual full or abbreviated syllables. */
class PinyinIndex private constructor(
    private val entries: Map<String, List<String>>
) {
    fun find(key: String): List<String> = entries[key].orEmpty()
    val keyCount: Int get() = entries.size

    companion object {
        private fun plain(s: String): String = Normalizer.normalize(
            s.lowercase(Locale.ROOT).replace("u:", "v"), Normalizer.Form.NFD
        ).replace("u\u0308", "v").filter { it in 'a'..'z' }

        fun load(reader: Reader, characterReader: Reader? = null): PinyinIndex {
            data class Ranked(val word: String, val score: Int)
            val table = HashMap<String, MutableList<Ranked>>()
            val counts = HashMap<Pair<String, String>, Int>()
            fun add(key: String, word: String, score: Int) {
                if (key.isEmpty() || key.length > 32) return
                table.getOrPut(key) { ArrayList() }.add(Ranked(word, score))
            }
            reader.buffered().useLines { lines ->
                lines.forEach { line ->
                    val raw = line.substringBefore('#').trim()
                    val word = raw.substringBefore(':').trim()
                    val syllables = raw.substringAfter(':', "").trim()
                        .split(Regex("\\s+")).map(::plain).filter { it.isNotEmpty() }
                    if (word.length !in 1..12 || syllables.size != word.length ||
                        !word.all { it in '\u3400'..'\u9fff' }) return@forEach
                    add(syllables.joinToString(""), word, 400 - word.length * 8)
                    syllables.forEachIndexed { i, syllable ->
                        val pair = syllable to word[i].toString()
                        counts[pair] = (counts[pair] ?: 0) + 1
                    }
                    // Only make abbreviations from actual syllable boundaries,
                    // not from arbitrary prefixes of unrelated long phrases.
                    if (word.length in 2..4) {
                        for (mask in 1 until (1 shl syllables.size)) {
                            val key = syllables.mapIndexed { i, p ->
                                if (mask and (1 shl i) != 0) p.take(1) else p
                            }.joinToString("")
                            add(key, word, 90 - word.length * 8 -
                                Integer.bitCount(mask) * 9)
                        }
                    }
                }
            }
            characterReader?.buffered()?.useLines { lines ->
                lines.forEach { line ->
                    val row = line.substringBefore('#').trim()
                    if (!row.startsWith("U+")) return@forEach
                    val code = row.substringAfter("U+").substringBefore(':').trim().toIntOrNull(16)
                        ?: return@forEach
                    if (!Character.isValidCodePoint(code)) return@forEach
                    val word = String(Character.toChars(code))
                    row.substringAfter(':', "").split(',').forEachIndexed { i, reading ->
                        val syllable = plain(reading.trim())
                        if (syllable.isNotEmpty()) add(syllable, word, 190 - minOf(i, 20))
                    }
                }
            }
            counts.forEach { (pair, frequency) ->
                val (syllable, word) = pair
                add(syllable, word, 350 + minOf(frequency, 500))
                add(syllable.take(1), word, 30 + minOf(frequency, 60))
            }
            return PinyinIndex(table.mapValues { (_, ranked) ->
                ranked.sortedWith(compareByDescending<Ranked> { it.score }
                    .thenBy { it.word.length }.thenBy { it.word })
                    .map { it.word }.distinct().take(180)
            })
        }
    }
}

/** Keeps unrecognized suffixes editable, never silently drops letters. */
class PinyinComposer(private val lookup: (String) -> List<String>) {
    constructor(dictionary: Map<String, List<String>>) : this({ dictionary[it].orEmpty() })
    data class Choice(val text: String, val consumed: Int)
    private data class Path(val text: String, val consumed: Int, val score: Int)

    fun choices(raw: String, count: Int = 120): List<Choice> {
        val key = raw.lowercase(Locale.ROOT).take(80)
        if (key.isBlank()) return emptyList()
        val cache = arrayOfNulls<List<Path>>(key.length + 1)
        val lookupCache = HashMap<String, List<String>>()
        fun words(k: String) = lookupCache.getOrPut(k) { lookup(k).distinct() }

        fun resolve(start: Int): List<Path> {
            cache[start]?.let { return it }
            if (start == key.length) return emptyList()
            val paths = ArrayList<Path>()
            for (end in (start + 1)..minOf(key.length, start + 24)) {
                val letters = key.substring(start, end)
                val list = words(letters)
                if (list.isEmpty()) continue
                val tails = if (end < key.length) resolve(end).take(6) else emptyList()
                for ((index, word) in list.take(6).withIndex()) {
                    // Prefer a known multi-character word over arbitrary
                    // concatenation; initials have a lower confidence.
                    val score = letters.length * 8 - 8 - index * 4 -
                        maxOf(0, word.length * 2 - letters.length) * 12 -
                        (if (letters.length == 1 && letters !in listOf("a", "o", "e")) 17 else 0)
                    paths += Path(word, letters.length, score)
                    for (tail in tails) paths += Path(
                        word + tail.text, letters.length + tail.consumed,
                        score + tail.score - 2
                    )
                }
            }
            return paths.distinctBy { it.text to it.consumed }
                .sortedWith(compareByDescending<Path> { it.consumed }.thenByDescending { it.score })
                .take(12).also { cache[start] = it }
        }

        val full = words(key).map { Choice(it, key.length) }
        val combined = resolve(0).map { Choice(it.text, it.consumed) }
        val prefix = ArrayList<Choice>()
        for (end in minOf(key.length - 1, 24) downTo 1) {
            words(key.substring(0, end)).take(5).forEach { prefix += Choice(it, end) }
        }
        val first = (full.take(2) + combined.take(4) + full.drop(2).take(8) +
            prefix.take(8) + full + combined + prefix).distinctBy { it.text to it.consumed }
        return first.take((count - 1).coerceAtLeast(1)) + Choice(key, key.length)
    }

    companion object {
        fun lookupKeys(raw: String): Set<String> {
            val key = raw.lowercase(Locale.ROOT).take(80)
            return buildSet {
                for (start in key.indices) for (end in (start + 1)..minOf(key.length, start + 24)) {
                    add(key.substring(start, end))
                }
            }
        }
    }
}
