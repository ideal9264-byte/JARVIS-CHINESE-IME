package com.jarvis.ime

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import java.text.Normalizer
import java.util.Locale

data class LexiconCandidate(val word: String, val pinyin: String, val frequency: Int)

class LocalLexicon(context: Context) : SQLiteOpenHelper(context, "jarvis_lexicon.db", null, 1) {
    private val app = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE entries(word TEXT NOT NULL, pinyin TEXT NOT NULL, frequency INTEGER NOT NULL DEFAULT 1, source TEXT NOT NULL, PRIMARY KEY(word,pinyin))")
        db.execSQL("CREATE INDEX idx_entries_pinyin ON entries(pinyin)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun importUri(uri: Uri): Int {
        val db = writableDatabase
        var count = 0
        app.contentResolver.openInputStream(uri)?.use { stream ->
            BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).useLines { lines ->
                db.beginTransaction()
                try {
                    lines.forEach { raw ->
                        val parsed = parseLine(raw) ?: return@forEach
                        val values = ContentValues().apply {
                            put("word", parsed.first)
                            put("pinyin", parsed.second)
                            put("frequency", parsed.third)
                            put("source", "user")
                        }
                        if (db.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_REPLACE) != -1L) count++
                    }
                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
                if (count > 0) changes.incrementAndGet()
            }
        }
        return count
    }

    fun search(rawPinyin: String, limit: Int = 8): List<LexiconCandidate> {
        val key = normalizePinyin(rawPinyin)
        if (key.isBlank()) return emptyList()
        val result = mutableListOf<LexiconCandidate>()
        readableDatabase.rawQuery(
            "SELECT word,pinyin,frequency FROM entries WHERE pinyin = ? OR pinyin LIKE ? ORDER BY CASE WHEN pinyin = ? THEN 0 ELSE 1 END, CASE WHEN length(word) = 1 THEN 0 ELSE 1 END, frequency DESC, length(word) ASC LIMIT ?",
            arrayOf(key, "$key%", key, limit.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) result += LexiconCandidate(cursor.getString(0), cursor.getString(1), cursor.getInt(2))
        }
        return result
    }


    /** Query many exact pinyin segments at once; never offer unrelated prefix phrases. */
    fun lookupExactKeys(rawKeys: Set<String>): Map<String, List<String>> {
        val keys = rawKeys.filter { it.length in 1..24 }.distinct().take(300)
        if (keys.isEmpty()) return emptyMap()
        val placeholders = List(keys.size) { "?" }.joinToString(",")
        val found = linkedMapOf<String, MutableList<String>>()
        readableDatabase.rawQuery(
            "SELECT word,pinyin FROM entries WHERE pinyin IN ($placeholders) " +
                "AND source = 'user' AND length(word) <= 12 ORDER BY " +
                "CASE WHEN source='user' THEN 0 ELSE 1 END, frequency DESC, length(word) ASC LIMIT 1200",
            keys.toTypedArray()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val word = cursor.getString(0)
                val pinyin = cursor.getString(1)
                val words = found.getOrPut(pinyin) { mutableListOf() }
                if (words.size < 16 && word !in words) words += word
            }
        }
        return found
    }

    fun importBundledDictionary() {
        val db = writableDatabase
        val hasPhrases = db.rawQuery("SELECT 1 FROM entries WHERE source='bundled' LIMIT 1", null)
            .use { it.moveToFirst() }
        val hasSingles = db.rawQuery("SELECT 1 FROM entries WHERE source='derived' LIMIT 1", null)
            .use { it.moveToFirst() }
        if (hasPhrases && hasSingles) return
        val derived = HashMap<Pair<String, String>, Int>()
        app.assets.open("phrase_pinyin.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
            db.beginTransaction()
            try {
                lines.forEach { raw ->
                    val parsed = parseLine(raw) ?: return@forEach
                    if (!hasPhrases) {
                        val values = ContentValues().apply {
                            put("word", parsed.first)
                            put("pinyin", parsed.second)
                            put("frequency", parsed.third)
                            put("source", "bundled")
                        }
                        db.insertWithOnConflict(
                            "entries", null, values, SQLiteDatabase.CONFLICT_IGNORE
                        )
                    }
                    if (!hasSingles) {
                        val syllables = raw.substringAfter(':', "")
                            .trim().split(Regex("\\s+")).map { normalizePinyin(it) }
                        val word = parsed.first
                        if (syllables.size == word.length && word.length in 2..12 &&
                            word.all { it in '\u3400'..'\u9fff' }) {
                            word.forEachIndexed { index, character ->
                                val reading = syllables[index]
                                if (reading.isNotEmpty()) {
                                    val pair = character.toString() to reading
                                    derived[pair] = (derived[pair] ?: 0) + 1
                                }
                            }
                        }
                    }
                }
                if (!hasSingles) {
                    derived.forEach { (pair, weight) ->
                        val values = ContentValues().apply {
                            put("word", pair.first)
                            put("pinyin", pair.second)
                            put("frequency", weight)
                            put("source", "derived")
                        }
                        db.insertWithOnConflict(
                            "entries", null, values, SQLiteDatabase.CONFLICT_IGNORE
                        )
                    }
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
    }

    fun userEntries(): Map<String, List<String>> {
        val found = HashMap<String, MutableList<String>>()
        readableDatabase.rawQuery(
            "SELECT pinyin,word FROM entries WHERE source='user' ORDER BY frequency DESC LIMIT 100000", null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val list = found.getOrPut(cursor.getString(0)) { ArrayList() }
                if (list.size < 24) list.add(cursor.getString(1))
            }
        }
        return found
    }

    fun entryCount(): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM entries", null).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun parseLine(raw: String): Triple<String, String, Int>? {
        val line = raw.substringBefore('#').trim()
        if (line.isEmpty()) return null
        val colon = line.indexOf(':')
        val fields = if (colon >= 0) listOf(line.substring(0, colon).trim(), line.substring(colon + 1).trim()) else line.split('\t')
        if (fields.size < 2) return null
        val word = fields[0].trim()
        val pinyin = normalizePinyin(fields[1])
        if (word.isEmpty() || pinyin.isEmpty() || word.length > 16) return null
        val frequency = fields.getOrNull(2)?.trim()?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        return Triple(word, pinyin, frequency)
    }

    companion object {
        // The IME and import activity run in the same app process.
        private val changes = java.util.concurrent.atomic.AtomicLong()
        val userRevision: Long get() = changes.get()
        fun normalizePinyin(value: String): String {
            val lower = value.lowercase(Locale.ROOT).replace("u:", "v").replace("ü", "v")
            val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
            val plain = buildString {
                decomposed.forEach { ch ->
                    val type = Character.getType(ch)
                    if (type != Character.NON_SPACING_MARK.toInt() && ch in 'a'..'z') append(ch)
                }
            }
            return plain.replace("ü", "v").replace("u:", "v").replace(" ", "")
        }
    }
}
