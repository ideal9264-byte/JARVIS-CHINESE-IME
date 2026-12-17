package com.jarvis.ime

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

class LexiconActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var status: TextView
    private lateinit var lexicon: LocalLexicon

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lexicon = LocalLexicon(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.TOP
            setPadding(24, 32, 24, 24)
            setBackgroundColor(0xFFF4F5F9.toInt())
        }
        root.addView(TextView(this).apply {
            text = "JARVIS 本地词库"
            textSize = 24f
            setTextColor(0xFF20243A.toInt())
        })
        root.addView(TextView(this).apply {
            text = "词库只保存在本机。导入文件由你主动选择，内容不会上传。支持“词语: 拼音”格式、TSV 格式。"
            textSize = 14f
            setPadding(0, 12, 0, 16)
        })
        status = TextView(this).apply { text = "正在读取本地词库…"; textSize = 15f }
        root.addView(status)
        root.addView(actionButton("导入词库文件") {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            startActivityForResult(intent, REQUEST_IMPORT)
        })
        root.addView(actionButton("刷新词库统计") { refreshCount() })
        root.addView(actionButton("返回") { finish() })
        setContentView(root)
        worker.execute {
            runCatching { lexicon.importBundledDictionary() }
            runOnUiThread { refreshCount() }
        }
    }

    @Deprecated("Use Activity Result API in a future cleanup")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK) {
            val uri: Uri = data?.data ?: return
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            status.text = "正在本地导入…"
            worker.execute {
                val imported = runCatching { lexicon.importUri(uri) }.getOrDefault(0)
                runOnUiThread {
                    Toast.makeText(this, "导入完成：$imported 条词条", Toast.LENGTH_LONG).show()
                    refreshCount()
                }
            }
        }
    }

    private fun refreshCount() {
        worker.execute {
            val count = lexicon.entryCount()
            runOnUiThread { status.text = "本地词条：$count 条" }
        }
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 10 }
    }

    override fun onDestroy() {
        worker.shutdown()
        lexicon.close()
        super.onDestroy()
    }

    companion object { private const val REQUEST_IMPORT = 4102 }
}
