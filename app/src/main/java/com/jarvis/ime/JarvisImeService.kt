package com.jarvis.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.Executors

class JarvisImeService : InputMethodService() {
    private var composing = ""
    private var englishMode = false
    private var symbolMode = false
    private var shifted = false
    private var currentCandidates: List<PinyinComposer.Choice> = emptyList()
    private var lookupTimer: Runnable? = null
    private lateinit var composingLabel: TextView
    private lateinit var candidateRow: LinearLayout
    private lateinit var candidateScroll: HorizontalScrollView
    private lateinit var keyArea: LinearLayout
    private lateinit var lexicon: LocalLexicon
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var receiverRegistered = false

    // Fast, offline, curated core: usable immediately, including on the first launch
    // while the larger packaged dictionary is being imported in the background.
    private val basicWords = linkedMapOf(
        "ni" to listOf("你", "尼", "呢"),
        "hao" to listOf("好", "号", "浩"),
        "nihao" to listOf("你好"),
        "wo" to listOf("我", "握", "窝"),
        "women" to listOf("我们"),
        "men" to listOf("们", "门"),
        "zhong" to listOf("中", "种", "重"),
        "guo" to listOf("国", "过", "果"),
        "zhongguo" to listOf("中国"),
        "shi" to listOf("是", "时", "事", "十"),
        "de" to listOf("的", "得", "地"),
        "bu" to listOf("不", "步", "部"),
        "xing" to listOf("行", "星", "型"),
        "buxing" to listOf("不行"),
        "buyao" to listOf("不要"),
        "bushi" to listOf("不是"),
        "mei" to listOf("没", "美", "每"),
        "meiyou" to listOf("没有"),
        "you" to listOf("有", "又", "友"),
        "he" to listOf("和", "河", "何"),
        "zai" to listOf("在", "再"),
        "zhe" to listOf("这", "着"),
        "zhege" to listOf("这个"),
        "ge" to listOf("个", "哥", "各"),
        "na" to listOf("那", "哪", "拿"),
        "nage" to listOf("那个"),
        "ta" to listOf("他", "她", "它"),
        "ren" to listOf("人", "认"),
        "da" to listOf("大", "打", "达"),
        "xiao" to listOf("小", "笑", "晓"),
        "dui" to listOf("对", "队"),
        "cuo" to listOf("错", "措"),
        "ke" to listOf("可", "课"),
        "keyi" to listOf("可以"),
        "yi" to listOf("一", "已", "以"),
        "er" to listOf("二", "而", "儿"),
        "san" to listOf("三"),
        "si" to listOf("四", "思", "死"),
        "wu" to listOf("五", "无", "物"),
        "liu" to listOf("六", "流"),
        "qi" to listOf("七", "起", "气"),
        "ba" to listOf("吧", "把", "八"),
        "jiu" to listOf("九", "就", "久"),
        "ling" to listOf("零", "领"),
        "xie" to listOf("谢", "写", "些"),
        "xiexie" to listOf("谢谢"),
        "zaijian" to listOf("再见"),
        "jian" to listOf("见", "件", "间"),
        "tian" to listOf("天", "田"),
        "jintian" to listOf("今天"),
        "mingtian" to listOf("明天"),
        "zuotian" to listOf("昨天"),
        "jin" to listOf("今", "近"),
        "ming" to listOf("明", "名"),
        "yao" to listOf("要", "药"),
        "xiang" to listOf("想", "向", "像"),
        "shuo" to listOf("说", "硕"),
        "kan" to listOf("看", "刊"),
        "ting" to listOf("听", "停"),
        "chi" to listOf("吃", "迟"),
        "fan" to listOf("饭", "反"),
        "chifan" to listOf("吃饭"),
        "shui" to listOf("水", "谁", "睡"),
        "shuijiao" to listOf("睡觉"),
        "jiao" to listOf("叫", "教", "交"),
        "lai" to listOf("来", "赖"),
        "qu" to listOf("去", "区"),
        "hui" to listOf("会", "回", "灰"),
        "huijia" to listOf("回家"),
        "jia" to listOf("家", "加", "价"),
        "gong" to listOf("工", "公", "共"),
        "gongzuo" to listOf("工作"),
        "zuo" to listOf("做", "作", "坐"),
        "xue" to listOf("学", "雪"),
        "xuexi" to listOf("学习"),
        "sheng" to listOf("生", "声", "省"),
        "xuesheng" to listOf("学生"),
        "lao" to listOf("老", "劳"),
        "laoshi" to listOf("老师"),
        "peng" to listOf("朋"),
        "pengyou" to listOf("朋友"),
        "ai" to listOf("爱", "哎"),
        "gaoxing" to listOf("高兴"),
        "hen" to listOf("很", "狠"),
        "henhao" to listOf("很好"),
        "haohao" to listOf("好好"),
        "ma" to listOf("吗", "妈", "马"),
        "ne" to listOf("呢"),
        "a" to listOf("啊"),
        "woaini" to listOf("我爱你"),
        "shijian" to listOf("时间"),
        "shouji" to listOf("手机"),
        "shuru" to listOf("输入"),
        "shurufa" to listOf("输入法"),
        "pinyin" to listOf("拼音"),
        "hanzi" to listOf("汉字"),
        "zhongwen" to listOf("中文"),
        "yingwen" to listOf("英文"),
        "ceshi" to listOf("测试"),
        "yuyin" to listOf("语音"),
        "zaoshang" to listOf("早上"),
        "wanshang" to listOf("晚上"),
        "wanan" to listOf("晚安"),
        "zaoan" to listOf("早安"),
        "shijie" to listOf("世界"),
        "jie" to listOf("界", "接", "节"),
        "shei" to listOf("谁"),
        "nishi" to listOf("你是"),
        "woshi" to listOf("我是"),
        "nishishei" to listOf("你是谁"),
        "wode" to listOf("我的"),
        "nide" to listOf("你的"),
        "tade" to listOf("他的", "她的"),
        "tamen" to listOf("他们", "她们"),
        "zenme" to listOf("怎么"),
        "zenmeyang" to listOf("怎么样"),
        "shijian" to listOf("时间"),
        "xianzai" to listOf("现在"),
        "diannao" to listOf("电脑"),
        "zheli" to listOf("这里"),
        "nali" to listOf("哪里"),
        "yinwei" to listOf("因为"),
        "suoyi" to listOf("所以"),
        "keshi" to listOf("可是"),
        "danshi" to listOf("但是"),
        "zhende" to listOf("真的")
    )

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
            worker.execute {
                runCatching { lexicon.importBundledDictionary() }
                main.post { if (composing.isNotEmpty()) refreshCandidates() }
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(44))
            setBackgroundColor(Color.rgb(223, 227, 235))
        }
        val toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        composingLabel = TextView(this).apply {
            text = "JARVIS · 中文"
            textSize = 15f
            setTextColor(Color.rgb(64, 71, 85))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), 0, 0, 0)
            typeface = Typeface.DEFAULT_BOLD
        }
        toolbar.addView(tool("☰") {
            startActivity(Intent(this, LexiconActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }, LinearLayout.LayoutParams(dp(40), dp(36)))
        toolbar.addView(composingLabel, LinearLayout.LayoutParams(0, dp(40), 1f))
        toolbar.addView(tool("符号") {
            if (composing.isNotEmpty()) finishPinyin()
            symbolMode = !symbolMode
            renderKeyboard()
        }, LinearLayout.LayoutParams(dp(51), dp(36)))
        toolbar.addView(tool("语音") { launchVoiceInput() },
            LinearLayout.LayoutParams(dp(51), dp(36)))
        toolbar.addView(tool("AI") { launchVoiceInfo() },
            LinearLayout.LayoutParams(dp(40), dp(36)))
        root.addView(toolbar)

        candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
            visibility = View.GONE
        }
        candidateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll.addView(candidateRow)
        root.addView(candidateScroll, LinearLayout.LayoutParams(-1, dp(44)))

        keyArea = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(keyArea)
        renderKeyboard()
        clearCandidates()
        return root
    }

    private fun rounded(color: Int, radius: Int = 8): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    private fun tool(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(47, 54, 70))
            background = rounded(Color.rgb(243, 245, 249))
            setOnClickListener { action() }
        }

    private fun addKey(
        row: LinearLayout, label: String, weight: Float = 1f,
        special: Boolean = false, action: () -> Unit
    ) {
        val view = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = if (label.length > 2) 14f else 19f
            setTextColor(Color.rgb(31, 35, 45))
            typeface = Typeface.DEFAULT
            background = rounded(
                if (special) Color.rgb(194, 202, 214) else Color.WHITE, 9
            )
            elevation = dp(1).toFloat()
            setOnClickListener { action() }
        }
        row.addView(view, LinearLayout.LayoutParams(0, dp(51), weight).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        })
    }

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun renderKeyboard() {
        if (!::keyArea.isInitialized) return
        keyArea.removeAllViews()
        if (symbolMode) {
            listOf("1234567890", "@#$%&-+()/", "*\"':;!?").forEach { chars ->
                val row = makeRow()
                chars.forEach { ch ->
                    addKey(row, ch.toString()) { typeSymbol(ch.toString()) }
                }
                keyArea.addView(row)
            }
        } else {
            val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
            rows.forEachIndexed { index, letters ->
                val row = makeRow()
                if (index == 1) {
                    row.setPadding(dp(13), 0, dp(13), 0)
                }
                if (index == 2) {
                    addKey(row, "⇧", 1.35f, true) {
                        shifted = !shifted
                        renderKeyboard()
                    }
                }
                letters.forEach { ch ->
                    val label = if (englishMode && shifted) ch.uppercaseChar().toString()
                                else ch.toString()
                    addKey(row, label) { typeCharacter(ch) }
                }
                if (index == 2) addKey(row, "⌫", 1.35f, true) { deleteCharacter() }
                keyArea.addView(row)
            }
        }

        val bottom = makeRow()
        addKey(bottom, if (symbolMode) "ABC" else "123", 1.12f, true) {
            if (composing.isNotEmpty()) finishPinyin()
            symbolMode = !symbolMode
            renderKeyboard()
        }
        addKey(bottom, if (englishMode) "," else "，", .66f) {
            typeSymbol(if (englishMode) "," else "，")
        }
        addKey(bottom, "空格", 3.2f) { handleSpace() }
        addKey(bottom, "中/英", 1.05f, true) {
            if (composing.isNotEmpty()) finishPinyin()
            englishMode = !englishMode
            symbolMode = false
            shifted = false
            clearCandidates()
            renderKeyboard()
        }
        addKey(bottom, "↵", 1.04f, true) { handleEnter() }
        keyArea.addView(bottom)
    }

    private fun typeCharacter(ch: Char) {
        val letter = if (shifted && englishMode) ch.uppercaseChar() else ch
        if (englishMode) {
            currentInputConnection?.commitText(letter.toString(), 1)
            if (shifted) { shifted = false; renderKeyboard() }
            return
        }
        composing += ch.lowercaseChar()
        currentInputConnection?.setComposingText(composing, 1)
        refreshCandidates()
    }

    private fun typeSymbol(value: String) {
        if (composing.isNotEmpty()) finishPinyin()
        currentInputConnection?.commitText(value, 1)
    }

    private fun finishPinyin() {
        var tries = 0
        while (composing.isNotEmpty() && tries++ < 16) {
            val before = composing
            val choice = currentCandidates.firstOrNull()
            if (choice == null || choice.text == composing || choice.consumed <= 0) {
                commitText(composing)
                break
            }
            commitChoice(choice)
            if (before == composing) break
        }
    }

    private fun handleSpace() {
        if (composing.isNotEmpty()) {
            currentCandidates.firstOrNull()?.let { commitChoice(it) } ?: commitText(composing)
        } else {
            currentInputConnection?.commitText(" ", 1)
        }
    }

    private fun refreshCandidates() {
        if (!::candidateRow.isInitialized || composing.isBlank()) {
            clearCandidates()
            return
        }
        val query = composing
        composingLabel.text = query

        // Always show a synchronous candidate, even on the first launch.
        showCandidates(PinyinComposer(basicWords).choices(query), query)

        // Cancel stale lookups: typing should never queue one DB query per keystroke.
        lookupTimer?.let { main.removeCallbacks(it) }
        val scheduled = Runnable {
            worker.execute {
                val words = runCatching {
                    lexicon.lookupExactKeys(PinyinComposer.lookupKeys(query))
                }.getOrDefault(emptyMap())
                main.post {
                    if (query != composing || englishMode || !::candidateRow.isInitialized) return@post
                    val merged = linkedMapOf<String, List<String>>()
                    merged.putAll(basicWords)
                    for ((pinyin, matches) in words) {
                        merged[pinyin] = (basicWords[pinyin].orEmpty() + matches).distinct()
                    }
                    showCandidates(PinyinComposer(merged).choices(query), query)
                }
            }
        }
        lookupTimer = scheduled
        main.postDelayed(scheduled, 130L)
    }

    private fun showCandidates(choices: List<PinyinComposer.Choice>, raw: String) {
        currentCandidates = choices
        candidateRow.removeAllViews()
        candidateScroll.visibility = View.VISIBLE
        val display = choices.take(7)
        display.forEach { choice ->
            val label = TextView(this).apply {
                text = if (choice.text == raw) "原拼音" else choice.text
                textSize = if (choice.text == raw) 13f else 19f
                setTextColor(Color.rgb(33, 38, 53))
                gravity = Gravity.CENTER
                setPadding(dp(13), 0, dp(13), 0)
                setOnClickListener { commitChoice(choice) }
            }
            candidateRow.addView(label, LinearLayout.LayoutParams(-2, dp(44)))
        }
    }

    /**
     * Partial selection commits the selected Chinese word, then keeps unconsumed
     * pinyin in the composing region, so continuous typing remains possible.
     */
    private fun commitChoice(choice: PinyinComposer.Choice) {
        if (choice.consumed >= composing.length) {
            commitText(choice.text)
            return
        }
        val remaining = composing.drop(choice.consumed)
        val connection = currentInputConnection ?: return
        connection.commitText(choice.text, 1)
        composing = remaining
        connection.setComposingText(remaining, 1)
        refreshCandidates()
    }

    private fun clearCandidates() {
        if (!::candidateRow.isInitialized) return
        lookupTimer?.let { main.removeCallbacks(it) }
        currentCandidates = emptyList()
        candidateRow.removeAllViews()
        candidateScroll.visibility = View.GONE
        if (::composingLabel.isInitialized) {
            composingLabel.text = if (englishMode) "JARVIS · English" else "JARVIS · 中文"
        }
    }

    private fun deleteCharacter() {
        if (composing.isNotEmpty() && !englishMode) {
            composing = composing.dropLast(1)
            if (composing.isEmpty()) {
                currentInputConnection?.setComposingText("", 1)
                currentInputConnection?.finishComposingText()
                clearCandidates()
            } else {
                currentInputConnection?.setComposingText(composing, 1)
                refreshCandidates()
            }
        } else {
            currentInputConnection?.deleteSurroundingText(1, 0)
        }
    }

    private fun commitText(value: String) {
        currentInputConnection?.commitText(value, 1)
        composing = ""
        currentInputConnection?.finishComposingText()
        clearCandidates()
    }

    private fun handleEnter() {
        if (composing.isNotEmpty()) {
            handleSpace()
            return
        }
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(android.view.KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun launchVoiceInput() {
        startActivity(Intent(this, VoiceInputActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun launchVoiceInfo() {
        startActivity(Intent(this, VoiceInfoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        composing = ""
        symbolMode = false
        shifted = false
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        clearCandidates()
        renderKeyboard()
    }

    override fun onDestroy() {
        if (receiverRegistered) {
            unregisterReceiver(voiceReceiver)
            receiverRegistered = false
        }
        lookupTimer?.let { main.removeCallbacks(it) }
        worker.execute { if (::lexicon.isInitialized) lexicon.close() }
        worker.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
