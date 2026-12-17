package com.jarvis.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

class JarvisImeService : InputMethodService() {
    private var composing = ""
    private lateinit var candidate: TextView
    private lateinit var candidateRow: LinearLayout
    private lateinit var lexicon: LocalLexicon
    private val lexiconWorker = Executors.newSingleThreadExecutor()
    private var receiverRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val voiceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val spoken = intent?.getStringExtra(VoiceInputActivity.EXTRA_TEXT) ?: return
            currentInputConnection?.commitText(spoken, 1)
            composing = ""
            showDefaultCandidates()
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

        lexicon = LocalLexicon(this)
        lexiconWorker.execute {
            runCatching { lexicon.importBundledDictionary() }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(8))
            setBackgroundColor(Color.rgb(238, 240, 246))
            minimumHeight = dp(280)
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidate = TextView(this).apply {
            text = "JARVIS · 中文"
            textSize = 15f
            setTextColor(Color.DKGRAY)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(10, 4, 10, 4)
        }
        top.addView(candidate, LinearLayout.LayoutParams(0, dp(42), 1f))
        top.addView(key("语音") { launchVoiceInput() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        top.addView(key("AI") { launchVoiceInfo() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        root.addView(top)

        val candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        candidateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll.addView(candidateRow)
        root.addView(candidateScroll, LinearLayout.LayoutParams(-1, dp(42)))
        showDefaultCandidates()

        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        rows.forEachIndexed { index, letters ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            if (index == 2) {
                row.addView(key("?123") { commitText("123") },
                    LinearLayout.LayoutParams(0, dp(48), 1.2f))
            }
            letters.forEach { ch ->
                row.addView(key(ch.toString()) { typeCharacter(ch) },
                    LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                        setMargins(dp(2), dp(3), dp(2), dp(3))
                    })
            }
            if (index == 2) {
                row.addView(key("⌫") { deleteCharacter() },
                    LinearLayout.LayoutParams(0, dp(48), 1.2f))
            }
            root.addView(row)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottom.addView(key("中/英") {
            composing = ""
            currentInputConnection?.finishComposingText()
            showDefaultCandidates()
        }, LinearLayout.LayoutParams(0, dp(48), 1.1f))
        bottom.addView(key("，") { commitText("，") },
            LinearLayout.LayoutParams(0, dp(48), 0.8f))
        bottom.addView(key("空格") { commitText(" ") },
            LinearLayout.LayoutParams(0, dp(48), 2.2f))
        bottom.addView(key("回车") {
            currentInputConnection?.sendKeyEvent(
                android.view.KeyEvent(
                    android.view.KeyEvent.ACTION_DOWN,
                    android.view.KeyEvent.KEYCODE_ENTER
                )
            )
        }, LinearLayout.LayoutParams(0, dp(48), 1.1f))
        root.addView(bottom)
        return root
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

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
        if (!ch.isLetter()) return
        composing += ch
        candidate.text = composing
        currentInputConnection?.setComposingText(composing, 1)
        refreshCandidates()
    }

    private fun refreshCandidates() {
        if (composing.isBlank() || !::candidateRow.isInitialized) {
            showDefaultCandidates()
            return
        }
        val query = composing
        lexiconWorker.execute {
            val results = runCatching { lexicon.search(query, 8) }.getOrDefault(emptyList())
            mainHandler.post {
                if (query != composing || !::candidateRow.isInitialized) return@post
                candidateRow.removeAllViews()
                candidateRow.addView(candidateChip(query) { commitText(query) })
                results.forEach { item ->
                    candidateRow.addView(candidateChip(item.word) { commitText(item.word) })
                }
            }
        }
    }

    private fun candidateChip(value: String, action: () -> Unit) = Button(this).apply {
        text = value
        textSize = 15f
        isAllCaps = false
        setTextColor(Color.rgb(35, 39, 54))
        setBackgroundColor(Color.TRANSPARENT)
        setOnClickListener { action() }
        minimumHeight = 0
        minHeight = 0
        setPadding(14, 0, 14, 0)
    }

    private fun showDefaultCandidates() {
        if (!::candidateRow.isInitialized) return
        candidate.text = "JARVIS · 中文"
        candidateRow.removeAllViews()
        listOf("你好", "谢谢", "好的", "再见").forEach { word ->
            candidateRow.addView(candidateChip(word) { commitText(word) })
        }
    }

    private fun deleteCharacter() {
        if (composing.isNotEmpty()) {
            composing = composing.dropLast(1)
            currentInputConnection?.setComposingText(composing, 1)
            if (composing.isEmpty()) showDefaultCandidates() else refreshCandidates()
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun commitText(value: String) {
        currentInputConnection?.commitText(value, 1)
        composing = ""
        currentInputConnection?.finishComposingText()
        showDefaultCandidates()
    }

    private fun launchVoiceInput() {
        startActivity(
            Intent(this, VoiceInputActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    private fun launchVoiceInfo() {
        startActivity(
            Intent(this, VoiceInfoActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        composing = ""
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            unregisterReceiver(voiceReceiver)
            receiverRegistered = false
        }
        if (::lexicon.isInitialized) lexicon.close()
        lexiconWorker.shutdown()
        super.onDestroy()
    }
}
