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
    private var englishMode = false
    private var currentCandidates: List<String> = emptyList()
    private lateinit var candidate: TextView
    private lateinit var candidateRow: LinearLayout
    private lateinit var candidateScroll: HorizontalScrollView
    private lateinit var lexicon: LocalLexicon
    private val lexiconWorker = Executors.newSingleThreadExecutor()
    private var receiverRegistered = false
    private val mainHandler = Handler(Looper.getMainLooper())

    private val voiceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val spoken = intent?.getStringExtra(VoiceInputActivity.EXTRA_TEXT) ?: return
            commitText(spoken)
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

        if (!::lexicon.isInitialized) {
            lexicon = LocalLexicon(this)
            lexiconWorker.execute { runCatching { lexicon.importBundledDictionary() } }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(6), dp(4), dp(8))
            setBackgroundColor(Color.rgb(238, 240, 246))
            // InputMethodService can measure MATCH_PARENT against a very short initial window.
            // Give the keyboard a predictable full height so it cannot collapse to a thin strip.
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

        candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        candidateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll.addView(candidateRow)
        root.addView(candidateScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(42)))
        showDefaultCandidates()

        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        rows.forEachIndexed { index, letters ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
            }
            if (index == 2) {
                row.addView(key("?123") { commitText("123") },
                    LinearLayout.LayoutParams(0, dp(56), 1.2f))
            }
            letters.forEach { ch ->
                row.addView(key(ch.toString()) { typeCharacter(ch) },
                    LinearLayout.LayoutParams(0, dp(56), 1f).apply {
                        setMargins(dp(2), dp(3), dp(2), dp(3))
                    })
            }
            if (index == 2) {
                row.addView(key("⌫") { deleteCharacter() },
                    LinearLayout.LayoutParams(0, dp(56), 1.2f))
            }
            root.addView(row)
        }

        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        bottom.addView(key("中/英") {
            if (composing.isNotEmpty()) commitText(composing)
            englishMode = !englishMode
            candidate.text = if (englishMode) "JARVIS · English" else "JARVIS · 中文"
            showDefaultCandidates()
        }, LinearLayout.LayoutParams(0, dp(56), 1.1f))
        bottom.addView(key("，") { commitText("，") },
            LinearLayout.LayoutParams(0, dp(56), 0.8f))
        bottom.addView(key("空格") { handleSpace() },
            LinearLayout.LayoutParams(0, dp(56), 2.2f))
        bottom.addView(key("回车") {
            if (composing.isNotEmpty()) handleSpace()
            else sendDownUpKeyEvents(android.view.KeyEvent.KEYCODE_ENTER)
        }, LinearLayout.LayoutParams(0, dp(56), 1.1f))
        root.addView(bottom)
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        showDefaultCandidates()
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
        val letter = ch.lowercaseChar()
        if (englishMode) {
            currentInputConnection?.commitText(letter.toString(), 1)
            return
        }
        composing += letter
        candidate.text = composing
        currentInputConnection?.setComposingText(composing, 1)
        refreshCandidates()
    }

    private fun handleSpace() {
        if (composing.isNotEmpty()) {
            val best = currentCandidates.firstOrNull()
            if (best != null) {
                commitText(best)
            } else {
                commitText(composing)
            }
        } else {
            currentInputConnection?.commitText(" ", 1)
        }
    }

    private fun refreshCandidates() {
        if (composing.isBlank() || !::candidateRow.isInitialized) {
            showDefaultCandidates()
            return
        }
        val query = composing
        candidate.text = query
        currentCandidates = emptyList()
        candidateRow.removeAllViews()
        candidateScroll.visibility = View.VISIBLE
        lexiconWorker.execute {
            val results = runCatching { lexicon.search(query, 8) }.getOrDefault(emptyList())
            mainHandler.post {
                if (query != composing || !::candidateRow.isInitialized) return@post
                candidateRow.removeAllViews()
                currentCandidates = results.map { it.word }.distinct()
                if (currentCandidates.isEmpty()) {
                    candidateRow.addView(candidateChip(query) { commitText(query) })
                } else {
                    currentCandidates.forEach { word ->
                        candidateRow.addView(candidateChip(word) { commitText(word) })
                    }
                    candidateRow.addView(candidateChip("拼音") { commitText(query) })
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
        candidate.text = if (englishMode) "JARVIS · English" else "JARVIS · 中文"
        currentCandidates = emptyList()
        candidateRow.removeAllViews()
        candidateScroll.visibility = View.GONE
    }

    private fun deleteCharacter() {
        if (englishMode) {
            currentInputConnection?.deleteSurroundingText(1, 0)
        } else if (composing.isNotEmpty()) {
            composing = composing.dropLast(1)
            currentInputConnection?.setComposingText(composing, 1)
            if (composing.isEmpty()) {
                currentInputConnection?.finishComposingText()
                showDefaultCandidates()
            } else {
                refreshCandidates()
            }
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun commitText(value: String) {
        val connection = currentInputConnection ?: return
        connection.commitText(value, 1)
        composing = ""
        currentCandidates = emptyList()
        connection.finishComposingText()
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
        currentCandidates = emptyList()
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            unregisterReceiver(voiceReceiver)
            receiverRegistered = false
        }
        lexiconWorker.execute { if (::lexicon.isInitialized) lexicon.close() }
        lexiconWorker.shutdown()
        super.onDestroy()
    }
}
