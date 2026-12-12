package com.wealthvault.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import kotlin.math.cos
import kotlin.math.sin

/** Apple Watch–style activity rings drawn into a bitmap (RemoteViews can't host Compose/Canvas). */
object RingBitmap {

    data class Style(val start: Int, val end: Int)

    /** Activity-ring palette: green (owned), red (owed), cyan (loans / emergency). */
    val STYLES = listOf(
        Style(Color.parseColor("#3FB618"), Color.parseColor("#A6FF00")),
        Style(Color.parseColor("#E0004D"), Color.parseColor("#FF4F8B")),
        Style(Color.parseColor("#00B4D8"), Color.parseColor("#5CF2FF")),
    )

    fun draw(sizePx: Int, fractions: List<Float>, strokePx: Float, gapPx: Float): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val c = sizePx / 2f

        fractions.forEachIndexed { i, raw ->
            val ring = STYLES[i % STYLES.size]
            val radius = c - strokePx / 2f - i * (strokePx + gapPx)
            if (radius <= strokePx) return@forEachIndexed
            val oval = RectF(c - radius, c - radius, c + radius, c + radius)

            // dim track
            val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = strokePx
                color = ring.end; alpha = 50
            }
            canvas.drawArc(oval, 0f, 360f, false, track)

            val f = raw.coerceIn(0f, 1f)
            if (f <= 0.002f) return@forEachIndexed
            val sweep = 360f * f

            // gradient from dark (start, 12 o'clock) to bright (tip), like the Watch rings
            val shader = SweepGradient(c, c, intArrayOf(ring.start, ring.end), floatArrayOf(0f, maxOf(f, 0.02f)))
            shader.setLocalMatrix(Matrix().apply { postRotate(-90f, c, c) })
            val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE; strokeWidth = strokePx; strokeCap = Paint.Cap.BUTT; this.shader = shader
            }
            canvas.drawArc(oval, -90f, sweep, false, arc)

            // rounded ends drawn as discs so the start cap keeps the dark colour
            val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.style = Paint.Style.FILL }
            dot.color = ring.start
            canvas.drawCircle(c, c - radius, strokePx / 2f, dot)
            val endRad = Math.toRadians((sweep - 90f).toDouble())
            val ex = c + radius * cos(endRad).toFloat()
            val ey = c + radius * sin(endRad).toFloat()
            dot.color = ring.end
            // subtle shadow under the tip so overlapping/full rings read as "moving"
            if (f > 0.9f) {
                val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; alpha = 90 }
                canvas.drawCircle(ex + strokePx * 0.08f, ey + strokePx * 0.08f, strokePx / 2f, shadow)
            }
            canvas.drawCircle(ex, ey, strokePx / 2f, dot)
        }
        return bmp
    }
}
