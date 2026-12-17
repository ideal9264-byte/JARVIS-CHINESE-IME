package com.jarvis.ime

import android.inputmethodservice.InputMethodService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class JarvisImeService : InputMethodService() {
    private var composing = ""
    private lateinit var candidate: TextView\n    private lateinit var candidateRow: LinearLayout\n    private lateinit var lexicon: LocalLexicon\n    private val lexiconWorker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var receiverRegistered = false
    private val voiceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val spoken = intent?.getStringExtra(VoiceInputActivity.EXTRA_TEXT) ?: return
            currentInputConnection?.commitText(spoken, 1)
            composing = ""
            if (::candidate.isInitialized) candidate.text = "JARVIS · 中文"
        }
    }

    override fun onCreateInputView(): View {
        if (!receiverRegistered) {
            val filter = IntentFilter(VoiceInputActivity.ACTION_VOICE_TEXT)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(voiceReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(voiceReceiver, filter)
            }
            receiverRegistered = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 6, 4, 8)
            setBackgroundColor(Color.rgb(238, 240, 246))
        }

        val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        candidate = TextView(this).apply {
            text = "JARVIS  ·  中文"
            textSize = 15f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 4, 10, 4)
        }
        top.addView(candidate, LinearLayout.LayoutParams(0, 42, 1f))
        top.addView(key("语音") { launchVoiceInput() }, LinearLayout.LayoutParams(0, 42, 1f))
        top.addView(key("AI") { launchVoiceInfo() }, LinearLayout.LayoutParams(0, 42, 1f))
        root.addView(top)

        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        rows.forEachIndexed { index, letters ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            if (index == 2) row.addView(key("?123") {}, LinearLayout.LayoutParams(0, 48, 1.2f))
            letters.forEach { ch ->
                row.addView(key(ch.toString()) { typeCharacter(ch) },
                    LinearLayout.LayoutParams(0, 48, 1f).apply {
                        setMargins(2, 3, 2, 3)
                    })
            }
            if (index == 2) {
                row.addView(key("⌫") { deleteCharacter() }, LinearLayout.LayoutParams(0, 48, 1.2f))
            }
            root.addView(row)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottom.addView(key("中/英") { composing = ""; candidate.text = "JARVIS · 中文/英文" },
            LinearLayout.LayoutParams(0, 48, 1.1f))
        bottom.addView(key("，") { commitText("，") }, LinearLayout.LayoutParams(0, 48, 0.8f))
        bottom.addView(key("空格") { currentInputConnection?.commitText(" ", 1) },
            LinearLayout.LayoutParams(0, 48, 2.2f))
        bottom.addView(key("回车") { currentInputConnection?.sendKeyEvent(
            android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.KEYCODE_ENTER)
        ) }, LinearLayout.LayoutParams(0, 48, 1.1f))
        root.addView(bottom)
        return root
    }

    private fun key(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        textSize = 14f
        isAllCaps = false
        setTextColor(Color.rgb(35, 39, 54))
        setBackgroundColor(Color.WHITE)
        typeface = Typeface.DEFAULT
        setOnClickListener { action() }
        minimumHeight = 0
        minHeight = 0
        minWidth = 0
        setPadding(0, 0, 0, 0)
    }

    private fun typeCharacter(ch: Char) {
        composing += ch
        candidate.text = composing
        currentInputConnection?.setComposingText(composing, 1)
    }

    private fun deleteCharacter() {
        if (composing.isNotEmpty()) {
            composing = composing.dropLast(1)
            currentInputConnection?.setComposingText(composing, 1)
            candidate.text = composing.ifEmpty { "JARVIS · 中文" }\n            refreshCandidates()
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun commitText(value: String) {
        currentInputConnection?.commitText(value, 1)
        composing = ""
        candidate.text = "JARVIS · 中文"
    }

    private fun launchVoiceInput() {
        val intent = android.content.Intent(this, VoiceInputActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(intent)
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            unregisterReceiver(voiceReceiver)
            receiverRegistered = false
        }
        super.onDestroy()
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        composing = ""
    }
}
