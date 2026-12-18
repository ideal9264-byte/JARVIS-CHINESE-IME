package com.jarvis.ime

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val ink = Color.rgb(24, 39, 69)
    private val gray = Color.rgb(81, 99, 126)
    private val blue = Color.rgb(35, 87, 204)
    private val paper = Color.rgb(242, 246, 252)
    private val manager by lazy { getSystemService(InputMethodManager::class.java)!! }
    private val ime by lazy { ComponentName(this, JarvisImeService::class.java) }
    private lateinit var status: TextView
    private lateinit var enable: TextView
    private lateinit var select: TextView
    private lateinit var root: LinearLayout
    private fun dp(n: Int) = (n * resources.displayMetrics.density + .5f).toInt()
    private fun surface(color: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(16).toFloat()
    }
    private fun label(value: String, size: Int, tone: Int, bold: Boolean = false) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(tone)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }
    private fun <T : View> add(view: T, margin: Int = 0): T {
        root.addView(view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(margin) })
        return view
    }
    private fun action(value: String, primary: Boolean = false, block: () -> Unit) =
        add(label(value, 16, if (primary) Color.WHITE else ink, primary).apply {
            background = RippleDrawable(ColorStateList.valueOf(0x226591db),
                surface(if (primary) blue else Color.WHITE), null)
            gravity = if (primary) Gravity.CENTER else Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(15), dp(18), dp(15))
            isFocusable = true
            setOnClickListener { block() }
            accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = "android.widget.Button"
                }
            }
        }, 9)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val scroll = ScrollView(this).apply {
            setBackgroundColor(paper)
            isFillViewport = true
            clipToPadding = false
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, insets.systemWindowInsetTop, 0, insets.systemWindowInsetBottom)
                insets
            }
        }
        root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(21), dp(24), dp(21), dp(32))
            isFocusableInTouchMode = true
        }
        scroll.addView(root)
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty().substringBefore('-')
        add(label("JARVIS    /    $version", 13, blue, true))
        add(label(if (packageName.endsWith(".preview")) "中文输入法预览版" else "中文输入法", 27, ink, true), 4)
        status = add(label("", 15, gray), 8)
        enable = action("在系统中启用", true) {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        select = action("选择输入法") { manager.showInputMethodPicker() }

        add(label("试打区", 15, gray, true), 24)
        val trial = add(EditText(this).apply {
            background = surface(Color.WHITE)
            setTextColor(ink)
            setHintTextColor(gray)
            textSize = 18f
            gravity = Gravity.TOP or Gravity.START
            isSaveEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            minLines = 2
            maxLines = 4
            hint = "点这里，试试输入 nihao"
            setPadding(dp(16), dp(15), dp(16), dp(15))
        }, 9)
        trial.setOnClickListener { manager.showSoftInput(trial, InputMethodManager.SHOW_IMPLICIT) }
        val clear = add(label("清空试打内容", 14, blue).apply {
            setPadding(dp(2), dp(10), dp(2), dp(10))
            gravity = Gravity.END
            isFocusable = true
            setOnClickListener { trial.text.clear() }
        })
        clear.minimumHeight = dp(44)
        add(label("本机功能", 15, gray, true), 10)
        action("导入和管理词库") { startActivity(Intent(this, LexiconActivity::class.java)) }
        action("下载离线语音模型") { startActivity(Intent(this, VoiceModelActivity::class.java)) }
        action("语音与隐私说明") { startActivity(Intent(this, VoiceInfoActivity::class.java)) }
        add(label("拼音和笔画可直接离线使用。语音模型按需下载，长按空格开始听写。", 13, gray), 16)
        setContentView(scroll)
        root.requestFocus()
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && ::status.isInitialized) refreshState()
    }

    private fun refreshState() {
        val enabled = manager.enabledInputMethodList.any { it.component == ime }
        val chosen = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.let { ComponentName.unflattenFromString(it) } == ime
        val name = applicationInfo.loadLabel(packageManager).toString()
        status.text = when {
            chosen -> "已选用 $name"
            enabled -> "已启用，请在输入法列表里选择 $name"
            else -> "请先在系统设置里开启 $name"
        }
        enable.visibility = if (enabled || chosen) View.GONE else View.VISIBLE
        select.text = if (chosen) "切换输入法" else "选择输入法"
    }
}
