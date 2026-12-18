package com.jarvis.ime

import android.content.Context
import android.graphics.*
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import kotlin.math.min

internal const val BOARD = 0xffdfe1e5.toInt()
internal const val BLUE = 0xff5083fa.toInt()
private const val INK = 0xff08090b.toInt()
private const val MUTED = 0xff78797b.toInt()

// Each cell owns the space right up to its neighbours. Only the painted cap
// is inset. Keep the semantic text for switch access and TalkBack.
internal class KeySurface(context: Context, private val unit: Float, private val gap: Float,
                          private val special: Boolean, private val size: Float) : TextView(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    init {
        // Key caps are rendered by onDraw, not by the TextView theme.
        setBackgroundColor(Color.TRANSPARENT)
        setWillNotDraw(false)
    }
    var accent = false
    var latin = false
    var side = 0
    private val path = Path()
    private val bounds = Rect()
    private fun label(c: Canvas, value: String, x: Float, y: Float, s: Float, color: Int = INK) {
        brush.style = Paint.Style.FILL
        brush.color = color
        brush.textSize = s
        if (value.length > 1 && brush.measureText(value) > width / unit - 2 * gap - 2)
            brush.textSize *= (width / unit - 2 * gap - 2).coerceAtLeast(4f) / brush.measureText(value)
        brush.getTextBounds(value, 0, value.length, bounds)
        c.drawText(value, x, y - bounds.exactCenterY(), brush)
    }
    override fun onDraw(canvas: Canvas) {
        val w = width / unit
        val h = height / unit
        val edge = min(4.5f, h * .10f)
        val extra = maxOf(0f, w - 48f)
        val l = gap + if (side > 0) extra else 0f
        val r = w - gap - if (side < 0) extra else 0f
        val value = text.toString()
        canvas.save()
        canvas.scale(unit, unit)
        brush.style = Paint.Style.FILL
        brush.color = 0xff9b9da0.toInt()
        canvas.drawRoundRect(l, edge + .9f, r, h - edge + .9f, 6f, 6f, brush)
        brush.color = when {
            isPressed -> if (special) 0xffa0a6ac.toInt() else 0xffc5cbd5.toInt()
            accent -> BLUE
            special -> 0xffbbc1c5.toInt()
            else -> 0xfffdfdfd.toInt()
        }
        canvas.drawRoundRect(l, edge, r, h - edge, 6f, 6f, brush)
        canvas.translate((l + r) / 2, h / 2)
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 1.55f
        brush.color = if (accent) Color.WHITE else INK
        val fit = min(1f, (r - l) / 30f)
        when (value) {
            "⇧", "⬆" -> {
                path.rewind()
                path.moveTo(-7.1f, 1f); path.lineTo(0f, -6.4f); path.lineTo(7.1f, 1f)
                path.lineTo(3.2f, 1f); path.lineTo(3.2f, 5.7f); path.lineTo(-3.2f, 5.7f)
                path.lineTo(-3.2f, 1f); path.close()
                if (value == "⬆") brush.style = Paint.Style.FILL
                canvas.drawPath(path, brush)
            }
            "⌫" -> {
                canvas.scale(fit, fit)
                path.rewind()
                path.moveTo(-9.5f, 0f); path.lineTo(-4f, -6.5f); path.lineTo(7.7f, -6.5f)
                path.quadTo(9f, -6.5f, 9f, -5.2f); path.lineTo(9f, 5.2f)
                path.quadTo(9f, 6.5f, 7.7f, 6.5f); path.lineTo(-4f, 6.5f); path.close()
                canvas.drawPath(path, brush)
                canvas.drawLine(-.8f, -2.1f, 3.5f, 2.1f, brush)
                canvas.drawLine(-.8f, 2.1f, 3.5f, -2.1f, brush)
            }
            "中/英", "英/中" -> {
                canvas.scale(fit, fit)
                val cn = value.startsWith("中")
                val gray = 0xffaaabad.toInt()
                label(canvas, "中", -6.2f, -4.1f, if (cn) 14f else 11f, if (cn) INK else gray)
                label(canvas, "英", 5.6f, 7.2f, if (cn) 11f else 14f, if (cn) gray else INK)
                brush.style = Paint.Style.STROKE
                brush.strokeWidth = 1.35f
                brush.color = gray
                repeat(2) {
                    path.rewind(); path.moveTo(3f, -5f); path.lineTo(6f, -5f)
                    path.quadTo(8f, -5f, 8f, -2f); path.lineTo(8f, -1.2f)
                    canvas.drawPath(path, brush)
                    canvas.rotate(180f)
                }
            }
            "空格" -> {
                if (latin) label(canvas, "space", 0f, 0f, 14f, MUTED)
                else {
                    brush.color = 0xff737477.toInt()
                    brush.strokeWidth = 2f
                    for (i in -2..2) {
                        val len = when(i) { 0 -> 6.2f; -1, 1 -> 3.3f; else -> 1.6f }
                        canvas.drawLine(i * 4.6f, -len, i * 4.6f, len, brush)
                    }
                }
            }
            "，", "," -> {
                brush.strokeWidth = .85f
                brush.color = 0xff555658.toInt()
                if (value == "，") canvas.drawCircle(0f, -8.2f, 1.65f, brush)
                else label(canvas, ".", 0f, -8f, 14f, MUTED)
                label(canvas, ",", 0f, 6.3f, 24f)
            }
            "←" -> {
                canvas.drawLine(-7f, 0f, 8f, 0f, brush)
                canvas.drawLine(-7f, 0f, -3f, 4f, brush)
                canvas.drawLine(-7f, 0f, -3f, -4f, brush)
            }
            else -> {
                val letter = value.length == 1 && value[0].isLetterOrDigit()
                label(canvas, value, 0f, if (letter && value[0].isLowerCase()) 1f else 0f,
                    when {
                        value == "123" -> 15.2f
                        value.length > 1 -> min(14.7f, size * .74f)
                        else -> size
                    }, if (accent) Color.WHITE else INK)
            }
        }
        canvas.restore()
    }
}

internal class KeyPreview(context: Context, private val u: Float) : View(context) {
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 31f; textAlign = Paint.Align.CENTER }
    private val pos = Rect()
    private val dismiss = Runnable { clearLetter() }
    private val outline = Path()
    private var letter: String? = null
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        // This decoration must not set the size of the wrap-content IME.
        // FrameLayout measures MATCH_PARENT on a second pass after the board.
        fun exactOrZero(spec: Int): Int =
            if (MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(spec) else 0
        setMeasuredDimension(exactOrZero(widthSpec), exactOrZero(heightSpec))
    }

    private fun clearLetter() {
        if (letter == null) return
        letter = null
        invalidate()
    }
    fun show(key: View, value: String) {
        removeCallbacks(dismiss)
        key.getDrawingRect(pos)
        (parent as ViewGroup).offsetDescendantRectToMyCoords(key, pos)
        letter = value
        invalidate()
    }
    fun hide(now: Boolean = false) {
        removeCallbacks(dismiss)
        if (now) clearLetter() else if (letter != null) postDelayed(dismiss, 55L)
    }
    override fun onDraw(c: Canvas) {
        val value = letter ?: return
        val left = (pos.centerX()/u).coerceIn(27f, maxOf(27f, width / u - 27f))
        val offset = pos.centerX() / u - left
        c.save()
        c.scale(u,u)
        c.translate(left, pos.top/u + 4f)
        outline.rewind()
        outline.moveTo(-25f,-44f); outline.quadTo(-25f,-53f,-16f,-53f)
        outline.lineTo(16f,-53f); outline.quadTo(25f,-53f,25f,-44f)
        outline.lineTo(25f,-19f); outline.cubicTo(25f,-10f,offset+13,-10f,offset+13,5f)
        outline.lineTo(offset-13,5f); outline.cubicTo(offset-13,-10f,-25f,-10f,-25f,-19f)
        outline.close()
        brush.color = 0x20000000; brush.strokeWidth = 1.5f; brush.style = Paint.Style.STROKE
        c.drawPath(outline,brush)
        brush.color = Color.WHITE; brush.style = Paint.Style.FILL
        c.drawPath(outline,brush)
        brush.color = INK
        c.drawText(value,0f,-18f,brush)
        c.restore()
    }
}
