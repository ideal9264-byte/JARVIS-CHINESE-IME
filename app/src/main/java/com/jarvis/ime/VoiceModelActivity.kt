package com.jarvis.ime

import android.app.Activity
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.util.concurrent.Executors

class VoiceModelActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private var paused = false
    private var running = false
    private lateinit var status: TextView
    private lateinit var bar: ProgressBar
    private lateinit var button: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        root.addView(TextView(this).apply { text = "SenseVoice 离线中文 / 粤语"; textSize = 23f })
        root.addView(TextView(this).apply {
            text = "首次下载约 230 MB（实际以模型大小为准）。建议使用 Wi-Fi。每 8 MiB 校验并保存，暂停或断网后可以继续。模型安装完成后，录音和识别均在本地处理。"
            textSize = 15f
        })
        status = TextView(this)
        root.addView(status)
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 100 }
        root.addView(bar, LinearLayout.LayoutParams(-1, -2))
        button = Button(this).apply {
            isAllCaps = false
            setOnClickListener {
                if (running) { paused = true; isEnabled = false; status.text = "正在暂停…" }
                else startDownload()
            }
        }
        root.addView(button)
        root.addView(Button(this).apply { text = "返回"; setOnClickListener { finish() } })
        setContentView(root)
        refresh()
    }
    private fun refresh() {
        val ready = DialectModelStore.ready(this)
        status.text = if (ready) "已安装，无需重新下载" else "尚未安装，点击开始或继续下载"
        bar.progress = if (ready) 100 else bar.progress
        button.text = if (ready) "模型已就绪" else "开始 / 继续下载"
        button.isEnabled = !ready
    }
    private fun startDownload() {
        if (running || DialectModelStore.ready(this)) return
        running = true
        paused = false
        button.text = "暂停下载"
        status.text = "正在检查已下载的分片…"
        worker.execute {
            var error: String? = null
            try {
                DialectModelStore.download(applicationContext, { paused }) { pct, message ->
                    runOnUiThread {
                        if (!isDestroyed) { bar.progress = pct; status.text = "$pct% · $message" }
                    }
                }
            } catch (e: Exception) { error = if (paused) "已暂停，下次继续" else "下载中断：" + (e.message ?: "请重试") }
            runOnUiThread {
                if (!isDestroyed) {
                    running = false
                    refresh()
                    error?.let { status.text = it }
                }
            }
        }
    }
    override fun onStop() {
        paused = true
        super.onStop()
    }
    override fun onDestroy() {
        paused = true
        worker.shutdown()
        super.onDestroy()
    }
}
