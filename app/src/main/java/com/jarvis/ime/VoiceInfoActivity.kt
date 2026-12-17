package com.jarvis.ime

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class VoiceInfoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(24, 24, 24, 24)
        }
        root.addView(TextView(this).apply {
            textSize = 23f
            text = "语音功能"
        })
        root.addView(TextView(this).apply {
            textSize = 16f
            text = "\n普通语音输入：Whisper 小型多语言模型，需首次单独下载。下载后在键盘工具栏直接录音，结束后本地识别并输入。\n\n模型分片校验、支持暂停继续，更新输入法无需重复下载。\n\n隐私：语音不上传，录音仅在明确操作期间进行。\n\nAI 直接对话尚未接入。"
        })
        setContentView(root)
    }
}
