package com.neerly.mobile.feature.account

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import com.neerly.mobile.core.design.NeerlyColors
import java.io.OutputStream

/**
 * The invoice as an A4 PDF, drawn on the phone with [PdfDocument] from the same [InvoiceSheet]
 * the screen shows — same order, same words, same figures. Text is real text (selectable,
 * searchable). A long order flows onto further pages.
 */
object InvoicePdf {
    private const val W = 595; private const val H = 842   // A4 in points
    private const val M = 48f
    private const val CONTENT = W - 2 * M
    private const val QTY_W = 40f; private const val AMT_W = 90f
    private const val LOGO_H = 22f

    /** [logo] is the Boondh logo drawable; null falls back to the text wordmark. */
    fun write(sheet: InvoiceSheet, out: OutputStream, logo: Drawable? = null) {
        val doc = PdfDocument()
        try {
            Pager(doc, logo).apply { draw(sheet); finish() }
            doc.writeTo(out)
        } finally { doc.close() }
    }

    private class Pager(private val doc: PdfDocument, private val logo: Drawable?) {
        private var number = 0
        private var page: PdfDocument.Page = next()
        private val c: Canvas get() = page.canvas
        private var y = M

        private val ink = NeerlyColors.Ink900.toArgb()
        private val grey = NeerlyColors.Ink600.toArgb()
        private val hair = NeerlyColors.Ink200.toArgb()

        private fun next(): PdfDocument.Page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, ++number).create())
        private fun room(h: Float) { if (y + h > H - M) { doc.finishPage(page); page = next(); y = M } }
        fun finish() = doc.finishPage(page)

        private fun paint(size: Float, color: Int, bold: Boolean = false, serif: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color
            typeface = Typeface.create(if (serif) Typeface.SERIF else Typeface.SANS_SERIF, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }

        private fun layout(text: String, p: TextPaint, width: Float, align: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL) =
            StaticLayout.Builder.obtain(text, 0, text.length, p, width.toInt()).setAlignment(align).setLineSpacing(2f, 1f).build()

        private fun at(l: StaticLayout, x: Float, top: Float) { c.save(); c.translate(x, top); l.draw(c); c.restore() }

        private fun rule(thick: Float = 0.75f, color: Int = hair) {
            c.drawRect(M, y, M + CONTENT, y + thick, Paint().apply { this.color = color })
            y += thick
        }

        fun draw(s: InvoiceSheet) {
            // Title + number, wordmark on the right.
            val title = layout(s.title, paint(22f, ink, bold = true, serif = true), CONTENT - 120)
            val num = layout(s.number, paint(11f, grey), CONTENT)
            if (logo != null) drawLogo(logo, M + CONTENT, y + 2, LOGO_H)
            else at(layout("boondh", paint(18f, ink, bold = true, serif = true), 120f, Layout.Alignment.ALIGN_OPPOSITE), M + CONTENT - 120, y + 2)
            at(title, M, y); y += title.height + 2
            at(num, M, y); y += num.height + 14
            rule(); y += 14

            // Sold by | Billed to.
            val colW = (CONTENT - 20) / 2
            fun party(label: String, name: String, lines: List<String>): List<StaticLayout> = listOf(
                layout(label, paint(11f, ink, bold = true), colW), layout(name, paint(11f, ink), colW)
            ) + lines.map { layout(it, paint(11f, grey), colW) }
            val left = party(s.soldByLabel, s.sellerName, s.sellerLines)
            val right = party(s.billedToLabel, s.buyerName, s.buyerLines)
            val h = maxOf(left.sumOf { it.height }, right.sumOf { it.height }).toFloat()
            room(h)
            var ly = y; left.forEach { at(it, M, ly); ly += it.height }
            var ry = y; right.forEach { at(it, M + colW + 20, ry); ry += it.height }
            y += h + 14
            rule(); y += 14

            // Order | date.
            val ord = layout(s.orderLine, paint(11f, grey), CONTENT / 2)
            val date = layout(s.date, paint(11f, grey), CONTENT / 2, Layout.Alignment.ALIGN_OPPOSITE)
            at(ord, M, y); at(date, M + CONTENT / 2, y); y += ord.height + 12

            // Lines.
            line(s.headItem, s.headQty, s.headAmount, paint(11f, grey, bold = true))
            s.rows.forEach { r -> line(r.label, r.qty.orEmpty(), r.amount, paint(11f, if (r.muted) grey else ink)) }
            y += 6
            room(40f)
            rule(1.5f, ink); y += 10
            val tp = paint(13f, ink, bold = true)
            val tl = layout(s.totalLabel, tp, CONTENT - AMT_W - 10)
            val tv = layout(s.total, tp, AMT_W + 10, Layout.Alignment.ALIGN_OPPOSITE)
            at(tl, M, y); at(tv, M + CONTENT - AMT_W - 10, y); y += tl.height + 12

            val foot = layout(s.footnote, paint(10f, grey), CONTENT)
            room(foot.height.toFloat()); at(foot, M, y); y += foot.height
        }

        /**
         * Right-aligned at [right], [h] points tall. A vector drawn straight onto a PDF canvas is
         * rasterised at point size (blurry when zoomed), so it goes in as a sharp 8× bitmap.
         */
        private fun drawLogo(d: Drawable, right: Float, top: Float, h: Float) {
            val w = h * d.intrinsicWidth / d.intrinsicHeight
            val bmp = android.graphics.Bitmap.createBitmap((w * 8).toInt(), (h * 8).toInt(), android.graphics.Bitmap.Config.ARGB_8888)
            d.setBounds(0, 0, bmp.width, bmp.height); d.draw(Canvas(bmp))
            c.drawBitmap(bmp, null, android.graphics.RectF(right - w, top, right, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
            bmp.recycle()
        }

        private fun line(label: String, qty: String, amount: String, p: TextPaint) {
            val l = layout(label, p, CONTENT - QTY_W - AMT_W - 12)
            val q = layout(qty, p, QTY_W, Layout.Alignment.ALIGN_OPPOSITE)
            val a = layout(amount, p, AMT_W, Layout.Alignment.ALIGN_OPPOSITE)
            val h = maxOf(l.height, a.height).toFloat()
            room(h + 8)
            at(l, M, y); at(q, M + CONTENT - AMT_W - QTY_W - 6, y); at(a, M + CONTENT - AMT_W, y)
            y += h + 8
        }
    }
}
