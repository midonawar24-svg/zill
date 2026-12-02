package app.zill

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.min
import kotlin.math.sin

// state: 0 idle, 1 listening, 2 thinking, 3 speaking
class Orb(ctx: Context) : View(ctx) {
    var state = 0
    var level = 0f
    private var t = 0f
    private var smooth = 0f
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(c: Canvas) {
        t += 0.05f
        val cx = width / 2f
        val cy = height / 2f
        val base = min(width, height) * 0.2f
        val target = when (state) {
            1 -> level
            3 -> 0.5f + 0.5f * sin(t * 4f)
            2 -> 0.25f
            else -> 0.1f + 0.1f * sin(t)
        }
        smooth += (target - smooth) * 0.15f
        val color = when (state) {
            1 -> 0xFF29B6F6.toInt()
            2 -> 0xFFFFB74D.toInt()
            3 -> 0xFF66BB6A.toInt()
            else -> 0xFF9575CD.toInt()
        }
        p.shader = null
        p.style = Paint.Style.FILL
        for (i in 3 downTo 1) {
            p.color = color
            p.alpha = 28
            c.drawCircle(cx, cy, base * (1.15f + 0.22f * i) + base * smooth * 0.5f * i, p)
        }
        p.color = color
        p.alpha = 255
        p.shader = RadialGradient(
            cx - base * 0.3f, cy - base * 0.3f, base * 1.4f,
            intArrayOf(Color.WHITE, color), null, Shader.TileMode.CLAMP
        )
        c.drawCircle(cx, cy, base * (1f + smooth * 0.25f), p)
        p.shader = null
        if (state == 2) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = base * 0.08f
            p.color = Color.WHITE
            val r = base * 1.45f
            c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), t * 200f, 100f, false, p)
        }
        postInvalidateOnAnimation()
    }
}
