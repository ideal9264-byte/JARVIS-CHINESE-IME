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
            text = "\n普通语音输入：通过系统语音识别把说话内容转换成文字，再插入当前输入框。\n\nAI 直接对话：用户说话后由 AI 理解并回答，支持语音播报。此模式需要后续接入受保护的云端服务，目前尚未连接。\n\n隐私：首版键盘不保存、不上传键入内容。"
        })
        setContentView(root)
    }
}
