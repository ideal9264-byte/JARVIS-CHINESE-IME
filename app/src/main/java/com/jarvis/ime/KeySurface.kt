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

// Platform TextView/Drawable rendering for key caps keeps paint and touch
// geometry in sync in Android's IME window. Insets are visual only.
internal class KeySurface(
    context: Context, private val unit: Float, private val gap: Float,
    private val special: Boolean, private val size: Float
) : TextView(context) {
    var accent = false
        set(value) { if (field != value) { field = value; updateStyle() } }
    var latin = false
        set(value) { if (field != value) { field = value; updateStyle() } }
    var side = 0
        set(value) { if (field != value) { field = value; updateStyle() } }
    var nineGroup = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var voiceWaveform = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var readingSelected = false
        set(value) { if (field != value) { field = value; invalidate() } }
    var railCell = 0
        set(value) { if (field != value) { field = value; updateStyle() } }
    // TextView may inherit the device's bold accessibility/theme setting;
    // paint visible key legends at a fixed normal weight while preserving the
    // platform TextView's semantic label and exact existing hit area.
    private val legend = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = if (android.os.Build.VERSION.SDK_INT >= 28)
            Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 400, false)
            else Typeface.create("sans-serif", Typeface.NORMAL)
        isFakeBoldText = false
        textAlign = Paint.Align.CENTER
        style = Paint.Style.FILL
    }

    init {
        gravity = android.view.Gravity.CENTER
        includeFontPadding = false
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        updateStyle()
    }

    private fun px(value: Float) = kotlin.math.round(value * unit).toInt()
    private fun updateStyle() {
        val extra = (width - px(48f)).coerceAtLeast(0)
        val left = px(gap) + if (side > 0) extra else 0
        val right = px(gap) + if (side < 0) extra else 0
        val vertical = px(4.5f)
        val top = if (railCell == 2 || railCell == 3) 0 else vertical
        val bottom = if (railCell == 1 || railCell == 2) 0 else vertical
        fun cap(color: Int): android.graphics.drawable.Drawable {
            fun rounded(fill: Int) = android.graphics.drawable.GradientDrawable().apply {
                val r = 6f * unit
                when (railCell) {
                    1 -> cornerRadii = floatArrayOf(r,r,r,r,0f,0f,0f,0f)
                    2 -> cornerRadius = 0f
                    3 -> cornerRadii = floatArrayOf(0f,0f,0f,0f,r,r,r,r)
                    else -> cornerRadius = r
                }
                setColor(fill)
            }
            val edge = if (special) 0xffa8aeb2.toInt() else 0xffc7cacf.toInt()
            // Keep cap bounds and touch targets fixed; the lower layer is a
            // subtle visual edge, not a second inset in the hit target.
            val solid = if (accent || color != 0xfffdfdfd.toInt()) rounded(color)
                else android.graphics.drawable.LayerDrawable(arrayOf(rounded(edge), rounded(color))).apply {
                    setLayerInset(1, 0, 0, 0, px(1.2f).coerceAtLeast(1))
                }
            return android.graphics.drawable.InsetDrawable(solid, left, top, right, bottom)
        }
        background = android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), cap(
                if (special) 0xffa0a6ac.toInt() else 0xffc5cbd5.toInt()))
            addState(intArrayOf(), cap(if (accent) BLUE else if (special) 0xffbbc1c5.toInt() else 0xfffdfdfd.toInt()))
        }
        setPadding(left, 0, right, 0)
        setTextColor(if (accent && !isPressed) Color.WHITE else INK)
        updateLabelSize()
    }

    private fun updateLabelSize() {
        val label = text?.toString().orEmpty()
        val isLetter = label.length == 1 && (label[0] in 'A'..'Z' || label[0] in 'a'..'z')
        val base = if (label.length == 1) size else min(15f, size * .72f)
        val value = if (label == "空格" && latin) base * .84f else base
        var fontPx = value * unit
        if (isLetter && width > 0 && height > 0) {
            val capHeight = (height - 2 * px(4.5f)).coerceAtLeast(1).toFloat()
            val capWidth = (width - 2 * px(gap)).coerceAtLeast(1).toFloat()
            // Older settings must not produce tiny letters on tall caps.
            // Cap by the actual key width (using the widest Latin letter) so
            // narrow and one-hand keyboard layouts still display every label.
            val emWidth = if (paint.textSize > 0f) paint.measureText("W") / paint.textSize else 1f
            val maxByWidth = capWidth * .92f / emWidth.coerceAtLeast(.5f)
            fontPx = maxOf(fontPx, capHeight * .52f).coerceAtMost(minOf(maxByWidth, capHeight * .94f))
        }
        if (kotlin.math.abs(textSize - fontPx) > .05f)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, fontPx)
    }

    override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
        super.onTextChanged(text, start, before, count)
        // TextView may call this before subclass properties initialize.
        if (unit > 0f) updateLabelSize()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (side != 0 && w != oldw) updateStyle()
        else if (w != oldw || h != oldh) updateLabelSize()
    }

    private fun drawLegend(canvas: Canvas, label: String, x: Float, y: Float, requestedPx: Float,
                           color: Int, availableWidth: Float) {
        legend.color = color
        legend.textSize = requestedPx.coerceAtLeast(1f)
        val measured = legend.measureText(label)
        if (measured > availableWidth && availableWidth > 0)
            legend.textSize *= availableWidth / measured
        val fm = legend.fontMetrics
        canvas.drawText(label, x, y - (fm.ascent + fm.descent) / 2f, legend)
    }

    override fun onDraw(canvas: Canvas) {
        val label = text?.toString().orEmpty()
        if (label.isEmpty()) return
        val left = maxOf(paddingLeft, px(gap))
        val right = maxOf(paddingRight, px(gap))
        val x = (left + width - right) / 2f
        val y = height / 2f
        val available = (width - left - right).coerceAtLeast(1) * .92f
        val color = if (readingSelected) BLUE else currentTextColor
        if (voiceWaveform && !latin && label == "空格") {
            legend.color = 0xff777b7f.toInt()
            for ((i, h) in listOf(5f, 10f, 15f, 10f, 5f).withIndex()) {
                val at = x + (i - 2) * 5f * unit
                canvas.drawRoundRect(at - unit, y - h * unit / 2,
                    at + unit, y + h * unit / 2, unit, unit, legend)
            }
        } else if (label == "中/英" || label == "英/中") {
            drawLegend(canvas, label.take(1), x - 4f * unit, y - 6f * unit,
                15f * unit, color, available)
            drawLegend(canvas, label.takeLast(1), x + 5f * unit, y + 6f * unit,
                12f * unit, MUTED, available)
        } else {
            val shown = if (nineGroup) label.substringAfter(' ') else label
            val font = if (nineGroup) 17.8f * unit else textSize
            drawLegend(canvas, shown, x, y, font, color, available)
            if (label == "，" || label == ",")
                drawLegend(canvas, if (label == "，") "。" else ".", x + 7f * unit,
                    y - 8f * unit, 8f * unit, MUTED, available)
        }
        if (railCell == 1 || railCell == 2) {
            legend.color = 0x17000000
            canvas.drawRect(left.toFloat(), height - unit, (width - right).toFloat(), height.toFloat(), legend)
        }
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
