package com.jarvis.ime

/**
 * Main-thread offsets in the current composing buffer. A space can arrive while
 * the IME is still decoding a previous word. Remember each boundary separately,
 * including repeated spaces and partial selections.
 */
internal class PendingSelections {
    private val ends = ArrayDeque<Int>()
    val pending get() = ends.isNotEmpty()

    fun request(length: Int) {
        require(length > 0 && length >= (ends.lastOrNull() ?: 0))
        ends.addLast(length)
    }

    fun query(raw: String): String = ends.firstOrNull()?.let { raw.take(it) } ?: raw

    /** One selection consumes one request. Identical ends insert literal spaces
     * only when the selected candidate consumed the entire prefix. */
    fun consume(length: Int): String {
        require(length in 1..ends.removeFirst())
        for (i in ends.indices) ends[i] -= length
        var spaces = 0
        while (ends.firstOrNull() == 0) {
            spaces++
            ends.removeFirst()
        }
        return " ".repeat(spaces)
    }

    fun clear() = ends.clear()
}
