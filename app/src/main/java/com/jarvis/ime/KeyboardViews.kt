package com.jarvis.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

internal const val SURFACE = 0xffe0e2e6.toInt()
internal const val ACCENT = 0xff4b81ff.toInt()
internal const val INK = 0xff17191b.toInt()
internal const val MUTED = 0xff737578.toInt()

// Draw all pictograms on the same 24-unit grid, including the toolbar. This
// avoids font-specific emoji colors, variation selectors and missing glyphs.
internal class Symbols {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
    }
    private val path = Path()
    fun draw(c: Canvas, name: String, cx: Float, cy: Float, size: Float, tint: Int) {
        val mark = c.save()
        c.translate(cx - size / 2, cy - size / 2)
        c.scale(size / 24, size / 24)
        pen.style = Paint.Style.STROKE
        pen.strokeWidth = 1.7f
        pen.color = tint
        fun line(x: Int, y: Int, x2: Int, y2: Int) =
            c.drawLine(x.toFloat(), y.toFloat(), x2.toFloat(), y2.toFloat(), pen)
        fun ring(x: Int, y: Int, r: Float) = c.drawCircle(x.toFloat(), y.toFloat(), r, pen)
        fun box(x: Int, y: Int, w: Int, h: Int, r: Float) =
            c.drawRoundRect(x.toFloat(), y.toFloat(), (x+w).toFloat(), (y+h).toFloat(), r, r, pen)
        fun stroke(vararg points: Int) {
            path.rewind()
            path.moveTo(points[0].toFloat(), points[1].toFloat())
            for (i in 2 until points.size step 2) path.lineTo(points[i].toFloat(), points[i+1].toFloat())
            c.drawPath(path, pen)
        }
        fun word(value: String, x: Float, y: Float, font: Float) {
            pen.style = Paint.Style.FILL
            pen.textSize = font
            pen.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            c.drawText(value, x, y - (pen.ascent()+pen.descent())*.5f, pen)
            pen.style = Paint.Style.STROKE
        }
        fun dot(x: Int,y: Int) {
            pen.style = Paint.Style.FILL
            ring(x,y,1.25f)
            pen.style = Paint.Style.STROKE
        }
        when (name) {
            "菜单" -> {
                box(3,3,7,7,2.7f); box(14,3,7,7,3.5f)
                box(3,14,7,7,3.5f); box(14,14,7,7,2.7f)
            }
            "语音输入" -> {
                box(8,2,8,13,4f)
                c.drawArc(4f,3f,20f,19f,0f,180f,false,pen)
                line(12,19,12,22)
            }
            "表情" -> {
                ring(12,12,10f); dot(9,10); dot(15,10)
                c.drawArc(7f,7f,17f,17f,25f,130f,false,pen)
            }
            "剪贴板" -> {
                ring(6,18,3.5f); ring(18,18,3.5f)
                line(8,15,19,3); line(16,15,5,3)
            }
            "手写找字", "手写键盘" -> {
                c.rotate(-32f,12f,12f)
                path.rewind()
                path.moveTo(8f,20f); path.lineTo(5f,13f)
                path.quadTo(4f,9f,8f,11f); path.lineTo(8f,4f)
                path.cubicTo(8f,1f,12f,1f,12f,4f); path.lineTo(12f,10f)
                path.lineTo(18f,11f); path.quadTo(21f,12f,19f,16f)
                path.lineTo(17f,21f); path.lineTo(9f,21f); path.close()
                c.drawPath(path,pen)
                stroke(15,7,19,4,23,6)
            }
            "常用语" -> {
                path.rewind(); path.moveTo(6f,19f)
                path.quadTo(3f,19f,3f,15f); path.lineTo(3f,7f)
                path.quadTo(3f,3f,7f,3f); path.lineTo(17f,3f)
                path.quadTo(21f,3f,21f,7f); path.lineTo(21f,15f)
                path.quadTo(21f,19f,17f,19f); path.lineTo(13f,19f)
                path.lineTo(9f,22f); path.lineTo(9f,19f); path.close()
                c.drawPath(path,pen)
                pen.style = Paint.Style.FILL
                stroke(13,5,8,12,12,12,11,17,16,9,12,9,13,5)
            }
            "翻译" -> {
                word("文",7f,7f,11.5f); word("A",17f,17f,12f)
                stroke(16,4,19,4,21,6,21,8); stroke(8,20,5,20,3,18,3,16)
            }
            "收起" -> stroke(5,9,12,16,19,9)
            "返回" -> stroke(15,5,8,12,15,19)
            "用户设置" -> {
                ring(10,7,3.6f); box(2,14,16,6,3f)
                line(17,7,21,7); line(17,11,20,11)
            }
            "键盘选择", "英文26键" -> {
                box(2,4,20,16,4f); line(9,16,15,16)
                for (y in 8..12 step 4) for (x in 7..17 step 5) dot(x,y)
            }
            "智能整理" -> {
                path.rewind(); path.moveTo(6f,21f); path.quadTo(7f,5f,22f,3f)
                path.lineTo(19f,10f); path.lineTo(15f,11f); path.lineTo(18f,12f)
                path.quadTo(14f,17f,8f,16f); c.drawPath(path,pen)
                line(4,3,4,7); line(2,5,6,5)
            }
            "定制工具栏" -> {
                stroke(5,4,11,6,16,4,17,10,21,14,15,16,13,21,9,16,3,15,6,10,5,4)
                line(21,2,21,6); line(19,4,23,4)
            }
            "繁体输入" -> word("繁",12f,12f,19f)
            "简" -> word("简",12f,12f,19f)
            "拼音9键", "拼音26键", "双拼键盘", "五笔键盘" -> {
                box(2,4,19,16,4f)
                val cap = when (name) {
                    "拼音9键" -> "9"
                    "拼音26键" -> "26"
                    "双拼键盘" -> "双"
                    else -> "五"
                }
                word(cap,11.5f,12f,if (cap.length > 1) 11f else 13f)
            }
            "笔画键盘" -> { box(2,4,19,16,4f); stroke(8,9,13,9,9,15,16,15) }
            "超级联想" -> {
                stroke(10,2,12,9,19,11,12,14,10,21,8,14,1,11,8,9,10,2)
                line(19,2,19,7); line(17,4,22,4); dot(20,18)
            }
            "键盘调节" -> {
                stroke(3,9,3,4,8,4); stroke(16,4,21,4,21,9)
                stroke(3,15,3,20,8,20); stroke(16,20,21,20,21,15)
                line(8,12,16,12); line(12,8,12,16)
            }
            "单手模式" -> { box(5,2,14,20,3f); line(10,18,14,18) }
            "说完即发" -> { stroke(2,10,22,3,15,22,11,14,2,10); line(11,14,21,4) }
            "更多设置" -> {
                ring(12,12,3.4f); ring(12,12,8f)
                repeat(8) { line(12,2,12,4); c.rotate(45f,12f,12f) }
            }
            "帮助与反馈" -> { ring(12,12,10f); word("?",12f,12f,16f) }
            "列表" -> for (y in 6..18 step 6) { dot(4,y); line(9,y,21,y) }
            "添加" -> { line(12,4,12,20); line(4,12,20,12) }
            "地球" -> {
                ring(12,12,10f); c.drawOval(7f,2f,17f,22f,pen)
                line(2,12,22,12); line(4,7,20,7); line(4,17,20,17)
            }
            "⌫" -> {
                stroke(2,12,8,5,22,5,22,19,8,19,2,12)
                line(12,9,17,15); line(12,15,17,9)
            }
            "⬆","⇧" -> {
                if (name == "⬆") pen.style = Paint.Style.FILL
                stroke(3,13,12,4,21,13,16,13,16,20,8,20,8,13,3,13)
            }
            "空格" -> {
                pen.strokeWidth = 2.1f
                line(2,11,2,14); line(7,8,7,16); line(12,5,12,19)
                line(17,7,17,15); line(22,10,22,13)
            }
            "中/英","英/中" -> {
                word(name.take(1),6.6f,7.4f,12f)
                pen.color = Color.rgb(166,168,170)
                word(name.takeLast(1),17.6f,17.3f,10f)
                pen.strokeWidth = 1.2f
                stroke(15,6,19,6,21,8,21,10); stroke(9,19,5,19,3,17,3,15)
            }
            "，", "," -> {
                pen.strokeWidth = .95f
                if (name == "，") ring(12,5,1.6f) else dot(12,5)
                word(",",12f,14f,18.5f)
            }
        }
        c.restoreToCount(mark)
    }
}

internal class IconButton(context: Context, var icon: String, private val diameter: Int = 32,
                          private val glyph: Int = 18, private val tone: Int = MUTED,
                          private val fill: Int = 0xfff8f8f9.toInt()) : TextView(context) {
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val symbols = Symbols()
    init {
        contentDescription = icon
        setWillNotDraw(false)
    }
    override fun onDraw(canvas: Canvas) {
        val x = width*.5f
        val y = height*.5f
        if (diameter > 0) {
            paint.color = if (isPressed) 0xffc9cdd3.toInt() else fill
            canvas.drawCircle(x,y,min(min(x,y),diameter*d*.5f),paint)
        }
        symbols.draw(canvas,icon,x,y,glyph*d,tone)
    }
}

/** Touch targets meet edge-to-edge. Only the painted caps are inset. */
internal class Keycap(context: Context, private val gap: Int, private val special: Boolean,
                      private val alphabet: Boolean, private val accent: Boolean) : TextView(context) {
    private val d = resources.displayMetrics.density
    private val paintCap = Paint(Paint.ANTI_ALIAS_FLAG)
    private val symbols = Symbols()
    init { includeFontPadding = false }
    override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
    override fun onDraw(canvas: Canvas) {
        val x = width*.5f
        val y = height*.5f
        val h = if (alphabet) 4.35f*d else 3.5f*d
        val g = (gap+.25f)*d
        val r = min(6.2f*d,x*.46f)
        paintCap.color = 0xffa8aaaf.toInt()
        canvas.drawRoundRect(g,h+d,width-g,height-h+d,r,r,paintCap)
        paintCap.color = when {
            isPressed -> 0xffcbd0d6.toInt()
            accent -> ACCENT
            special -> 0xffbdc2c7.toInt()
            else -> 0xfffefefe.toInt()
        }
        canvas.drawRoundRect(g,h,width-g,height-h,r,r,paintCap)
        val label = text.toString()
        val size = when (label) {
            "⌫" -> 22f
            "⇧", "⬆" -> 20f
            "空格" -> 22f
            "中/英", "英/中" -> 27f
            "，", "," -> if (alphabet) 24f else 0f
            else -> 0f
        }
        if (size == 0f) super.onDraw(canvas)
        else symbols.draw(canvas,label,x,y,size*d,if (label=="空格") MUTED else Color.BLACK)
    }
}

/** One window, one transient bubble. A tap never allocates a popup window. */
internal class KeyboardSurface(ctx: Context) : LinearLayout(ctx) {
    private val d = resources.displayMetrics.density
    private val bubble = Paint(Paint.ANTI_ALIAS_FLAG)
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK; textSize = 31f*d; textAlign = Paint.Align.CENTER
    }
    private val hit = Rect()
    private val shape = Path()
    private var letter = ""
    private var origin = 0f
    private var topEdge = 0f
    private val clear = Runnable { letter = ""; invalidate() }
    fun preview(key: TextView) {
        if (key.width == 0 || key.height == 0) return
        removeCallbacks(clear)
        letter = key.text.toString()
        key.getDrawingRect(hit)
        offsetDescendantRectToMyCoords(key,hit)
        val mid = hit.exactCenterX()
        val cap = min(28f*d,width*.12f)
        origin = mid.coerceIn(cap + 2*d,width-cap-2*d)
        val top = hit.top + 5f*d
        topEdge = (top - 56f*d).coerceAtLeast(d)
        val left = origin-cap
        val right = origin+cap
        val l = hit.left + 2.25f*d
        val r = hit.right - 2.25f*d
        val floor = hit.bottom-4*d
        val curve = 10*d
        shape.rewind()
        with(shape) {
            moveTo(left+curve,topEdge)
            lineTo(right-curve,topEdge); quadTo(right,topEdge,right,topEdge+curve)
            lineTo(right,top-17*d); cubicTo(right,top-7*d,r,top-6*d,r,top+4*d)
            lineTo(r,floor-6*d); quadTo(r,floor,r-6*d,floor)
            lineTo(l+6*d,floor); quadTo(l,floor,l,floor-6*d)
            lineTo(l,top+4*d); cubicTo(l,top-6*d,left,top-7*d,left,top-17*d)
            lineTo(left,topEdge+curve); quadTo(left,topEdge,left+curve,topEdge)
            close()
        }
        invalidate()
    }
    fun dismiss(immediate: Boolean = true) {
        if (letter.isEmpty()) return
        removeCallbacks(clear)
        if (immediate) clear.run() else postDelayed(clear,65)
    }
    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (letter.isEmpty()) return
        bubble.style = Paint.Style.STROKE; bubble.strokeWidth = 1.5f*d
        bubble.color = 0x239499a0
        canvas.drawPath(shape,bubble)
        bubble.style = Paint.Style.FILL; bubble.color = Color.WHITE
        canvas.drawPath(shape,bubble)
        canvas.drawText(letter,origin,topEdge+24*d-(label.ascent()+label.descent())/2,label)
    }
    override fun onDetachedFromWindow() { dismiss(); super.onDetachedFromWindow() }
}
