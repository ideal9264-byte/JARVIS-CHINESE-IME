package com.jarvis.ime

import java.io.Reader

/** Offline five-stroke lookup; original Rime data remains a separate asset. */
class StrokeIndex private constructor(private val rows: List<Pair<String, String>>) {
    fun find(code: String, weight: (String) -> Int = { 0 }): List<String> {
        if (code.isEmpty() || code.length > 48 || code.any { it !in "hspnz" }) return emptyList()
        fun rank(entry: Pair<String, String>): Int =
            (if (entry.first == code) 1000 else 0) + weight(entry.second) * 5 - entry.first.length
        return rows.asSequence().filter { it.first.startsWith(code) }
            .sortedWith(compareByDescending<Pair<String, String>> { rank(it) }
                .thenBy { it.first.length }.thenBy { it.second })
            .map { it.second }.distinct().take(80).toList()
    }

    companion object {
        fun load(reader: Reader): StrokeIndex {
            val rows = reader.buffered().useLines { lines ->
                lines.mapNotNull { line ->
                    val fields = line.split('\t', limit = 3)
                    val word = fields.getOrNull(0)?.trim().orEmpty()
                    val code = fields.getOrNull(1)?.trim().orEmpty()
                    if (word.isBlank() || word.codePointCount(0, word.length) != 1 ||
                        code.isEmpty() || code.any { it !in "hspnz" }) null else code to word
                }.toList()
            }
            return StrokeIndex(rows)
        }
    }
}
