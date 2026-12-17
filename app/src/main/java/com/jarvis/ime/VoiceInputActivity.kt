package com.jarvis.ime

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Explicit, foreground-only offline dictation. Audio stays on the device. */
class VoiceInputActivity : Activity(), RecognitionListener {
    companion object {
        const val ACTION_VOICE_TEXT = "com.jarvis.ime.ACTION_VOICE_TEXT"
        const val EXTRA_TEXT = "voice_text"
        private const val MIC_PERMISSION = 4102
    }
    private var model: Model? = null
    private var recognizer: Recognizer? = null
    private var speech: SpeechService? = null
    private var loading = false
    private var recording = false
    private var stopping = false
    private var disposed = false
    private var foreground = false
    private val confirmed = StringBuilder()
    private lateinit var status: TextView
    private lateinit var preview: EditText
    private lateinit var toggle: Button
    private lateinit var insert: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            val p = (24 * resources.displayMetrics.density).toInt()
            setPadding(p, p, p, p)
        }
        root.addView(TextView(this).apply {
            text = "JARVIS · 离线中文语音"; textSize = 22f
        })
        status = TextView(this).apply { text = "准备语音模型…"; textSize = 16f }
        root.addView(status)
        preview = EditText(this).apply {
            hint = "识别结果将在这里显示"; minLines = 3
            showSoftInputOnFocus = false
            isFocusable = false
        }
        root.addView(preview)
        toggle = Button(this).apply {
            text = "开始说话"; isEnabled = false
            setOnClickListener { if (recording) stopRecording() else begin() }
        }
        root.addView(toggle)
        insert = Button(this).apply {
            text = "确认输入"; isEnabled = false
            setOnClickListener {
                val value = preview.text.toString().trim()
                if (value.isNotBlank() && !recording && !stopping) {
                    sendBroadcast(Intent(ACTION_VOICE_TEXT).setPackage(packageName)
                        .putExtra("voice_session", intent.getStringExtra("voice_session"))
                        .putExtra(EXTRA_TEXT, value))
                    finish()
                }
            }
        }
        root.addView(insert)
        root.addView(Button(this).apply {
            text = "取消"; setOnClickListener { finish() }
        })
        root.addView(TextView(this).apply {
            text = "录音只在此界面进行，不保存音频，不上传服务器。"
            textSize = 13f
        })
        setContentView(root)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), MIC_PERMISSION)
        } else prepareModel()
    }

    override fun onStart() {
        super.onStart()
        foreground = true
    }

    override fun onStop() {
        foreground = false
        cancelRecording()
        super.onStop()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != MIC_PERMISSION) return
        if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) prepareModel()
        else {
            status.text = "未授权麦克风，请允许后重新打开语音输入"
            toggle.isEnabled = false
        }
    }

    private fun prepareModel() {
        if (loading || model != null) return
        loading = true
        status.text = "首次使用正在准备本地中文模型…"
        StorageService.unpack(this, "vosk-cn", "jarvis-voice-cn",
            { ready ->
                loading = false
                if (disposed || isFinishing) ready.close()
                else {
                    model = ready
                    status.text = "离线模型就绪，点击开始说话"
                    toggle.isEnabled = true
                }
            },
            { error ->
                loading = false
                if (!disposed) status.text = "离线模型初始化失败：" + (error.message ?: "未知错误")
            })
    }

    private fun begin() {
        if (!foreground || disposed || recording || stopping) return
        val activeModel = model ?: return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        confirmed.clear()
        preview.setText("")
        try {
            recognizer = Recognizer(activeModel, 16000f)
            speech = SpeechService(recognizer!!, 16000f)
            recording = true
            stopping = false
            insert.isEnabled = false
            status.text = "正在聆听（离线）"
            toggle.text = "结束说话"
            if (speech?.startListening(this) != true) throw IllegalStateException("麦克风启动失败")
        } catch (e: Exception) {
            cancelRecording()
            status.text = "无法开始录音：" + (e.message ?: "请检查麦克风权限")
        }
    }

    private fun stopRecording() {
        if (!recording) return
        recording = false
        stopping = true
        toggle.isEnabled = false
        status.text = "正在整理识别结果…"
        speech?.stop()
    }

    private fun cancelRecording() {
        recording = false
        stopping = false
        runCatching { speech?.cancel() }
        runCatching { speech?.shutdown() }
        speech = null
        runCatching { recognizer?.close() }
        recognizer = null
        if (::toggle.isInitialized && !disposed) {
            toggle.text = "重新说话"
            toggle.isEnabled = model != null
            insert.isEnabled = preview.text.isNotBlank()
        }
    }

    private fun extract(json: String?, field: String): String = runCatching {
        JSONObject(json.orEmpty()).optString(field).replace(Regex("\\s+"), "").trim()
    }.getOrDefault("")

    override fun onPartialResult(hypothesis: String?) {
        if (recording && !disposed) preview.setText(confirmed.toString() + extract(hypothesis, "partial"))
    }

    override fun onResult(hypothesis: String?) {
        if ((!recording && !stopping) || disposed) return
        confirmed.append(extract(hypothesis, "text"))
        preview.setText(confirmed.toString())
    }

    override fun onFinalResult(hypothesis: String?) {
        if ((!recording && !stopping) || disposed) return
        confirmed.append(extract(hypothesis, "text"))
        preview.setText(confirmed.toString())
        cancelRecording()
        status.text = if (confirmed.isNotBlank()) "识别结束，确认后输入" else "没有识别到文字，请重试"
    }

    override fun onError(exception: Exception?) {
        if (disposed || (!recording && !stopping)) return
        cancelRecording()
        status.text = "语音识别失败：" + (exception?.message ?: "请重试")
    }

    override fun onTimeout() {
        if (recording) stopRecording()
    }

    override fun onDestroy() {
        disposed = true
        cancelRecording()
        model?.close()
        model = null
        super.onDestroy()
    }
}
