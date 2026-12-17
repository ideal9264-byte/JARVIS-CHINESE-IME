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
        val keys = rawKeys.filter { it.length in 2..16 }.distinct().take(300)
        if (keys.isEmpty()) return emptyMap()
        val placeholders = List(keys.size) { "?" }.joinToString(",")
        val found = linkedMapOf<String, MutableList<String>>()
        readableDatabase.rawQuery(
            "SELECT word,pinyin FROM entries WHERE pinyin IN ($placeholders) " +
                "AND length(word) <= 6 ORDER BY " +
                "CASE WHEN source='user' THEN 0 ELSE 1 END, frequency DESC, length(word) ASC LIMIT 1200",
            keys.toTypedArray()
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val word = cursor.getString(0)
                val pinyin = cursor.getString(1)
                val words = found.getOrPut(pinyin) { mutableListOf() }
                if (words.size < 4 && word !in words) words += word
            }
        }
        return found
    }

    fun importBundledDictionary() {
        val db = writableDatabase
        if (db.rawQuery("SELECT COUNT(*) FROM entries WHERE source='bundled'", null).use { it.moveToFirst() && it.getInt(0) > 0 }) return
        app.assets.open("phrase_pinyin.txt").bufferedReader(Charsets.UTF_8).useLines { lines ->
            db.beginTransaction()
            try {
                lines.forEach { raw ->
                    val parsed = parseLine(raw) ?: return@forEach
                    val values = ContentValues().apply {
                        put("word", parsed.first)
                        put("pinyin", parsed.second)
                        put("frequency", parsed.third)
                        put("source", "bundled")
                    }
                    db.insertWithOnConflict("entries", null, values, SQLiteDatabase.CONFLICT_IGNORE)
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        }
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
        fun normalizePinyin(value: String): String {
            val lower = value.lowercase(Locale.ROOT)
            val decomposed = Normalizer.normalize(lower, Normalizer.Form.NFD)
            val plain = buildString {
                decomposed.forEach { ch ->
                    val type = Character.getType(ch)
                    if (type != Character.NON_SPACING_MARK.toInt() && ch.isLetter()) append(ch)
                }
            }
            return plain.replace("ü", "v").replace("u:", "v").replace(" ", "")
        }
    }
}
