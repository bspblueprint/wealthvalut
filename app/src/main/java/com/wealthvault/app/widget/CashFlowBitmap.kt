package com.wealthvault.app.widget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import com.wealthvault.app.domain.calc.MonthFlow
import java.time.format.TextStyle
import java.util.Locale

/** Income (green) vs expenses (red) bars per month, drawn into a bitmap for a home-screen widget. */
object CashFlowBitmap {
    private val INCOME = Color.parseColor("#3FD18A")
    private val SPEND = Color.parseColor("#FF5C7A")

    fun draw(widthPx: Int, heightPx: Int, months: List<MonthFlow>, density: Float): Bitmap {
        val bmp = Bitmap.createBitmap(widthPx.coerceAtLeast(1), heightPx.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        if (months.isEmpty()) return bmp
        val c = Canvas(bmp)
        val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(170, 255, 255, 255); textSize = 10 * density; textAlign = Paint.Align.CENTER }
        val axis = Paint().apply { color = Color.argb(60, 255, 255, 255); strokeWidth = density }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val labelH = 14 * density
        val chartH = heightPx - labelH
        val max = months.maxOf { maxOf(it.income, it.spend) }.takeIf { it > 0 } ?: 1.0
        val slot = widthPx.toFloat() / months.size
        val barW = minOf(slot * 0.3f, 14 * density)
        val gap = 2 * density
        val r = barW / 2
        c.drawLine(0f, chartH, widthPx.toFloat(), chartH, axis)
        months.forEachIndexed { i, m ->
            val cx = slot * i + slot / 2
            val hi = (m.income / max * (chartH - 2 * density)).toFloat()
            val hs = (m.spend / max * (chartH - 2 * density)).toFloat()
            if (hi > 0) { fill.color = INCOME; c.drawRoundRect(RectF(cx - gap / 2 - barW, chartH - hi, cx - gap / 2, chartH), r, r, fill) }
            if (hs > 0) { fill.color = SPEND; c.drawRoundRect(RectF(cx + gap / 2, chartH - hs, cx + gap / 2 + barW, chartH), r, r, fill) }
            c.drawText(m.month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH), cx, heightPx - 2 * density, label)
        }
        return bmp
    }
}
