package com.jarvis.ime

import java.io.Reader
import java.util.PriorityQueue

/** Codes are sorted once. Each gesture visits just its contiguous prefix range. */
class StrokeIndex private constructor(private val rows: List<Pair<String, String>>) {
    private data class Hit(val word: String, val rank: Int, val length: Int)
    private val order = compareByDescending<Hit> { it.rank }.thenBy { it.length }.thenBy { it.word }

    fun find(code: String, weight: (String) -> Int = { 0 }): List<String> {
        if (code.isEmpty() || code.length > 48 || code.any { it !in "hspnz" }) return emptyList()
        var lo = 0
        var hi = rows.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (rows[mid].first < code) lo = mid + 1 else hi = mid
        }
        val best = PriorityQueue<Hit>(80, order.reversed())
        val byWord = HashMap<String, Hit>()
        for (i in lo until rows.size) {
            if (i % 256 == 0 && Thread.currentThread().isInterrupted) return emptyList()
            val (strokes, word) = rows[i]
            if (!strokes.startsWith(code)) break
            val rank = (if (strokes == code) 1000 else 0) + weight(word) * 5 - strokes.length
            if (best.size == 80 && rank < best.peek()!!.rank) continue
            val hit = Hit(word, rank, strokes.length)
            val previous = byWord[word]
            if (previous != null) {
                if (order.compare(hit, previous) >= 0) continue
                best.remove(previous)
            } else if (best.size == 80) {
                if (order.compare(hit, best.peek()) >= 0) continue
                byWord.remove(best.remove().word)
            }
            best.add(hit)
            byWord[word] = hit
        }
        return best.sortedWith(order).map { it.word }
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
                }.toMutableList()
            }
            rows.sortBy { it.first }
            return StrokeIndex(rows)
        }
    }
}
