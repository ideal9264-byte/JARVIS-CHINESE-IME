package com.jarvis.ime

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.widget.TextView
import kotlin.math.min

/** Keep these controls monochrome even on systems with emoji fallback fonts. */
internal class ToolIcon(context: Context, private val name: String, private val unit: Float,
                        private val circle: Boolean = true, private val blue: Boolean = false) : TextView(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
    }
    private val path = Path()
    private val color = if (blue) BLUE else if (circle && name != "返回") 0xff747678.toInt() else 0xff18191b.toInt()
    init { contentDescription = name; isSoundEffectsEnabled = false }
    override fun onDraw(c: Canvas) {
        c.save()
        c.translate(width/2f, height/2f)
        val scale = min(unit, min(width,height) / if (circle) 31f else 23f)
        c.scale(scale, scale)
        if (circle) {
            p.style = Paint.Style.FILL
            p.color = if (isPressed) 0xffc8cdd3.toInt() else 0xfff7f8fa.toInt()
            c.drawCircle(0f,0f,15f,p)
        }
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.38f
        p.color = color
        fun line(x: Int, y: Int, a: Int, b: Int) = c.drawLine(x.toFloat(),y.toFloat(),a.toFloat(),b.toFloat(),p)
        fun ring(x: Int, y: Int, r: Float) = c.drawCircle(x.toFloat(),y.toFloat(),r,p)
        fun box(x: Int, y: Int, a: Int, b: Int, r: Float) = c.drawRoundRect(x.toFloat(),y.toFloat(),a.toFloat(),b.toFloat(),r,r,p)
        fun glyph(s: String, size: Float, x: Float = 0f, y: Float = 0f) {
            p.style = Paint.Style.FILL
            p.textSize = size
            c.drawText(s,x,y - (p.ascent() + p.descent()) / 2,p)
            p.style = Paint.Style.STROKE
        }
        fun poly(vararg points: Int) {
            path.rewind()
            path.moveTo(points[0].toFloat(), points[1].toFloat())
            for (i in 2 until points.size step 2) path.lineTo(points[i].toFloat(),points[i+1].toFloat())
            c.drawPath(path,p)
        }
        when (name) {
            "菜单" -> repeat(4) {
                path.rewind()
                path.moveTo(-1.4f,-1.4f); path.lineTo(-4.1f,-1.4f)
                path.cubicTo(-8.2f,-1.4f,-8.2f,-7f,-4.5f,-7f)
                path.quadTo(-1.4f,-7f,-1.4f,-4.3f); path.close()
                c.drawPath(path,p); c.rotate(90f)
            }
            "收起", "展开候选" -> if (text.toString() == "⌃") poly(-5,2,0,-3,5,2) else poly(-5,-2,0,3,5,-2)
            "收起候选" -> poly(-5,2,0,-3,5,2)
            "返回" -> poly(2,-5,-3,0,2,5)
            "语音输入" -> {
                box(-3,-8,3,2,3f)
                c.drawArc(-6f,-7f,6f,5f,0f,180f,false,p)
                line(0,5,0,8)
            }
            "表情" -> {
                ring(0,0,8f)
                p.strokeWidth = 2.2f
                line(-3,-2,-3,-2); line(3,-2,3,-2)
                p.strokeWidth = 1.3f
                c.drawArc(-4f,-4f,4f,4f,24f,132f,false,p)
            }
            "剪贴板" -> {
                ring(-4,4,2.6f); ring(4,4,2.6f)
                line(-2,2,5,-6); line(2,2,-5,-6)
            }
            "手写找字", "手写键盘" -> {
                c.rotate(-31f)
                path.rewind()
                path.moveTo(-5f,2f); path.lineTo(-5f,-6f)
                path.cubicTo(-5f,-8.8f,-1.6f,-8.8f,-1.6f,-6f)
                path.lineTo(-1.6f,-1.2f)
                path.quadTo(2f,-2.7f,5.8f,0f); path.lineTo(5.1f,7f)
                path.lineTo(-4f,7f);path.lineTo(-8f,1f);path.quadTo(-8f,-2f,-5f,1f)
                c.drawPath(path,p)
                poly(1,-6,6,-6,4,-8)
            }
            "常用语" -> {
                path.rewind()
                path.moveTo(-4f,5f); path.quadTo(-7f,5f,-7f,2f); path.lineTo(-7f,-4f)
                path.quadTo(-7f,-7f,-4f,-7f); path.lineTo(4f,-7f); path.quadTo(7f,-7f,7f,-4f)
                path.lineTo(7f,2f); path.quadTo(7f,5f,4f,5f); path.lineTo(0f,5f)
                path.lineTo(-4f,8f);path.close();c.drawPath(path,p)
                poly(1,-4,-1,-1,1,-1,-1,2)
            }
            "翻译" -> {
                glyph("文",10f,-4f,-3.5f); glyph("A",10f,4f,4f)
                c.drawArc(-7f,-6f,7f,7f,91f,62f,false,p)
                c.drawArc(-6f,-6f,7f,7f,275f,61f,false,p)
            }
            "键盘选择", "英文26键" -> {
                box(-8,-6,8,6,2.5f)
                for (x in -4..4 step 4) {line(x,-3,x,-3);line(x,0,x,0)}
                line(-3,3,3,3)
            }
            "智能整理" -> {
                path.rewind()
                path.moveTo(-5f,7f);path.quadTo(-3f,-6f,8f,-7f)
                path.quadTo(7f,1f,-3f,2f);c.drawPath(path,p)
                line(-6,-6,-6,-2);line(-8,-4,-4,-4)
            }
            "超级联想" -> {
                ring(0,0,4f)
                repeat(8) { line(0,-6,0,-8);c.rotate(45f) }
            }
            "定制工具栏" -> {
                poly(-6,-6,0,-5,4,-7,5,-2,8,1,3,3,1,7,-3,3,-8,3,-5,-1,-6,-6)
                line(7,-7,7,-7)
            }
            "键盘调节" -> repeat(4) {
                poly(-7,-3,-7,-5,-5,-7,-3,-7)
                line(0,-4,0,0)
                c.rotate(90f)
            }
            "单手模式" -> { box(-6,-7,4,7,2f); line(2,1,7,6); line(-2,4,-1,4) }
            "说完即发" -> { poly(-5,-7,8,0,-5,7,-2,0,-5,-7); line(-7,0,1,0) }
            "更多设置" -> { poly(-7,-4,0,-8,7,-4,7,4,0,8,-7,4,-7,-4);ring(0,0,2.5f) }
            "帮助与反馈" -> { ring(0,0,8f);glyph("?",13f) }
            "个人设置" -> {
                ring(-2,-4,3.1f);box(-8,2,4,7,2.5f);ring(6,0,1.7f)
            }
            "拼音9键", "拼音26键", "笔画键盘", "双拼键盘", "五笔键盘" -> {
                box(-8,-7,8,7,3f)
                glyph(when(name) {
                    "拼音9键" -> "9"; "拼音26键" -> "26"; "笔画键盘" -> "乙"
                    "双拼键盘" -> "双"; else -> "五"
                }, 11f)
            }
            else -> glyph(name.take(1), 14f)
        }
        c.restore()
    }
}
