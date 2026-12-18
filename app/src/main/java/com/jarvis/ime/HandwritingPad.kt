package com.jarvis.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.MotionEvent
import android.view.View

/** Single-character, offline stroke input. No bitmaps or trace history on disk. */
internal class HandwritingPad(context: Context, private val onCode: (String) -> Unit) : View(context) {
    private val density = resources.displayMetrics.density
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(31, 48, 72)
        strokeWidth = 4f * density
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val paths = ArrayList<Path>()
    private val code = StringBuilder()
    private var inProgress: Path? = null
    private val trace = ArrayList<StrokeShape.Point>()
    private var pointer = -1
    init {
        contentDescription = "手写区，按笔顺写一个字"
        isFocusable = true
    }

    override fun onDraw(canvas: Canvas) {
        paths.forEach { canvas.drawPath(it, ink) }
        inProgress?.let { canvas.drawPath(it, ink) }
    }

    private fun point(x: Float, y: Float) {
        val p = StrokeShape.Point(x.coerceIn(0f, width.toFloat()), y.coerceIn(0f, height.toFloat()))
        if (trace.isEmpty()) inProgress = Path().apply {
            moveTo(p.x, p.y)
            lineTo(p.x + .1f, p.y)
        } else inProgress?.lineTo(p.x, p.y)
        trace.add(p)
    }

    private fun cancelStroke() {
        pointer = -1
        trace.clear()
        inProgress = null
        invalidate()
    }

    fun undo() {
        cancelStroke()
        if (paths.isNotEmpty()) {
            paths.removeAt(paths.lastIndex)
            code.deleteCharAt(code.lastIndex)
            onCode(code.toString())
        }
    }

    fun clear(notify: Boolean = true) {
        cancelStroke()
        paths.clear()
        code.setLength(0)
        if (notify) onCode("")
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                cancelStroke()
                if (paths.size >= 48) return true
                pointer = event.getPointerId(0)
                point(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(pointer)
                if (i < 0) return true
                for (h in 0 until event.historySize) {
                    point(event.getHistoricalX(i, h), event.getHistoricalY(i, h))
                }
                point(event.getX(i), event.getY(i))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val i = event.actionIndex
                if (event.getPointerId(i) != pointer) return true
                point(event.getX(i), event.getY(i))
                val kind = StrokeShape.classify(trace, 9f * density)
                if (kind != null) {
                    paths.add(checkNotNull(inProgress))
                    code.append(kind)
                }
                cancelStroke()
                onCode(code.toString())
            }
            MotionEvent.ACTION_CANCEL -> cancelStroke()
        }
        invalidate()
        return true
    }
}
