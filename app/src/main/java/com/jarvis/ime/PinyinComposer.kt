package com.jarvis.ime

/**
 * Offline incremental pinyin segmenter. Unlike whole-string dictionary matching,
 * this composes a sentence from multiple words and leaves unrecognised endings
 * untouched so the user can continue typing and correct them.
 *
 * This class has no Android dependencies and can be tested on the JVM.
 */
class PinyinComposer(private val dictionary: Map<String, List<String>>) {
    data class Choice(val text: String, val consumed: Int)
    private data class Path(val text: String, val score: Int)

    fun choices(raw: String, count: Int = 8): List<Choice> {
        if (raw.isBlank()) return emptyList()
        val key = raw.lowercase()
        val memo = arrayOfNulls<List<Path>>(key.length + 1)

        fun resolve(start: Int): List<Path> {
            memo[start]?.let { return it }
            if (start == key.length) {
                return listOf(Path("", 0)).also { memo[start] = it }
            }
            val possibilities = ArrayList<Path>()
            val limit = minOf(key.length, start + 16)
            for (end in (start + 1)..limit) {
                val segment = key.substring(start, end)
                val words = dictionary[segment].orEmpty()
                for ((index, word) in words.take(3).withIndex()) {
                    for (tail in resolve(end).take(5)) {
                        // Longer pinyin matches and common first-choice words win.
                        val priority = segment.length * 10 + 6 +
                            if (word.length > 1) 5 else 0
                        possibilities += Path(
                            word + tail.text,
                            tail.score + priority - index * 6
                        )
                    }
                }
            }
            // An unfinished syllable is a legal composition state.
            for (tail in resolve(start + 1).take(5)) {
                possibilities += Path(
                    key[start].toString() + tail.text,
                    tail.score - 18
                )
            }
            val best = possibilities
                .sortedWith(compareByDescending<Path> { it.score }
                    .thenBy { it.text.length })
                .distinctBy { it.text }
                .take(10)
            memo[start] = best
            return best
        }

        val complete = resolve(0)
            .map { Choice(it.text, key.length) }
            .filter { it.text != key }
        // Include short prefix selections; selecting one preserves the suffix.
        val prefixes = ArrayList<Choice>()
        for (end in minOf(key.length - 1, 16) downTo 1) {
            val words = dictionary[key.substring(0, end)].orEmpty()
            for (word in words.take(2)) prefixes += Choice(word, end)
        }
        return (complete + prefixes + Choice(key, key.length))
            .distinctBy { it.text to it.consumed }
            .take(count)
    }

    companion object {
        fun lookupKeys(raw: String): Set<String> {
            val key = raw.lowercase()
            val result = LinkedHashSet<String>()
            for (start in key.indices) {
                for (end in (start + 2)..minOf(key.length, start + 16)) {
                    if (end > start + 1) result += key.substring(start, end)
                }
            }
            return result
        }
    }
}
