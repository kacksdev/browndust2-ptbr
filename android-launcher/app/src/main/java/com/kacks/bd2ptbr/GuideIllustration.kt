package com.kacks.bd2ptbr

import android.content.Context
import android.graphics.*
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.kacks.bd2ptbr.core.GuidePage

/** Lightweight schematic screens, explicitly labelled; these are not device screenshots. */
class GuideIllustration(context: Context, private val page: GuidePage) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = TextPaint(Paint.ANTI_ALIAS_FLAG)
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        contentDescription = "Exemplo ilustrativo: ${page.screen}. " +
            (page.rows.getOrNull(page.highlight)?.let { "Opção destacada: $it." } ?: "")
    }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val scale = minOf(width / 340f, height / 264f)
        if(scale <= 0) return
        canvas.save(); canvas.translate((width - 340 * scale) / 2, (height - 264 * scale) / 2); canvas.scale(scale, scale)
        fill.color = Color.rgb(22, 28, 36)
        canvas.drawRoundRect(7f, 6f, 333f, 237f, 17f, 17f, fill)
        fill.style = Paint.Style.STROKE; fill.strokeWidth = 1f; fill.color = 0xFF4A5563.toInt()
        canvas.drawRoundRect(7f, 6f, 333f, 237f, 17f, 17f, fill); fill.style = Paint.Style.FILL
        label(canvas, "‹", 22f, 37f, 23f, Color.WHITE, 20f)
        label(canvas, page.screen, 50f, 36f, 14f, Color.WHITE, 266f, true)
        val count = page.rows.size.coerceAtLeast(1)
        val rowHeight = minOf(45f, 168f / count)
        page.rows.forEachIndexed { index, value ->
            val top = 56f + index * rowHeight
            val highlighted = index == page.highlight
            fill.color = if(highlighted) 0xFFE0D7C2.toInt() else 0xFF262F3A.toInt()
            canvas.drawRoundRect(20f, top, 320f, top + rowHeight - 6f, 8f, 8f, fill)
            label(canvas, value, 31f, top + (rowHeight - 6f) / 2 + 4f, 12f,
                if(highlighted) 0xFF17202A.toInt() else 0xFFE0E5EB.toInt(), 254f, highlighted)
            if(highlighted) {
                fill.color = 0xFF17202A.toInt()
                canvas.drawCircle(300f, top + (rowHeight - 6f) / 2, 9f, fill)
                label(canvas, "›", 297f, top + (rowHeight - 6f) / 2 + 5f, 17f, Color.WHITE, 10f, true)
            }
        }
        label(canvas, "Ilustração · os nomes podem variar no seu Android", 15f, 257f, 10f, 0xFFAAB4C0.toInt(), 315f)
        canvas.restore()
    }
    private fun label(c: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, width: Float, bold: Boolean = false) {
        text.textSize = size; text.color = color
        text.typeface = Typeface.create("sans-serif", if(bold) Typeface.BOLD else Typeface.NORMAL)
        c.drawText(TextUtils.ellipsize(value, text, width, TextUtils.TruncateAt.END).toString(), x, y, text)
    }
}
