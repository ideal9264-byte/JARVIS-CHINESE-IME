package com.jarvis.ime

import android.content.Context
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Model downloads are user-initiated. Verified 8 MiB parts survive a retry or app update. */
object DialectModelStore {
    private const val BASE = "https://github.com/ideal9264-byte/JARVIS-CHINESE-IME/releases/download/sensevoice-yue-v1/"
    private const val PART_BYTES = 8L * 1024 * 1024
    private val names = listOf("model.int8.onnx", "tokens.txt")
    private val shaPattern = Regex("[0-9a-f]{64}")
    private data class Part(val name: String, val size: Long, val sha: String)
    private data class Entry(val name: String, val size: Long, val sha: String, val parts: List<Part>)

    private fun dir(context: Context) = File(context.noBackupFilesDir, "sensevoice-yue-v1").apply { mkdirs() }
    fun file(context: Context, name: String): File {
        require(name in names)
        return File(dir(context), name)
    }

    fun ready(context: Context): Boolean = runCatching {
        val marker = File(dir(context), "ready")
        if (!marker.isFile || marker.length() > 65536) return false
        val entries = parse(marker.readText())
        entries.all { file(context, it.name).let { f -> f.isFile && f.length() == it.size } }
    }.getOrDefault(false)

    private fun parse(raw: String): List<Entry> {
        val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.size <= 200)
        val rows = lines.map { it.split(Regex("\\s+")) }
        val entries = names.map { name ->
            val row = rows.single { it.size == 4 && it[0] == "FILE" && it[1] == name }
            val size = row[2].toLong()
            require(size in 1..600_000_000L && shaPattern.matches(row[3]))
            val count = ((size + PART_BYTES - 1) / PART_BYTES).toInt()
            val parts = (0 until count).map { i ->
                val partName = name + ".part-" + i.toString().padStart(3, '0')
                val part = rows.single { it.size == 4 && it[0] == "PART" && it[1] == partName }
                val length = part[2].toLong()
                require(length == minOf(PART_BYTES, size - i * PART_BYTES) && shaPattern.matches(part[3]))
                Part(partName, length, part[3])
            }
            Entry(name, size, row[3], parts)
        }
        require(entries.sumOf { it.size } in 200_000_000L..300_000_000L)
        require(rows.size == entries.size + entries.sumOf { it.parts.size })
        return entries
    }

    private fun hash(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val bytes = ByteArray(65536)
            while (true) {
                val n = stream.read(bytes)
                if (n < 0) break
                md.update(bytes, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun valid(file: File, size: Long, sha: String): Boolean =
        file.isFile && file.length() == size && hash(file) == sha

    private fun request(name: String, limit: Long, cancel: () -> Boolean, output: () -> java.io.OutputStream) =
        withModelTransportRetry(cancel) {
            val conn = URL(BASE + name).openConnection() as HttpURLConnection
            conn.connectTimeout = 15000
            conn.readTimeout = 25000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("Accept-Encoding", "identity")
            try {
                val status = conn.responseCode
                if (conn.url.protocol != "https") throw IOException("不安全的模型下载地址")
                if (status == 408 || status == 429 || status in 500..504) throw RetryableModelHttpException(status)
                if (status != 200) throw IOException("服务器响应 $status")
                output().use { sink ->
                    conn.inputStream.buffered().use { stream ->
                        val buf = ByteArray(65536)
                        var total = 0L
                        while (true) {
                            if (cancel()) throw InterruptedException("已暂停")
                            val count = stream.read(buf)
                            if (count < 0) break
                            total += count
                            if (total > limit) throw IOException("下载内容超过预期大小")
                            sink.write(buf, 0, count)
                        }
                    }
                }
            } finally { conn.disconnect() }
        }

    @Synchronized
    fun download(context: Context, cancelled: () -> Boolean, progress: (Int, String) -> Unit) {
        if (ready(context)) { progress(100, "语音模型已安装"); return }
        fun checkCancelled() { if (cancelled()) throw InterruptedException("已暂停，可继续") }
        val root = dir(context)
        checkCancelled()
        val manifestBytes = java.io.ByteArrayOutputStream()
        request("manifest.txt", 65536, cancelled) { manifestBytes.apply { reset() } }
        val manifest = manifestBytes.toString("UTF-8")
        val entries = parse(manifest)
        val total = entries.sumOf { it.size }
        var completed = 0L
        fun report(message: String) { progress((completed * 100 / total).toInt().coerceIn(0, 99), message) }

        for (entry in entries) {
            checkCancelled()
            val dest = file(context, entry.name)
            if (valid(dest, entry.size, entry.sha)) {
                completed += entry.size
                report("已验证本地模型")
                continue
            }
            dest.delete()
            for (part in entry.parts) {
                checkCancelled()
                val local = File(root, part.name)
                if (!valid(local, part.size, part.sha)) {
                    local.delete()
                    val tmp = File(root, part.name + ".tmp")
                    try {
                        request(part.name, part.size, cancelled) { tmp.outputStream().buffered() }
                        if (!valid(tmp, part.size, part.sha)) throw IOException("文件校验失败，请重试")
                        if (!tmp.renameTo(local)) throw IOException("保存下载分片失败")
                    } finally { tmp.delete() }
                }
                completed += part.size
                report("正在下载离线模型（已保留完成分片）")
            }
            checkCancelled()
            val assembled = File(root, entry.name + ".assembling")
            try {
                assembled.outputStream().buffered().use { out ->
                    for (part in entry.parts) {
                        checkCancelled()
                        File(root, part.name).inputStream().buffered().use { it.copyTo(out) }
                    }
                }
                if (!valid(assembled, entry.size, entry.sha)) throw IOException("模型校验失败")
                if (!assembled.renameTo(dest)) throw IOException("模型保存失败")
                for (part in entry.parts) File(root, part.name).delete()
            } finally { assembled.delete() }
        }
        checkCancelled()
        val marker = File(root, "ready")
        val tmpMarker = File(root, "ready.tmp")
        tmpMarker.writeText(manifest)
        if (!tmpMarker.renameTo(marker)) throw IOException("无法保存模型状态")
        progress(100, "语音模型已安装，可离线使用")
    }
}
