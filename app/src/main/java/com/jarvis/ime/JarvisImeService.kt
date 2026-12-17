package com.jarvis.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.text.InputType
import android.content.ClipboardManager
import android.widget.ScrollView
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
    // 0: alphabet, 1: numbers and punctuation, 2: symbol categories,
    // 3: numeric keypad, 4: emoji, 5: clipboard.
    private var panel = 0
    private var symbolCategory = 0
    private val recentSymbols = ArrayList<String>()
    private var directInput = false
    @Volatile private var index: PinyinIndex? = null
    private var importedWords: Map<String, List<String>> = emptyMap()
    private lateinit var toolbar: LinearLayout
    private lateinit var candidatePanel: LinearLayout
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
        "zhende" to listOf("真的"),
        "n" to listOf("你", "呢", "那", "能", "年"),
        "w" to listOf("我", "无", "为", "问"),
        "z" to listOf("在", "这", "做", "走"),
        "s" to listOf("是", "说", "上", "谁"),
        "b" to listOf("不", "吧", "把", "别"),
        "d" to listOf("的", "到", "都", "对"),
        "t" to listOf("他", "她", "它", "天"),
        "h" to listOf("好", "和", "还", "会"),
        "m" to listOf("吗", "没", "们", "么"),
        "g" to listOf("个", "跟", "给", "干"),
        "j" to listOf("就", "几", "见", "进"),
        "q" to listOf("去", "请", "起"),
        "l" to listOf("了", "来", "里"),
        "x" to listOf("想", "下", "些", "小"),
        "y" to listOf("有", "要", "也", "一"),
        "r" to listOf("人", "让", "日"),
        "c" to listOf("才", "从", "次"),
        "f" to listOf("发", "分", "放"),
        "k" to listOf("看", "可", "快"),
        "p" to listOf("怕", "跑", "朋"),
        "gan" to listOf("干", "感", "敢", "赶"),
        "ganma" to listOf("干嘛", "干吗"),
        "zai" to listOf("在", "再"),
        "nizai" to listOf("你在"),
        "nizaiganma" to listOf("你在干嘛", "你在干吗"),
        "nh" to listOf("你好"),
        "wm" to listOf("我们"),
        "zg" to listOf("中国"),
        "bux" to listOf("不行"),
        "haoma" to listOf("好吗"),
        "le" to listOf("了", "乐"),
        "wen" to listOf("文", "问", "闻"),
        "shou" to listOf("手", "受", "收"),
        "ji" to listOf("机", "几", "记", "级"),
        "kuai" to listOf("快", "块"),
        "hen" to listOf("很", "狠"),
        "qing" to listOf("请", "情", "清"),
        "an" to listOf("安", "按"),
        "jian" to listOf("见", "件", "间", "键"),
        "fankui" to listOf("反馈"),
        "shiyong" to listOf("使用"),
        "neng" to listOf("能"),
        "zhengchang" to listOf("正常"),
        "dazi" to listOf("打字"),
        "youhua" to listOf("优化")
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
                try {
                    index = assets.open("phrase_pinyin.txt").reader(Charsets.UTF_8).use { phrases ->
                        assets.open("character_pinyin.txt").reader(Charsets.UTF_8).use { characters ->
                            PinyinIndex.load(phrases, characters)
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.e("JarvisIME", "Offline dictionary load failed", e)
                }
                main.post { if (composing.isNotEmpty()) refreshCandidates() }
                // User-imported dictionary support remains local and separate.
                runCatching { lexicon.importBundledDictionary() }
                main.post { if (composing.isNotEmpty()) refreshCandidates() }
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(44))
            setBackgroundColor(Color.rgb(223, 227, 235))
        }
        toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val tools = listOf(
            "☷" to { startActivity(Intent(this, LexiconActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
            "语音" to { launchVoiceInput() },
            "☺" to { switchPanel(4) },
            "剪贴" to { switchPanel(5) },
            "AI" to { launchVoiceInfo() },
            "⌄" to { requestHideSelf(0) }
        )
        tools.forEach { (label, action) ->
            toolbar.addView(tool(label, action), LinearLayout.LayoutParams(0, dp(34), 1f)
                .apply { setMargins(dp(4), 0, dp(4), 0) })
        }
        root.addView(toolbar, LinearLayout.LayoutParams(-1, dp(44)))
        candidatePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        composingLabel = TextView(this).apply {
            textSize = 11f
            gravity = Gravity.CENTER_VERTICAL
            setSingleLine(true)
            setTextColor(Color.rgb(85, 90, 100))
            setPadding(dp(8), 0, dp(8), 0)
        }
        candidatePanel.addView(composingLabel, LinearLayout.LayoutParams(-1, dp(14)))
        candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        candidateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll.addView(candidateRow)
        candidatePanel.addView(candidateScroll, LinearLayout.LayoutParams(-1, dp(32)))
        root.addView(candidatePanel, LinearLayout.LayoutParams(-1, dp(46)))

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

    private fun bindTap(view: TextView, action: () -> Unit) {
        view.isHapticFeedbackEnabled = true
        view.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            false
        }
        view.setOnClickListener { action() }
    }

    private fun keyBackground(color: Int, radius: Int = 7) = RippleDrawable(
        ColorStateList.valueOf(Color.rgb(170, 190, 215)),
        rounded(color, radius), null
    )

    private fun tool(label: String, action: () -> Unit): TextView =
        TextView(this).apply {
            text = label
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(70, 75, 83))
            background = keyBackground(Color.rgb(249, 249, 250), 18)
            bindTap(this, action)
        }

    private fun addKey(
        row: LinearLayout, label: String, weight: Float = 1f,
        special: Boolean = false, action: () -> Unit
    ): TextView {
        val view = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            setSingleLine(true)
            textSize = if (label.length > 1) 13f else 20f
            setTextColor(Color.rgb(25, 29, 34))
            typeface = Typeface.DEFAULT
            background = keyBackground(
                if (special) Color.rgb(190, 196, 204) else Color.WHITE
            )
            elevation = dp(1).toFloat()
            bindTap(this, action)
        }
        row.addView(view, LinearLayout.LayoutParams(0, dp(49), weight).apply {
            setMargins(dp(2), dp(3), dp(2), dp(3))
        })
        return view
    }

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun switchPanel(target: Int) {
        if (composing.isNotEmpty()) finishPinyin()
        panel = target
        renderKeyboard()
    }

    private fun symbol(value: String) {
        recentSymbols.remove(value)
        recentSymbols.add(0, value)
        if (recentSymbols.size > 30) recentSymbols.removeAt(recentSymbols.lastIndex)
        typeSymbol(value)
    }

    private fun addSpace(row: LinearLayout, weight: Float = 3f) {
        val space = addKey(row, "空格", weight) { handleSpace() }
        space.setOnLongClickListener { launchVoiceInput(); true }
    }

    private val symbolPages = listOf(
        "中" to listOf("－ / ｜ ＼ 【 】 “ ” 「 」", "～ — ： ； 《 》 ￥ ＃ ＠ ·", "， 、 。 ？ ！ ……"),
        "英" to listOf("- / | \\ [ ] { } < >", "~ _ : ; ( ) ' \" @ #", ", . ? ! + ="),
        "括号" to listOf("( ) [ ] { } < > 【 】", "《 》 〈 〉 「 」 『 』 “ ”", "‘ ’ （ ） 〔 〕"),
        "货币" to listOf("¥ $ € £ ₩ ₽ ₹ ₿ ¢ ¤", "￥ 元 圆 角 分 ₫ ₱ ฿ ₪ ₣", "₺ ₴ ₦ ₭ ₮ ₲"),
        "数学" to listOf("+ − × ÷ / = ≠ ≈ > <", "· ± ^ % ‰ ∞ ≥ ≤ ∑ ∏", "√ ∛ ∜ ° ℃ ℉"),
        "序号" to listOf("① ② ③ ④ ⑤ ⑥ ⑦ ⑧ ⑨ ⑩", "⑪ ⑫ ⑬ ⑭ ⑮ ⑯ ⑰ ⑱ ⑲ ⑳", "Ⅰ Ⅱ Ⅲ Ⅳ Ⅴ Ⅵ"),
        "特殊" to listOf("★ ☆ ● ○ ◆ ◇ ■ □ ▲ △", "→ ← ↑ ↓ ↔ ↕ ✓ ✗ ♡ ♥", "♪ ♫ ♠ ♣ ♦ ☀")
    )

    private fun renderKeyboard() {
        if (!::keyArea.isInitialized) return
        keyArea.removeAllViews()
        when (panel) {
            0 -> {
                listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { index, letters ->
                    val row = makeRow()
                    if (index == 1) row.setPadding(dp(15), 0, dp(15), 0)
                    if (index == 2) addKey(row, "⇧", 1.4f, true) {
                        if (englishMode || directInput) {
                            shifted = !shifted
                            renderKeyboard()
                        } else if (composing.isNotEmpty()) handleSpace()
                    }
                    letters.forEach { ch ->
                        val label = if ((englishMode || directInput) && !shifted)
                            ch.toString() else ch.uppercaseChar().toString()
                        addKey(row, label) { typeCharacter(ch) }
                    }
                    if (index == 2) addKey(row, "⌫", 1.4f, true) { deleteCharacter() }
                    keyArea.addView(row)
                }
                val bottom = makeRow()
                addKey(bottom, "123", 1.25f, true) { switchPanel(1) }
                addKey(bottom, if (englishMode) "," else "，", .65f) {
                    typeSymbol(if (englishMode) "," else "，")
                }
                addSpace(bottom, 2.95f)
                addKey(bottom, "中/英", .78f, false) {
                    if (composing.isNotEmpty()) finishPinyin()
                    englishMode = !englishMode
                    shifted = false
                    clearCandidates()
                    renderKeyboard()
                }
                addKey(bottom, "↵", 1.05f, true) { handleEnter() }
                keyArea.addView(bottom)
            }
            1 -> {
                listOf("1 2 3 4 5 6 7 8 9 0", "- / : ~ ( ) … @ “ ”")
                    .forEach { keys ->
                        val row = makeRow()
                        keys.split(" ").forEach { item -> addKey(row, item) { symbol(item) } }
                        keyArea.addView(row)
                    }
                val punctuation = makeRow()
                addKey(punctuation, "符号", 1.2f, true) { switchPanel(2) }
                listOf("。", "，", "、", "？", "！", ".").forEach { item ->
                    addKey(punctuation, item) { symbol(item) }
                }
                addKey(punctuation, "⌫", 1.2f, true) { deleteCharacter() }
                keyArea.addView(punctuation)
                val bottom = makeRow()
                addKey(bottom, "←", 1.3f, true) { switchPanel(0) }
                addKey(bottom, "▦", .8f) { switchPanel(3) }
                addSpace(bottom, 3f)
                addKey(bottom, "↵", 1.1f, true) { handleEnter() }
                keyArea.addView(bottom)
            }
            2 -> {
                val rows = if (symbolCategory == 0) {
                    if (recentSymbols.isEmpty()) listOf("。 ， ？ ！ ： ； （ ）", "￥ % @ # - +", "… 、 .")
                    else recentSymbols.chunked(10).take(3).map { it.joinToString(" ") }
                } else symbolPages[(symbolCategory - 1).coerceIn(symbolPages.indices)].second
                for (i in 0..2) {
                    val row = makeRow()
                    if (i == 2) addKey(row, "123", 1.2f, true) { switchPanel(1) }
                    rows.getOrNull(i).orEmpty().split(" ").filter { it.isNotEmpty() }
                        .forEach { item -> addKey(row, item) { symbol(item) } }
                    if (i == 2) addKey(row, "⌫", 1.2f, true) { deleteCharacter() }
                    keyArea.addView(row)
                }
                val bar = makeRow()
                addKey(bar, "←", .9f, true) { switchPanel(0) }
                val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
                val tabs = makeRow()
                (listOf("最近") + symbolPages.map { it.first }).forEachIndexed { i, name ->
                    val tab = tool(name) { symbolCategory = i; renderKeyboard() }
                    if (i == symbolCategory) {
                        tab.setTextColor(Color.rgb(36, 90, 187))
                        tab.background = keyBackground(Color.rgb(207, 219, 239), 16)
                    }
                    tabs.addView(tab, LinearLayout.LayoutParams(dp(48), dp(44)))
                }
                scroll.addView(tabs)
                bar.addView(scroll, LinearLayout.LayoutParams(0, dp(50), 4.5f))
                keyArea.addView(bar)
            }
            3 -> {
                listOf("1 2 3", "4 5 6", "7 8 9", "← 0 ⌫").forEach { keys ->
                    val row = makeRow()
                    keys.split(" ").forEach { item ->
                        addKey(row, item, special = item == "←" || item == "⌫") {
                            when (item) {
                                "←" -> switchPanel(1)
                                "⌫" -> deleteCharacter()
                                else -> symbol(item)
                            }
                        }
                    }
                    keyArea.addView(row)
                }
            }
            4 -> {
                listOf("😀 😄 😂 😊 😍 😎 🤔 😅", "👍 👏 🙏 🎉 ✨ ❤️ 💪 👀",
                    "😢 😭 😡 😴 🤣 😮 🙂 🙃").forEach { keys ->
                    val row = makeRow()
                    keys.split(" ").forEach { emoji -> addKey(row, emoji) { typeSymbol(emoji) } }
                    keyArea.addView(row)
                }
                val row = makeRow()
                addKey(row, "←", 1.2f, true) { switchPanel(0) }
                addSpace(row)
                addKey(row, "⌫", 1.2f, true) { deleteCharacter() }
                keyArea.addView(row)
            }
            5 -> {
                val scroll = ScrollView(this)
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                val clip = if (!directInput) {
                    (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .primaryClip?.let { if (it.itemCount > 0) it.getItemAt(0).text else null }
                } else null
                box.addView(TextView(this).apply {
                    text = "当前剪贴板 · 仅主动打开时读取，不自动保存"
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                })
                box.addView(tool(if (clip.isNullOrEmpty()) "没有可粘贴的文本" else clip.toString().take(150)) {
                    if (!clip.isNullOrEmpty()) { typeSymbol(clip.toString()); switchPanel(0) }
                }, LinearLayout.LayoutParams(-1, dp(70)))
                scroll.addView(box)
                keyArea.addView(scroll, LinearLayout.LayoutParams(-1, dp(165)))
                val row = makeRow()
                addKey(row, "←", 1f, true) { switchPanel(0) }
                keyArea.addView(row)
            }
        }
    }

    private fun typeCharacter(ch: Char) {
        val letter = if (shifted && (englishMode || directInput)) ch.uppercaseChar() else ch
        if (englishMode || directInput) {
            currentInputConnection?.commitText(letter.toString(), 1)
            if (shifted) { shifted = false; renderKeyboard() }
            return
        }
        if (composing.length >= 72) finishPinyin()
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
            val choice = (if (candidateQuery == composing) currentCandidates else getChoices(composing)).firstOrNull()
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
            val choice = (if (candidateQuery == composing) currentCandidates else getChoices(composing)).firstOrNull { it.text != composing }
            if (choice != null) commitChoice(choice) else if (index != null) commitText(composing)
        } else {
            currentInputConnection?.commitText(" ", 1)
        }
    }

    private val decoder = Executors.newSingleThreadExecutor()
    private var generation = 0
    private var candidateQuery = ""
    private fun getChoices(query: String, imported: Map<String, List<String>> = emptyMap()): List<PinyinComposer.Choice> {
        val dictionary = index
        return PinyinComposer(
            lookup = { key -> (basicWords[key].orEmpty() + imported[key].orEmpty() + dictionary?.find(key).orEmpty()).distinct() },
            exactLookup = { key -> (basicWords[key].orEmpty().filter { key.length > 1 || key in listOf("a","o","e") } + imported[key].orEmpty() + dictionary?.findExact(key).orEmpty()).distinct() },
            frequency = { word -> dictionary?.weight(word) ?: 0 },
            enableCorrection = true
        ).choices(query, 40)
    }

    private fun refreshCandidates() {
        if (!::candidateRow.isInitialized || composing.isBlank()) {
            clearCandidates()
            return
        }
        val query = composing
        val ticket = ++generation
        composingLabel.text = query
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.VISIBLE
        lookupTimer?.let { main.removeCallbacks(it) }
        val scheduled = Runnable {
            if (decoder.isShutdown) return@Runnable
            decoder.execute {
                val choices = getChoices(query)
                main.post {
                    if (ticket == generation && query == composing && !englishMode && !directInput) {
                        showCandidates(choices, query)
                    }
                }
            }
        }
        lookupTimer = scheduled
        main.postDelayed(scheduled, 35L)
    }

    private fun showCandidates(choices: List<PinyinComposer.Choice>, raw: String) {
        candidateQuery = raw
        currentCandidates = choices
        candidateRow.removeAllViews()
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.VISIBLE
        candidateScroll.scrollTo(0, 0)
        choices.forEachIndexed { i, choice ->
            val label = TextView(this).apply {
                text = if (choice.text == raw) "原拼音" else choice.text
                textSize = if (choice.text == raw) 12f else 17f
                setTextColor(if (i == 0 && choice.text != raw) Color.rgb(44, 102, 198)
                    else Color.rgb(33, 38, 45))
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                if (i == 0 && choice.text != raw) background = keyBackground(Color.WHITE, 6)
                bindTap(this) { if (candidateQuery == composing) commitChoice(choice) }
            }
            candidateRow.addView(label, LinearLayout.LayoutParams(-2, dp(30)))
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
        generation++
        candidateQuery = ""
        currentCandidates = emptyList()
        candidateRow.removeAllViews()
        candidatePanel.visibility = View.GONE
        toolbar.visibility = View.VISIBLE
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
        panel = 0
        shifted = false
        importedWords = emptyMap()
        val type = attribute?.inputType ?: InputType.TYPE_NULL
        val klass = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        directInput = klass == InputType.TYPE_CLASS_NUMBER || klass == InputType.TYPE_CLASS_PHONE ||
            klass == InputType.TYPE_CLASS_DATETIME || (klass == InputType.TYPE_CLASS_TEXT &&
            variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI))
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
        decoder.shutdownNow()
        worker.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
