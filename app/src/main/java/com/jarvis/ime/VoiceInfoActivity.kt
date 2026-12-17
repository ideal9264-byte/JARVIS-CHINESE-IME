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
            text = "\n普通语音输入：内置 Vosk 普通话离线识别模型，无需系统语音服务或网络。支持实时文字预览、停止录音和确认输入。\n\n隐私：仅在语音界面录音，不保存录音，不上传音频；密码等隐私输入框禁用录音。\n\nAI 直接对话：尚未接入 AI 推理服务，不属于本次已实现功能。\n\n提示：首次初始化模型可能较慢，识别准确率以实际设备测试为准。"
        })
        setContentView(root)
    }
}
