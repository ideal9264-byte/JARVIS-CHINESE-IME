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
import android.widget.FrameLayout
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors

class JarvisImeService : InputMethodService() {
    private var composing = ""
    // Keep tentative text inside the keyboard. Editors see only the final
    // choice, so they never autosave, spell-correct or send raw pinyin.
    private data class Pick(val pinyin: String, val value: String)
    private val picks = ArrayDeque<Pick>()
    private fun pickedText() = picks.joinToString("") { it.value }

    private fun updatePreedit() {
        val pinyin = PinyinDisplay.format(composing)
        if (picks.isEmpty()) composingLabel.text = pinyin
        else {
            val prefix = pickedText()
            composingLabel.text = android.text.SpannableString(prefix + pinyin).apply {
                setSpan(android.text.style.ForegroundColorSpan(Color.rgb(68, 124, 253)),
                    0, prefix.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }
    private var englishMode = false
    // 0: alphabet, 1: numbers and punctuation, 2: symbol categories,
    // 3: numeric keypad, 4: emoji, 5: clipboard.
    private var panel = 0
    private var menuPage = 0
    @Volatile private var strokeIndex: StrokeIndex? = null
    private var strokeCode = ""
    private var ink: HandwritingPad? = null
    private var strokeSearch: java.util.concurrent.Future<*>? = null
    private var loadingStrokes = false
    private var strokeLoadFailed = false
    private lateinit var headerArea: FrameLayout
    @Volatile private var strokeGeneration = 0
    private lateinit var strokeLabel: TextView
    private lateinit var strokeChoices: LinearLayout
    private val strokeWorker = Executors.newSingleThreadExecutor()
    private var nineKey = false
    private var singleHand = 0
    private var keyHeight = 49
    private var keyFont = 20
    private var keyGap = 2
    private var keyboardWidth = 100
    private var bottomLift = 0
    private lateinit var deck: FrameLayout
    private var adjustment: SizeOverlay? = null
    private var emojiCategory = 0
    private val recentEmoji = ArrayList<String>()
    private val emojiPages = listOf(
        "最近" to "",
        "笑脸" to "😀 😃 😄 😁 😆 😅 😂 🤣 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😙 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🫢 🤫 🤔 🫡 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😮 😯 😲 😳 🥺 🥹 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 😤 😡 😠 🤬 😴 🥱 🤤 😪 😵 🤯 🤒 🤕 🤢 🤮 🤧 😷 🤠 🥳 😎 🤓 🧐",
        "手势" to "👋 🤚 🖐️ ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 ✍️ 💅 🤳 💪 🦾 👀 👁️ 👂 🫶",
        "爱心" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 🩷 🩵 🩶 💔 ❤️‍🔥 ❤️‍🩹 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 💌 💋 💯 ✨ ⭐ 🌟 💫",
        "动物" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🐔 🐧 🐦 🐤 🦆 🦉 🦋 🐝 🐢 🐍 🐙 🐬 🐳 🦄 🐈 🐕 🌸 🌺 🌻 🌹 🌷 🌱 🌴 🍀 🌈 ☀️ 🌙 ☁️ ❄️",
        "美食" to "🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🫐 🍒 🍑 🥭 🍍 🥝 🍅 🥑 🍆 🥕 🌽 🥐 🍞 🧀 🍳 🍔 🍟 🍕 🌭 🥪 🌮 🍜 🍚 🍙 🍣 🥟 🍱 🍲 🍛 🍦 🍰 🎂 🍫 🍿 🍩 🍪 🥛 ☕ 🍵 🧋 🧃",
        "日常" to "⚽ 🏀 🏐 🎾 🏓 🏸 🎮 🎲 🎯 🎵 🎧 🎤 🎸 🎹 🎬 🎨 📱 💻 ⌚ 📷 📚 ✏️ 📝 💡 🔑 🎁 🎈 🎉 🎊 🏆 🥇 🚗 🚕 🚌 🚇 🚄 ✈️ 🚲 🏠 🏫 🏥 🏖️ 🏔️",
        "符号" to "✅ ❎ ❌ ⚠️ ❗ ❓ ‼️ ⁉️ ➕ ➖ ➗ ✖️ ♻️ 🔔 🔕 🔥 💥 💦 💨 💤 🕐 ⏰ ⏳ 📍 📌 🔍 🔒 🔓 🔗 ▶️ ⏸️ ⏭️ ⏮️ ⬆️ ⬇️ ⬅️ ➡️ 🔴 🟠 🟡 🟢 🔵 🟣 ⚫ ⚪",
        "颜文字" to "(｡◕‿◕｡) (≧▽≦) (^_^) (￣▽￣) (・ω・) (｡•́︿•̀｡) (T_T) (╥﹏╥) (ง•̀_•́)ง (๑˃̵ᴗ˂̵) (´･ω･`) (づ￣3￣)づ"
    )
    private var haptic = true
    private var sound = false
    private var traditional = false
    @Volatile private var superSuggest = false
    private var autoSend = false
    private val prefs by lazy { getSharedPreferences("ime_preferences", MODE_PRIVATE) }
    private val toolbarDefaults = listOf("语音输入", "表情", "剪贴板", "手写找字", "常用语", "翻译")
    private val toolbarExtras = listOf("繁体输入", "键盘选择")
    private var toolbarItems = toolbarDefaults
    private var traditionalButton: IconButton? = null
    private val learning = HashMap<String, Int>()
    @Volatile private var learnEnabled = false
    private var clipboardHistory = false
    private data class ClipItem(val text: String, val time: Long, val pinned: Boolean)
    private val clips = ArrayList<ClipItem>()
    private val phrases = arrayListOf("你好", "谢谢", "好的", "稍等一下", "收到", "我马上回复你", "不好意思", "辛苦了")
    private var clipboardTab = false
    private var visibleClipboard: String? = null
    private val systemClipboard by lazy { getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager }
    private var watchingClipboard = false
    private val clipboardChanged = ClipboardManager.OnPrimaryClipChangedListener {
        main.post {
            if (watchingClipboard && isInputViewShown && !privateField() && clipboardHistory) {
                visibleClipboard = captureClip()
                if (panel == 5) renderKeyboard()
            }
        }
    }
    private fun startClipboardWatch() {
        if (!clipboardHistory || privateField()) {
            stopClipboardWatch()
            return
        }
        if (!watchingClipboard) {
            systemClipboard.addPrimaryClipChangedListener(clipboardChanged)
            watchingClipboard = true
        }
        visibleClipboard = captureClip()
    }
    private fun stopClipboardWatch() {
        if (watchingClipboard) {
            systemClipboard.removePrimaryClipChangedListener(clipboardChanged)
            watchingClipboard = false
        }
        visibleClipboard = null
    }
    private val traditionalConverter by lazy {
        if (Build.VERSION.SDK_INT < 29) null else runCatching {
            val type = Class.forName("android.icu.text.Transliterator")
            type.getMethod("getInstance", String::class.java).invoke(null, "Simplified-Traditional")
        }.getOrNull()
    }

    private fun notice(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun saveSettings() {
        prefs.edit().putBoolean("nine", nineKey).putInt("hand", singleHand)
            .putInt("height", keyHeight).putInt("font", keyFont).putInt("gap", keyGap)
            .putInt("lift", bottomLift).putInt("width", keyboardWidth).putBoolean("haptic", haptic)
            .putBoolean("sound", sound).putBoolean("traditional", traditional)
            .putBoolean("suggest", superSuggest).putBoolean("autosend", autoSend)
            .putBoolean("learn", learnEnabled).putBoolean("clipHistory", clipboardHistory)
            .putString("toolbar", toolbarItems.joinToString("|")).apply()
    }

    private fun loadSettings() {
        nineKey = prefs.getBoolean("nine", false)
        singleHand = prefs.getInt("hand", 0)
        keyHeight = prefs.getInt("height", 49).coerceIn(36, 72)
        keyFont = prefs.getInt("font", 20).coerceIn(14, 26)
        keyGap = prefs.getInt("gap", 2).coerceIn(1, 5)
        keyboardWidth = prefs.getInt("width", 100).coerceIn(65, 100)
        bottomLift = prefs.getInt("lift", 0).coerceIn(0,85)
        recentEmoji.clear()
        runCatching {
            val a = JSONArray(prefs.getString("recent_emoji", "[]") ?: "[]")
            for (i in 0 until minOf(a.length(), 48)) recentEmoji.add(a.getString(i))
        }
        haptic = prefs.getBoolean("haptic", true)
        sound = prefs.getBoolean("sound", false)
        traditional = prefs.getBoolean("traditional", false)
        superSuggest = prefs.getBoolean("suggest", false)
        autoSend = prefs.getBoolean("autosend", false)
        learnEnabled = prefs.getBoolean("learn", false)
        clipboardHistory = prefs.getBoolean("clipHistory", false)
        toolbarItems = prefs.getString("toolbar", null)?.split("|")
            ?.filter { it in toolbarDefaults || it in toolbarExtras }?.distinct() ?: (toolbarDefaults + toolbarExtras)
        runCatching {
            val a = JSONArray(prefs.getString("clips", "[]") ?: "[]")
            clips.clear()
            for (i in 0 until a.length()) {
                val o = a.getJSONObject(i)
                clips.add(ClipItem(o.getString("text"), o.getLong("time"), o.optBoolean("pinned")))
            }
            pruneClips()
        }
        runCatching {
            val a = JSONArray(prefs.getString("phrases", "[]") ?: "[]")
            if (a.length() > 0) {
                phrases.clear()
                for (i in 0 until a.length()) phrases.add(a.getString(i))
            }
        }
        runCatching {
            val o = JSONObject(prefs.getString("learning", "{}") ?: "{}")
            synchronized(learning) {
                learning.clear()
                for (k in o.keys()) learning[k] = o.optInt(k)
            }
        }
    }

    private fun privateField(): Boolean =
        directInput || ((currentInputEditorInfo?.imeOptions ?: 0) and
            EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0

    private fun saveClips() {
        val a = JSONArray()
        clips.forEach { a.put(JSONObject().put("text", it.text).put("time", it.time).put("pinned", it.pinned)) }
        prefs.edit().putString("clips", a.toString()).apply()
    }

    private fun pruneClips() {
        val now = System.currentTimeMillis()
        if (clips.removeAll { !it.pinned && (now - it.time >= 86400000L || now < it.time) }) saveClips()
    }

    private fun captureClip(): String? {
        if (privateField()) return null
        val clip = runCatching { systemClipboard.primaryClip }.getOrNull() ?: return null
        if (clip.itemCount == 0) return null
        if (Build.VERSION.SDK_INT >= 24 && (clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true ||
                    clip.description.extras?.getBoolean("com.android.launcher3.IS_SENSITIVE") == true)) return null
        val text = clip.getItemAt(0).text?.toString()?.take(8000) ?: return null
        if (clipboardHistory && text.isNotBlank()) {
            pruneClips()
            val stamp = if (Build.VERSION.SDK_INT >= 26) clip.description.timestamp else System.currentTimeMillis()
            val now = System.currentTimeMillis()
            val copiedAt = stamp.takeIf { it in 1..now } ?: now
            val old = clips.firstOrNull { it.text == text }
            if (old != null && old.time == copiedAt) return text
            if (old?.pinned != true && now - copiedAt >= 86400000L) return text
            clips.removeAll { it.text == text }
            clips.add(0, ClipItem(text, copiedAt, old?.pinned == true))
            val excess = clips.filterNot { it.pinned }.drop(60)
            clips.removeAll(excess.toSet())
            saveClips()
        }
        return text
    }

    private fun convert(text: String): String {
        if (!traditional) return text
        return runCatching {
            val c = traditionalConverter ?: return text
            c.javaClass.getMethod("transliterate", String::class.java).invoke(c, text) as String
        }.getOrDefault(text)
    }

    private var symbolCategory = 0
    private val recentSymbols = ArrayList<String>()
    private var directInput = false
    @Volatile private var index: PackedPinyin? = null
    @Volatile private var importedWords: Map<String, List<String>> = emptyMap()
    private var importRefreshInFlight = false
    private var loadedImportsRevision = -1L
    private fun refreshImportedWords() {
        val revision = LocalLexicon.userRevision
        if (!::lexicon.isInitialized || revision == loadedImportsRevision ||
            importRefreshInFlight || worker.isShutdown) return
        importRefreshInFlight = true
        worker.execute {
            val snapshot = runCatching { lexicon.userEntries() }.getOrNull()
            main.post {
                importRefreshInFlight = false
                if (worker.isShutdown) return@post
                if (revision != LocalLexicon.userRevision) {
                    refreshImportedWords()
                } else if (snapshot != null) {
                    loadedImportsRevision = revision
                    importedWords = snapshot
                    if (composing.isNotEmpty()) refreshCandidates()
                }
            }
        }
    }
    private lateinit var keyboardSurface: KeyboardSurface
    private lateinit var toolbar: LinearLayout
    private lateinit var candidatePanel: LinearLayout
    private var shifted = false
    private var currentCandidates: List<PinyinComposer.Choice> = emptyList()
    private var activeQuery: String? = null
    private lateinit var composingLabel: TextView
    private lateinit var candidateRow: LinearLayout
    private lateinit var candidateScroll: HorizontalScrollView
    private lateinit var expand: TextView
    private lateinit var more: GridView
    private lateinit var grid: CandidateAdapter
    private lateinit var keyArea: LinearLayout
    private lateinit var panelHost: FrameLayout
    private enum class Layout { LETTERS, NINE, SYMBOLS, NUMBERS, PHONE, DATE, MENU, MORE, PICKER }
    private val keyboardCache = java.util.EnumMap<Layout, LinearLayout>(Layout::class.java)
    private var sizeStamp = -1
    private var editorClass = InputType.TYPE_CLASS_TEXT
    private val letterViews = ArrayList<TextView>(26)
    private val upperLetters = "QWERTYUIOPASDFGHJKLZXCVBNM".map { it.toString() }
    private val lowerLetters = upperLetters.map { it.lowercase() }
    private var displayedLower: Boolean? = null
    private var commaKey: TextView? = null
    private var shiftKey: TextView? = null
    private var languageKey: TextView? = null
    private var enterKey: TextView? = null
    private var activePress: View? = null
    private var longSpace: Runnable? = null
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }
    private var candidatesSelectable = false
    private var candidatesFinal = false
    private var learningSave: Runnable? = null
    private fun persistLearningSoon() {
        learningSave?.let { main.removeCallbacks(it) }
        val task = Runnable {
            val snapshot = synchronized(learning) { HashMap(learning) }
            if (!worker.isShutdown) worker.execute {
                prefs.edit().putString("learning", JSONObject(snapshot as Map<*, *>).toString()).apply()
            }
        }
        learningSave = task
        main.postDelayed(task, 600L)
    }
    private lateinit var lexicon: LocalLexicon
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    

    // Fast, offline, curated core: usable immediately, including on the first launch
    // while a worker opens the read-only dictionary in the APK.
    private val basicWords = linkedMapOf(
        "ni" to listOf("你", "尼", "呢"),
        "hao" to listOf("好", "号", "浩"),
        "nihao" to listOf("你好"),
        "xian" to listOf("先", "现", "线", "县", "险", "西安"),
        "xi" to listOf("西", "系", "喜", "习", "洗"),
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
        "youhua" to listOf("优化"),
        "lianxu" to listOf("连续"),
        "dazhongwen" to listOf("打中文"),
        "lianxudazhongwen" to listOf("连续打中文"),
        "lxdzw" to listOf("连续打中文"),
        "nzgsm" to listOf("你在干什么"),
        "nizaiganshenme" to listOf("你在干什么"),
        "jtwscf" to listOf("今天晚上吃饭"),
        "jintianwanshangchifan" to listOf("今天晚上吃饭"),
        "wzdl" to listOf("我知道了"),
        "wozhidaole" to listOf("我知道了"),
        "wsm" to listOf("为什么"),
        "weishenme" to listOf("为什么"),
        "srf" to listOf("输入法"),
        "zmd" to listOf("怎么的"),
        "bzd" to listOf("不知道"),
        "buzhidao" to listOf("不知道"),
        "mtyqw" to listOf("明天一起玩"),
        "mingtianyiqiwan" to listOf("明天一起玩"),
        "wxy" to listOf("我需要"),
        "woxuyao" to listOf("我需要"),
        "nzgm" to listOf("你在干嘛"),
        "zgc" to listOf("这个词"),
        "zhegeci" to listOf("这个词"),
        "xx" to listOf("谢谢"),
        "ky" to listOf("可以"),
        "jt" to listOf("今天"),
        "sha" to listOf("啥", "杀", "傻", "沙", "莎", "纱", "砂", "煞", "刹"),
        "sh" to listOf("是", "啥", "说", "上", "谁", "时", "事", "生活", "时候"),
        "zh" to listOf("这", "中", "找", "真", "知道", "只", "着", "之后"),
        "ch" to listOf("吃", "出", "车", "成", "差", "长", "从", "常"),
        "wan" to listOf("玩", "完", "晚", "万", "碗"),
        "wanyi" to listOf("玩意", "万一"),
        "dong" to listOf("懂", "动", "东", "冬", "栋"),
        "gen" to listOf("跟", "根"),
        "cai" to listOf("才", "菜", "踩", "猜"),
        "shen" to listOf("什", "身", "神", "深", "甚"),
        "ge" to listOf("个", "哥", "各", "歌", "隔", "割", "咯"),
        "haole" to listOf("好了"),
        "kanhao" to listOf("看好"),
        "o" to listOf("哦", "噢", "喔", "o", "O"),
        "ok" to listOf("OK", "👌", "欧克"),
        "app" to listOf("App", "APP"),
        "apk" to listOf("APK"),
        "wifi" to listOf("WiFi", "Wi-Fi"),
        "usb" to listOf("USB"),
        "pdf" to listOf("PDF"),
        "hi" to listOf("嗨", "Hi"),
        "hello" to listOf("Hello", "你好")
    ).apply {
        for ((key, words) in PinyinDisplay.phrases) {
            this[key] = (this[key].orEmpty() + words).distinct()
        }
    }

    private val basicDigits by lazy {
        basicWords.entries.groupBy { PinyinIndex.toDigits(it.key) }
            .mapValues { (_, entries) -> entries.flatMap { it.value }.distinct() }
    }

    private val inlineVoice by lazy { InlineWhisper(this) }
    private lateinit var voiceBar: LinearLayout
    private lateinit var voiceStatus: TextView
    private lateinit var voiceStop: TextView
    private var voiceSession = 0
    private var voiceActive = false
    private fun cancelInlineVoice() {
        if (!voiceActive) return
        voiceSession++
        voiceActive = false
        inlineVoice.cancel()
        if (::voiceBar.isInitialized) voiceBar.visibility = View.GONE
        if (::toolbar.isInitialized) toolbar.visibility =
            if (panel >= 6 || panel == 5 || composing.isNotEmpty()) View.GONE else View.VISIBLE
    }

    override fun onCreateInputView(): View {
        ink?.clear(false)
        ink = null
        strokeCode = ""
        strokeGeneration++
        loadSettings()
        keyboardCache.clear()
        endPress(false)
        resetLetters()
        if (!::lexicon.isInitialized) {
            lexicon = LocalLexicon(this)
            worker.execute {
                try {
                    index = assets.openFd("pinyin.jidx").use { asset ->
                        java.io.FileInputStream(asset.fileDescriptor).use { stream ->
                            val buffer = stream.channel.map(java.nio.channels.FileChannel.MapMode.READ_ONLY,
                                asset.startOffset, asset.length)
                            PackedPinyin(buffer)
                        }
                    }
                    // Remove obsolete rebuilt indexes left by an in-place upgrade.
                    cacheDir.listFiles()?.filter { it.name.startsWith("pinyin-index-format1-") }
                        ?.forEach { it.delete() }
                } catch (e: Exception) {
                    android.util.Log.e("JarvisIME", "Offline dictionary load failed", e)
                }
                main.post { if (!worker.isShutdown && composing.isNotEmpty()) refreshCandidates() }
            }
        }

        val root = KeyboardSurface(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(3), 0, dp(3), dp(44 + bottomLift))
            setBackgroundColor(SURFACE)
        }
        keyboardSurface = root
        toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        populateToolbar()
        headerArea = FrameLayout(this)
        root.addView(headerArea, LinearLayout.LayoutParams(-1, dp(57)))
        headerArea.addView(toolbar, android.widget.FrameLayout.LayoutParams(-1, -1))
        voiceBar = makeRow().apply { visibility = View.GONE }
        voiceStatus = TextView(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            textSize = 14f
            setSingleLine(true)
            setPadding(dp(8), 0, dp(4), 0)
            setTextColor(Color.rgb(35, 63, 105))
        }
        voiceBar.addView(voiceStatus, LinearLayout.LayoutParams(0, dp(44), 1f))
        voiceStop = tool("结束") {
            if (voiceActive) { voiceStop.isEnabled = false; inlineVoice.stop(); voiceStatus.text = "正在处理…" }
        }
        voiceBar.addView(voiceStop, LinearLayout.LayoutParams(dp(58), dp(40)))
        voiceBar.addView(tool("取消") { cancelInlineVoice() }, LinearLayout.LayoutParams(dp(58), dp(40)))
        headerArea.addView(voiceBar, android.widget.FrameLayout.LayoutParams(-1, -1))
        candidatePanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        composingLabel = TextView(this).apply {
            textSize = 15f
            includeFontPadding = false
            gravity = Gravity.CENTER_VERTICAL
            setSingleLine(true)
            setTextColor(Color.BLACK)
            setPadding(dp(2), 0, dp(3), 0)
            setOnClickListener { if (composing.isNotEmpty()) handleEnter() }
            contentDescription = "输入原拼音"
        }
        candidatePanel.addView(composingLabel, LinearLayout.LayoutParams(-1, dp(20)))
        candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        candidateRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll.addView(candidateRow)
        val candidateStrip = makeRow()
        candidateStrip.addView(candidateScroll, LinearLayout.LayoutParams(0, dp(37), 1f))
        expand = IconButton(this, "收起", 0, 20, INK).apply {
            contentDescription = "展开候选"
            setTextColor(Color.rgb(44, 60, 85))
            bindTap(this) {
                if (more.visibility == View.VISIBLE) collapseCandidates()
                else if (candidateQuery == composing && candidatesSelectable && !selections.pending) {
                    endPress(false)
                    stopDeleteRepeat()
                    more.layoutParams.height = 4 * dp(keyHeight + 6)
                    grid.notifyDataSetChanged()
                    more.setSelection(0)
                    more.visibility = View.VISIBLE
                    panelHost.visibility = View.GONE
                    expand.rotation = 180f
                    expand.contentDescription = "收起候选"
                }
            }
        }
        candidateStrip.addView(expand, LinearLayout.LayoutParams(dp(42), dp(37)))
        candidatePanel.addView(candidateStrip, LinearLayout.LayoutParams(-1, dp(37)))
        headerArea.addView(candidatePanel, android.widget.FrameLayout.LayoutParams(-1, -1))

        panelHost = FrameLayout(this)
        root.addView(panelHost, LinearLayout.LayoutParams(-1, -2))
        grid = CandidateAdapter()
        more = GridView(this).apply {
            visibility = View.GONE
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(77)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            horizontalSpacing = dp(3)
            verticalSpacing = dp(3)
            adapter = grid
        }
        root.addView(more, LinearLayout.LayoutParams(-1, 4 * dp(keyHeight + 6)))
        renderKeyboard()
        clearCandidates()
        adjustment = null
        deck = FrameLayout(this).apply {
            addView(root, FrameLayout.LayoutParams(-1, -2))
        }
        return deck
    }

    private fun collapseCandidates() {
        if (!::more.isInitialized || more.visibility != View.VISIBLE) return
        more.visibility = View.GONE
        panelHost.visibility = View.VISIBLE
        expand.rotation = 0f
        expand.contentDescription = "展开候选"
    }

    private inner class CandidateAdapter : BaseAdapter() {
        override fun getCount(): Int = currentCandidates.size
        override fun getItem(position: Int) = currentCandidates[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, reused: View?, parent: ViewGroup): View {
            val cell = reused as? TextView ?: TextView(this@JarvisImeService).apply {
                gravity = Gravity.CENTER
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                background = keyBackground(Color.WHITE)
                setPadding(dp(3), 0, dp(3), 0)
                layoutParams = android.widget.AbsListView.LayoutParams(-1, dp(48))
                bindChoice(this) {
                    if (more.visibility == View.VISIBLE && candidatesSelectable && candidateQuery == composing)
                        (tag as? PinyinComposer.Choice)?.let { commitChoice(it) }
                }
            }
            val option = getItem(position)
            cell.tag = option
            val raw = candidateQuery == option.text
            cell.text = if (raw) "原拼音" else convert(option.text)
            cell.textSize = if (raw || option.text.length > 4) 14f else 18f
            cell.setTextColor(if (position == 0) Color.rgb(68, 124, 253) else Color.rgb(33, 38, 45))
            return cell
        }
    }

    private fun createKeyArea(): LinearLayout = object : LinearLayout(this) {
            private var downX = 0f
            private var downY = 0f
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                if (panel != 6) return super.onInterceptTouchEvent(ev)
                if (ev.actionMasked == MotionEvent.ACTION_DOWN) { downX = ev.x; downY = ev.y }
                if (ev.actionMasked == MotionEvent.ACTION_MOVE &&
                    kotlin.math.abs(ev.x - downX) > dp(25) &&
                    kotlin.math.abs(ev.x - downX) > kotlin.math.abs(ev.y - downY)) return true
                return false
            }
            override fun onTouchEvent(ev: MotionEvent): Boolean {
                if (panel != 6) return super.onTouchEvent(ev)
                if (ev.actionMasked == MotionEvent.ACTION_UP &&
                    kotlin.math.abs(ev.x - downX) > dp(35)) {
                    menuPage = if (ev.x < downX) 1 else 0
                    renderKeyboard()
                }
                return true
            }
        }.apply { orientation = LinearLayout.VERTICAL }
    private fun rounded(color: Int, radius: Int = 8): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }

    // Capture the item under the finger. A late decoder result may rebind this
    // view before ACTION_UP. Horizontal scrolling still cancels through Android.
    private fun bindChoice(view: TextView, action: () -> Unit) {
        var pressed: Any? = null
        var epoch = -1
        view.isSoundEffectsEnabled = false
        view.setOnClickListener { action() }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    endPress(true)
                    pressed = v.tag
                    epoch = if (panel == 13 || panel == 14) strokeGeneration else generation
                    v.isPressed = true
                }
                MotionEvent.ACTION_CANCEL -> { pressed = null; v.isPressed = false }
                MotionEvent.ACTION_MOVE -> if (e.x < -dp(6) || e.x > v.width + dp(6) ||
                        e.y < -dp(6) || e.y > v.height + dp(6)) {
                    pressed = null
                    v.isPressed = false
                }
                MotionEvent.ACTION_UP -> {
                    val current = if (panel == 13 || panel == 14) strokeGeneration else generation
                    val same = epoch == current && pressed != null && v.tag == pressed && v.visibility == View.VISIBLE
                    pressed = null
                    v.isPressed = false
                    if (same) {
                        if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        v.performClick()
                    }
                }
            }
            true
        }
    }

    private fun bindTap(view: TextView, action: () -> Unit) {
        view.isSoundEffectsEnabled = false
        view.isHapticFeedbackEnabled = true
        view.setOnTouchListener { v, event ->
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                endPress(true)
                if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (sound) audioManager.playSoundEffect(android.media.AudioManager.FX_KEY_CLICK, 0.35f)
            }
            false
        }
        view.setOnClickListener {
            if (voiceActive && view !== voiceStop && (!::voiceBar.isInitialized || view.parent !== voiceBar)) cancelInlineVoice()
            action()
        }
    }

    // Two thumbs may lift in reverse order. Settle the first valid key as soon
    // as the next key goes down, ignoring its later UP. A slide out cancels it.
    private fun endPress(commit: Boolean) {
        longSpace?.let { main.removeCallbacks(it) }
        longSpace = null
        val old = activePress ?: return
        activePress = null
        val valid = old.isPressed
        old.isPressed = false
        if (::keyboardSurface.isInitialized) keyboardSurface.dismiss(!commit || !valid)
        if (commit && valid) old.performClick()
    }

    private fun bindTypingKey(view: TextView, space: Boolean, action: () -> Unit) {
        view.isSoundEffectsEnabled = false
        view.setOnClickListener {
            if (voiceActive) cancelInlineVoice()
            action()
        }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val previousArea = keyArea
                    endPress(true)
                    if (previousArea !== keyArea) return@setOnTouchListener true
                    activePress = v
                    v.isPressed = true
                    if (panel == 0 && !directInput && view in letterViews) keyboardSurface.preview(view)
                    else keyboardSurface.dismiss()
                    if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    if (sound) audioManager.playSoundEffect(android.media.AudioManager.FX_KEY_CLICK, 0.35f)
                    if (view === commaKey && !directInput) {
                        val task = Runnable {
                            if (activePress === v && v.isPressed) {
                                endPress(false)
                                typeSymbol(if (englishMode) "." else "。")
                            }
                        }
                        longSpace = task
                        main.postDelayed(task, 315L)
                    }
                    if (space) {
                        val task = Runnable {
                            if (activePress === v && v.isPressed) {
                                endPress(false)
                                v.performLongClick()
                            }
                        }
                        longSpace = task
                        main.postDelayed(task, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                    }
                }
                MotionEvent.ACTION_MOVE -> if (activePress === v) {
                    if (view === commaKey && !directInput && e.y < -dp(3)) {
                        endPress(false)
                        typeSymbol(if (englishMode) "." else "。")
                        return@setOnTouchListener true
                    }
                    val slop = dp(8)
                    v.isPressed = e.x >= -slop && e.x <= v.width + slop &&
                        e.y >= -slop && e.y <= v.height + slop
                    if (!v.isPressed) {
                        keyboardSurface.dismiss()
                        longSpace?.let { main.removeCallbacks(it) }
                        longSpace = null
                    }
                }
                MotionEvent.ACTION_UP -> if (activePress === v) endPress(true)
                MotionEvent.ACTION_CANCEL -> if (activePress === v) endPress(false)
            }
            true
        }
    }

    private var repeatDelete: Runnable? = null
    private fun stopDeleteRepeat() {
        repeatDelete?.let { main.removeCallbacks(it) }
        repeatDelete = null
    }

    private fun bindRepeatDelete(view: TextView, action: () -> Unit) {
        var held = false
        var repeated = false
        view.setOnClickListener { action() }
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    endPress(true)
                    stopDeleteRepeat()
                    held = true
                    repeated = false
                    v.isPressed = true
                    if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    val task = object : Runnable {
                        override fun run() {
                            if (!held || !v.isAttachedToWindow || repeatDelete !== this) return
                            repeated = true
                            action()
                            main.postDelayed(this, 55L)
                        }
                    }
                    repeatDelete = task
                    main.postDelayed(task, 330L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (event.x < -dp(16) || event.y < -dp(16) ||
                        event.x > v.width + dp(16) || event.y > v.height + dp(16)) {
                        held = false
                        v.isPressed = false
                        stopDeleteRepeat()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val tap = held && !repeated
                    held = false
                    v.isPressed = false
                    stopDeleteRepeat()
                    if (tap) v.performClick()
                    true
                }
                MotionEvent.ACTION_CANCEL -> {
                    held = false
                    v.isPressed = false
                    stopDeleteRepeat()
                    true
                }
                else -> true
            }
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                if (held) { held = false; stopDeleteRepeat() }
            }
        })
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
        val blue = label == "←" && panel in listOf(1, 4, 14)
        val view = Keycap(this, keyGap, special, panel == 0 && !nineKey, blue).apply {
            text = label
            gravity = Gravity.CENTER
            setSingleLine(true)
            textSize = if (label.length > 1) (keyFont * .76f) else keyFont.toFloat()
            setTextColor(if (blue) Color.WHITE else Color.rgb(8, 9, 11))
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
            setPadding(0, 0, 0, 0)
            isSoundEffectsEnabled = false
            if (label == "⌫") bindRepeatDelete(this, action)
            else if (panel in 0..3) bindTypingKey(this, label == "空格", action)
            else bindTap(this, action)
        }
        row.addView(view, LinearLayout.LayoutParams(0, dp(keyHeight + 6), weight))
        return view
    }

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
    }

    private fun switchPanel(target: Int) {
        if (composing.isNotEmpty()) finishPinyin()
        if (panel == 13 || target == 13 || panel == 14 || target == 14) {
            ink?.clear(false)
            ink = null
            strokeSearch?.cancel(true)
            strokeGeneration++
            strokeCode = ""
        }
        if (target == 5 && panel != 5) visibleClipboard = captureClip()
        panel = target
        renderKeyboard()
    }

    private fun symbol(value: String) {
        if (!privateField()) {
            recentSymbols.remove(value)
            recentSymbols.add(0, value)
            if (recentSymbols.size > 30) recentSymbols.removeAt(recentSymbols.lastIndex)
        }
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

    private fun layoutForPanel(): Layout? = when (panel) {
        0 -> if (nineKey && !englishMode && !directInput) Layout.NINE else Layout.LETTERS
        1 -> Layout.SYMBOLS
        3 -> when (editorClass) {
            InputType.TYPE_CLASS_PHONE -> Layout.PHONE
            InputType.TYPE_CLASS_DATETIME -> Layout.DATE
            else -> Layout.NUMBERS
        }
        6 -> if (menuPage == 0) Layout.MENU else Layout.MORE
        7 -> null
        else -> null // Never retain clipboard, phrases or other dynamic panels.
    }

    private fun resetLetters() {
        letterViews.clear()
        displayedLower = null
        commaKey = null
        shiftKey = null
        languageKey = null
        enterKey = null
    }

    private fun TextView.updateLabel(value: String) {
        if (text.toString() != value) text = value
    }

    private fun updateShiftLabel() {
        val segment = composing.isNotEmpty() && !englishMode && !directInput
        shiftKey?.apply {
            val next = if (segment) "分词" else if (shifted) "⬆" else "⇧"
            if (text.toString() != next) {
                text = next
                textSize = if (segment) keyFont * .73f else keyFont.toFloat()
            }
        }
    }

    private fun updateLetters() {
        val latin = englishMode || directInput
        val lower = latin && !shifted
        if (displayedLower != lower) {
            val labels = if (lower) lowerLetters else upperLetters
            letterViews.forEachIndexed { i, v -> v.updateLabel(labels[i]) }
            displayedLower = lower
        }
        shiftKey?.isSelected = shifted
        updateShiftLabel()
        commaKey?.updateLabel(if (latin) "," else "，")
        languageKey?.apply {
            isEnabled = !directInput
            alpha = if (directInput) .55f else 1f
            contentDescription = if (directInput) "英文直输" else if (latin) "切换到中文" else "切换到英文"
            updateLabel(if (directInput) "英" else if (latin) "英/中" else "中/英")
        }
        refreshEnter()
    }

    private fun refreshEnter() {
        if (composing.isNotEmpty()) {
            enterKey?.updateLabel("确定")
            return
        }
        val options = currentInputEditorInfo?.imeOptions ?: 0
        val action = if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) 0
            else options and EditorInfo.IME_MASK_ACTION
        enterKey?.updateLabel(when (action) {
            EditorInfo.IME_ACTION_SEARCH -> "搜索"
            EditorInfo.IME_ACTION_SEND -> "发送"
            EditorInfo.IME_ACTION_GO -> "前往"
            EditorInfo.IME_ACTION_NEXT -> "下一项"
            EditorInfo.IME_ACTION_DONE -> "完成"
            else -> "换行"
        })
    }

    private fun renderKeyboard() {
        if (!::panelHost.isInitialized) return
        keyboardSurface.dismiss()
        collapseCandidates()
        panelHost.minimumHeight = 4 * dp(keyHeight + 6) + if (panel >= 5) dp(57) else 0
        if (voiceActive) cancelInlineVoice()
        headerArea.visibility = if (panel >= 5) View.GONE else View.VISIBLE
        toolbar.visibility = if (panel >= 5 || composing.isNotEmpty()) View.GONE else View.VISIBLE
        val width = if (singleHand == 0) keyboardWidth else minOf(keyboardWidth, 80)
        val inset = resources.displayMetrics.widthPixels * (100 - width) / 100
        panelHost.setPadding(if (singleHand == 2) inset else if (singleHand == 0) inset / 2 else 0, 0,
            if (singleHand == 1) inset else if (singleHand == 0) inset - inset / 2 else 0, 0)
        val stamp = (keyHeight * 100 + keyFont) * 10 + keyGap
        if (sizeStamp != stamp) {
            panelHost.removeAllViews()
            keyboardCache.clear()
            resetLetters()
            sizeStamp = stamp
        }
        val layout = layoutForPanel()
        val cached = layout?.let { keyboardCache[it] }
        if (cached != null && ::keyArea.isInitialized && cached === keyArea) {
            if (layout == Layout.LETTERS) updateLetters()
            return
        }
        endPress(false)
        stopDeleteRepeat()
        if (::keyArea.isInitialized && keyArea.parent === panelHost) {
            if (keyboardCache.containsValue(keyArea)) keyArea.visibility = View.GONE
            else panelHost.removeView(keyArea)
        }
        if (cached != null) {
            keyArea = cached
            if (layout == Layout.LETTERS) updateLetters()
            cached.visibility = View.VISIBLE
            return
        }
        keyArea = createKeyArea()
        panelHost.addView(keyArea, FrameLayout.LayoutParams(-1, -2))
        if (layout != null) keyboardCache[layout] = keyArea
        if (layout == Layout.NINE) {
            renderNineKey()
            return
        }
        when (panel) {
            0 -> {
                listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { index, letters ->
                    val row = makeRow()
                    if (index == 1) {
                        row.weightSum = 10f
                        row.addView(View(this), LinearLayout.LayoutParams(0, 1, .5f))
                    }
                    if (index == 2) shiftKey = addKey(row, "⇧", 1.5f, true) {
                        if (composing.isEmpty()) {
                            shifted = !shifted
                            renderKeyboard()
                        } else if (!composing.endsWith("'") && composing.length < 71 &&
                            (!selections.pending || selections.query(composing) != composing)) {
                            typeCharacter(39.toChar())
                        }
                    }
                    letters.forEach { ch ->
                        val label = if ((englishMode || directInput) && !shifted)
                            ch.toString() else ch.uppercaseChar().toString()
                        letterViews.add(addKey(row, label) { typeCharacter(ch) })
                    }
                    if (index == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, .5f))
                    if (index == 2) addKey(row, "⌫", 1.5f, true) { deleteCharacter() }
                    keyArea.addView(row)
                }
                val bottom = makeRow()
                addKey(bottom, "123", 1.97f, true) { switchPanel(1) }
                commaKey = addKey(bottom, "，", 1.07f) {
                    typeSymbol(if (englishMode || directInput) "," else "，")
                }
                addSpace(bottom, 3.79f)
                languageKey = addKey(bottom, "中/英", 1.08f, false) {
                    if (composing.isNotEmpty()) finishPinyin()
                    englishMode = !englishMode
                    shifted = false
                    clearCandidates()
                    renderKeyboard()
                }
                enterKey = addKey(bottom, "换行", 2.09f, true) { handleEnter() }
                keyArea.addView(bottom)
                updateLetters()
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
                val rows = when (layout) {
                    Layout.PHONE -> listOf("1 2 3 ⌫", "4 5 6 +", "7 8 9 ↵", "* 0 # ←")
                    Layout.DATE -> listOf("1 2 3 ⌫", "4 5 6 -", "7 8 9 /", "← 0 : ↵")
                    else -> listOf("1 2 3 ⌫", "4 5 6 -", "7 8 9 +", "← 0 . ↵")
                }
                rows.forEach { keys ->
                    val row = makeRow()
                    keys.split(" ").forEach { item ->
                        addKey(row, item, special = item == "←" || item == "⌫") {
                            when (item) {
                                "←" -> switchPanel(1)
                                "↵" -> handleEnter()
                                "⌫" -> deleteCharacter()
                                else -> symbol(item)
                            }
                        }
                    }
                    keyArea.addView(row)
                }
            }
            4 -> renderEmoji()
            5 -> renderClipboard()
            6 -> renderMenu()
            7 -> renderKeyboardSelection()
            8 -> renderPhrases()
            9 -> renderSettings()
            10 -> renderToolbarSettings()
            11 -> renderSizeSettings()
            12 -> renderHelp()
            13 -> renderStroke()
            14 -> renderHandwriting()
        }
    }

    private fun renderEmoji() {
        val tabs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val bar = makeRow()
        emojiPages.forEachIndexed { i, page ->
            val tab = tool((if (i == emojiCategory) "✓" else "") + page.first) {
                emojiCategory = i; renderKeyboard()
            }
            bar.addView(tab, LinearLayout.LayoutParams(dp(58), dp(34)))
        }
        tabs.addView(bar)
        keyArea.addView(tabs)
        tabs.post { tabs.smoothScrollTo(dp(58) * (emojiCategory - 2).coerceAtLeast(0), 0) }
        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val entries = if (emojiCategory == 0) recentEmoji.toList().ifEmpty {
            emojiPages[1].second.split(' ').take(24)
        } else emojiPages[emojiCategory].second.split(' ')
        val columns = if (emojiCategory == emojiPages.lastIndex) 2 else 8
        entries.chunked(columns).forEach { group ->
            val row = makeRow()
            group.forEach { emoji ->
                val cell = tool(emoji) {
                    typeSymbol(emoji)
                    if (!privateField()) {
                        recentEmoji.remove(emoji); recentEmoji.add(0, emoji)
                        if (recentEmoji.size > 48) recentEmoji.removeAt(recentEmoji.lastIndex)
                        prefs.edit().putString("recent_emoji", JSONArray(recentEmoji).toString()).apply()
                    }
                }
                cell.textSize = if (columns == 2) 15f else 25f
                row.addView(cell, LinearLayout.LayoutParams(0, dp(43), 1f))
            }
            repeat(columns - group.size) {
                row.addView(View(this), LinearLayout.LayoutParams(0, dp(43), 1f))
            }
            content.addView(row)
        }
        scroll.addView(content)
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1, dp(keyHeight * 3)))
        val row = makeRow()
        addKey(row, "←", 1.2f, true) { switchPanel(0) }
        addSpace(row)
        addKey(row, "⌫", 1.2f, true) { deleteCharacter() }
        keyArea.addView(row)
    }

    private fun iconButton(name: String, action: () -> Unit): IconButton {
        val button = IconButton(this, name, 31, 18, INK, Color.WHITE)
        bindTap(button, action)
        return button
    }

    private fun populateToolbar() {
        toolbar.removeAllViews()
        traditionalButton = null
        fun item(name: String): IconButton {
            val button = IconButton(this, name)
            if (name == "繁体输入") {
                button.icon = if (traditional) name else "简"
                traditionalButton = button
            }
            bindTap(button) {
                when (name) {
                    "菜单" -> { menuPage = 0; switchPanel(6) }
                    "收起" -> requestHideSelf(0)
                    else -> runMenu(name)
                }
            }
            return button
        }
        toolbar.addView(item("菜单"), LinearLayout.LayoutParams(0, -1, 1.08f))
        val rail = makeRow()
        val window = object : HorizontalScrollView(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val size = View.MeasureSpec.getSize(widthMeasureSpec)
                val count = rail.childCount
                if (count > 0 && size > 0) {
                    val slots = minOf(6, count)
                    for (i in 0 until count) {
                        val child = rail.getChildAt(i)
                        val space = (i + 1) * size / slots - i * size / slots
                        if (child.layoutParams.width != space) child.layoutParams.width = space
                    }
                }
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            }
        }
        window.isHorizontalScrollBarEnabled = false
        window.overScrollMode = View.OVER_SCROLL_NEVER
        toolbarItems.forEach { rail.addView(item(it), LinearLayout.LayoutParams(dp(44), -1)) }
        window.addView(rail, FrameLayout.LayoutParams(-2, -1))
        toolbar.addView(window, LinearLayout.LayoutParams(0, -1, 6f))
        toolbar.addView(item("收起"), LinearLayout.LayoutParams(0, -1, 1.08f))
    }

    // Menu, handwriting, clipboard and alphabet occupy the same window. Avoid
    // moving the target editor when the user quickly switches between them.
    private fun deckHeight() = 4 * dp(keyHeight + 6) + dp(57)
    private fun menuHeader(back: Int) {
        val row = makeRow()
        row.addView(iconButton("返回") { switchPanel(back) }, LinearLayout.LayoutParams(dp(48), -1))
        row.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        row.addView(iconButton("用户设置") { switchPanel(9) }, LinearLayout.LayoutParams(dp(48), -1))
        keyArea.addView(row, LinearLayout.LayoutParams(-1, dp(57)))
    }

    private fun header(title: String, back: Int = 6) {
        val row = makeRow()
        row.addView(tool("‹") { switchPanel(back) }, LinearLayout.LayoutParams(dp(36), dp(34)))
        row.addView(TextView(this).apply {
            text = title
            gravity = Gravity.CENTER
            textSize = 15f
            setTextColor(Color.rgb(35, 39, 47))
        }, LinearLayout.LayoutParams(0, dp(38), 1f))
        row.addView(tool("⌄") { requestHideSelf(0) }, LinearLayout.LayoutParams(dp(36), dp(34)))
        keyArea.addView(row)
    }

    private fun tiles(entries: List<String>, selected: String? = null, action: (String) -> Unit) {
        val available = deckHeight() - dp(57)
        val unit = (available * .314f).toInt()
        val top = (available * .084f).toInt()
        repeat(2) { line ->
            val row = makeRow()
            row.setPadding(dp(16), 0, dp(16), 0)
            for (col in 0..3) {
                val name = entries.getOrNull(4*line+col)
                val tone = if (name == selected) ACCENT else INK
                val cell = if (name == null) View(this) else LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = keyBackground(Color.rgb(250,250,251), 15)
                    addView(IconButton(context, name, 0, 21, tone).apply {
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                    }, LinearLayout.LayoutParams(-1, dp(28)))
                    addView(TextView(context).apply {
                        text = name
                        includeFontPadding = false
                        setSingleLine(true)
                        textSize = 10.5f
                        gravity = Gravity.CENTER
                        setTextColor(tone)
                    }, LinearLayout.LayoutParams(-1, dp(19)))
                    setOnClickListener {
                        if (haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        action(name)
                    }
                    contentDescription = name
                }
                row.addView(cell, LinearLayout.LayoutParams(0, -1, 1f).apply {
                    setMargins(dp(7), 0, dp(7), 0)
                })
            }
            keyArea.addView(row, LinearLayout.LayoutParams(-1, unit).apply {
                topMargin = if (line == 0) top else (available*.07f).toInt()
            })
        }
    }

    private fun renderMenu() {
        menuHeader(0)
        val entries = if (menuPage == 0) listOf(
            "语音输入", "表情", "键盘选择", "智能整理",
            "常用语", "剪贴板", "定制工具栏", "手写找字"
        ) else listOf(
            "超级联想", "翻译", "繁体输入", "键盘调节",
            "单手模式", "说完即发", "更多设置", "帮助与反馈"
        )
        tiles(entries) { runMenu(it) }
        val dots = makeRow()
        for (i in 0..1) dots.addView(View(this).apply {
            background = rounded(if (menuPage == i) MUTED else 0xffbcc0c5.toInt(), 4)
        }, LinearLayout.LayoutParams(dp(4), dp(4)).apply { setMargins(dp(4),0,dp(4),0) })
        dots.contentDescription = if (menuPage == 0) "下一页" else "上一页"
        dots.setOnClickListener { menuPage = 1 - menuPage; renderKeyboard() }
        keyArea.addView(dots, LinearLayout.LayoutParams(-1, (4 * dp(keyHeight+6)*.19f).toInt()))
    }

    private fun launchTranslation() {
        if (privateField()) { notice("隐私输入框禁用翻译"); return }
        val value = currentInputConnection?.getSelectedText(0)?.toString()?.take(2000)
        if (value.isNullOrBlank()) { notice("选中文字后再点翻译，可选择手机上的翻译应用"); return }
        val request = Intent(Intent.ACTION_PROCESS_TEXT).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_PROCESS_TEXT, value)
            putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
        }
        if (request.resolveActivity(packageManager) == null) {
            notice("手机没有可处理所选文字的应用")
            return
        }
        runCatching {
            startActivity(Intent.createChooser(request, "将选中文字交给翻译应用")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { notice("无法打开翻译应用") }
    }

    private fun runMenu(name: String) {
        when (name) {
            "语音输入" -> launchVoiceInput()
            "表情" -> switchPanel(4)
            "键盘选择" -> switchPanel(7)
            "常用语" -> switchPanel(8)
            "剪贴板" -> switchPanel(5)
            "定制工具栏" -> switchPanel(10)
            "键盘调节" -> showAdjustment()
            "单手模式" -> switchPanel(11)
            "更多设置" -> switchPanel(9)
            "帮助与反馈" -> switchPanel(12)
            "繁体输入" -> {
                if (traditionalConverter == null) { notice("系统不支持本地繁简转换"); return }
                traditional = !traditional; saveSettings()
                traditionalButton?.apply { icon = if (traditional) "繁体输入" else "简"; invalidate() }
                notice(if (traditional) "繁体输入已开启" else "简体输入已开启"); switchPanel(0)
            }
            "超级联想" -> {
                superSuggest = !superSuggest; saveSettings()
                notice(if (superSuggest) "扩展候选已开启（本地词库）" else "扩展候选已关闭")
                switchPanel(0)
            }
            "说完即发" -> {
                autoSend = !autoSend; saveSettings()
                notice(if (autoSend) "说完即发开启：仅在应用提供发送操作时执行" else "说完即发已关闭")
            }
            "智能整理" -> {
                if (privateField()) { notice("隐私输入框不支持整理"); return }
                val selected = currentInputConnection?.getSelectedText(0)?.toString()
                if (selected.isNullOrBlank()) { notice("请先选中需要整理的文字"); return }
                val cleaned = selected.lines().map { it.trim().replace(Regex("[ \\t]+"), " ") }
                    .filter { it.isNotBlank() }.joinToString("\n")
                currentInputConnection?.commitText(cleaned, 1)
                notice("已整理空行与空格"); switchPanel(0)
            }
            "翻译" -> launchTranslation()
            "手写找字" -> switchPanel(14)
        }
    }

    private fun simpleAction(label: String, action: () -> Unit) {
        val v = tool(label, action)
        keyArea.addView(v, LinearLayout.LayoutParams(-1, dp(36)).apply {
            setMargins(dp(5), dp(3), dp(5), dp(3))
        })
    }

    private fun renderKeyboardSelection() {
        menuHeader(0)
        val current = if (englishMode || directInput) "英文26键" else if (nineKey) "拼音9键" else "拼音26键"
        tiles(listOf("拼音9键", "拼音26键", "手写键盘", "笔画键盘", "英文26键"), current) { name ->
            when (name) {
                "手写键盘" -> switchPanel(14)
                "笔画键盘" -> switchPanel(13)
                else -> {
                    if (name != "英文26键") nineKey = name == "拼音9键"
                    englishMode = name == "英文26键"
                    shifted = false
                    saveSettings()
                    switchPanel(0)
                }
            }
        }
    }

    private fun prepareStrokePanel() {
        strokeLabel = TextView(this).apply {
            textSize = 14f
            setSingleLine(true)
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 39, 47))
        }
        keyArea.addView(strokeLabel, LinearLayout.LayoutParams(-1, dp(18)))
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        strokeChoices = makeRow()
        scroll.addView(strokeChoices)
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1, dp(57) - dp(18)))
        if (strokeIndex == null && !loadingStrokes && !strokeWorker.isShutdown) {
            loadingStrokes = true
            strokeLoadFailed = false
            strokeWorker.execute {
                val result = runCatching {
                    assets.open("stroke.dict.yaml").reader(Charsets.UTF_8).use { StrokeIndex.load(it) }
                }.getOrNull()
                main.post {
                    loadingStrokes = false
                    strokeIndex = result
                    strokeLoadFailed = result == null
                    if (!strokeWorker.isShutdown && (panel == 13 || panel == 14)) updateStrokeChoices()
                }
            }
        }
    }

    private fun renderHandwriting() {
        prepareStrokePanel()
        val row = makeRow()
        val pad = HandwritingPad(this) { code ->
            if (panel == 14) {
                strokeCode = code
                updateStrokeChoices()
            }
        }
        ink = pad
        keyArea.addView(pad, LinearLayout.LayoutParams(-1, 3 * dp(keyHeight+6)))
        addKey(row, "←", 1.9f) { switchPanel(0) }.contentDescription = "返回拼音"
        addKey(row, "重输", 1.3f) { pad.clear() }
        addSpace(row, 3.7f)
        addKey(row, "⌫", 1.25f) { if (strokeCode.isNotEmpty()) pad.undo() else deleteCharacter() }
        addKey(row, "换行", 1.85f, true) { handleEnter() }
        keyArea.addView(row)
        updateStrokeChoices()
    }

    private fun renderStroke() {
        header("五笔画输入", 7)
        prepareStrokePanel()
        listOf(listOf("一 横" to 'h', "丨 竖" to 's', "丿 撇" to 'p'),
            listOf("丶 点" to 'n', "折" to 'z')).forEach { entries ->
            val row = makeRow()
            entries.forEach { (label, code) ->
                addKey(row, label) {
                    if (strokeCode.length < 48) strokeCode += code
                    updateStrokeChoices()
                }
            }
            if (entries.size == 2) addKey(row, "⌫", special = true) {
                if (strokeCode.isNotEmpty()) {
                    strokeCode = strokeCode.dropLast(1)
                    updateStrokeChoices()
                } else currentInputConnection?.deleteSurroundingText(1, 0)
            }
            keyArea.addView(row)
        }
        val row = makeRow()
        addKey(row, "拼音", special = true) { switchPanel(0) }
        addKey(row, "清空") { strokeCode = ""; updateStrokeChoices() }
        addKey(row, "空格") { currentInputConnection?.commitText(" ", 1) }
        keyArea.addView(row)
        updateStrokeChoices()
    }

    private fun updateStrokeChoices() {
        if ((panel != 13 && panel != 14) || !::strokeLabel.isInitialized) return
        val query = strokeCode
        val ticket = ++strokeGeneration
        strokeSearch?.cancel(true)
        strokeLabel.text = when {
            strokeLoadFailed -> "未能打开本地笔画词库"
            query.isEmpty() && panel == 14 -> ""
            query.isEmpty() -> "按笔顺输入横、竖、撇、点、折"
            else -> query.map { when (it) {
                'h' -> "一"; 's' -> "丨"; 'p' -> "丿"; 'n' -> "丶"; else -> "折"
            } }.joinToString(" ")
        }
        strokeChoices.visibility = View.INVISIBLE
        if (query.isEmpty() || strokeWorker.isShutdown || strokeLoadFailed) return
        val dict = strokeIndex
        if (dict == null) {
            strokeLabel.append("  ·  词库加载中")
            return
        }
        val font = android.graphics.Paint(strokeLabel.paint)
        strokeSearch = strokeWorker.submit(Runnable search@ {
            if (ticket != strokeGeneration) return@search
            val dictionary = index
            val ranked = dict.find(query) { dictionary?.weight(it) ?: 0 }
            // The stroke corpus also contains supplementary ideographs from
            // historical scripts. Do not occupy the strip with missing glyphs.
            val candidates = ranked.filter { word ->
                word.length == 1 && word[0] in '\u4e00'..'\u9fff' || font.hasGlyph(word)
            }
            if (ticket != strokeGeneration) return@search
            main.post {
                if (ticket != strokeGeneration || strokeCode != query || (panel != 13 && panel != 14)) return@post
                val count = minOf(60, candidates.size)
                for (i in 0 until count) {
                    val cell = (strokeChoices.getChildAt(i) as? TextView) ?: TextView(this).apply {
                        gravity = Gravity.CENTER
                        textSize = 20f
                        setTextColor(Color.rgb(26, 41, 64))
                        background = keyBackground(Color.WHITE)
                        bindChoice(this) {
                            val word = tag as? String
                            if (word != null && strokeCode.isNotEmpty() && strokeChoices.visibility == View.VISIBLE) {
                                currentInputConnection?.commitText(convert(word), 1)
                                strokeCode = ""
                                ink?.clear(false)
                                updateStrokeChoices()
                            }
                        }
                        strokeChoices.addView(this, LinearLayout.LayoutParams(dp(44), dp(36)).apply { marginEnd = dp(3) })
                    }
                    cell.tag = candidates[i]
                    cell.updateLabel(convert(candidates[i]))
                    cell.visibility = View.VISIBLE
                }
                for (i in count until strokeChoices.childCount) strokeChoices.getChildAt(i).visibility = View.GONE
                (strokeChoices.parent as? HorizontalScrollView)?.scrollTo(0, 0)
                strokeChoices.visibility = View.VISIBLE
                if (count == 0) strokeLabel.append(" · 未找到，试试撤销一笔")
            }
        })
    }

    private fun renderNineKey() {
        listOf("2 ABC|3 DEF|⌫", "4 GHI|5 JKL|6 MNO", "7 PQRS|8 TUV|9 WXYZ").forEach { line ->
            val row = makeRow()
            line.split("|").forEach { label ->
                addKey(row, label, special = label == "⌫") {
                    if (label == "⌫") deleteCharacter() else typeCharacter(label[0])
                }
            }
            keyArea.addView(row)
        }
        val row = makeRow()
        addKey(row, "123", 1.1f, true) { switchPanel(1) }
        addKey(row, "，", .7f) { typeSymbol("，") }
        addSpace(row, 2f)
        addKey(row, "中/英", .9f) { finishPinyin(); englishMode = true; renderKeyboard() }
        addKey(row, "↵", 1f, true) { handleEnter() }
        keyArea.addView(row)
    }

    private fun renderSettings() {
        header("更多设置")
        simpleAction("按键振动：" + if (haptic) "开" else "关") { haptic = !haptic; saveSettings(); renderKeyboard() }
        simpleAction("按键声音：" + if (sound) "开" else "关") { sound = !sound; saveSettings(); renderKeyboard() }
        simpleAction("本地词频学习：" + if (learnEnabled) "开" else "关") {
            learnEnabled = !learnEnabled; saveSettings(); renderKeyboard()
        }
        simpleAction("清除个人词频") {
            learningSave?.let { main.removeCallbacks(it) }
            synchronized(learning) { learning.clear(); learningRevision++ }
            // Serialize removal after any already-running persistence job.
            worker.execute { prefs.edit().remove("learning").apply() }
            notice("已清除")
        }
        simpleAction("词库管理 / 导入") {
            startActivity(Intent(this, LexiconActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        simpleAction("AI 语音功能说明") { launchVoiceInfo() }
    }

    private fun renderToolbarSettings() {
        header("定制工具栏", 0)
        val all = toolbarDefaults + toolbarExtras
        val order = toolbarItems + all.filterNot { it in toolbarItems }
        val note = TextView(this).apply {
            text = "轻点增减，长按移到最前，左右滑动查看更多"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(MUTED)
        }
        keyArea.addView(note, LinearLayout.LayoutParams(-1, dp(27)))
        order.chunked(4).forEach { group ->
            val row = makeRow()
            group.forEach { name ->
                val pos = toolbarItems.indexOf(name)
                val tile = LinearLayout(this).apply {
                    gravity = Gravity.CENTER
                    orientation = LinearLayout.VERTICAL
                    background = keyBackground(if (pos >= 0) Color.WHITE else 0xffd0d3d7.toInt(), 13)
                    addView(IconButton(context,name,0,20,if (pos < 0) MUTED else ACCENT),
                        LinearLayout.LayoutParams(-1, dp(27)))
                    addView(TextView(context).apply {
                        text = (if (pos < 0) "＋ " else "${pos+1}  ") + name
                        setTextColor(INK)
                        gravity = Gravity.CENTER
                        textSize = 11f
                    }, LinearLayout.LayoutParams(-1, dp(19)))
                    setOnClickListener {
                        toolbarItems = if (pos >= 0) toolbarItems - name else toolbarItems + name
                        saveSettings(); populateToolbar(); renderKeyboard()
                    }
                    setOnLongClickListener {
                        toolbarItems = listOf(name) + (toolbarItems - name)
                        saveSettings(); populateToolbar(); renderKeyboard(); true
                    }
                }
                row.addView(tile, LinearLayout.LayoutParams(0, dp(65), 1f).apply {
                    setMargins(dp(5),dp(5),dp(5),dp(5))
                })
            }
            keyArea.addView(row)
        }
        simpleAction("恢复默认") { toolbarItems = all; saveSettings(); populateToolbar(); renderKeyboard() }
    }

    private fun showAdjustment() {
        switchPanel(0)
        if (adjustment != null) return
        val initial = SizeOverlay.Geometry(keyHeight, keyboardWidth, singleHand, bottomLift)
        val layer = SizeOverlay(this, initial, { geometry ->
            val pitch = dp(geometry.row + 6)
            val visibleWidth = if (geometry.hand == 0) geometry.width else minOf(80,geometry.width)
            val gap = panelHost.width * (100-visibleWidth) / 100
            val left = when (geometry.hand) { 1 -> 0; 2 -> gap; else -> gap/2 }
            panelHost.setPadding(left,0,gap-left,0)
            panelHost.minimumHeight = pitch * 4
            keyboardSurface.setPadding(dp(3),0,dp(3),dp(44 + geometry.lift))
            for (i in 0 until keyArea.childCount) {
                val row = keyArea.getChildAt(i) as? LinearLayout ?: continue
                for (j in 0 until row.childCount) {
                    val key = row.getChildAt(j) as? Keycap ?: continue
                    if (key.layoutParams.height != pitch) {
                        key.layoutParams.height = pitch
                        key.requestLayout()
                    }
                }
            }
            adjustment?.let { it.layoutParams.height = pitch*4+dp(57); it.requestLayout() }
        }, { geometry ->
            keyHeight = geometry.row
            keyboardWidth = geometry.width
            singleHand = geometry.hand
            bottomLift = geometry.lift
            saveSettings()
            closeAdjustment()
        })
        adjustment = layer
        deck.addView(layer, FrameLayout.LayoutParams(-1,deckHeight()))
    }

    private fun closeAdjustment() {
        val layer = adjustment ?: return
        adjustment = null
        deck.removeView(layer)
        keyboardSurface.setPadding(dp(3),0,dp(3),dp(44 + bottomLift))
        sizeStamp = -1
        renderKeyboard()
    }

    private fun renderSizeSettings() {
        header("键盘调节 / 单手模式")
        fun adjustment(name: String, value: Int, minimum: Int, maximum: Int, apply: (Int) -> Unit) {
            val row = makeRow()
            val label = TextView(this).apply { text = "$name $value"; gravity = Gravity.CENTER; textSize = 13f }
            row.addView(label, LinearLayout.LayoutParams(dp(85), dp(32)))
            val seek = android.widget.SeekBar(this).apply {
                max = maximum - minimum
                progress = value - minimum
                setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: android.widget.SeekBar?, progress: Int, fromUser: Boolean) {
                        label.text = "$name ${minimum + progress}"
                        if (fromUser) apply(minimum + progress)
                    }
                    override fun onStartTrackingTouch(bar: android.widget.SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: android.widget.SeekBar?) { saveSettings() }
                })
            }
            row.addView(seek, LinearLayout.LayoutParams(0, dp(36), 1f))
            keyArea.addView(row)
        }
        adjustment("高度", keyHeight, 36, 72) { keyHeight = it }
        adjustment("宽度%", keyboardWidth, 65, 100) { keyboardWidth = it }
        adjustment("字号", keyFont, 14, 26) { keyFont = it }
        adjustment("间距", keyGap, 1, 5) { keyGap = it }
        val hands = makeRow()
        listOf("全宽", "靠左", "靠右").forEachIndexed { i, name ->
            addKey(hands, (if (singleHand == i) "✓" else "") + name) {
                singleHand = i; saveSettings(); renderKeyboard()
            }
        }
        keyArea.addView(hands)
        simpleAction("恢复默认尺寸") {
            keyHeight = 49; keyboardWidth = 100; keyFont = 20; keyGap = 2; singleHand = 0; bottomLift = 0
            keyboardSurface.setPadding(dp(3),0,dp(3),dp(44))
            saveSettings(); renderKeyboard()
        }
        simpleAction("返回键盘预览") { switchPanel(0) }
    }

    private fun renderHelp() {
        header("帮助与反馈")
        simpleAction("使用方法：26键 / 9键拼音，123 切换符号") { switchPanel(7) }
        simpleAction("隐私：词库本地；个人学习与剪贴板历史默认关闭") { switchPanel(9) }
        simpleAction("反馈：记录问题并复制版本信息") {
            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(android.content.ClipData.newPlainText("JARVIS", "JARVIS IME · Android " + Build.VERSION.SDK_INT + " · " + Build.MODEL))
            notice("已复制版本与设备信息")
        }
    }

    private fun savePhrases() {
        val a = JSONArray()
        phrases.forEach { a.put(it) }
        prefs.edit().putString("phrases", a.toString()).apply()
    }

    private fun addPhraseFromSelection() {
        if (privateField()) { notice("隐私输入框不保存"); return }
        val text = currentInputConnection?.getSelectedText(0)?.toString()?.take(500)
            ?.takeIf { it.isNotBlank() } ?: captureClip()?.take(500)
        if (text.isNullOrBlank()) { notice("请先选中或复制需要保存的文字"); return }
        if (text !in phrases) { phrases.add(0, text); savePhrases() }
        renderKeyboard()
    }

    private var listTools = false
    private fun renderPhrases() = renderSnippets(true)
    private fun renderClipboard() = renderSnippets(false)
    private fun renderSnippets(saved: Boolean) {
        val row = FrameLayout(this)
        val left = iconButton("返回") { listTools = false; switchPanel(0) }
        row.addView(left, FrameLayout.LayoutParams(dp(44), -1, Gravity.START))
        val tabs = makeRow().apply {
            background = rounded(Color.rgb(210,212,215), 20)
            setPadding(dp(2),dp(2),dp(2),dp(2))
        }
        listOf("剪贴板", "常用语").forEachIndexed { i, title ->
            val tab = tool(title) { listTools = false; switchPanel(if (i == 0) 5 else 8) }
            tab.setTextColor(INK)
            tab.textSize = 13f
            tab.typeface = Typeface.DEFAULT_BOLD
            if ((i == 1) != saved) tab.background = null
            tabs.addView(tab, LinearLayout.LayoutParams(dp(60), -1))
        }
        row.addView(tabs, FrameLayout.LayoutParams(-2, dp(30), Gravity.CENTER))
        val actions = makeRow()
        actions.addView(iconButton("列表") { listTools = !listTools; renderKeyboard() },
            LinearLayout.LayoutParams(dp(38), -1))
        if (saved) actions.addView(iconButton("添加") { addPhraseFromSelection() },
            LinearLayout.LayoutParams(dp(38), -1))
        row.addView(actions, FrameLayout.LayoutParams(-2, -1, Gravity.END))
        keyArea.addView(row, LinearLayout.LayoutParams(-1,dp(57)))

        val scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(7), dp(4), dp(7), dp(8))
        }
        fun entry(value: String, paste: () -> Unit, pin: (() -> Unit)? = null, pinned: Boolean = false, remove: (() -> Unit)? = null) {
            val line = makeRow().apply { background = rounded(0xfffefefe.toInt(), 12) }
            val label = tool(value.take(180), paste).apply {
                gravity = Gravity.CENTER_VERTICAL
                setSingleLine(true)
                textSize = 14f
                ellipsize = android.text.TextUtils.TruncateAt.END
                setTextColor(INK)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                background = keyBackground(0xfffefefe.toInt(),12)
                setPadding(dp(11),0,dp(3),0)
            }
            line.addView(label, LinearLayout.LayoutParams(0,-1,1f))
            fun control(name:String, action:()->Unit) {
                line.addView(tool(name,action).apply {
                    background = null
                    textSize = 18f
                    setTextColor(if (name == "★") ACCENT else MUTED)
                },LinearLayout.LayoutParams(dp(36), -1))
            }
            if (remove != null) {
                if (listTools) {
                    if (pin != null) control(if (pinned) "★" else "☆",pin)
                    control("×", remove)
                } else control("⋮") { listTools = true; renderKeyboard() }
            }
            box.addView(line, LinearLayout.LayoutParams(-1,dp(42)).apply { bottomMargin = dp(6) })
        }
        fun paste(value: String) {
            typeSymbol(value); listTools = false; switchPanel(0)
        }
        if (saved) {
            for (phrase in phrases) entry(phrase, { paste(phrase) }, remove = {
                phrases.remove(phrase); savePhrases(); renderKeyboard()
            })
            if (phrases.isEmpty()) entry("点右上角的加号保存选中文字", { addPhraseFromSelection() })
        } else if (privateField()) {
            entry("隐私输入框已禁用剪贴板历史", { switchPanel(0) })
        } else {
            pruneClips()
            if (listTools || !clipboardHistory) entry(
                if (clipboardHistory) "关闭历史记录并清除未收藏内容" else "开启历史记录，未收藏的内容保留 24 小时",
                {
                    clipboardHistory = !clipboardHistory
                    if (!clipboardHistory) { clips.removeAll { !it.pinned }; saveClips() }
                    saveSettings()
                    startClipboardWatch()
                    if (!clipboardHistory) visibleClipboard = captureClip()
                    renderKeyboard()
                })
            if (listTools) {
                entry(if (clipboardTab) "查看全部" else "仅看收藏", { clipboardTab = !clipboardTab; renderKeyboard() })
                entry("清除未收藏内容", { clips.removeAll { !it.pinned }; saveClips(); renderKeyboard() })
            }
            val now = visibleClipboard
            if (!clipboardTab && !clipboardHistory && !now.isNullOrEmpty()) {
                entry(now, { paste(now) })
            }
            for (item in clips.filter { !clipboardTab || it.pinned }) {
                entry(item.text, { paste(item.text) }, {
                    val i = clips.indexOf(item)
                    if (i >= 0) {
                        clips[i] = item.copy(pinned = !item.pinned)
                        pruneClips()
                        saveClips()
                        renderKeyboard()
                    }
                }, item.pinned, {
                    clips.remove(item)
                    if (visibleClipboard == item.text) visibleClipboard = null
                    saveClips()
                    renderKeyboard()
                })
            }
            if (box.childCount == 0) entry("暂时没有记录，点右上角管理剪贴板", { listTools = true; renderKeyboard() })
        }
        scroll.addView(box)
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1,deckHeight()-dp(57)))
    }

    private fun typeCharacter(ch: Char) {
        val letter = if (shifted) ch.uppercaseChar() else ch
        if (englishMode || directInput || shifted) {
            currentInputConnection?.commitText(letter.toString(), 1)
            if (shifted) { shifted = false; renderKeyboard() }
            return
        }
        if (composing.length >= 72) finishPinyin()
        composing += ch.lowercaseChar()
        refreshCandidates()
    }

    private fun typeSymbol(value: String) {
        if (composing.isNotEmpty()) finishPinyin()
        currentInputConnection?.commitText(value, 1)
    }

    private val selections = PendingSelections()

    // Settle buffered words in one editor operation before switching modes or
    // inserting punctuation. Respect spaces typed while the decoder was busy.
    private fun finishPinyin() {
        if (composing.isEmpty()) return
        var remaining = composing
        val result = StringBuilder()
        while (remaining.isNotEmpty()) {
            val part = selections.query(remaining)
            val choice = immediateChoice(part) ?: PinyinComposer.Choice(part, part.length)
            result.append(convert(choice.text))
            if (selections.pending) result.append(selections.consume(choice.consumed))
            remaining = remaining.drop(choice.consumed)
        }
        commitText(result.toString())
    }

    private fun handleSpace() {
        if (composing.isEmpty()) {
            currentInputConnection?.commitText(" ", 1)
            return
        }
        if (!selections.pending && candidateQuery == composing && candidatesSelectable && candidatesFinal) {
            currentCandidates.firstOrNull()?.let { commitChoice(it); return }
        }
        selections.request(composing.length)
        candidatesSelectable = false
        // Do not cancel and re-submit the same query when space follows a tap.
        if (activeQuery != selections.query(composing)) refreshCandidates()
    }

    private val decoder = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, java.util.concurrent.LinkedBlockingQueue<Runnable>())
    @Volatile private var generation = 0
    private var candidateQuery = ""
    private var candidateFuture: java.util.concurrent.Future<*>? = null
    // Decoder-owned bounded cache. A dictionary or preference change invalidates it.
    private val decodedCache = object : LinkedHashMap<String, List<PinyinComposer.Choice>>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<PinyinComposer.Choice>>?): Boolean = size > 64
    }
    private var cachedIndex: PackedPinyin? = null
    private var cachedImports: Map<String, List<String>>? = null
    private var cachedSuggest = false
    @Volatile private var learningRevision = 0
    private var cachedLearningRevision = -1
    private var cachedLearningEnabled = false
    private fun decodeLatest(query: String, imported: Map<String, List<String>>): List<PinyinComposer.Choice> {
        val dictionary = index
        val revision = learningRevision
        val expanded = superSuggest
        val learningEnabled = learnEnabled
        if (cachedIndex !== dictionary || cachedImports !== imported ||
            cachedSuggest != expanded || cachedLearningRevision != revision ||
            cachedLearningEnabled != learningEnabled) {
            decodedCache.clear()
            cachedIndex = dictionary
            cachedImports = imported
            cachedSuggest = expanded
            cachedLearningRevision = revision
            cachedLearningEnabled = learningEnabled
        }
        decodedCache[query]?.let { return it }
        val choices = getChoices(query, imported, correction = true)
        if (!Thread.currentThread().isInterrupted && choices.isNotEmpty()) decodedCache[query] = choices
        return choices
    }
    private fun immediateChoice(query: String): PinyinComposer.Choice? {
        if (candidateQuery == query && candidatesFinal) currentCandidates.firstOrNull()?.let { return it }
        val boundary = query.indexOf("'")
        if (boundary >= 0) {
            if (boundary == 0) return PinyinComposer.Choice("", 1)
            val head = query.take(boundary)
            val first = immediateChoice(head) ?: PinyinComposer.Choice(head, boundary)
            return if (first.consumed == boundary) first.copy(consumed = boundary + 1) else first
        }
        val dict = index
        val digits = query[0] in '2'..'9'
        fun first(key: String): String? = if (digits)
            basicDigits[key]?.firstOrNull() ?: dict?.findDigits(key)?.firstOrNull()
        else basicWords[key]?.firstOrNull() ?: importedWords[key]?.firstOrNull()
            ?: dict?.findExact(key)?.firstOrNull() ?: dict?.findAbbreviation(key)?.firstOrNull()
        first(query)?.let { return PinyinComposer.Choice(it, query.length) }
        for (end in minOf(query.length - 1, 24) downTo 1) {
            first(query.substring(0, end))?.let { return PinyinComposer.Choice(it, end) }
        }
        return null
    }

    private fun getChoices(query: String, imported: Map<String, List<String>> = emptyMap(), correction: Boolean = false): List<PinyinComposer.Choice> {
        val dictionary = index
        val learned = if (learnEnabled) synchronized(learning) { HashMap(learning) } else emptyMap()
        fun prioritize(words: List<String>): List<String> =
            if (words.size < 2 || learned.isEmpty()) words
            else words.sortedByDescending { word -> learned[word] ?: 0 }
        if (query.all { it in '2'..'9' }) {
            val local = basicDigits[query].orEmpty()
            return prioritize(local + dictionary?.findDigits(query).orEmpty()).distinct().take(40)
                .map { PinyinComposer.Choice(it, query.length) } + PinyinComposer.Choice(query, query.length)
        }
        fun lookupWords(key: String, exact: Boolean): List<String> {
            val local = if (exact && ((key.length == 1 && key[0] !in "aoe") ||
                (key != query && PinyinDisplay.abbreviation(key)))) null else basicWords[key]
            val user = imported[key]
            val bundled = (if (exact) dictionary?.findExact(key) else dictionary?.find(key)).orEmpty()
            return prioritize(if (local == null && user == null) bundled
                else local.orEmpty() + user.orEmpty() + bundled)
        }
        return PinyinComposer(
            lookup = { key -> lookupWords(key, false) },
            exactLookup = { key -> lookupWords(key, true) },
            frequency = { word -> (dictionary?.weight(word) ?: 0) + (learned[word] ?: 0).coerceAtMost(30) },
            enableCorrection = correction
        ).choices(query, if (superSuggest) 96 else 64)
    }

    private fun refreshCandidates() {
        if (!::candidateRow.isInitialized || composing.isBlank()) {
            clearCandidates()
            return
        }
        collapseCandidates()
        updateShiftLabel()
        refreshEnter()
        val query = selections.query(composing)
        updatePreedit()
        if (selections.pending && activeQuery == query) return
        val ticket = ++generation
        candidatesSelectable = false
        candidatesFinal = false
        if (candidateQuery != query) candidateScroll.alpha = .60f
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.VISIBLE
        candidateFuture?.cancel(true)
        decoder.queue.clear()
        if (decoder.isShutdown) return
        activeQuery = query
        val imported = importedWords
        val instant = if (learnEnabled || selections.pending) null else basicWords[query]
        if (!instant.isNullOrEmpty()) {
            showCandidates(instant.take(9).map { PinyinComposer.Choice(it, query.length) }, query, false)
        }
        candidateFuture = decoder.submit(Runnable decode@ {
            if (ticket != generation || Thread.currentThread().isInterrupted) return@decode
            // A direct preview is useful only if the final ranking misses a frame.
            if (instant == null && !learnEnabled && query.length in 2..18 && query.all { it in 'a'..'z' }) {
                val quick = (basicWords[query].orEmpty().asSequence() +
                    imported[query].orEmpty().asSequence() +
                    index?.findExact(query).orEmpty().asSequence())
                    .distinct().take(8).map { PinyinComposer.Choice(it, query.length) }.toList()
                if (quick.isNotEmpty() && ticket == generation) main.postDelayed({
                    if (ticket == generation && activeQuery == query && composing == query &&
                        !selections.pending && !englishMode && !directInput) {
                        showCandidates(quick, query, final = false)
                    }
                }, 12L)
            }
            if (ticket != generation || Thread.currentThread().isInterrupted) return@decode
            val choices = decodeLatest(query, imported)
            if (ticket != generation) return@decode
            main.post {
                if (ticket != generation || englishMode || directInput) return@post
                activeQuery = null
                if (selections.pending && selections.query(composing) == query) {
                    val choice = choices.firstOrNull() ?: PinyinComposer.Choice(query, query.length)
                    commitChoice(choice, selections.consume(choice.consumed))
                } else if (query == composing) {
                    showCandidates(choices, query)
                }
            }
        })
    }

    private fun showCandidates(choices: List<PinyinComposer.Choice>, raw: String, final: Boolean = true) {
        candidateQuery = raw
        candidatesSelectable = true
        candidatesFinal = final
        candidateScroll.alpha = 1f
        currentCandidates = choices
        expand.visibility = if (choices.size > 1) View.VISIBLE else View.GONE
        if (more.visibility == View.VISIBLE) grid.notifyDataSetChanged()
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.VISIBLE
        candidateScroll.scrollTo(0, 0)
        val visible = choices.take(if (superSuggest) 24 else 16)
        visible.forEachIndexed { i, choice ->
            val label = (candidateRow.getChildAt(i) as? TextView) ?: TextView(this).apply {
                gravity = Gravity.CENTER
                setPadding(dp(10), 0, dp(10), 0)
                bindChoice(this) {
                    if (candidatesSelectable && candidateQuery == composing) (tag as? PinyinComposer.Choice)?.let { commitChoice(it) }
                }
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                includeFontPadding = false
                candidateRow.addView(this, LinearLayout.LayoutParams(-2, dp(33)))
            }
            label.visibility = View.VISIBLE
            label.isEnabled = true
            label.tag = choice
            val display = if (choice.text == raw) raw else convert(choice.text)
            if (label.text.toString() != display) label.text = display
            val size = if (choice.text == raw) 16f else 19f
            if (label.textSize != size * resources.displayMetrics.scaledDensity) label.textSize = size
            val selected = i == 0 && choice.text != raw
            val color = if (selected) Color.rgb(68, 124, 253) else Color.rgb(26, 27, 29)
            if (label.currentTextColor != color) label.setTextColor(color)
            if (selected && label.background == null) label.background = keyBackground(Color.WHITE, 6)
            else if (!selected && label.background != null) label.background = null
        }
        for (i in visible.size until candidateRow.childCount) {
            candidateRow.getChildAt(i).visibility = View.GONE
        }
    }

    /**
     * A manual prefix pick stays editable until the whole reading is accepted.
     * Queued selections carry their own word boundaries.
     */
    private fun commitChoice(choice: PinyinComposer.Choice, spaces: String = "") {
        if (learnEnabled && !privateField() && choice.text != composing &&
            choice.text.any { it in '\u3400'..'\u9fff' }) {
            synchronized(learning) {
                if (learning.size >= 1500 && !learning.containsKey(choice.text)) learning.clear()
                learning[choice.text] = ((learning[choice.text] ?: 0) + 3).coerceAtMost(30)
                learningRevision++
                persistLearningSoon()
            }
        }
        if (choice.consumed >= composing.length) {
            commitText(convert(choice.text) + spaces)
            return
        }
        val accepted = convert(choice.text) + spaces
        val consumed = composing.take(choice.consumed)
        composing = composing.drop(choice.consumed)
        if (candidateQuery == consumed + composing && spaces.isEmpty() && !selections.pending) {
            picks.addLast(Pick(consumed, accepted))
        } else {
            // Queued spaces are explicit commitments, even during fast typing.
            currentInputConnection?.commitText(pickedText() + accepted, 1)
            picks.clear()
        }
        refreshCandidates()
    }

    private fun clearCandidates() {
        picks.clear()
        selections.clear()
        if (!::candidateRow.isInitialized) return
        collapseCandidates()
        updateShiftLabel()
        refreshEnter()
        activeQuery = null
        generation++
        candidateFuture?.cancel(true)
        decoder.queue.clear()
        candidateQuery = ""
        candidatesSelectable = false
        candidatesFinal = false
        candidateScroll.alpha = 1f
        currentCandidates = emptyList()
        for (i in 0 until candidateRow.childCount) candidateRow.getChildAt(i).visibility = View.GONE
        candidatePanel.visibility = View.GONE
        toolbar.visibility = if (panel >= 6 || panel == 5 || voiceActive) View.GONE else View.VISIBLE
        if (::composingLabel.isInitialized) {
            composingLabel.text = if (englishMode) "JARVIS · English" else "JARVIS · 中文"
        }
    }

    private fun deleteCharacter() {
        selections.clear()
        cancelInlineVoice()
        if (composing.isNotEmpty() && !englishMode) {
            if (picks.isNotEmpty()) composing = picks.removeLast().pinyin + composing
            else composing = composing.dropLast(1)
            if (composing.isEmpty()) clearCandidates() else refreshCandidates()
        } else {
            currentInputConnection?.let { connection ->
                if (!connection.deleteSurroundingTextInCodePoints(1, 0)) connection.deleteSurroundingText(1, 0)
            }
        }
    }

    private fun commitText(value: String) {
        currentInputConnection?.commitText(if (picks.isEmpty()) value else pickedText() + value, 1)
        composing = ""
        clearCandidates()
    }

    private fun handleEnter() {
        if (composing.isNotEmpty()) {
            // Confirm the typed spelling (e.g. "ok"); space accepts the top Chinese candidate.
            if (selections.pending) finishPinyin() else commitText(composing)
            return
        }
        val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
            ?: EditorInfo.IME_ACTION_NONE
        val allowAction = ((currentInputEditorInfo?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0
        if (allowAction && action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED &&
            currentInputConnection?.performEditorAction(action) == true) return
        sendDownUpKeyEvents(android.view.KeyEvent.KEYCODE_ENTER)
    }

    private fun launchVoiceInput() {
        val editor = currentInputEditorInfo ?: return
        if (privateField()) { notice("隐私输入框不支持录音"); return }
        if (voiceActive) return
        if (!DialectModelStore.ready(this) && !VoiceModelStore.ready(this)) {
            notice("首次使用需下载离线语音模型")
            startActivity(Intent(this, VoiceModelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            startActivity(Intent(this, VoiceInputActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        if (composing.isNotEmpty()) finishPinyin()
        if (panel != 0) { panel = 0; renderKeyboard() }
        val ticket = ++voiceSession
        val targetPackage = editor.packageName
        val targetField = editor.fieldId
        voiceActive = true
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.GONE
        voiceBar.visibility = View.VISIBLE
        voiceStatus.text = "正在准备语音模型…"
        voiceStop.isEnabled = true
        inlineVoice.start({ message ->
            if (voiceActive && ticket == voiceSession) voiceStatus.text = message
        }, { text, error ->
            if (voiceActive && ticket == voiceSession) {
                voiceActive = false
                voiceBar.visibility = View.GONE
                toolbar.visibility = View.VISIBLE
                val now = currentInputEditorInfo
                if (error != null) notice(error)
                else if (text.isNullOrBlank()) notice("没有识别到内容")
                else if (isInputViewShown && now?.packageName == targetPackage &&
                    now?.fieldId == targetField && !privateField()) {
                    val simplified = if (Build.VERSION.SDK_INT >= 29) runCatching {
                        android.icu.text.Transliterator.getInstance("Traditional-Simplified").transliterate(text)
                    }.getOrDefault(text) else text
                    commitText(convert(simplified))
                }
            }
        })
    }

    private fun launchVoiceInfo() {
        startActivity(Intent(this, VoiceInfoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun onStartInput(attribute: EditorInfo?, restarting: Boolean) {
        super.onStartInput(attribute, restarting)
        closeAdjustment()
        endPress(false)
        if (watchingClipboard) stopClipboardWatch()
        cancelInlineVoice()
        stopDeleteRepeat()
        selections.clear()
        generation++
        activeQuery = null
        candidateFuture?.cancel(true)
        decoder.queue.clear()
        composing = ""
        picks.clear()
        ink?.clear(false)
        ink = null
        strokeCode = ""
        strokeSearch?.cancel(true)
        strokeGeneration++
        panel = 0
        shifted = false
        val type = attribute?.inputType ?: InputType.TYPE_NULL
        val klass = type and InputType.TYPE_MASK_CLASS
        editorClass = klass
        if (klass == InputType.TYPE_CLASS_NUMBER || klass == InputType.TYPE_CLASS_PHONE ||
            klass == InputType.TYPE_CLASS_DATETIME) panel = 3
        val variation = type and InputType.TYPE_MASK_VARIATION
        directInput = klass == InputType.TYPE_CLASS_NUMBER || klass == InputType.TYPE_CLASS_PHONE ||
            klass == InputType.TYPE_CLASS_DATETIME || (klass == InputType.TYPE_CLASS_TEXT &&
            variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_URI))
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        clearCandidates()
        renderKeyboard()
        startClipboardWatch()
        refreshImportedWords()
        // Voice results are scoped to the visible editor; no delayed insertion.
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        endPress(false)
        closeAdjustment()
        stopClipboardWatch()
        cancelInlineVoice()
        stopDeleteRepeat()
        composing = ""
        picks.clear()
        ink?.clear(false)
        strokeCode = ""
        strokeSearch?.cancel(true)
        strokeGeneration++
        clearCandidates()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        endPress(false)
        closeAdjustment()
        stopClipboardWatch()
        stopDeleteRepeat()
        cancelInlineVoice()
        inlineVoice.close()
        generation++
        candidateFuture?.cancel(true)
        activeQuery = null
        learningSave?.let { main.removeCallbacks(it) }
        if (learnEnabled) {
            val snapshot = synchronized(learning) { HashMap(learning) }
            worker.execute { prefs.edit().putString("learning", JSONObject(snapshot as Map<*, *>).toString()).apply() }
        }
        keyboardCache.clear()
        strokeGeneration++
        ink?.clear(false)
        ink = null
        strokeWorker.shutdownNow()
        decoder.shutdownNow()
        worker.execute { if (::lexicon.isInitialized) lexicon.close() }
        worker.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
