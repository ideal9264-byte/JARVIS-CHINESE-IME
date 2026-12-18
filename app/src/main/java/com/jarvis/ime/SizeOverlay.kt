package com.jarvis.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import kotlin.math.roundToInt

/** All changes stay in a draft until Confirm. Raw coordinates keep the handles
 * under the finger even while Android resizes the IME window. */
internal class SizeOverlay(
    context: Context,
    initial: Geometry,
    private val preview: (Geometry) -> Unit,
    private val confirm: (Geometry) -> Unit
) : FrameLayout(context) {
    data class Geometry(val row: Int = 49, val width: Int = 100, val hand: Int = 0, val lift: Int = 0)
    private val d = resources.displayMetrics.density
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private var draft = initial
    private var start = initial
    private var x0 = 0f
    private var y0 = 0f
    private val move = button("移动")
    private val reset = button("重置")
    private val done = button("确认")

    private fun button(title: String) = TextView(context).apply {
        gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        textSize = 12f
        setTextColor(Color.WHITE)
        typeface = Typeface.DEFAULT_BOLD
        text = title
        setPadding(0,0,0,(3*d).toInt())
        this@SizeOverlay.addView(this, LayoutParams((68*d).toInt(),(78*d).toInt(),Gravity.CENTER))
    }
    private fun show(geometry: Geometry) {
        if (geometry == draft) return
        draft = geometry
        preview(geometry)
        invalidate()
    }
    init {
        setBackgroundColor(0xb3000000.toInt())
        isClickable = true
        reset.setOnClickListener { show(Geometry()) }
        done.setOnClickListener { confirm(draft) }
        move.contentDescription = "拖动调整位置"
        move.setOnTouchListener(drag("移动"))
        fun handle(name: String, gravity: Int, horizontal: Boolean) {
            val grip = View(context).apply {
                contentDescription = name
                setOnTouchListener(drag(name))
            }
            val size = (36*d).toInt()
            addView(grip, LayoutParams(if (horizontal) -1 else size, if (horizontal) size else -1, gravity))
        }
        handle("键盘高度",Gravity.TOP,true)
        handle("底部间距",Gravity.BOTTOM,true)
        handle("左边缘",Gravity.START,false)
        handle("右边缘",Gravity.END,false)
    }
    private fun drag(name: String) = OnTouchListener { _, event ->
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                start = draft
                x0 = event.rawX; y0 = event.rawY
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX-x0
                val dy = (event.rawY-y0)/d
                when(name) {
                    "键盘高度" -> show(start.copy(row = (start.row-dy/4f).roundToInt().coerceIn(36,72)))
                    "底部间距" -> show(start.copy(lift = (start.lift-dy).roundToInt().coerceIn(0,85)))
                    "移动" -> {
                        val side = when {
                            dx < -30*d -> 1
                            dx > 30*d -> 2
                            else -> start.hand
                        }
                        show(start.copy(hand = side, lift = (start.lift-dy).roundToInt().coerceIn(0,85)))
                    }
                    else -> {
                        val delta = (dx*160/width.coerceAtLeast(1)).roundToInt()
                        val percent = start.width + if (name == "左边缘") -delta else delta
                        show(start.copy(width = percent.coerceIn(65,100), hand = 0))
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> show(start)
        }
        true
    }
    override fun onSizeChanged(w:Int, h:Int, oldw:Int, oldh:Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        reset.translationX = -w*.247f
        done.translationX = w*.247f
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = width*.5f
        val cy = height*.5f-8*d
        pen.strokeCap = Paint.Cap.ROUND
        pen.color = 0x91ffffff.toInt()
        pen.strokeWidth = d
        for (i in -1..1) {
            val p = (13+i*3.3f)*d
            for (x in floatArrayOf(p,width-p)) canvas.drawLine(x,cy-11*d,x,cy+11*d,pen)
            for (y in floatArrayOf(p,height-p)) canvas.drawLine(half-11*d,y,half+11*d,y,pen)
        }
        pen.color = 0x35ffffff
        pen.style = Paint.Style.FILL
        canvas.drawCircle(half,cy,24*d,pen)
        pen.color = Color.WHITE
        canvas.drawCircle(half,cy,3.5f*d,pen)
        repeat(4) {
            val head = android.graphics.Path()
            head.moveTo(half-3.6f*d,cy-10*d); head.lineTo(half+3.6f*d,cy-10*d)
            head.lineTo(half,cy-14*d); head.close()
            canvas.drawPath(head,pen)
            canvas.rotate(90f,half,cy)
        }
        pen.strokeWidth = 3*d
        pen.style = Paint.Style.STROKE
        val left = width*.253f
        val right = width*.747f
        canvas.drawArc(left-12*d,cy-12*d,left+12*d,cy+12*d,213f,300f,false,pen)
        canvas.drawLine(left-11*d,cy-12*d,left-11*d,cy-5*d,pen)
        canvas.drawLine(left-11*d,cy-5*d,left-4*d,cy-5*d,pen)
        canvas.drawLine(right-11*d,cy,right-3*d,cy+8*d,pen)
        canvas.drawLine(right-3*d,cy+8*d,right+12*d,cy-7*d,pen)
    }
}
