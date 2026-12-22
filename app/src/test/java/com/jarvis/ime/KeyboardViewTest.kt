package com.jarvis.ime

import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

// Actual Android IME view hierarchy and editable connection, under a paused
// Robolectric main looper. These tests check behavior, not device frame times.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class KeyboardViewTest {
    private val controller = Robolectric.buildService(JarvisImeService::class.java)
    private lateinit var service: JarvisImeService
    private lateinit var root: View
    private lateinit var editor: BaseInputConnection

    @Before fun setup() {
        service = controller.create().get()
        root = service.onCreateInputView()
        focus(InputType.TYPE_CLASS_TEXT)
    }

    private fun focus(type: Int) {
        editor = BaseInputConnection(root, true)
        val info = EditorInfo().apply { inputType = type }
        service.onCreateInputMethodInterface().startInput(editor, info)
        service.onStartInputView(info, false)
        layoutKeyboard()
    }

    private fun layoutKeyboard() {
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    @After fun tearDown() {
        if (::root.isInitialized) service.onFinishInputView(true)
        if (::service.isInitialized) controller.destroy()
    }

    private fun visible(view: View = root): Sequence<View> = sequence {
        if (view.visibility != View.VISIBLE) return@sequence
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(visible(view.getChildAt(i)))
    }
    private fun key(label: String): TextView = visible().filterIsInstance<TextView>()
        .first { it.text.toString() == label }
    private fun tap(label: String) { assertTrue(key(label).performClick()) }
    private fun touch(view: View, action: Int) {
        val now = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(now, now, action, 1f, 1f, 0)
        try { assertTrue(view.dispatchTouchEvent(event)) } finally { event.recycle() }
    }
    private fun text() = editor.editable.toString()

    @Test fun toolbarCanBeReorderedAndSavedWithoutPlaceholderActions() {
        val prefs = service.getSharedPreferences("ime_preferences", android.content.Context.MODE_PRIVATE)
        tool("菜单")
        tool("定制工具栏")
        tool("调整 表情 的顺序")
        tool("工具栏前移")
        var order = prefs.getString("toolbar", "")!!.split("|")
        assertEquals(listOf("表情", "语音输入"), order.take(2))
        assertFalse("翻译" in order)
        tool("工具栏后移")
        order = prefs.getString("toolbar", "")!!.split("|")
        assertEquals(listOf("语音输入", "表情"), order.take(2))
        assertFalse(visible().any { it.contentDescription == "调整 翻译 的顺序" })
    }

    @Test fun repeatedLanguageAndSymbolSwitchesReuseKeys() {
        val q = key("Q")
        val row = q.parent
        assertTrue(root.height > q.height * 4)
        assertTrue(q.height > 0)
        repeat(100) {
            tap("中/英")
            assertSame(q, key("q"))
            tap("⇧")
            assertSame(q, key("Q"))
            tap("英/中")
            tap("123")
            assertSame(row, q.parent)
            tap("←")
            assertSame(q, key("Q"))
        }
        assertEquals("", text())
    }

    @Test fun pressPreviewDoesNotRequestKeyboardLayout() {
        val q = key("Q")
        assertFalse(root.isLayoutRequested)
        touch(q, MotionEvent.ACTION_DOWN)
        assertFalse(root.isLayoutRequested)
        touch(q, MotionEvent.ACTION_CANCEL)
        assertFalse(root.isLayoutRequested)
        assertEquals("", text())
    }

    @Test fun expandedCandidatesShareTheResizedKeyArea() {
        // Resize through the same setting restored on the next keyboard creation.
        service.getSharedPreferences("ime_preferences", 0).edit().putInt("height", 65).commit()
        root = service.onCreateInputView()
        focus(InputType.TYPE_CLASS_TEXT)
        val height = root.height
        val keysHeight = key("Q").height * 4
        type("nihao")
        awaitUi {
            visible().any { it.contentDescription == "展开候选" } &&
                visible().filterIsInstance<TextView>().any { it.text.toString() == "你好" }
        }
        tool("展开候选")
        layoutKeyboard()
        val grid = visible().filterIsInstance<android.widget.GridView>().single()
        assertEquals(height, root.height)
        assertEquals(keysHeight, grid.height)
        tool("收起候选")
        layoutKeyboard()
        assertEquals(height, root.height)
        assertEquals(keysHeight, key("Q").height * 4)
    }

    @Test fun fullPinyinCommitsThisPhraseWithoutAnIdleSuggestionBar() {
        assertFalse(visible().any { it.contentDescription == "展开候选" })
        type("zheshisha")
        awaitUi { visible().any { it is TextView && it.text.toString() == "这是啥" } }
        tap("这是啥")
        assertEquals("这是啥", text())
        assertFalse(visible().any { it.contentDescription == "展开候选" })
    }

    @Test fun reversedFingerLiftDoesNotTransposeOrDuplicateLetters() {
        tap("中/英")
        val a = key("a")
        val b = key("b")
        touch(a, MotionEvent.ACTION_DOWN)
        touch(b, MotionEvent.ACTION_DOWN)
        touch(b, MotionEvent.ACTION_UP)
        touch(a, MotionEvent.ACTION_UP)
        touch(b, MotionEvent.ACTION_DOWN)
        touch(b, MotionEvent.ACTION_CANCEL)
        assertEquals("ab", text())
        tap("⇧")
        tap("C")
        tap("d")
        assertEquals("abCd", text())
    }

    @Test fun multipleSpacesBeforeCallbacksAreAppliedInOrder() {
        for (letter in "NI HAO WO  ") tap(if (letter == ' ') "空格" else letter.toString())
        awaitUi { text() == "你好我 " }
        assertEquals("你好我 ", text())
    }

    @Test fun switchingEditorCancelsPendingTextAndShowsCorrectPad() {
        tap("N"); tap("I"); tap("空格")
        focus(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        tap("1"); tap("2"); tap("3")
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("123", text())
        focus(InputType.TYPE_CLASS_PHONE)
        tap("+"); tap("8"); tap("6"); tap("#")
        assertEquals("+86#", text())
        focus(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        tap("a"); tap(",")
        assertEquals("a,", text())
    }

    private fun awaitUi(condition: () -> Boolean) {
        val until = System.nanoTime() + 6_000_000_000L
        do {
            // Run delayed Android callbacks on the virtual clock, then yield
            // real time for the dictionary executor to return its results.
            shadowOf(Looper.getMainLooper()).idleFor(8, TimeUnit.MILLISECONDS)
            if (root.isLayoutRequested) layoutKeyboard()
            if (condition()) return
            Thread.sleep(8)
            if (condition()) return
        } while (System.nanoTime() < until)
        fail("No matching UI result before timeout")
    }

    @Test fun recycledCandidateUsesFreshWidthBeforeItCanBeSelected() {
        type("wodege")
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "我的" } }
        val prefixWidth = key("我的").width
        tap("我的")
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "哥" } }
        val finalChoice = key("哥")
        assertTrue(finalChoice.width < prefixWidth)
        assertEquals(finalChoice.layoutParams.width, finalChoice.width)
        tap("哥")
        assertEquals("我的哥", text())
    }

    @Test fun enterInFullPinyinCommitsLiteralEnglishAndSpaceStillSelectsChinese() {
        type("what")
        tap("确定")
        assertEquals("what", text())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("what", text())
        type("nihao")
        tap("空格")
        awaitUi { text() == "what你好" }
    }

    @Test fun literalEnterPreservesEarlierExplicitSpaceBeforeDecoderCallback() {
        type("ni")
        tap("空格")
        type("what")
        tap("确定")
        assertEquals("你what", text())
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("你what", text())
    }

    @Test fun enterPreservesPreviouslySelectedChinesePrefix() {
        type("wodege")
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "我的" } }
        tap("我的")
        tap("确定")
        assertEquals("我的ge", text())
    }

    @Test fun splitPinyinAndOpenCandidatesWithoutLosingTheEditor() {
        tap("N"); tap("I"); tap("分词"); tap("H"); tap("A"); tap("O")
        assertEquals("", text())
        assertEquals("ni'hao", key("ni'hao").text.toString())
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "你好" } }
        visible().first { it.contentDescription == "展开候选" }.performClick()
        assertTrue(visible().any { it is android.widget.GridView })
        visible().first { it.contentDescription == "收起候选" }.performClick()
        tap("空格")
        awaitUi { text() == "你好" }
        assertTrue(visible().none { it is android.widget.GridView })
    }

    @Test fun delayedCandidateRefreshNeverCommitsAReboundCell() {
        tap("N"); tap("I")
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "你" } }
        val original = key("你")
        touch(original, MotionEvent.ACTION_DOWN)
        tap("H"); tap("A"); tap("O")
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "你好" } }
        touch(original, MotionEvent.ACTION_UP)
        assertEquals("", text())
        assertTrue(key("ni'hao").isEnabled)
        tap("你好")
        assertEquals("你好", text())
    }

    @Test fun penStrokesUndoClearAndReturnToLetters() {
        visible().first { it.contentDescription == "手写找字" }.performClick()
        val pad = visible().filterIsInstance<HandwritingPad>().first()
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
        fun trace(horizontal: Boolean) {
            val t = SystemClock.uptimeMillis()
            for (i in 0..1) {
                val x = pad.width * if (horizontal) .15f + i * .7f else .5f
                val y = pad.height * if (horizontal) .5f else .15f + i * .7f
                val event = MotionEvent.obtain(t, t + i * 90L, if (i == 0) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_UP, x, y, 0)
                try { pad.dispatchTouchEvent(event) } finally { event.recycle() }
            }
        }
        trace(true); trace(false); tap("撤销"); trace(false)
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "十" } }
        tap("十")
        assertEquals("十", text())
        trace(true); tap("清空"); tap("拼音")
        tap("N"); tap("I"); tap("空格")
        awaitUi { text() == "十你" }
    }

    @Test fun prefixSelectionLeavesOnlyTheRemainingPinyin() {
        for (letter in "NIHAO") tap(letter.toString())
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "你" } }
        tap("你")
        assertEquals("", text())
        assertTrue(key("你hao").isEnabled)
        tap("空格")
        awaitUi { text() == "你好" }
    }

    private fun tool(name: String) = visible().first { it.contentDescription == name }.performClick()
    private fun type(raw: String) { raw.uppercase().forEach { tap(it.toString()) } }

    @Test fun partialWordsStayEditableUntilFinalSelection() {
        type("wodege")
        assertEquals("", text())
        assertTrue(key("wo'de'ge").isEnabled)
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "我的" } }
        tap("我的")
        assertEquals("", text())
        assertTrue(key("我的ge").isEnabled)
        tap("⌫")
        assertTrue(key("wo'de'ge").isEnabled)
        assertFalse(visible().any { it is TextView && it.isEnabled && it.text.toString() == "我的" })
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "我的" } }
        tap("我的")
        assertTrue(key("我的ge").isEnabled)
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "哥" } }
        tap("哥")
        assertEquals("我的哥", text())
        assertTrue(key("换行").isEnabled)
    }

    @Test fun menuAndKeypadChangesKeepTheSameEditorHeight() {
        val target = root.height
        fun checkSize() {
            root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            assertEquals(target,root.measuredHeight)
        }
        tool("菜单"); checkSize()
        tool("下一页"); checkSize()
        tool("键盘调节"); checkSize()
        service.onFinishInputView(false)
        focus(InputType.TYPE_CLASS_TEXT)
        tool("菜单"); tool("键盘选择"); checkSize()
        tool("双拼键盘"); type("nihc"); tap("空格")
        awaitUi { text() == "你好" }
        tool("菜单"); tool("键盘选择"); tool("拼音9键"); checkSize()
        tap("6 MNO"); tap("4 GHI"); tap("空格")
        awaitUi { text() == "你好你" }
    }

    @Test fun nineKeyReadingRailRetypeAndReturnToLetters() {
        tool("菜单"); tool("键盘选择")
        assertTrue(visible().any { it.contentDescription == "拼音26键" && it.isSelected })
        tool("拼音9键")
        assertEquals(listOf("wo", "yo", "w", "x"), Readings.nineOptions("96"))
        tap("6 MNO"); tap("4 GHI")
        tool("拼音 mi")
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "米" } }
        assertEquals("", text())
        tap("重输")
        assertTrue(key("@#").isEnabled)
        assertEquals("", text())
        tap("6 MNO"); tap("4 GHI")
        tool("拼音 ni")
        awaitUi { visible().any { it is TextView && it.isEnabled && it.text.toString() == "你" } }
        tap("空格")
        awaitUi { text() == "你" }
        tap("空格")
        tool("菜单"); tool("键盘选择")
        assertTrue(visible().any { it.contentDescription == "拼音9键" && it.isSelected })
        tool("拼音26键")
        assertTrue(key("Q").isEnabled)
        assertEquals("你 ", text())
    }

    @Test fun segmentationPreservesExplicitBoundariesAndIncompleteFinals() {
        assertEquals("wo'de'ge", Readings.display("wodege"))
        assertEquals("zhe'cai's", Readings.display("zhecais"))
        assertEquals("gen'zhe'xue", Readings.display("genzhexue"))
        assertEquals("ni'hao", Readings.display("ni'hao"))
        assertEquals("xi'an", Readings.display("xi'an"))
        assertEquals("xian", Readings.display("xian"))
        assertEquals("nihao",Readings.doubleParts("nihc").joinToString(""))
    }
}
