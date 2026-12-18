package com.jarvis.ime

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs

internal data class BoardSize(val height: Int, val width: Int, val lift: Int, val offset: Int)

internal class ResizeOverlay(context: Context, private val u: Float,
    initial: BoardSize, private val change: (BoardSize) -> Unit, private val accept: () -> Unit
) : View(context) {
    private var size = initial
    private var start = initial
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; strokeCap = Paint.Cap.ROUND
    }
    private var gesture = 0
    private var downX = 0f
    private var downY = 0f
    private val span get() = width/u * size.width/100f
    private val center get() = width/u/2 + size.offset
    init { contentDescription = "拖动边缘调整大小，中间移动，左边重置，右边确认" }
    override fun onDraw(c: Canvas) {
        c.drawColor(0xb3000000.toInt())
        c.save()
        c.scale(u,u)
        val x = center
        val y = height/u/2
        p.strokeWidth = 1f; p.color = 0x91ffffff.toInt()
        for (side in listOf(-1,1)) for (i in -1..1) {
            val sx = x + side*(span/2-11f) + i*3
            val sy = y + side*(y-11f) + i*3
            c.drawLine(sx,y-11,sx,y+11,p)
            c.drawLine(x-11,sy,x+11,sy,p)
        }
        c.translate(x,y-8f)
        p.style = Paint.Style.FILL
        p.color = 0x44ffffff
        c.drawCircle(0f,0f,23f,p)
        p.color = Color.WHITE; p.textSize = 11f
        c.drawText("重置",-span/4,40f,p); c.drawText("移动",0f,40f,p); c.drawText("确认",span/4,40f,p)
        c.drawCircle(0f,0f,4f,p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3.2f
        c.drawLine(span/4-11,3f,span/4-3,10f,p)
        c.drawLine(span/4-3,10f,span/4+12,-5f,p)
        c.drawArc(-span/4-12,-11f,-span/4+12,13f,206f,302f,false,p)
        c.drawLine(-span/4-12,-9f,-span/4-12,-2f,p)
        c.drawLine(-span/4-12,-2f,-span/4-5,-2f,p)
        p.strokeWidth=2f
        repeat(4) {
            c.drawLine(0f,-14f,3f,-11f,p);c.drawLine(0f,-14f,-3f,-11f,p)
            c.rotate(90f)
        }
        c.restore()
    }
    private fun applySize(updated: BoardSize) {
        val w = updated.width.coerceIn(65,100)
        val space = (width/u*(100-w)/200f).toInt().coerceAtLeast(0)
        val next = BoardSize(updated.height.coerceIn(36,72), w, updated.lift.coerceIn(0,100),
            updated.offset.coerceIn(-space,space))
        if (next != size) {
            size = next
            change(size)
            invalidate()
        }
    }
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val x = e.x/u - center
        val y = e.y/u
        val dx = ((e.rawX - downX)/u).toInt()
        val dy = ((e.rawY - downY)/u).toInt()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                start = size; downX = e.rawX; downY = e.rawY
                gesture = when {
                    y < 32f -> 1
                    y > height/u - 32 -> 2
                    x < -span/2+25 -> 3
                    x > span/2-25 -> 4
                    abs(y - height/u/2) > 55 -> 0
                    x < -span/8 -> 5
                    x > span/8 -> 6
                    else -> 7
                }
            }
            MotionEvent.ACTION_MOVE -> when(gesture) {
                1 -> applySize(start.copy(height=start.height-dy/4))
                2 -> {
                    val raise = (start.lift-dy).coerceIn(0,100)
                    applySize(start.copy(height=start.height-(raise-start.lift)/4, lift=raise))
                }
                3,4 -> {
                    val delta = (100f*u*dx/width).toInt() * (if(gesture == 3) -1 else 1)
                    applySize(start.copy(width=start.width+delta,offset=start.offset+dx/2))
                }
                7 -> applySize(start.copy(offset=start.offset+dx,lift=start.lift-dy))
            }
            MotionEvent.ACTION_UP -> if (abs(dx)+abs(dy) < 14) {
                if (gesture == 5) applySize(BoardSize(47,100,0,0))
                if (gesture == 6) { performClick(); accept() }
            }
            MotionEvent.ACTION_CANCEL -> gesture = 0
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }
}
