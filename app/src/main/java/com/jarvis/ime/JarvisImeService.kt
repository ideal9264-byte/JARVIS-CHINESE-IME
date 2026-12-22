package com.jarvis.ime

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.util.TypedValue
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import kotlin.math.roundToInt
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
    private data class Segment(val raw: String, val selected: String)
    private val accepted = ArrayDeque<Segment>()
    private fun prefix() = accepted.joinToString("") { it.selected }
    @Volatile private var scheme = 0 // full, Xiaohe, Wubi 86
    @Volatile private var wubi: WubiIndex? = null
    private var loadingWubi = false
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
    private var keyHeight = 47
    private var unit = 1f
    private val pitch get() = dp(keyHeight + 6)
    private val stripHeight get() = dp(53)
    private val boardHeight get() = pitch * 4 + stripHeight
    private var lift = 0
    private var offsetX = 0
    private lateinit var frame: FrameLayout
    private lateinit var deck: FrameLayout
    private lateinit var keyBody: FrameLayout
    private lateinit var preview: KeyPreview
    private var resizer: ResizeOverlay? = null
    private var longPunctuation = false
    private var spaceTravel = 0f
    private var draggingSpace = false
    private var keyFont = 24
    private var keyGap = 2
    private var keyboardWidth = 100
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
    private val toolbarDefaults = listOf("语音输入", "表情", "剪贴板", "手写找字", "常用语", "繁体输入", "键盘选择")
    private var toolbarItems = toolbarDefaults
    private var toolbarEditingItem: String? = null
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
        prefs.edit().putInt("scheme", scheme).putBoolean("nine", nineKey).putInt("hand", singleHand)
            .putInt("height", keyHeight).putInt("font", keyFont).putInt("gap", keyGap)
            .putInt("lift", lift).putInt("offset", offsetX).putInt("width", keyboardWidth).putBoolean("haptic", haptic)
            .putBoolean("sound", sound).putBoolean("traditional", traditional)
            .putBoolean("suggest", superSuggest).putBoolean("autosend", autoSend)
            .putBoolean("learn", learnEnabled).putBoolean("clipHistory", clipboardHistory)
            .putString("toolbar", toolbarItems.joinToString("|")).apply()
    }

    private fun loadSettings() {
        nineKey = prefs.getBoolean("nine", false)
        scheme = prefs.getInt("scheme",0).coerceIn(0,2)
        singleHand = prefs.getInt("hand", 0)
        keyHeight = prefs.getInt("height", 47).coerceIn(36, 72)
        lift = prefs.getInt("lift", 0).coerceIn(0, 100)
        offsetX = prefs.getInt("offset", 0).coerceIn(-64, 64)
        keyFont = prefs.getInt("font", 24).coerceIn(24, 30)
        keyGap = prefs.getInt("gap", 2).coerceIn(1, 5)
        keyboardWidth = prefs.getInt("width", 100).coerceIn(65, 100)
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
            ?.filter { it in toolbarDefaults }?.distinct() ?: toolbarDefaults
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

    // Refresh persisted history even when the clipboard panel stays open.
    // A killed service is pruned again when its stored history is loaded.
    private val expireClipboard = Runnable {
        val before = clips.size
        pruneClips()
        if (clips.size != before && isInputViewShown && panel == 5) renderKeyboard()
    }

    private fun scheduleClipboardExpiry() {
        main.removeCallbacks(expireClipboard)
        val now = System.currentTimeMillis()
        val delay = clips.mapNotNull { ClipboardRetention.remainingMs(it.time, it.pinned, now) }
            .minOrNull() ?: return
        main.postDelayed(expireClipboard, delay.coerceAtLeast(1L))
    }

    private fun saveClips() {
        val a = JSONArray()
        clips.forEach { a.put(JSONObject().put("text", it.text).put("time", it.time).put("pinned", it.pinned)) }
        prefs.edit().putString("clips", a.toString()).apply()
        scheduleClipboardExpiry()
    }

    private fun pruneClips() {
        val now = System.currentTimeMillis()
        if (clips.removeAll { ClipboardRetention.remainingMs(it.time, it.pinned, now) == 0L }) saveClips()
        else scheduleClipboardExpiry()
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
    private var spaceKey: KeySurface? = null
    private var nineSpaceKey: KeySurface? = null
    private var nineActionKey: TextView? = null
    private var nineEnterKey: TextView? = null
    private val nineOptions = ArrayList<TextView>(4)
    private var nineReadings: List<String> = emptyList()
    @Volatile private var selectedNineReading: String? = null
    private var pickerMode: String? = null
    private var shiftKey: TextView? = null
    private var languageKey: TextView? = null
    private var enterKey: TextView? = null
    private var activePress: View? = null
    private var longSpace: Runnable? = null
    private val audioManager by lazy { getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager }
    private var pendingCandidateLayout: (() -> Unit)? = null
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
        "ge" to listOf("个", "歌", "格", "各", "哥", "隔", "割", "咯"),
        "gen" to listOf("跟", "根", "艮"),
        "genzhe" to listOf("跟着", "跟这"),
        "kanhao" to listOf("看好"),
        "kanhaole" to listOf("看好了"),
        "kanhaol" to listOf("看好了", "看好啦"),
        "buh" to listOf("不会", "不好", "不回"),
        "buhui" to listOf("不会", "不回"),
        "buhuima" to listOf("不会吗"),
        "buhuim" to listOf("不会吗"),
        "zhecai" to listOf("这才", "这菜"),
        "zhecaishi" to listOf("这才是"),
        "zhecais" to listOf("这才是", "这才算"),
        "zheshisha" to listOf("这是啥"),
        "dongle" to listOf("懂了", "动了"),
        "donglema" to listOf("懂了吗"),
        "ok" to listOf("OK", "ok"),
        "wozai" to listOf("我在"),
        "shenme" to listOf("什么"),
        "nishuo" to listOf("你说"),
        "woxiang" to listOf("我想"),
        "buneng" to listOf("不能"),
        "jiushi" to listOf("就是"),
        "keyima" to listOf("可以吗"),
        "xiayige" to listOf("下一个"),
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
        "jt" to listOf("今天")
    )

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
        if (::voiceStatus.isInitialized) voiceStatus.text = ""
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

        val metrics = resources.displayMetrics
        unit = minOf(metrics.widthPixels / 360f, metrics.density * 1.19f,
            metrics.heightPixels / 480f).coerceAtLeast(metrics.density * .76f)
        frame = FrameLayout(this).apply {
            setBackgroundColor(BOARD)
            setPadding(0, 0, 0, dp(40 + lift))
        }
        val root = FrameLayout(this)
        deck = root
        frame.addView(root, FrameLayout.LayoutParams(-1, boardHeight, Gravity.BOTTOM))
        preview = KeyPreview(this, unit)
        frame.addView(preview, FrameLayout.LayoutParams(-1, -1))
        resizer = null
        toolbar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        populateToolbar()
        headerArea = FrameLayout(this)
        root.addView(headerArea, FrameLayout.LayoutParams(-1, stripHeight))
        headerArea.addView(toolbar, android.widget.FrameLayout.LayoutParams(-1, -1))
        voiceBar = makeRow().apply { visibility = View.GONE }
        voiceStatus = TextView(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            textSize = 14f
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.START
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
            setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 13.6f)
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            setSingleLine(true)
            ellipsize = android.text.TextUtils.TruncateAt.START
            setTextColor(Color.BLACK)
            setPadding(dp(5), 0, dp(5), 0)
        }
        candidatePanel.addView(composingLabel, LinearLayout.LayoutParams(-1, dp(18)))
        candidateScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = true
        }
        candidateRow = object : LinearLayout(this) {
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                // A bound label and its measured touch rectangle become visible
                // together; never expose an enabled cell with last query's width.
                val publish = pendingCandidateLayout
                pendingCandidateLayout = null
                publish?.invoke()
            }
        }.apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        candidateScroll.addView(candidateRow)
        val candidateStrip = makeRow()
        candidateStrip.addView(candidateScroll, LinearLayout.LayoutParams(0, dp(34), 1f))
        candidateStrip.addView(View(this).apply { setBackgroundColor(0x23000000) },
            LinearLayout.LayoutParams(maxOf(1, dp(1)), dp(20)))
        expand = ToolIcon(this, "展开候选", unit * 1.25f, false).apply {
            text = "⌄"
            textSize = 20f
            gravity = Gravity.CENTER
            contentDescription = "展开候选"
            visibility = View.INVISIBLE
            setTextColor(Color.rgb(44, 60, 85))
            bindTap(this) {
                if (more.visibility == View.VISIBLE) collapseCandidates()
                else if (candidateQuery == composing && candidatesSelectable && !selections.pending) {
                    endPress(false)
                    stopDeleteRepeat()
                    grid.notifyDataSetChanged()
                    more.setSelection(0)
                    more.visibility = View.VISIBLE
                    panelHost.visibility = View.GONE
                    expand.text = "⌃"
                    expand.contentDescription = "收起候选"
                }
            }
        }
        candidateStrip.addView(expand, LinearLayout.LayoutParams(dp(43), dp(34)))
        candidatePanel.addView(candidateStrip, LinearLayout.LayoutParams(-1, dp(35)))
        headerArea.addView(candidatePanel, android.widget.FrameLayout.LayoutParams(-1, -1))

        // This view sits in Android's wrap-content IME window. Give the
        // keyboard body an explicit rectangle rather than asking a weighted
        // zero-height panel to obtain space from the window's first measure.
        keyBody = FrameLayout(this)
        root.addView(keyBody, FrameLayout.LayoutParams(-1, pitch * 4).apply { topMargin = stripHeight })
        panelHost = FrameLayout(this)
        keyBody.addView(panelHost, FrameLayout.LayoutParams(-1, -1))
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
        keyBody.addView(more, FrameLayout.LayoutParams(-1, -1))
        renderKeyboard()
        clearCandidates()
        return frame
    }

    private fun collapseCandidates() {
        if (!::more.isInitialized || more.visibility != View.VISIBLE) return
        more.visibility = View.GONE
        panelHost.visibility = View.VISIBLE
        expand.text = "⌄"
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
            cell.setTextColor(if (position == 0) Color.rgb(44, 102, 198) else Color.rgb(33, 38, 45))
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
        if (::preview.isInitialized) preview.hide(!commit || !old.isPressed)
        activePress = null
        val valid = old.isPressed
        old.isPressed = false
        if (commit && valid) old.performClick()
    }

    private fun bindTypingKey(view: TextView, space: Boolean, action: () -> Unit) {
        var dragStartX = 0f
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
                    val value = view.text.toString()
                    if (panel == 0 && value.length == 1 && value[0].isLetter() && !privateField())
                        preview.show(v, value)
                    else preview.hide(true)
                    dragStartX = e.rawX
                    draggingSpace = false
                    spaceTravel = 0f
                    longPunctuation = value == "，" || value == ","
                    if (haptic) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    if (sound) audioManager.playSoundEffect(android.media.AudioManager.FX_KEY_CLICK, 0.35f)
                    if (space || longPunctuation) {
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
                    if (space && composing.isEmpty() && !privateField() &&
                        (draggingSpace || kotlin.math.abs(e.rawX - dragStartX) > dp(16))) {
                        longSpace?.let { main.removeCallbacks(it) }
                        longSpace = null
                        draggingSpace = true
                        v.isPressed = false
                        val move = ((e.rawX - dragStartX) / dp(11)).toInt()
                        val delta = move - spaceTravel.toInt()
                        if (delta != 0) {
                            repeat(kotlin.math.abs(delta).coerceAtMost(6)) {
                                sendDownUpKeyEvents(if (delta > 0) android.view.KeyEvent.KEYCODE_DPAD_RIGHT
                                    else android.view.KeyEvent.KEYCODE_DPAD_LEFT)
                            }
                            spaceTravel = move.toFloat()
                        }
                        return@setOnTouchListener true
                    }
                    val slop = dp(9)
                    v.isPressed = e.x >= -slop && e.x <= v.width + slop &&
                        e.y >= -slop && e.y <= v.height + slop
                    if (!v.isPressed) {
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
        val view = KeySurface(this, unit, if (keyGap == 2) 2.2f else keyGap.toFloat(), special, keyFont.toFloat()).apply {
            text = label
            gravity = Gravity.CENTER
            setSingleLine(true)
            includeFontPadding = false
            contentDescription = when (label) {
                "⌫" -> "删除"
                "空格" -> "空格，长按语音，横滑移动光标"
                "，", "," -> "逗号，长按输入句号"
                "←" -> "返回"
                else -> null
            }
            if (label == "，" || label == ",") setOnLongClickListener {
                typeSymbol(if (englishMode || directInput) "." else "。"); true
            }
            if (label == "←") accent = true
            setPadding(0, 0, 0, 0)
            isSoundEffectsEnabled = false
            if (label == "⌫") bindRepeatDelete(this, action)
            else if (panel in 0..3) bindTypingKey(this, label == "空格", action)
            else bindTap(this, action)
        }
        row.addView(view, LinearLayout.LayoutParams(0, pitch, weight))
        return view
    }

    private fun makeRow(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        isBaselineAligned = false
        gravity = Gravity.CENTER
    }

    private fun switchPanel(target: Int) {
        if (target == 7) {
            pickerMode = when (panel) {
                13 -> "笔画键盘"; 14 -> "手写键盘"
                else -> when {
                    nineKey -> "拼音9键"; scheme == 1 -> "双拼键盘"; scheme == 2 -> "五笔键盘"
                    else -> "拼音26键"
                }
            }
            keyboardCache.remove(Layout.PICKER)?.let { panelHost.removeView(it) }
        }
        if (composing.isNotEmpty()) finishPinyin()
        if (followingWords) clearCandidates()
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
        if (panel == 0) {
            val surface = space as KeySurface
            surface.voiceWaveform = true
            if (nineKey && !englishMode && !directInput) nineSpaceKey = surface else spaceKey = surface
        }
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
        7 -> Layout.PICKER
        else -> null // Never retain clipboard, phrases or other dynamic panels.
    }

    private fun resetLetters() {
        letterViews.clear()
        displayedLower = null
        commaKey = null
        spaceKey = null
        nineSpaceKey = null
        nineActionKey = null
        nineEnterKey = null
        nineOptions.clear()
        shiftKey = null
        languageKey = null
        enterKey = null
    }

    private fun TextView.updateLabel(value: String) {
        if (text.toString() != value) text = value
    }

    private fun updateShiftLabel() {
        val segment = composing.isNotEmpty() && !englishMode && !directInput
        if (segment) enterKey?.updateLabel("确定") else updateAction()
        shiftKey?.apply {
            val next = if (segment && scheme != 0) "清空" else if (segment) "分词" else if (shifted) "⬆" else "⇧"
            if (text.toString() != next) {
                text = next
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
        spaceKey?.let { if (it.latin != latin) { it.latin = latin; it.invalidate() } }
        shiftKey?.isSelected = shifted
        updateShiftLabel()
        commaKey?.updateLabel(if (latin) "," else "，")
        languageKey?.apply {
            isEnabled = !directInput
            alpha = if (directInput) .55f else 1f
            contentDescription = if (directInput) "英文直输" else if (latin) "切换到中文" else "切换到英文"
            updateLabel(if (directInput) "英" else if (latin) "英/中" else "中/英")
        }
    }

    private fun editorActionLabel(): String {
        val options = currentInputEditorInfo?.imeOptions ?: 0
        val action = if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) 0
            else options and EditorInfo.IME_MASK_ACTION
        return when (action) {
            EditorInfo.IME_ACTION_SEARCH -> "搜索"
            EditorInfo.IME_ACTION_SEND -> "发送"
            EditorInfo.IME_ACTION_GO -> "前往"
            EditorInfo.IME_ACTION_NEXT -> "下一项"
            EditorInfo.IME_ACTION_DONE -> "完成"
            else -> "换行"
        }
    }

    private fun updateAction() {
        enterKey?.updateLabel(editorActionLabel())
    }

    private fun applyDimensions() {
        val percent = if (singleHand == 0) keyboardWidth else minOf(keyboardWidth, 80)
        val margin = resources.displayMetrics.widthPixels * (100 - percent) / 100
        val left = when (singleHand) {
            1 -> 0
            2 -> margin
            else -> (margin/2 + (offsetX*unit).roundToInt()).coerceIn(0,margin)
        }
        val gutter = (unit * 2.35f).roundToInt()
        deck.setPadding(left, 0, margin - left, 0)
        panelHost.setPadding(gutter,0,gutter,0)
        if (deck.layoutParams.height != boardHeight) {
            deck.layoutParams.height = boardHeight
            deck.requestLayout()
        }
        val headerHeight = if (panel >= 5) 0 else stripHeight
        val bodyBounds = keyBody.layoutParams as FrameLayout.LayoutParams
        val bodyHeight = boardHeight - headerHeight
        if (bodyBounds.height != bodyHeight || bodyBounds.topMargin != headerHeight) {
            bodyBounds.height = bodyHeight
            bodyBounds.topMargin = headerHeight
            keyBody.layoutParams = bodyBounds
        }
        frame.setPadding(0, 0, 0, dp(40 + lift))
    }

    private fun renderKeyboard() {
        if (!::panelHost.isInitialized) return
        if (followingWords) clearCandidates()
        collapseCandidates()
        if (voiceActive) cancelInlineVoice()
        headerArea.visibility = if (panel >= 5) View.GONE else View.VISIBLE
        toolbar.visibility = if (panel >= 5 || composing.isNotEmpty()) View.GONE else View.VISIBLE
        applyDimensions()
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
            else if (layout == Layout.NINE) updateNineControls()
            return
        }
        endPress(false)
        stopDeleteRepeat()
        if (::keyArea.isInitialized && keyArea.parent is ScrollView)
            panelHost.removeView(keyArea.parent as View)
        if (::keyArea.isInitialized && keyArea.parent === panelHost) {
            if (keyboardCache.containsValue(keyArea)) keyArea.visibility = View.GONE
            else panelHost.removeView(keyArea)
        }
        if (cached != null) {
            keyArea = cached
            if (layout == Layout.LETTERS) updateLetters()
            else if (layout == Layout.NINE) updateNineControls()
            cached.visibility = View.VISIBLE
            return
        }
        keyArea = createKeyArea()
        if (panel in 9..12) {
            val scroll = ScrollView(this).apply {
                isVerticalScrollBarEnabled = true
                addView(keyArea, FrameLayout.LayoutParams(-1,-2))
            }
            panelHost.addView(scroll, FrameLayout.LayoutParams(-1,-1))
        } else panelHost.addView(keyArea, FrameLayout.LayoutParams(-1, -1))
        if (layout != null) keyboardCache[layout] = keyArea
        if (layout == Layout.NINE) {
            renderNineKey()
            return
        }
        when (panel) {
            0 -> {
                listOf("qwertyuiop", "asdfghjkl", "zxcvbnm").forEachIndexed { index, letters ->
                    val row = makeRow()
                    if (index == 1) row.addView(View(this), LinearLayout.LayoutParams(0, 1, .5f))
                    if (index == 2) shiftKey = addKey(row, "⇧", 1.5f, true) {
                        if (composing.isEmpty()) {
                            shifted = !shifted
                            updateLetters()
                        } else if (scheme != 0) {
                            composing = ""; clearCandidates()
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
                    if (index == 2) {
                        (shiftKey as? KeySurface)?.side = -1
                        (addKey(row, "⌫", 1.5f, true) { deleteCharacter() } as KeySurface).side = 1
                    }
                    keyArea.addView(row)
                }
                val bottom = makeRow()
                addKey(bottom, "123", 70.4f, true) { switchPanel(1) }
                commaKey = addKey(bottom, "，", 38.2f) {
                    typeSymbol(if (englishMode || directInput) "," else "，")
                }
                addSpace(bottom, 133.5f)
                languageKey = addKey(bottom, "中/英", 38.6f, false) {
                    if (composing.isNotEmpty()) finishPinyin()
                    englishMode = !englishMode
                    shifted = false
                    clearCandidates()
                    renderKeyboard()
                }
                enterKey = addKey(bottom, "换行", 74.6f, true) { handleEnter() }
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
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        val row = makeRow()
        addKey(row, "←", 1.2f, true) { switchPanel(0) }
        addSpace(row)
        addKey(row, "⌫", 1.2f, true) { deleteCharacter() }
        keyArea.addView(row)
    }

    private fun icon(name: String, action: () -> Unit): TextView {
        val button = ToolIcon(this, if (name == "繁体输入") (if (traditional) "繁" else "简") else name, unit)
        button.contentDescription = name
        bindTap(button,action)
        return button
    }

    private fun populateToolbar() {
        toolbar.removeAllViews()
        toolbar.setPadding(dp(5),dp(3),dp(5),0)
        toolbar.addView(icon("菜单") { menuPage = 0; switchPanel(6) }, LinearLayout.LayoutParams(dp(44),-1))
        val strip = makeRow()
        toolbarItems.forEach { name ->
            strip.addView(icon(name) { runMenu(name) }, LinearLayout.LayoutParams(dp(43), -1))
        }
        val scrolling = object : HorizontalScrollView(this) {
            override fun onMeasure(w: Int, h: Int) {
                val available = View.MeasureSpec.getSize(w)
                val n = minOf(6, strip.childCount).coerceAtLeast(1)
                for (i in 0 until strip.childCount) {
                    strip.getChildAt(i).layoutParams.width = available * (i+1) / n - available * i / n
                }
                super.onMeasure(w,h)
            }
        }.apply {
            isHorizontalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(strip, FrameLayout.LayoutParams(-2,-1))
        }
        toolbar.addView(scrolling, LinearLayout.LayoutParams(0,-1,1f).apply { marginEnd = dp(5) })
        toolbar.addView(icon("收起") { requestHideSelf(0) }, LinearLayout.LayoutParams(dp(44),-1))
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

    private fun menuCell(row: LinearLayout, name: String, icon: String, selected: Boolean = false, action: () -> Unit) {
        val tile = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            background = keyBackground(0xfff9f9fa.toInt(), 14)
            if (icon.isEmpty()) {
                addView(ToolIcon(this@JarvisImeService,name,unit * 1.08f,false,selected),
                    LinearLayout.LayoutParams(-1,dp(26)))
            } else {
                addView(TextView(this@JarvisImeService).apply {
                    text = icon
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 16)
                    gravity = Gravity.CENTER
                    setTextColor(if (selected) BLUE else Color.BLACK)
                }, LinearLayout.LayoutParams(-1, dp(26)))
            }
            addView(TextView(this@JarvisImeService).apply {
                text = name
                setTextSize(TypedValue.COMPLEX_UNIT_PX, unit * 10.1f)
                gravity = Gravity.CENTER
                includeFontPadding = false
                setTextColor(if (selected) BLUE else 0xff303135.toInt())
            }, LinearLayout.LayoutParams(-1, dp(17)))
            setOnClickListener { if (haptic) performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); action() }
            isSelected = selected
            contentDescription = name
        }
        row.addView(tile, LinearLayout.LayoutParams(0, if (panel == 10) dp(57) else -1, 1f).apply {
            setMargins(dp(7),dp(7),dp(7),dp(7))
        })
    }

    private fun gridHeader(back: Int) {
        val top = makeRow()
        top.addView(icon("返回") { switchPanel(back) },LinearLayout.LayoutParams(dp(47),-1))
        top.addView(View(this),LinearLayout.LayoutParams(0,1,1f))
        top.addView(icon("个人设置") { switchPanel(9) },LinearLayout.LayoutParams(dp(47),-1))
        keyArea.addView(top, LinearLayout.LayoutParams(-1,dp(57)))
    }

    private fun gridRows(names: List<String>, selected: String? = null, action: (String) -> Unit) {
        keyArea.addView(View(this), LinearLayout.LayoutParams(-1,dp(10)))
        names.chunked(4).forEach { group ->
            val row = makeRow().apply { setPadding(dp(16),0,dp(16),0) }
            group.forEach { name ->
                menuCell(row,name,if (name == "繁体输入") "繁" else "", name == selected) { action(name) }
            }
            repeat(4-group.size) { row.addView(View(this),LinearLayout.LayoutParams(0,1,1f).apply {
                setMargins(dp(7),0,dp(7),0)
            }) }
            keyArea.addView(row, LinearLayout.LayoutParams(-1,0,1f))
        }
    }

    private fun renderMenu() {
        gridHeader(0)
        val entries = if (menuPage == 0) listOf("语音输入","表情","键盘选择","智能整理",
            "常用语","剪贴板","定制工具栏","手写找字")
        else listOf("超级联想","繁体输入","键盘调节","单手模式","更多设置","帮助与反馈")
        gridRows(entries, action = ::runMenu)
        val dots = TextView(this).apply {
            text = if (menuPage == 0) "●   ○" else "○   ●"
            contentDescription = if (menuPage == 0) "下一页" else "上一页"
            setTextSize(TypedValue.COMPLEX_UNIT_PX,unit * 6)
            setTextColor(0xff717479.toInt())
            gravity = Gravity.CENTER
            bindTap(this) { menuPage = 1 - menuPage; renderKeyboard() }
        }
        keyArea.addView(dots, LinearLayout.LayoutParams(-1, dp(36)))
    }

    private fun runMenu(name: String) {
        when (name) {
            "语音输入" -> launchVoiceInput()
            "表情" -> switchPanel(4)
            "键盘选择" -> switchPanel(7)
            "常用语" -> switchPanel(8)
            "剪贴板" -> switchPanel(5)
            "定制工具栏" -> switchPanel(10)
            "键盘调节" -> openResize()
            "单手模式" -> switchPanel(11)
            "更多设置" -> switchPanel(9)
            "帮助与反馈" -> switchPanel(12)
            "繁体输入" -> {
                if (traditionalConverter == null) { notice("系统不支持本地繁简转换"); return }
                traditional = !traditional; saveSettings(); populateToolbar()
                notice(if (traditional) "繁体输入已开启" else "简体输入已开启"); switchPanel(0)
            }
            "超级联想" -> {
                superSuggest = !superSuggest; saveSettings()
                notice(if (superSuggest) "扩展候选已开启（本地词库）" else "扩展候选已关闭")
                switchPanel(0)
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
        gridHeader(6)
        val selected = pickerMode ?: when {
            nineKey -> "拼音9键"
            scheme == 1 -> "双拼键盘"
            scheme == 2 -> "五笔键盘"
            else -> "拼音26键"
        }
        gridRows(listOf("拼音9键","拼音26键","手写键盘","笔画键盘","双拼键盘","五笔键盘"), selected) { name ->
            keyboardCache.remove(Layout.PICKER)?.let { panelHost.removeView(it) }
            pickerMode = name
            when (name) {
                "手写键盘" -> switchPanel(14)
                "笔画键盘" -> switchPanel(13)
                else -> {
                    nineKey = name == "拼音9键"
                    englishMode = false
                    shifted = false
                    scheme = when (name) { "双拼键盘" -> 1; "五笔键盘" -> 2; else -> 0 }
                    if (scheme == 1) notice("小鹤双拼")
                    if (scheme == 2) prepareWubi()
                    saveSettings()
                    switchPanel(0)
                }
            }
        }
        keyArea.addView(View(this),LinearLayout.LayoutParams(-1,dp(36)))
    }

    private fun prepareStrokePanel() {
        strokeLabel = TextView(this).apply {
            textSize = 14f
            setSingleLine(true)
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(35, 39, 47))
        }
        keyArea.addView(strokeLabel, LinearLayout.LayoutParams(-1, dp(28)))
        val scroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        strokeChoices = makeRow()
        scroll.addView(strokeChoices)
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1, dp(46)))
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
        pad.background = rounded(Color.WHITE, 12)
        val height = boardHeight - dp(74)
        row.addView(pad, LinearLayout.LayoutParams(0, height, 1f).apply { marginEnd = dp(5) })
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun control(name: String, click: () -> Unit) {
            column.addView(tool(name, click), LinearLayout.LayoutParams(-1, 0, 1f).apply {
                topMargin = dp(2)
                bottomMargin = dp(2)
            })
        }
        control("撤销") { pad.undo() }
        control("清空") { pad.clear() }
        control("⌫") { if (strokeCode.isNotEmpty()) pad.undo() else deleteCharacter() }
        control("拼音") { switchPanel(0) }
        control("键盘选择") { switchPanel(7) }
        row.addView(column, LinearLayout.LayoutParams(dp(66), height))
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
            query.isEmpty() && panel == 14 -> "手写找字 · 横、竖、撇、点、折"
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
                        strokeChoices.addView(this, LinearLayout.LayoutParams(dp(44), dp(42)).apply { marginEnd = dp(3) })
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

    private val ninePunctuation = listOf("，", "。", "？", "！")

    private fun updateNineControls() {
        if (panel != 0 || !nineKey || englishMode || directInput || nineOptions.size != 4) return
        val active = composing.isNotEmpty()
        if (!active) selectedNineReading = null
        nineReadings = if (active) Readings.nineOptions(composing) else emptyList()
        nineOptions.forEachIndexed { i, view ->
            val label = if (active) nineReadings.getOrNull(i).orEmpty() else ninePunctuation[i]
            view.updateLabel(label)
            view.isEnabled = label.isNotEmpty()
            view.contentDescription = if (active && label.isNotEmpty()) "拼音 $label" else null
            view.isSelected = active && label == selectedNineReading
            (view as? KeySurface)?.readingSelected = view.isSelected
        }
        nineActionKey?.updateLabel(if (active) "分词" else "@#")
        nineEnterKey?.updateLabel(if (active) "确定" else editorActionLabel())
    }

    private fun selectNineReading(index: Int) {
        if (composing.isEmpty()) {
            typeSymbol(ninePunctuation[index])
            return
        }
        val reading = nineReadings.getOrNull(index) ?: return
        selectedNineReading = reading
        refreshCandidates()
    }

    private fun renderNineKey() {
        // Geometry follows the reference: continuous punctuation/reading rail,
        // a 3x3 syllable pad, and delete/retype/tall enter on the right.
        nineOptions.clear()
        val outer = makeRow().apply { gravity = Gravity.FILL_VERTICAL }
        fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        fun addRows(parent: LinearLayout, weight: Float = 1f): LinearLayout {
            val row = makeRow()
            parent.addView(row, LinearLayout.LayoutParams(-1, 0, weight))
            return row
        }
        fun key(row: LinearLayout, label: String, weight: Float = 1f, special: Boolean = false,
                group: Boolean = false, action: () -> Unit): KeySurface =
            (addKey(row, label, weight, special, action) as KeySurface).apply {
                layoutParams.height = -1
                nineGroup = group
            }
        val body = column()
        val upper = addRows(body, 3f)
        val rail = column()
        upper.addView(rail, LinearLayout.LayoutParams(0, -1, .87f))
        repeat(4) { i ->
            nineOptions.add(key(addRows(rail), ninePunctuation[i], special = true) {
                selectNineReading(i)
            }.apply { railCell = when (i) { 0 -> 1; 3 -> 3; else -> 2 } })
        }
        val center = column()
        upper.addView(center, LinearLayout.LayoutParams(0, -1, 3f))
        val first = addRows(center)
        nineActionKey = key(first, "@#") {
            if (composing.isEmpty()) switchPanel(2) else handleSpace()
        }
        key(first, "2 ABC", group = true) { typeCharacter('2') }
        key(first, "3 DEF", group = true) { typeCharacter('3') }
        val middle = addRows(center)
        listOf("4 GHI", "5 JKL", "6 MNO").forEach { label ->
            key(middle, label, group = true) { typeCharacter(label[0]) }
        }
        val lower = addRows(center)
        listOf("7 PQRS", "8 TUV", "9 WXYZ").forEach { label ->
            key(lower, label, group = true) { typeCharacter(label[0]) }
        }
        val bottom = addRows(body)
        key(bottom, "符号", .87f, true) { switchPanel(2) }
        key(bottom, "123", .58f) { switchPanel(1) }
        addSpace(bottom, 1.84f)
        nineSpaceKey?.layoutParams?.height = -1
        key(bottom, "中/英", .58f) {
            if (composing.isNotEmpty()) finishPinyin()
            englishMode = true
            renderKeyboard()
        }.contentDescription = "切换到英文"
        outer.addView(body, LinearLayout.LayoutParams(0, -1, 3.87f))
        val actions = column()
        key(addRows(actions), "⌫", special = true) { deleteCharacter() }
        key(addRows(actions), "重输", special = true) {
            composing = ""
            clearCandidates()
        }
        nineEnterKey = key(addRows(actions, 2f), "换行", special = true) { handleEnter() }
        outer.addView(actions, LinearLayout.LayoutParams(0, -1, .87f))
        keyArea.addView(outer, LinearLayout.LayoutParams(-1, 0, 1f))
        updateNineControls()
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
        header("定制工具栏")
        if (toolbarEditingItem == null || toolbarEditingItem !in toolbarItems) toolbarEditingItem = toolbarItems.firstOrNull()
        if (toolbarItems.isNotEmpty()) {
            val order = makeRow()
            for ((index, name) in toolbarItems.withIndex()) {
                val chip = tool("${index + 1}. $name") {
                    toolbarEditingItem = name
                    renderKeyboard()
                }
                chip.contentDescription = "调整 $name 的顺序"
                chip.isSelected = name == toolbarEditingItem
                if (chip.isSelected) chip.setTextColor(BLUE)
                order.addView(chip, LinearLayout.LayoutParams(-2, dp(34)).apply {
                    marginEnd = dp(4)
                })
            }
            val scroll = HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(order, FrameLayout.LayoutParams(-2, -1))
            }
            keyArea.addView(scroll, LinearLayout.LayoutParams(-1, dp(38)))

            val selected = toolbarItems.indexOf(toolbarEditingItem)
            val actions = makeRow()
            val earlier = tool("前移") { moveToolbarItem(-1) }.apply { isEnabled = selected > 0 }
            val later = tool("后移") { moveToolbarItem(1) }.apply { isEnabled = selected in 0 until toolbarItems.lastIndex }
            earlier.contentDescription = "工具栏前移"
            later.contentDescription = "工具栏后移"
            if (!earlier.isEnabled) earlier.alpha = 0.4f
            if (!later.isEnabled) later.alpha = 0.4f
            actions.addView(earlier, LinearLayout.LayoutParams(0, dp(34), 1f))
            actions.addView(later, LinearLayout.LayoutParams(0, dp(34), 1f))
            keyArea.addView(actions)
        }
        toolbarDefaults.chunked(3).forEach { names ->
            val row = makeRow()
            names.forEach { name ->
                val shown = name in toolbarItems
                menuCell(row, name, if (shown) "✓" else "+", shown) {
                    toolbarItems = if (shown) toolbarItems.filterNot { it == name } else toolbarItems + name
                    if (!shown) toolbarEditingItem = name
                    saveSettings(); populateToolbar(); renderKeyboard()
                }
            }
            keyArea.addView(row)
        }
        simpleAction("恢复默认") {
            toolbarItems = toolbarDefaults
            toolbarEditingItem = toolbarItems.firstOrNull()
            saveSettings(); populateToolbar(); renderKeyboard()
        }
    }

    private fun moveToolbarItem(delta: Int) {
        val from = toolbarItems.indexOf(toolbarEditingItem)
        val to = from + delta
        if (from !in toolbarItems.indices || to !in toolbarItems.indices) return
        toolbarItems = toolbarItems.toMutableList().apply { add(to, removeAt(from)) }
        saveSettings(); populateToolbar(); renderKeyboard()
    }

    private fun openResize() {
        if (resizer != null) return
        if (singleHand != 0) {
            keyboardWidth = minOf(80,keyboardWidth)
            offsetX = ((resources.displayMetrics.widthPixels / unit) * (100-keyboardWidth) / 200 *
                (if (singleHand == 1) -1 else 1)).toInt()
            singleHand = 0
        }
        switchPanel(0)
        preview.hide(true)
        val mask = ResizeOverlay(this, unit, BoardSize(keyHeight, keyboardWidth, lift, offsetX), { sz ->
            keyHeight = sz.height
            lift = sz.lift
            keyboardWidth = sz.width
            offsetX = sz.offset
            applyDimensions()
            // Reuse all key views while dragging; rebuild other panels on release.
            for (i in 0 until keyArea.childCount) {
                val row = keyArea.getChildAt(i) as? LinearLayout ?: continue
                for (n in 0 until row.childCount) {
                    val key = row.getChildAt(n)
                    if (key is KeySurface) key.layoutParams.height = pitch
                }
                row.requestLayout()
            }
        }, { closeResize() })
        resizer = mask
        frame.addView(mask, FrameLayout.LayoutParams(-1,-1))
    }
    private fun closeResize() {
        val mask = resizer ?: return
        resizer = null
        frame.removeView(mask)
        saveSettings()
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
        adjustment("字号", keyFont, 24, 30) { keyFont = it }
        adjustment("间距", keyGap, 1, 5) { keyGap = it }
        val hands = makeRow()
        listOf("全宽", "靠左", "靠右").forEachIndexed { i, name ->
            addKey(hands, (if (singleHand == i) "✓" else "") + name) {
                singleHand = i; saveSettings(); renderKeyboard()
            }
        }
        keyArea.addView(hands)
        simpleAction("恢复默认尺寸") {
            lift = 0; offsetX = 0; keyHeight = 47; keyboardWidth = 100; keyFont = 24; keyGap = 2; singleHand = 0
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

    private fun renderPhrases() {
        header("常用语")
        val tabs = makeRow()
        addKey(tabs, "剪贴板") { switchPanel(5) }
        addKey(tabs, "✓ 常用语") { }
        addKey(tabs, "＋", .65f) { addPhraseFromSelection() }
        keyArea.addView(tabs)
        simpleAction("添加选中的文字或当前剪贴板") { addPhraseFromSelection() }
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        phrases.forEach { phrase ->
            val item = tool(phrase) { typeSymbol(phrase); switchPanel(0) }
            item.setOnLongClickListener {
                phrases.remove(phrase); savePhrases(); renderKeyboard(); true
            }
            box.addView(item, LinearLayout.LayoutParams(-1, dp(40)).apply { bottomMargin = dp(4) })
        }
        scroll.addView(box)
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun renderClipboard() {
        header("剪贴板")
        if (privateField()) {
            simpleAction("隐私输入框已禁用剪贴板历史") { switchPanel(0) }
            return
        }
        pruneClips()
        val nav = makeRow()
        addKey(nav, "✓ 剪贴板") { }
        addKey(nav, "常用语") { switchPanel(8) }
        keyArea.addView(nav)
        val tabs = makeRow()
        addKey(tabs, if (clipboardTab) "历史" else "✓历史") { clipboardTab = false; renderKeyboard() }
        addKey(tabs, if (clipboardTab) "✓收藏" else "收藏") { clipboardTab = true; renderKeyboard() }
        addKey(tabs, "清除") { clips.removeAll { !it.pinned }; saveClips(); renderKeyboard() }
        keyArea.addView(tabs)
        val scroll = ScrollView(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(tool("历史记录：" + if (clipboardHistory) "开启（24小时）" else "关闭（点此启用）") {
            clipboardHistory = !clipboardHistory
            if (!clipboardHistory) { clips.removeAll { !it.pinned }; saveClips() }
            saveSettings()
            startClipboardWatch()
            if (!clipboardHistory) visibleClipboard = captureClip()
            renderKeyboard()
        }, LinearLayout.LayoutParams(-1, dp(34)))
        val now = visibleClipboard
        if (!clipboardTab && !clipboardHistory && !now.isNullOrEmpty()) {
            box.addView(tool("当前： " + now.take(100)) { typeSymbol(now); switchPanel(0) },
                LinearLayout.LayoutParams(-1, dp(40)))
        }
        clips.filter { !clipboardTab || it.pinned }.toList().forEach { item ->
            val row = makeRow()
            val v = tool(item.text.take(180)) { typeSymbol(item.text); switchPanel(0) }.apply {
                setSingleLine(false)
                maxLines = 2
                ellipsize = android.text.TextUtils.TruncateAt.END
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), 0, dp(6), 0)
            }
            row.addView(v, LinearLayout.LayoutParams(0, dp(40), 1f))
            row.addView(tool(if (item.pinned) "★" else "☆") {
                val i = clips.indexOf(item)
                if (i >= 0) clips[i] = item.copy(pinned = !item.pinned)
                saveClips(); renderKeyboard()
            }, LinearLayout.LayoutParams(dp(38), dp(40)))
            row.addView(tool("×") { clips.remove(item); if (visibleClipboard == item.text) visibleClipboard = null; saveClips(); renderKeyboard() },
                LinearLayout.LayoutParams(dp(34), dp(40)))
            box.addView(row)
        }
        scroll.addView(box)
        keyArea.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
    }

    private fun typeCharacter(ch: Char) {
        if (followingWords) clearCandidates()
        val letter = if (shifted) ch.uppercaseChar() else ch
        if (englishMode || directInput || shifted) {
            currentInputConnection?.commitText(letter.toString(), 1)
            if (shifted) { shifted = false; updateLetters() }
            return
        }
        if (composing.length >= 72 || (scheme == 2 && composing.length == 4)) finishPinyin()
        composing += ch.lowercaseChar()
        refreshCandidates()
    }

    private fun typeSymbol(value: String) {
        if (followingWords) clearCandidates()
        if (composing.isNotEmpty()) finishPinyin()
        currentInputConnection?.commitText(value, 1)
    }

    private val selections = PendingSelections()

    // Settle buffered words in one editor operation before switching modes or
    // inserting punctuation. Respect spaces typed while the decoder was busy.
    private fun finishPinyin() {
        if (composing.isEmpty()) return
        var remaining = composing
        val result = StringBuilder(prefix())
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
            if (followingWords) clearCandidates()
            currentInputConnection?.commitText(" ", 1)
            return
        }
        if (!selections.pending && candidateQuery == composing && candidatesSelectable && candidatesFinal) {
            currentCandidates.firstOrNull()?.let { commitChoice(it); return }
        }
        selections.request(composing.length)
        candidatesSelectable = false
        // Space is an explicit selection. Promote a queued debounce, but keep
        // an already running decode for the same query instead of restarting it.
        if (activeQuery != selections.query(composing)) {
            refreshCandidates()
        } else {
            enqueueDecode?.let { scheduled ->
                main.removeCallbacks(scheduled)
                scheduled.run()
            }
        }
    }

    private val decoder = java.util.concurrent.ThreadPoolExecutor(1, 1, 0L,
        java.util.concurrent.TimeUnit.MILLISECONDS, java.util.concurrent.LinkedBlockingQueue<Runnable>())
    @Volatile private var generation = 0
    private var candidateQuery = ""
    private var candidateFuture: java.util.concurrent.Future<*>? = null
    private var enqueueDecode: Runnable? = null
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
    private fun prepareWubi() {
        if (wubi != null || loadingWubi || worker.isShutdown) return
        loadingWubi = true
        worker.execute {
            val result = runCatching {
                val index = WubiIndex()
                assets.open("wubi86.dict.yaml").bufferedReader().useLines { index.load(it) }
                index
            }.getOrNull()
            main.post {
                loadingWubi = false
                wubi = result
                if (scheme == 2 && !worker.isShutdown) {
                    if (result == null) notice("五笔词库读取失败")
                    else if (composing.isNotEmpty()) refreshCandidates()
                }
            }
        }
    }

    private fun doubleChoices(query: String, imported: Map<String,List<String>>): List<PinyinComposer.Choice> {
        val parts = Readings.doubleParts(query)
        val expanded = parts.joinToString("")
        val map = HashMap<Int,Int>()
        var index = 0
        parts.forEachIndexed { i, part -> index += part.length; map[index] = minOf(query.length,(i+1)*2) }
        return getChoices(expanded,imported).mapNotNull { c ->
            if (c.text == expanded) null else map[c.consumed]?.let { c.copy(consumed = it) }
        } + PinyinComposer.Choice(query,query.length)
    }

    private fun decodeLatest(query: String, imported: Map<String, List<String>>): List<PinyinComposer.Choice> {
        // Numeric queries depend on the current explicit reading constraint.
        if (query.isNotEmpty() && query.all { it in '2'..'9' }) return getChoices(query, imported)
        if (scheme == 2) return wubi?.match(query).orEmpty()
        if (scheme == 1) return doubleChoices(query,imported)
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
        if (scheme == 2) return wubi?.match(query)?.firstOrNull()
        if (scheme == 1) {
            val parts = Readings.doubleParts(query)
            val full = parts.joinToString("")
            val word = basicWords[full]?.firstOrNull() ?: index?.findExact(full)?.firstOrNull()
            if (word != null) return PinyinComposer.Choice(word,query.length)
            val py = parts.first()
            return PinyinComposer.Choice(basicWords[py]?.firstOrNull() ?: index?.findExact(py)?.firstOrNull()
                ?: query.take(2), minOf(query.length,2))
        }
        val boundary = query.indexOf("'")
        if (boundary >= 0) {
            if (boundary == 0) return PinyinComposer.Choice("", 1)
            val head = query.take(boundary)
            val first = immediateChoice(head) ?: PinyinComposer.Choice(head, boundary)
            return if (first.consumed == boundary) first.copy(consumed = boundary + 1) else first
        }
        val dict = index
        val digits = query[0] in '2'..'9'
        if (digits && selectedNineReading?.let { query.startsWith(PinyinIndex.toDigits(it)) } == true)
            return getChoices(query).firstOrNull()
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
            val words = prioritize(local + dictionary?.findDigits(query).orEmpty()).distinct()
            val reading = selectedNineReading
            val code = reading?.let { PinyinIndex.toDigits(it) }
            if (reading != null && code != null && query.startsWith(code)) {
                val prefix = (basicWords[reading].orEmpty() + ColloquialPinyin.find(reading) +
                    dictionary?.find(reading).orEmpty()).distinct()
                val chars = prefix.filter { it.length == 1 }.toHashSet()
                val candidates = if (code.length == query.length) prefix
                    else words.filter { word -> word.take(1) in chars }
                val resolved = candidates.take(30).map { PinyinComposer.Choice(it, query.length) } +
                    prefix.take(12).map { PinyinComposer.Choice(it, code.length) }
                return resolved.distinct().take(63) + PinyinComposer.Choice(query, query.length)
            }
            return words.take(40).map { PinyinComposer.Choice(it, query.length) } +
                PinyinComposer.Choice(query, query.length)
        }
        fun lookupWords(key: String, exact: Boolean): List<String> {
            val local = if (exact && key.length == 1 && key[0] !in "aoe") null else basicWords[key]
            val user = imported[key]
            val supplement = if (exact) ColloquialPinyin.exact(key) else ColloquialPinyin.find(key)
            val bundled = (if (exact) dictionary?.findExact(key) else dictionary?.find(key)).orEmpty()
            return prioritize(if (local == null && user == null && supplement.isEmpty()) bundled
                else local.orEmpty() + user.orEmpty() + supplement + bundled)
        }
        return PinyinComposer(
            lookup = { key -> lookupWords(key, false) },
            exactLookup = { key -> lookupWords(key, true) },
            frequency = { word -> (dictionary?.weight(word) ?: 0) + (learned[word] ?: 0).coerceAtMost(30) },
            enableCorrection = correction,
            knownMixedLookup = { key ->
                ColloquialPinyin.mixed(key) + dictionary?.findAbbreviation(key).orEmpty()
            }
        ).choices(query, if (superSuggest) 96 else 64)
    }

    private fun refreshCandidates() {
        if (!::candidateRow.isInitialized || composing.isBlank()) {
            clearCandidates()
            return
        }
        collapseCandidates()
        updateShiftLabel()
        val query = selections.query(composing)
        val fixed = prefix()
        val pending = when (scheme) {
            1 -> Readings.doubleParts(composing).joinToString("'")
            2 -> composing
            else -> selectedNineReading?.takeIf { composing.startsWith(PinyinIndex.toDigits(it)) }?.let {
                val rest = composing.drop(it.length)
                if (rest.isEmpty()) it else it + "'" + rest
            } ?: Readings.display(composing)
        }
        composingLabel.text = if (fixed.isEmpty()) pending else SpannableString(fixed + pending).apply {
            setSpan(ForegroundColorSpan(BLUE),0,fixed.length,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        updateNineControls()
        if (selections.pending && activeQuery == query) return
        val ticket = ++generation
        pendingCandidateLayout = null
        candidatesSelectable = false
        candidatesFinal = false
        expand.visibility = View.INVISIBLE
        // Keep the row visually steady while decoding, but make stale cells
        // unfocusable as selectable controls until a fresh result replaces them.
        if (candidateScroll.alpha != .45f) candidateScroll.alpha = .45f
        for (i in 0 until candidateRow.childCount) {
            val cell = candidateRow.getChildAt(i)
            if (cell.visibility == View.VISIBLE) cell.isEnabled = false
        }
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.VISIBLE
        candidateFuture?.cancel(true)
        decoder.queue.clear()
        if (decoder.isShutdown) return
        activeQuery = query
        enqueueDecode?.let { main.removeCallbacks(it) }
        enqueueDecode = null
        val imported = importedWords
        if (scheme == 2 && wubi == null) {
            activeQuery = null
            prepareWubi()
            return
        }
        val enqueue = Runnable {
          if (ticket != generation || decoder.isShutdown) return@Runnable
          enqueueDecode = null
          candidateFuture = decoder.submit(Runnable decode@ {
            if (ticket != generation || Thread.currentThread().isInterrupted) return@decode
            // Publish one ranking per query. Replacing a quick row with an
            // independently ranked row can move labels while a finger is landing.
            if (ticket != generation || Thread.currentThread().isInterrupted) return@decode
            val choices = decodeLatest(query, imported)
            if (ticket != generation) return@decode
            main.post {
                if (ticket != generation || englishMode || directInput) return@post
                activeQuery = null
                if (selections.pending && selections.query(composing) == query) {
                    val choice = choices.firstOrNull() ?: PinyinComposer.Choice(query, query.length)
                    commitChoice(choice, selections.consume(choice.consumed), choice.consumed == query.length)
                } else if (query == composing) {
                    showCandidates(choices, query)
                }
            }
          })
        }
        enqueueDecode = enqueue
        // Keep preedit immediate; avoid starting a stale decode on each tap
        // during a burst. Space still uses the current query.
        if (selections.pending) enqueue.run() else main.postDelayed(enqueue, 16L)
    }

    private fun showCandidates(choices: List<PinyinComposer.Choice>, raw: String, final: Boolean = true) {
        val newQuery = candidateQuery != raw
        candidateQuery = raw
        val ticket = generation
        pendingCandidateLayout = null
        candidatesSelectable = false
        candidatesFinal = final
        candidateScroll.alpha = .45f
        currentCandidates = choices
        expand.visibility = View.INVISIBLE
        if (more.visibility == View.VISIBLE) grid.notifyDataSetChanged()
        toolbar.visibility = View.GONE
        candidatePanel.visibility = View.VISIBLE
        if (newQuery) candidateScroll.scrollTo(0, 0)
        val visible = choices.take(if (superSuggest) 24 else 16)
        candidateRow.setPadding(dp(5),0,dp(3),0)
        visible.forEachIndexed { i, choice ->
            val label = (candidateRow.getChildAt(i) as? TextView) ?: TextView(this).apply {
                gravity = Gravity.CENTER
                includeFontPadding = false
                setSingleLine(true)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(dp(if (i == 0) 8 else 10), 0, dp(if (i == 0) 8 else 10), 0)
                bindChoice(this) {
                    if (candidatesSelectable && candidateQuery == composing) (tag as? PinyinComposer.Choice)?.let { commitChoice(it) }
                }
                candidateRow.addView(this, LinearLayout.LayoutParams(-2, dp(30)))
            }
            label.isEnabled = false
            label.visibility = View.VISIBLE
            label.tag = choice
            val display = if (choice.text == raw) raw else convert(choice.text)
            if (label.text.toString() != display) label.text = display
            val size = (if (choice.text == raw) 15f else 18f) * unit
            if (label.textSize != size) label.setTextSize(TypedValue.COMPLEX_UNIT_PX, size)
            // Explicit natural width avoids retaining a multi-character
            // candidate's old WRAP_CONTENT hitbox when its label is rebound.
            val naturalWidth = kotlin.math.ceil(label.paint.measureText(display).toDouble()).toInt() +
                label.paddingLeft + label.paddingRight
            if (label.layoutParams.width != naturalWidth) {
                label.layoutParams = label.layoutParams.apply { width = naturalWidth }
            }
            val selected = i == 0 && choice.text != raw
            val color = if (selected) BLUE else Color.rgb(27, 28, 30)
            if (label.currentTextColor != color) label.setTextColor(color)
            if (selected && label.background == null) label.background = keyBackground(Color.WHITE, 6)
            else if (!selected && label.background != null) label.background = null
        }
        for (i in visible.size until candidateRow.childCount) {
            candidateRow.getChildAt(i).visibility = View.GONE
        }
        pendingCandidateLayout = {
            if (ticket == generation && candidateQuery == raw && composing == raw) {
                if (newQuery) candidateScroll.scrollTo(0, 0)
                candidatesSelectable = true
                candidateScroll.alpha = 1f
                expand.visibility = if (choices.size > 1 && !followingWords) View.VISIBLE else View.INVISIBLE
                for (i in 0 until minOf(visible.size, candidateRow.childCount))
                    candidateRow.getChildAt(i).isEnabled = true
                candidateRow.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
            }
        }
        candidateRow.requestLayout()
    }

    // Only completed selections reach the editor. A locked prefix can still be
    // undone, and raw pinyin never replaces the app's selection during typing.
    private fun commitChoice(choice: PinyinComposer.Choice, spaces: String = "", boundary: Boolean = false) {
        if (learnEnabled && !privateField() && choice.text != composing &&
            choice.text.any { it in '\u3400'..'\u9fff' }) {
            synchronized(learning) {
                if (learning.size >= 1500 && !learning.containsKey(choice.text)) learning.clear()
                learning[choice.text] = ((learning[choice.text] ?: 0) + 3).coerceAtMost(30)
                learningRevision++
                persistLearningSoon()
            }
        }
        if (selectedNineReading?.let { choice.consumed >= PinyinIndex.toDigits(it).length } == true)
            selectedNineReading = null
        val word = convert(choice.text) + spaces
        if (choice.consumed >= composing.length) {
            val fullWord = prefix() + word
            commitText(fullWord)
            showFollowingWords(fullWord)
            return
        }
        if (boundary) {
            currentInputConnection?.commitText(prefix() + word, 1)
            accepted.clear()
        } else {
            accepted.addLast(Segment(composing.take(choice.consumed), word))
        }
        composing = composing.drop(choice.consumed)
        refreshCandidates()
    }

    private var followingWords = false
    // Fixed on-device continuations; no reading previous editor text, network,
    // persistence or personalization for this feature.
    private val continuations = mapOf(
        "我的哥" to listOf("看好了", "你看", "这是"),
        "你好" to listOf("请问", "你是", "今天"),
        "谢谢" to listOf("你", "大家", "帮忙"),
        "看好了" to listOf("这才是", "就是", "以后"),
        "这是" to listOf("什么", "我的", "你的"),
        "今天" to listOf("晚上", "下午", "上午", "天气", "我们"),
        "明天" to listOf("见", "早上", "一起", "再说"),
        "我们" to listOf("一起", "去", "现在", "可以"),
        "我想" to listOf("知道", "问", "试试", "去"),
        "我觉得" to listOf("可以", "还行", "不错", "不行"),
        "可以" to listOf("吗", "的", "试试", "帮我"),
        "你" to listOf("好", "是", "想", "在"), "我" to listOf("想", "是", "的", "在"),
        "你在" to listOf("干嘛", "哪儿", "哪里"), "加油" to listOf("啊", "吧", "呀"),
        "好的" to listOf("谢谢", "收到", "明白"), "早上" to listOf("好", "见", "起来")
    )

    private fun showFollowingWords(word: String) {
        if (panel != 0 || scheme != 0 || directInput || englishMode || voiceActive ||
                word.isEmpty() || word.last() !in '\u3400'..'\u9fff') return
        val options = continuations.entries.firstOrNull { word.endsWith(it.key) }?.value ?: return
        followingWords = true
        composingLabel.text = "联想"
        showCandidates(options.map { PinyinComposer.Choice(it, 0) }, "")
        expand.visibility = View.GONE
    }

    private fun clearCandidates() {
        followingWords = false
        selectedNineReading = null
        pendingCandidateLayout = null
        accepted.clear()
        selections.clear()
        if (!::candidateRow.isInitialized) return
        collapseCandidates()
        updateShiftLabel()
        updateNineControls()
        activeQuery = null
        generation++
        enqueueDecode?.let { main.removeCallbacks(it) }
        enqueueDecode = null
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
        if (followingWords) clearCandidates()
        selections.clear()
        cancelInlineVoice()
        if (composing.isNotEmpty() && !englishMode) {
            composing = if (accepted.isNotEmpty()) accepted.removeLast().raw + composing else composing.dropLast(1)
            if (selectedNineReading?.let { !composing.startsWith(PinyinIndex.toDigits(it)) } == true)
                selectedNineReading = null
            if (composing.isEmpty()) clearCandidates() else refreshCandidates()
        } else {
            currentInputConnection?.let { connection ->
                if (!connection.getSelectedText(0).isNullOrEmpty()) connection.commitText("", 1)
                else if (!connection.deleteSurroundingTextInCodePoints(1, 0)) connection.deleteSurroundingText(1, 0)
            }
        }
    }

    private fun commitText(value: String) {
        currentInputConnection?.commitText(value, 1)
        composing = ""
        clearCandidates()
    }

    private fun handleEnter() {
        if (followingWords) clearCandidates()
        if (composing.isNotEmpty()) {
            if (scheme == 0 && !nineKey) {
                // Enter accepts the literal letters; only explicit candidate/space
                // selections may convert them to Chinese before the editor receives them.
                var remaining = composing
                val result = StringBuilder(prefix())
                while (remaining.isNotEmpty() && selections.pending) {
                    val part = selections.query(remaining)
                    val choice = immediateChoice(part) ?: PinyinComposer.Choice(part, part.length)
                    result.append(convert(choice.text))
                    result.append(selections.consume(choice.consumed))
                    remaining = remaining.drop(choice.consumed)
                }
                result.append(remaining)
                commitText(result.toString())
            } else handleSpace()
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
        }, { preview ->
            // Preview stays in the keyboard. Only one final result can enter
            // the active editor, so cancel never deletes text or leaves a draft.
            if (voiceActive && ticket == voiceSession && isInputViewShown &&
                currentInputEditorInfo?.packageName == targetPackage &&
                currentInputEditorInfo?.fieldId == targetField && !privateField()) {
                voiceStatus.text = preview
            }
        }, { text, error ->
            if (voiceActive && ticket == voiceSession) {
                voiceActive = false
                voiceBar.visibility = View.GONE
                voiceStatus.text = ""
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
        pruneClips()
        clearCandidates()
        renderKeyboard()
        if (scheme == 2) prepareWubi()
        startClipboardWatch()
        refreshImportedWords()
        // Voice results are scoped to the visible editor; no delayed insertion.
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        closeResize()
        if (::preview.isInitialized) preview.hide(true)
        endPress(false)
        stopClipboardWatch()
        cancelInlineVoice()
        stopDeleteRepeat()
        composing = ""
        ink?.clear(false)
        strokeCode = ""
        strokeSearch?.cancel(true)
        strokeGeneration++
        clearCandidates()
        super.onFinishInputView(finishingInput)
    }

    override fun onDestroy() {
        main.removeCallbacks(expireClipboard)
        endPress(false)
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

    private fun dp(value: Int): Int = (value * unit).roundToInt()
}
