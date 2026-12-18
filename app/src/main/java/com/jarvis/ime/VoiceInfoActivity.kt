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
            text = "\n首次使用请下载 SenseVoice 普通话与粤语模型。长按空格开始听写，点“结束”后在本机识别并输入。\n\n下载支持暂停和续传。预览版与旧版的模型及词库分开保存。\n\n录音只在你主动开始听写时进行。语音在本机处理，密码框中停用听写。\n\nAI 直接对话尚未接入。"
        })
        setContentView(root)
    }
}
