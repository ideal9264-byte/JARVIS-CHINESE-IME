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
        val limit = System.nanoTime() + 4_000_000_000L
        while (text() != "你好我 " && System.nanoTime() < limit) {
            Thread.sleep(5)
            shadowOf(Looper.getMainLooper()).idle()
        }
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
            Thread.sleep(8)
            shadowOf(Looper.getMainLooper()).idle()
            if (condition()) return
        } while (System.nanoTime() < until)
        fail("No matching UI result before timeout")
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
        assertEquals("ni'hao", key("ni'hao").text.toString())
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
        trace(true); trace(false); tap("⌫"); trace(false)
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "十" } }
        tap("十")
        assertEquals("十", text())
        trace(true); tap("重输"); tap("←")
        tap("N"); tap("I"); tap("空格")
        awaitUi { text() == "十你" }
    }

    @Test fun prefixSelectionLeavesOnlyTheRemainingPinyin() {
        for (letter in "NIHAO") tap(letter.toString())
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "你" } }
        tap("你")
        assertEquals("", text())
        assertEquals("你hao", key("你hao").text.toString())
        tap("空格")
        awaitUi { text() == "你好" }
    }

    private fun typeLetters(sequence: String) {
        for (letter in sequence) tap(letter.uppercase())
    }

    @Test fun chooseChineseOnlyAfterPreeditWithFlexibleBackspace() {
        typeLetters("wodege")
        assertEquals("", text())
        assertEquals("wo'de'ge", key("wo'de'ge").text.toString())
        awaitUi { visible().filterIsInstance<TextView>().any { it.text.toString() == "我的" } }
        tap("我的")
        assertEquals("", text())
        assertEquals("我的ge", key("我的ge").text.toString())
        tap("⌫")
        assertEquals("wo'de'ge", key("wo'de'ge").text.toString())
        tap("空格")
        awaitUi { text() == "我的哥" }
    }

    @Test fun fullPinyinAndInitialsStayLocalUntilAccepted() {
        for ((raw, expected) in listOf("zheshi" to "这是", "sha" to "啥", "srf" to "输入法",
                "donglema" to "懂了吗", "ok" to "OK", "shawanyi" to "啥玩意")) {
            val before = text()
            typeLetters(raw)
            assertEquals(before, text())
            tap("空格")
            awaitUi { text() == before + expected }
        }
    }

    @Test fun confirmKeepsTheSpellingAndSpaceAcceptsTheCandidate() {
        typeLetters("ok")
        tap("确定")
        assertEquals("ok", text())
        typeLetters("sha")
        tap("⌫")
        assertEquals("sh", key("sh").text.toString())
        tap("啥")
        assertEquals("ok啥", text())
        assertTrue(visible().any { it.contentDescription == "菜单" })
    }

    @Test fun groupedPinyinHandlesInitialsAndManualBoundaries() {
        assertEquals("s'r'f", PinyinDisplay.format("srf"))
        assertEquals("sha'wan'yi", PinyinDisplay.format("shawanyi"))
        assertEquals("xi'an", PinyinDisplay.format("xi'an"))
        assertEquals("xi'", PinyinDisplay.format("xi'"))
        assertEquals("zhe'shi'sha", PinyinDisplay.format("zheshisha"))
        assertEquals("zhong'guo", PinyinDisplay.format("zhongguo"))
        assertEquals("dong'le'ma", PinyinDisplay.format("donglema"))
        assertEquals("ok", PinyinDisplay.format("ok"))
    }

    private fun control(name: String) {
        val button = visible().first { it.contentDescription == name && it.isClickable }
        assertTrue(button.performClick())
        measureAgain()
    }

    private fun measureAgain() {
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        root.layout(0, 0, root.measuredWidth, root.measuredHeight)
    }

    @Test fun stableKeyboardHeightAcrossMenusAndHandwriting() {
        val initial = root.measuredHeight
        control("菜单")
        assertEquals(initial, root.measuredHeight)
        control("下一页")
        assertEquals(initial, root.measuredHeight)
        control("键盘调节")
        assertEquals(initial, root.measuredHeight)
        tap("重置"); tap("确认")
        measureAgain()
        assertEquals(initial, root.measuredHeight)
        control("手写找字")
        assertEquals(initial, root.measuredHeight)
        tap("←")
        control("常用语")
        assertEquals(initial, root.measuredHeight)
        tap("剪贴板")
        measureAgain()
        assertEquals(initial, root.measuredHeight)
        control("返回")
        assertEquals(initial, root.measuredHeight)
        assertEquals("", text())
    }

    @Test fun layoutPickerChangesNineKeyAndBackWithoutStaleLatinText() {
        control("键盘选择")
        control("拼音9键")
        tap("6 MNO"); tap("4 GHI")
        tap("空格")
        awaitUi { text() == "你" }
        control("键盘选择")
        control("拼音26键")
        typeLetters("hao")
        tap("空格")
        awaitUi { text() == "你好" }
    }
}
