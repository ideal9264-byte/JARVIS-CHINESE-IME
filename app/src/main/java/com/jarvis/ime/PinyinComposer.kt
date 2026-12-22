package com.jarvis.ime

import java.io.Reader
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.text.Normalizer
import java.util.Locale
import kotlin.math.ln

/** Immutable, offline full-pinyin and abbreviation indexes. */
class PinyinIndex private constructor(
    internal val exact: Map<String, List<String>>,
    internal val mixed: Map<String, List<String>>,
    internal val frequencies: Map<String, Int>
) {
    @Volatile private var digits: Map<String, List<String>>? = null
    val digitsReady: Boolean get() = digits != null
    internal val digitEntries: Map<String, List<String>> get() = checkNotNull(digits)
    @Synchronized fun prepareDigits() {
        if (digits != null) return
        val table = HashMap<String, MutableList<String>>()
        exact.forEach { (key, words) ->
            if (key.length <= 18) {
                val code = toDigits(key)
                val list = table.getOrPut(code) { ArrayList() }
                list.addAll(words.take(12))
            }
        }
        digits = table.mapValues { (_, words) ->
            words.distinct().sortedWith(compareByDescending<String> { weight(it) }
                .thenBy { it.length }).take(60)
        }
    }
    fun findDigits(key: String): List<String> = digits?.get(key).orEmpty()

    fun findExact(key: String): List<String> = exact[key].orEmpty()
    fun find(key: String): List<String> {
        val a = exact[key].orEmpty()
        val b = mixed[key].orEmpty()
        return if (a.isEmpty()) b else if (b.isEmpty()) a else a + b
    }
    fun findAbbreviation(key: String): List<String> = mixed[key].orEmpty()
    fun weight(word: String): Int =
        (ln(1.0 + (frequencies[word] ?: 0)) * 3.0).toInt().coerceAtMost(44)
    val keyCount: Int get() = exact.size + mixed.size

    /** Versioned binary cache; contains only the shipped public dictionary. */
    fun writeCompiled(output: OutputStream) {
        val out = DataOutputStream(output.buffered())
        out.writeInt(0x4A494D45)
        out.writeInt(1)
        fun writeTable(table: Map<String, List<String>>) {
            out.writeInt(table.size)
            for ((key, words) in table) {
                out.writeUTF(key)
                out.writeShort(words.size)
                words.forEach { out.writeUTF(it) }
            }
        }
        writeTable(exact)
        writeTable(mixed)
        out.writeInt(frequencies.size)
        for ((word, frequency) in frequencies) {
            out.writeUTF(word)
            out.writeInt(frequency)
        }
        out.flush()
    }

    companion object {
        fun readCompiled(input: InputStream): PinyinIndex {
            val data = DataInputStream(input.buffered())
            require(data.readInt() == 0x4A494D45 && data.readInt() == 1) { "Invalid dictionary format" }
            fun readTable(cap: Int): Map<String, List<String>> {
                val size = data.readInt()
                require(size in 0..2000000)
                val table = HashMap<String, List<String>>(size)
                repeat(size) {
                    val key = data.readUTF()
                    require(key.length in 1..32)
                    val n = data.readUnsignedShort()
                    require(n in 1..cap)
                    table[key] = List(n) { data.readUTF().also { require(it.length in 1..24) } }
                }
                return table
            }
            val exact = readTable(180)
            val mixed = readTable(96)
            val n = data.readInt()
            require(n in 0..2000000)
            val frequencies = HashMap<String, Int>(n)
            repeat(n) {
                val word = data.readUTF()
                val frequency = data.readInt()
                require(word.length in 1..8 && frequency > 0)
                frequencies[word] = frequency
            }
            require(data.read() == -1) { "Unexpected dictionary data" }
            return PinyinIndex(exact, mixed, frequencies)
        }

        fun toDigits(key: String): String = key.map { ch ->
            when(ch) {
                in 'a'..'c' -> '2'; in 'd'..'f' -> '3'; in 'g'..'i' -> '4'
                in 'j'..'l' -> '5'; in 'm'..'o' -> '6'; in 'p'..'s' -> '7'
                in 't'..'v' -> '8'; in 'w'..'z' -> '9'; else -> ch
            }
        }.joinToString("")
        private fun plain(s: String): String = Normalizer.normalize(
            s.lowercase(Locale.ROOT).replace("u:", "v"), Normalizer.Form.NFD
        ).replace("u\u0308", "v").filter { it in 'a'..'z' }

        fun load(
            reader: Reader,
            characterReader: Reader? = null,
            frequencyReader: Reader? = null
        ): PinyinIndex {
            val frequencies = HashMap<String, Int>()
            frequencyReader?.buffered()?.useLines { lines ->
                lines.forEach { line ->
                    val parts = line.trim().split(' ', '\t', limit = 3)
                    val word = parts.getOrNull(0).orEmpty()
                    val weight = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    if (word.length in 1..8 && weight > 0) frequencies[word] = weight
                }
            }
            data class Ranked(val word: String, val score: Int)
            val exact = HashMap<String, MutableList<Ranked>>()
            val mixed = HashMap<String, MutableList<Ranked>>()
            val counts = HashMap<Pair<String, String>, Int>()
            val readings = HashMap<Char, MutableSet<String>>()
            val knownWords = HashSet<String>()
            val readingWeights = HashMap<Char, MutableMap<String, Int>>()
            val whitespace = Regex("\\s+")
            val normalizedReadings = HashMap<String, String>()
            fun normalizeReading(raw: String): String = normalizedReadings.getOrPut(raw) { plain(raw) }
            fun corpus(word: String): Int =
                (ln(1.0 + (frequencies[word] ?: 0)) * 32).toInt()
            fun add(table: MutableMap<String, MutableList<Ranked>>, key: String, word: String, score: Int) {
                if (key.isEmpty() || key.length > 32) return
                table.getOrPut(key) { ArrayList() }.add(Ranked(word, score))
            }
            fun phrase(word: String, syllables: List<String>) {
                if (syllables.size != word.length) return
                val score = corpus(word) + 30
                add(exact, syllables.joinToString(""), word, score)
                // Index whole-phrase initials for longer phrases, too.
                if (word.length > 4) {
                    add(mixed, syllables.joinToString("") { it.take(1) }, word, score - 18)
                    for (split in 1 until syllables.size) {
                        add(mixed, syllables.take(split).joinToString("") +
                            syllables.drop(split).joinToString("") { it.take(1) }, word, score - 24)
                        add(mixed, syllables.take(split).joinToString("") { it.take(1) } +
                            syllables.drop(split).joinToString(""), word, score - 24)
                    }
                }
                if (word.length in 2..4) {
                    for (mask in 1 until (1 shl syllables.size)) {
                        val key = syllables.mapIndexed { i, p ->
                            if (mask and (1 shl i) != 0) p.take(1) else p
                        }.joinToString("")
                        add(mixed, key, word, score - Integer.bitCount(mask) * 24)
                    }
                }
            }
            reader.buffered().useLines { lines ->
                lines.forEach { line ->
                    val raw = line.substringBefore('#').trim()
                    val word = raw.substringBefore(':').trim()
                    val syllables = raw.substringAfter(':', "").trim()
                        .split(whitespace).map(::normalizeReading).filter { it.isNotEmpty() }
                    if (word.length !in 1..12 || syllables.size != word.length ||
                        !word.all { it in '\u3400'..'\u9fff' }) return@forEach
                    knownWords.add(word)
                    phrase(word, syllables)
                    syllables.forEachIndexed { i, syllable ->
                        val pair = syllable to word[i].toString()
                        counts[pair] = (counts[pair] ?: 0) + 1
                        readings.getOrPut(word[i]) { HashSet() }.add(syllable)
                        val weights = readingWeights.getOrPut(word[i]) { HashMap() }
                        weights[syllable] = (weights[syllable] ?: 0) + 1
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
                        val syllable = normalizeReading(reading.trim())
                        if (syllable.isNotEmpty()) {
                            add(exact, syllable, word, corpus(word) + 10 - minOf(i, 9))
                            if (word.length == 1) {
                                readings.getOrPut(word[0]) { HashSet() }.add(syllable)
                                val weights = readingWeights.getOrPut(word[0]) { HashMap() }
                                weights[syllable] = (weights[syllable] ?: 0) + if (i == 0) 3 else 1
                                add(mixed, syllable.take(1), word, corpus(word) - 65 - minOf(i, 9))
                            }
                        }
                    }
                }
            }
            counts.forEach { (pair, frequency) ->
                val (syllable, word) = pair
                val score = corpus(word) + (ln(1.0 + frequency) * 10).toInt()
                add(exact, syllable, word, score)
                add(mixed, syllable.take(1), word, score - 60)
            }
            // Character reading ranks are immutable after ingest. Compute each
            // once rather than repeatedly sorting the same readings per word.
            val preferredReadings = readings.mapValues { (ch, options) ->
                options.sortedWith(compareByDescending<String> {
                    readingWeights[ch]?.get(it) ?: 0
                }.thenBy { it }).take(2)
            }
            // Cover corpus words missing from the pronunciation list, including
            // polyphonic characters. Keep the search bounded to plausible readings.
            frequencies.forEach { (word, weight) ->
                if (weight < 20 || word.length !in 2..8 || word in knownWords ||
                    !word.all { it in '\u3400'..'\u9fff' }) return@forEach
                val options = word.map { ch -> preferredReadings[ch].orEmpty() }
                if (options.any { it.isEmpty() }) return@forEach
                val primary = options.map { it.first() }
                phrase(word, primary)
                // Add at most two alternate readings for frequent words.
                if (weight >= 500) {
                    options.indices.filter { options[it].size > 1 }.take(2).forEach { i ->
                        phrase(word, primary.toMutableList().apply { this[i] = options[i][1] })
                    }
                }
            }
            val rankOrder = compareByDescending<Ranked> { it.score }
                .thenBy { it.word.length }.thenBy { it.word }
            fun freeze(table: MutableMap<String, MutableList<Ranked>>, cap: Int): Map<String, List<String>> {
                val result = HashMap<String, List<String>>(table.size)
                val iterator = table.entries.iterator()
                while (iterator.hasNext()) {
                    val (key, ranked) = iterator.next()
                    ranked.sortWith(rankOrder)
                    result[key] = ranked.asSequence().map { it.word }.distinct().take(cap).toList()
                    iterator.remove()
                }
                return result
            }
            return PinyinIndex(freeze(exact, 180), freeze(mixed, 96), frequencies)
        }
    }
}

/** Bounded sentence decoding and conservative one-edit correction. */
class PinyinComposer(
    private val lookup: (String) -> List<String>,
    private val exactLookup: (String) -> List<String> = lookup,
    private val frequency: (String) -> Int = { 0 },
    private val enableCorrection: Boolean = false,
    private val knownMixedLookup: (String) -> List<String> = { emptyList() }
) {
    constructor(dictionary: Map<String, List<String>>) : this({ dictionary[it].orEmpty() })
    data class Choice(val text: String, val consumed: Int)
    private data class Path(val text: String, val consumed: Int, val score: Int, val abbreviated: Int)

    fun choices(raw: String, count: Int = 60): List<Choice> {
        val key = raw.lowercase(Locale.ROOT).take(80)
        if (key.isBlank()) return emptyList()
        if (key.contains("'")) return segmented(key, count)
        // A short exact syllable does not need sentence segmentation or typo search.
        if (key.length <= 2) {
            val full = exactLookup(key)
            val direct = lookup(key)
            if (full.isNotEmpty() || direct.isNotEmpty()) {
                val prefixes = if (key.length == 2) exactLookup(key.take(1)).take(4)
                    .map { Choice(it, 1) } else emptyList()
                return ((full + direct).asSequence().distinct().map { Choice(it, key.length) } +
                    prefixes.asSequence()).distinctBy { it.text to it.consumed }
                    .take((count - 1).coerceAtLeast(0)).toList() + Choice(key, key.length)
            }
        }
        val exactCache = HashMap<String, List<String>>()
        val mixedCache = HashMap<String, List<String>>()
        fun List<String>.unique() = if (size < 2) this else distinct()
        fun exact(k: String) = exactCache.getOrPut(k) { exactLookup(k).unique() }
        fun all(k: String) = mixedCache.getOrPut(k) { lookup(k).unique() }

        val weightCache = HashMap<String, Int>()
        fun weight(word: String) = weightCache.getOrPut(word) { frequency(word) }
        val cache = arrayOfNulls<List<Path>>(key.length + 1)
        val pathOrder = compareByDescending<Path> { it.consumed }.thenByDescending { it.score }
        fun resolve(start: Int): List<Path> {
            cache[start]?.let { return it }
            if (start == key.length || Thread.currentThread().isInterrupted) return emptyList()
            // Bound the intermediate beam so long strings do not create a large
            // temporary heap. Keep the best-scoring paths and deduplicate them.
            val paths = ArrayList<Path>()
            fun compact() {
                if (paths.size < 96) return
                val best = paths.sortedWith(pathOrder).asSequence()
                    .distinctBy { it.text to it.consumed }.take(16).toList()
                paths.clear()
                paths.addAll(best)
            }
            for (end in (start + 1)..minOf(key.length, start + 20)) {
                if (Thread.currentThread().isInterrupted) return emptyList()
                val letters = key.substring(start, end)
                val full = exact(letters)
                val mixed = all(letters)
                if (full.isEmpty() && mixed.isEmpty()) continue
                val fullSet = if (full.size > 8) full.toHashSet() else full
                val options = ArrayList<String>(9)
                for (i in 0 until minOf(full.size, 5)) options.add(full[i])
                val cap = options.size + 4
                for (word in mixed) {
                    if (word !in fullSet) options.add(word)
                    if (options.size == cap) break
                }
                val tails = if (end < key.length) resolve(end).take(4) else emptyList()
                for ((rank, word) in options.withIndex()) {
                    val abbreviated = if (word !in fullSet ||
                        (letters.length == 1 && letters[0] !in "aoe")) 1 else 0
                    val score = letters.length * 5 - 15 - rank * 5 +
                        weight(word) / 3 - abbreviated * 22 +
                        (if (word.length > 1) 18 + word.length * 5 else 0)
                    paths += Path(word, letters.length, score, abbreviated)
                    for (tail in tails) {
                        if (abbreviated + tail.abbreviated > 8) continue
                        val boundary = weight(word.takeLast(1) + tail.text.take(1)) / 2
                        paths += Path(word + tail.text, letters.length + tail.consumed,
                            score + tail.score - 18 + boundary, abbreviated + tail.abbreviated)
                    }
                    compact()
                }
            }
            val result = paths.sortedWith(pathOrder).asSequence().distinctBy { it.text to it.consumed }.take(12).toList()
            cache[start] = result
            return result
        }

        if (Thread.currentThread().isInterrupted) return emptyList()
        val full = exact(key)
        val direct = all(key).map { Choice(it, key.length) }
        if (full.isNotEmpty()) {
            // A known reading already has a ranked list. Generating extra
            // sentences from overlapping abbreviations can produce spurious
            // suffixes (e.g. nihao -> 你好奥) and hide useful prefix choices.
            val result = LinkedHashMap<String, Choice>()
            val limit = (count - 1).coerceAtLeast(0)
            fun offer(word: String, length: Int) {
                if (result.size < limit && word != key && word !in result)
                    result[word] = Choice(word, length)
            }
            full.take(2).forEach { offer(it, key.length) }
            nearbyChoices(key, ::exact).take(2).forEach { offer(it.text, it.consumed) }
            full.take(6).forEach { offer(it, key.length) }
            for (end in minOf(key.length - 1, 20) downTo 1) {
                if (end == 1 && key[0] !in "aoe") continue
                val prefix = exact(key.substring(0, end))
                if (prefix.isEmpty()) continue
                prefix.take(6).forEach { offer(it, end) }
                break
            }
            direct.asSequence().filter { it.text !in full }.take(6).forEach { offer(it.text, it.consumed) }
            full.forEach { offer(it, key.length) }
            direct.forEach { offer(it.text, it.consumed) }
            return result.values.toList() + Choice(key, key.length)
        }
        val paths = resolve(0)
        if (Thread.currentThread().isInterrupted) return emptyList()
        val complete = paths.filter { it.consumed == key.length && it.abbreviated <= 1 }
            .map { Choice(it.text, it.consumed) }
        val combined = paths.map { Choice(it.text, it.consumed) }
        val prefix = ArrayList<Choice>()
        for (end in minOf(key.length - 1, 20) downTo 1) {
            val letters = key.substring(0, end)
            val words = exact(letters).ifEmpty { all(letters) }
            words.take(4).forEach { prefix += Choice(it, end) }
        }

        val exactSentence = paths.filter { it.consumed == key.length && it.abbreviated == 0 }
            .map { Choice(it.text, it.consumed) }
        // A genuine dictionary shorthand is not a typo. Preserve complete
        // exact readings first, but when none exists, a known shorthand is
        // better than an accidental correction or mixed single-character path.
        val knownMixed = if (exactSentence.isEmpty()) knownMixedLookup(key)
            .filter { it.length >= 2 && it != key }.distinct()
            .map { Choice(it, key.length) } else emptyList()

        val corrections = if (enableCorrection && knownMixed.isEmpty() &&
            key.length in 3..18 && key.any { it in "aeiouv" } &&
            paths.none { it.consumed == key.length && it.abbreviated == 0 }) {
            corrections(key, ::exact)
        } else emptyList()

        // If an entire sentence is not a dictionary entry, recover a single
        // misspelled segment between valid full-pinyin words.
        val repaired = if (enableCorrection && knownMixed.isEmpty() && corrections.isEmpty() &&
            key.length in 8..32 && key.any { it in "aeiouv" } &&
            paths.none { it.consumed == key.length && it.abbreviated == 0 }) {
            repairSentence(key, ::exact)
        } else emptyList()

        val exactAdjacent = if (exactSentence.isNotEmpty()) {
            (nearbyChoices(key, ::exact) + nearbyCompoundChoices(key, ::exact, ::weight))
                .distinct().filter { fix -> exactSentence.none { it.text == fix.text } }
        } else emptyList()
        // Place word boundaries within thumb reach. Abbreviated completions
        // must not push a useful complete prefix past the visible strip.
        val boundary = prefix.filter { it.consumed >= 2 && it.text in exact(key.take(it.consumed)) }
            .distinctBy { it.consumed }.take(2)
        val primary = exactSentence.take(1) + exactAdjacent.take(1) + exactSentence.drop(1).take(1) + knownMixed.take(2) + corrections.take(2) + repaired.take(2) +
            direct.take(2) + complete.take(2) + combined.take(1)
        val leading = if (knownMixed.isNotEmpty()) knownMixed.take(3) else primary.distinct().take(2)
        val result = leading + boundary + exactSentence.take(3) + knownMixed.take(4) + corrections.take(3) + repaired.take(3) +
            direct.take(5) + complete.take(4) + combined.filter { it.consumed == key.length }.take(8) +
            direct.drop(5).take(20) + prefix.take(10) + direct + corrections + combined
        return result.asSequence().distinctBy { it.text to it.consumed }
            .take((count - 1).coerceAtLeast(0)).toList() + Choice(key, key.length)
    }

    /** A user-entered apostrophe forces a syllable boundary. Never reinterpret
     * the two sides as one syllable. Retain prefix choices and the literal key.
     */
    private fun segmented(key: String, count: Int): List<Choice> {
        val parts = key.trimEnd(39.toChar()).split(39.toChar())
        if (parts.any { it.isEmpty() }) return listOf(Choice(key, key.length))
        data class Piece(val text: String, val score: Int)
        var best = listOf(Piece("", 0))
        val prefixes = ArrayList<Choice>()
        var offset = 0
        for (part in parts) {
            if (Thread.currentThread().isInterrupted) return emptyList()
            val choices = choices(part, 20)
            if (offset == 0 && parts.size > 1) {
                choices.filter { it.text != part && it.consumed == part.length }.take(6)
                    .forEach { prefixes.add(Choice(it.text, part.length + 1)) }
            }
            val full = choices.filter { it.consumed == part.length && it.text != part }.take(8)
                .ifEmpty { listOf(Choice(part, part.length)) }
            val next = ArrayList<Piece>()
            for (prefix in best) for ((rank, word) in full.withIndex()) {
                val text = prefix.text + word.text
                val score = prefix.score - rank * 5 +
                    if (prefix.text.isEmpty()) 0 else frequency(text)
                next.add(Piece(text, score))
            }
            best = next.sortedByDescending { it.score }.distinctBy { it.text }.take(12)
            offset += part.length + 1
        }
        return (best.map { Choice(it.text, key.length) } + prefixes)
            .filter { it.text != key }.distinct().take((count - 1).coerceAtLeast(0)) + Choice(key, key.length)
    }

    // Keep the literal valid reading first. When physically adjacent keys
    // produce another valid reading, expose a cheap whole-word correction
    // as an alternative rather than silently replacing user input.
    private fun nearbyChoices(key: String, lookupExact: (String) -> List<String>): List<Choice> {
        if (!enableCorrection || key.length !in 4..14 || key.none { it in "aeiouv" }) return emptyList()
        val variants = LinkedHashSet<String>()
        for (i in key.indices) {
            val near = adjacentKeys[key[i]].orEmpty()
            for (c in near) variants.add(key.substring(0, i) + c + key.substring(i + 1))
            if (i < key.lastIndex && key[i] != key[i + 1])
                variants.add(key.substring(0, i) + key[i + 1] + key[i] + key.substring(i + 2))
        }
        return variants.asSequence().takeWhile { !Thread.currentThread().isInterrupted }
            .flatMap { lookupExact(it).take(1).asSequence() }
            .distinct().sortedByDescending(frequency).take(3)
            .map { Choice(it, key.length) }.toList()
    }

    /** A sentence of individually valid syllables can still contain a key slip.
     * Recover a neighboring-key alternative across two known multi-character
     * words, without promoting it above the best unchanged decoding. */
    private fun nearbyCompoundChoices(
        key: String,
        exact: (String) -> List<String>,
        weight: (String) -> Int
    ): List<Choice> {
        if (!enableCorrection || key.length !in 8..20) return emptyList()
        data class Repair(val text: String, val score: Int)
        val results = ArrayList<Repair>()
        fun offer(fixed: String, intact: List<String>, fixedFirst: Boolean) {
            if (intact.isEmpty()) return
            for (i in fixed.indices) {
                if (Thread.currentThread().isInterrupted) return
                for (near in adjacentKeys[fixed[i]].orEmpty()) {
                    val variant = fixed.replaceRange(i, i + 1, near.toString())
                    val matches = exact(variant).take(3).filter { it.length > 1 }
                    for ((aRank, changed) in matches.withIndex()) {
                        for ((bRank, unchanged) in intact.withIndex()) {
                            val text = if (fixedFirst) changed + unchanged else unchanged + changed
                            results.add(Repair(text, weight(changed) + weight(unchanged) +
                                weight(text) * 2 - (aRank + bRank) * 9))
                        }
                    }
                }
            }
        }
        for (split in 4..key.length - 4) {
            if (Thread.currentThread().isInterrupted) return emptyList()
            val left = key.substring(0, split)
            val right = key.substring(split)
            val fixedRight = exact(right).take(3).filter { it.length > 1 }
            val fixedLeft = exact(left).take(3).filter { it.length > 1 }
            offer(left, fixedRight, true)
            offer(right, fixedLeft, false)
        }
        return results.sortedByDescending { it.score }.distinctBy { it.text }.take(3)
            .map { Choice(it.text, key.length) }
    }

    private fun repairSentence(key: String, lookupExact: (String) -> List<String>): List<Choice> {
        data class Piece(val text: String, val score: Int)
        val n = key.length
        val left = arrayOfNulls<Piece>(n + 1)
        val right = arrayOfNulls<Piece>(n + 1)
        left[0] = Piece("", 0)
        right[n] = Piece("", 0)
        fun valid(k: String): Boolean = k.length > 1 || k in listOf("a", "o", "e")
        for (i in 0 until n) {
            if (Thread.currentThread().isInterrupted) return emptyList()
            val base = left[i] ?: continue
            for (j in i + 1..minOf(n, i + 16)) {
                val k = key.substring(i, j)
                if (!valid(k)) continue
                for ((rank, word) in lookupExact(k).take(2).withIndex()) {
                    val p = Piece(base.text + word, base.score + frequency(word) - rank * 8 - 18)
                    if (p.score > (left[j]?.score ?: Int.MIN_VALUE)) left[j] = p
                }
            }
        }
        for (j in n downTo 1) {
            if (Thread.currentThread().isInterrupted) return emptyList()
            val base = right[j] ?: continue
            for (i in maxOf(0, j - 16) until j) {
                val k = key.substring(i, j)
                if (!valid(k)) continue
                for ((rank, word) in lookupExact(k).take(2).withIndex()) {
                    val p = Piece(word + base.text, base.score + frequency(word) - rank * 8 - 18)
                    if (p.score > (right[i]?.score ?: Int.MIN_VALUE)) right[i] = p
                }
            }
        }
        val windows = ArrayList<Triple<Int, Int, Int>>()
        for (i in 0 until n) {
            val a = left[i] ?: continue
            for (j in i + 3..minOf(n, i + 8)) {
                val b = right[j] ?: continue
                val k = key.substring(i, j)
                if ((i == 0 && j == n) || lookupExact(k).isNotEmpty()) continue
                windows.add(Triple(i, j, a.score + b.score + (n - j + i) * 5))
            }
        }
        val results = ArrayList<Piece>()
        for ((i, j, _) in windows.sortedByDescending { it.third }.take(10)) {
            if (Thread.currentThread().isInterrupted) return emptyList()
            val a = left[i] ?: continue
            val b = right[j] ?: continue
            for ((rank, fixed) in corrections(key.substring(i, j), lookupExact).take(3).withIndex()) {
                val text = a.text + fixed.text + b.text
                results.add(Piece(text, a.score + b.score + frequency(fixed.text) - rank * 12 - 18))
            }
        }
        return results.sortedByDescending { it.score }.distinctBy { it.text }.take(5)
            .map { Choice(it.text, n) }
    }

    private fun corrections(key: String, lookupExact: (String) -> List<String>): List<Choice> {
        data class Correction(val word: String, val score: Int)
        val variants = LinkedHashMap<String, Int>()
        fun offer(s: String, cost: Int) {
            if (s.length < 2 || s == key) return
            variants[s] = minOf(variants[s] ?: Int.MAX_VALUE, cost)
        }
        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        val points = HashMap<Char, Pair<Int, Int>>()
        rows.forEachIndexed { y, row -> row.forEachIndexed { x, c -> points[c] = (x * 2 + y) to y } }
        // Common pronunciation confusions; remain optional candidates.
        for ((a,b) in listOf("zh" to "z", "ch" to "c", "sh" to "s",
            "ang" to "an", "eng" to "en", "ing" to "in", "n" to "l")) {
            for ((from,to) in listOf(a to b, b to a)) {
                var pos = key.indexOf(from)
                while (pos >= 0) {
                    offer(key.replaceRange(pos, pos + from.length, to), 4)
                    pos = key.indexOf(from, pos + 1)
                }
            }
        }
        for (i in key.indices) {
            offer(key.removeRange(i, i + 1), if (i == key.lastIndex) 1 else 3)
            if (i < key.lastIndex && key[i] != key[i + 1]) {
                offer(key.substring(0, i) + key[i + 1] + key[i] + key.substring(i + 2), 2)
            }
            val point = points[key[i]] ?: continue
            for ((letter, other) in points) {
                if (letter != key[i] && kotlin.math.abs(point.first - other.first) <= 2 &&
                    kotlin.math.abs(point.second - other.second) <= 1) {
                    offer(key.substring(0, i) + letter + key.substring(i + 1), 5)
                }
            }
        }
        // Missing final or medial letter; use an actual full dictionary key only.
        for (i in 0..key.length) for (letter in 'a'..'z') {
            if (Thread.currentThread().isInterrupted) return emptyList()
            offer(key.substring(0, i) + letter + key.substring(i), 6)
        }
        return variants.entries.asSequence().takeWhile { !Thread.currentThread().isInterrupted }.flatMap { (variant, cost) ->
            lookupExact(variant).take(3).mapIndexed { rank, word ->
                Correction(word, 80 - cost * 13 - rank * 8 + frequency(word))
            }
        }.sortedByDescending { it.score }.distinctBy { it.word }
            .take(8).map { Choice(it.word, key.length) }.toList()
    }

    companion object {
        private val adjacentKeys: Map<Char, List<Char>> = buildMap {
            val points = HashMap<Char, Pair<Int, Int>>()
            listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { y, row ->
                row.forEachIndexed { x, c -> points[c] = (x * 2 + y) to y }
            }
            for ((key, here) in points) put(key, points.filter { (other, there) ->
                key != other && kotlin.math.abs(here.first - there.first) <= 2 &&
                    kotlin.math.abs(here.second - there.second) <= 1
            }.keys.sorted())
        }
        fun lookupKeys(raw: String): Set<String> {
            val key = raw.lowercase(Locale.ROOT).take(80)
            return buildSet {
                for (start in key.indices) for (end in (start + 1)..minOf(key.length, start + 20)) {
                    add(key.substring(start, end))
                }
            }
        }
    }
}
