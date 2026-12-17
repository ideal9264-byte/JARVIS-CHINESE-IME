package com.jarvis.ime

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 48, 28, 28)
            setBackgroundColor(0xFFF4F5F9.toInt())
        }
        root.addView(TextView(this).apply {
            text = "JARVIS 中文输入法"
            textSize = 26f
            setTextColor(0xFF20243A.toInt())
        })
        root.addView(TextView(this).apply {
            text = "中文输入 · 离线 Whisper 语音"
            textSize = 16f
            setPadding(0, 12, 0, 28)
        })
        root.addView(actionButton("1. 启用 JARVIS 输入法") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(actionButton("2. 选择当前输入法") {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showInputMethodPicker()
        })
        root.addView(actionButton("词库管理 / 导入词库") {
            startActivity(Intent(this, LexiconActivity::class.java))
        })
        root.addView(actionButton("下载 / 继续下载离线语音模型") {
            startActivity(Intent(this, VoiceModelActivity::class.java))
        })
        root.addView(actionButton("语音与 AI 功能说明") {
            startActivity(Intent(this, VoiceInfoActivity::class.java))
        })
        root.addView(TextView(this).apply {
            text = "首次使用：请在系统设置中启用并选择 JARVIS 中文输入法。打字不需要下载语音模型；需要语音时请点击上方下载按钮。模型安装后，后续覆盖更新无需再次下载。"
            textSize = 14f
            setTextColor(0xFF626779.toInt())
            setPadding(0, 24, 0, 0)
        })
        setContentView(root)
    }

    private fun actionButton(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { action() }
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 }
    }
}
