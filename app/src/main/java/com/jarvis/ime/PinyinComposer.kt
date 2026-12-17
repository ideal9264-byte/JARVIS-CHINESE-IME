package com.jarvis.ime

/**
 * Turns a run of pinyin letters into Chinese words. A suggestion consumes only
 * the recognized prefix; remaining pinyin stays editable after selection.
 * No cloud access or user-text upload.
 */
class PinyinComposer(private val dictionary: Map<String, List<String>>) {
    data class Choice(val text: String, val consumed: Int)
    private data class Path(val text: String, val consumed: Int, val score: Int)

    fun choices(raw: String, count: Int = 8): List<Choice> {
        val key = raw.lowercase().take(80)
        if (key.isBlank()) return emptyList()
        val cache = arrayOfNulls<List<Path>>(key.length + 1)

        fun resolve(start: Int): List<Path> {
            cache[start]?.let { return it }
            if (start == key.length) return emptyList()
            val options = ArrayList<Path>()
            for (end in (start + 1)..minOf(key.length, start + 16)) {
                val letters = key.substring(start, end)
                for ((index, word) in dictionary[letters].orEmpty().take(4).withIndex()) {
                    if (word.isBlank()) continue
                    val baseScore = (end - start) * 3 +
                        (if (word.length >= 2) 35 else 12) - index * 5
                    options += Path(word, end - start, baseScore)
                    if (end < key.length) {
                        for (tail in resolve(end).take(8)) {
                            options += Path(
                                word + tail.text,
                                end - start + tail.consumed,
                                baseScore + tail.score - 6
                            )
                        }
                    }
                }
            }
            val result = options
                .distinctBy { it.text to it.consumed }
                .sortedWith(compareByDescending<Path> { it.consumed }
                    .thenByDescending { it.score }
                    .thenBy { it.text.length })
                .take(14)
            cache[start] = result
            return result
        }

        val converted = resolve(0).map { Choice(it.text, it.consumed) }
        return (converted + Choice(key, key.length))
            .distinctBy { it.text to it.consumed }
            .take(count)
    }

    companion object {
        fun lookupKeys(raw: String): Set<String> {
            val key = raw.lowercase().take(80)
            val result = LinkedHashSet<String>()
            for (start in key.indices) {
                for (end in (start + 1)..minOf(key.length, start + 16)) {
                    result += key.substring(start, end)
                }
            }
            return result
        }
    }
}
