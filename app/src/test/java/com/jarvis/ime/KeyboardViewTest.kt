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
@Config(sdk = [34], manifest = Config.NONE)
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
}
