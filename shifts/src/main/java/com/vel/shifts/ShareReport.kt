package com.vel.shifts

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.OutputStream
import androidx.core.content.FileProvider
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** Табель за месяц: картинкой или текстом, через «Поделиться» Android. */
object ShareReport {
    private const val NAVY = 0xFF1B3F72.toInt()
    private const val ORANGE = 0xFFE8A33D.toInt()
    private const val GRAY = 0xFF8A93A3.toInt()

    /** PDF на страницу A4 с табелем за месяц. */
    fun writePdf(ctx: Context, data: ShiftData, ym: YearMonth, withMoney: Boolean, out: OutputStream) {
        val bmp = render(ctx, data, ym, withMoney)
        val pageW = 595
        val pageH = 842
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
        val scale = minOf((pageW - 40f) / bmp.width, (pageH - 40f) / bmp.height)
        val dw = bmp.width * scale
        val dh = bmp.height * scale
        page.canvas.drawBitmap(bmp, null, RectF((pageW - dw) / 2, 20f, (pageW + dw) / 2, 20f + dh), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        doc.finishPage(page)
        doc.writeTo(out)
        doc.close()
    }

    /** mode: image / text / pdf */
    fun share(ctx: Context, data: ShiftData, ym: YearMonth, mode: String, withMoney: Boolean) {
        val lang = data.lang
        val text = text(data, ym, withMoney)
        val intent = Intent(Intent.ACTION_SEND)
        if (mode == "pdf") {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "timesheet-${ym}.pdf")
            file.outputStream().use { writePdf(ctx, data, ym, withMoney, it) }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
            intent.type = "application/pdf"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.putExtra(Intent.EXTRA_TEXT, title(ym, lang))
            intent.clipData = ClipData.newRawUri("", uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else if (mode == "image") {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            val file = File(dir, "timesheet-${ym}.png")
            file.outputStream().use { render(ctx, data, ym, withMoney).compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".files", file)
            intent.type = "image/png"
            intent.putExtra(Intent.EXTRA_STREAM, uri)
            intent.putExtra(Intent.EXTRA_TEXT, title(ym, lang))
            intent.clipData = ClipData.newRawUri("", uri)
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            intent.type = "text/plain"
            intent.putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(intent, I18n.t(lang, "share")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun title(ym: YearMonth, lang: String) = I18n.t(lang, "timesheet") + " · " + monthTitle(ym, lang)

    fun text(data: ShiftData, ym: YearMonth, withMoney: Boolean): String {
        val lang = data.lang
        val loc = Locale(lang)
        val sb = StringBuilder(title(ym, lang)).append("\n\n")
        val (from, to) = Weeks.period(data, ym)
        var day = from
        while (!day.isAfter(to)) {
            val m = data.minutes[day.toString()]
            if (m != null) {
                val dow = day.dayOfWeek.getDisplayName(TextStyle.SHORT, loc).replaceFirstChar { it.titlecase(loc) }
                sb.append(String.format(Locale.US, "%s %02d.%02d — %s (%s)\n", dow, day.dayOfMonth, day.monthValue, Hours.clock(m), Hours.decimal(m, lang)))
            }
            if (day.dayOfWeek == DayOfWeek.SUNDAY || day == to) {
                val w = Weeks.weekTotal(data, if (day.dayOfWeek == DayOfWeek.SUNDAY) day.minusDays(1) else day)
                if (w > 0) sb.append("Σ ${I18n.t(lang, "week")}: ${Hours.clock(w)} (${Hours.decimal(w, lang)})\n")
                if (data.totalMode == "weeks") Weeks.periodEndingAt(Weeks.monday(day))?.let { p ->
                    val t = Weeks.sumRange(data, p.start, p.end)
                    sb.append("ΣΣ ${p.weeks} ${I18n.t(lang, "week")} (${p.firstWeek}–${p.lastWeek}): ${Hours.clock(t)} (${Hours.decimal(t, lang)})\n")
                }
                sb.append("\n")
            }
            day = day.plusDays(1)
        }
        val total = Weeks.total(data, ym)
        val days = Weeks.workDays(data, ym)
        sb.append("${I18n.t(lang, label(data))} (${rangeText(data, ym)}): ${Hours.clock(total)} (${Hours.decimal(total, lang)})\n")
        sb.append("${I18n.t(lang, "days")}: $days\n")
        if (withMoney && data.rate != null) {
            sb.append("${I18n.t(lang, "earned")}: ${Hours.money(Hours.earn(total, data.rate), data.currency, lang)}\n")
        }
        return sb.toString().trimEnd()
    }

    private fun label(data: ShiftData) = if (data.totalMode == "weeks") "weeks_total" else "month_total"

    private fun rangeText(data: ShiftData, ym: YearMonth): String {
        val (from, to) = Weeks.period(data, ym)
        val base = String.format(Locale.US, "%02d.%02d – %02d.%02d", from.dayOfMonth, from.monthValue, to.dayOfMonth, to.monthValue)
        return if (data.totalMode == "weeks") Weeks.periodLabel(ym)?.let { "$base, $it" } ?: base else base
    }

    fun render(ctx: Context, data: ShiftData, ym: YearMonth, withMoney: Boolean): Bitmap {
        val lang = data.lang
        val loc = Locale(lang)
        val w = 1080
        val margin = 36f
        val cellW = (w - margin * 2) / 7f
        val cellH = 150f
        val first = ym.atDay(1)
        val start = Weeks.monday(first)
        val weeks = ((ym.atEndOfMonth().toEpochDay() - start.toEpochDay()) / 7 + 1).toInt()
        val top = 190f
        val gridTop = top + 56f
        val footerTop = gridTop + weeks * cellH + 30f
        val showMoney = withMoney && data.rate != null
        val h = (footerTop + (if (showMoney) 250f else 170f)).toInt()

        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(0xFFFFFFFF.toInt())

        // Бледный логотип на фоне, как в приложении
        if (data.logo) runCatching {
            val logo = BitmapFactory.decodeResource(ctx.resources, R.drawable.bg_logo)
            val lw = w * 0.8f
            val lh = lw * logo.height / logo.width
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 28 }
            c.drawBitmap(logo, null, RectF((w - lw) / 2, gridTop + (weeks * cellH - lh) / 2, (w + lw) / 2, gridTop + (weeks * cellH + lh) / 2), p)
        }

        fun paint(size: Float, color: Int, bold: Boolean = false, align: Paint.Align = Paint.Align.LEFT) =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textSize = size; this.color = color; textAlign = align
                typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }

        c.drawText(I18n.t(lang, "timesheet"), margin, 70f, paint(34f, GRAY))
        c.drawText(monthTitle(ym, lang), margin, 135f, paint(60f, NAVY, bold = true))
        c.drawText("Shift Timesheet.Vel", w - margin, 70f, paint(26f, ORANGE, align = Paint.Align.RIGHT))

        DayOfWeek.values().forEachIndexed { i, dow ->
            val name = dow.getDisplayName(TextStyle.SHORT_STANDALONE, loc).replaceFirstChar { it.titlecase(loc) }
            c.drawText(name, margin + cellW * i + cellW / 2, top + 36f, paint(28f, if (dow == DayOfWeek.SUNDAY) ORANGE else NAVY, bold = true, align = Paint.Align.CENTER))
        }

        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f; color = 0xFFD9DEE7.toInt() }
        val sunBg = Paint().apply { color = 0x22E8A33D }
        for (wk in 0 until weeks) {
            c.drawText(Weeks.isoWeek(start.plusDays((wk * 7).toLong())).toString(), margin / 2, gridTop + cellH * wk + cellH / 2 + 8, paint(22f, 0xFFB5BCC8.toInt(), align = Paint.Align.CENTER))
            for (d in 0..6) {
                val date = start.plusDays((wk * 7 + d).toLong())
                val inMonth = date.month == ym.month
                val x = margin + cellW * d
                val y = gridTop + cellH * wk
                val r = RectF(x + 3, y + 3, x + cellW - 3, y + cellH - 3)
                if (d == 6) c.drawRoundRect(r, 14f, 14f, sunBg)
                c.drawRoundRect(r, 14f, 14f, line)
                c.drawText(date.dayOfMonth.toString(), x + 14, y + 36, paint(24f, if (inMonth) GRAY else 0x55888888))
                val cx = x + cellW / 2
                if (d == 6) {
                    val t = Weeks.weekTotal(data, date)
                    if (t > 0) {
                        c.drawText(Hours.clock(t), cx, y + 92, paint(34f, ORANGE, bold = true, align = Paint.Align.CENTER))
                        c.drawText(Hours.decimal(t, lang), cx, y + 126, paint(24f, ORANGE, align = Paint.Align.CENTER))
                    }
                } else if (inMonth || data.totalMode == "weeks") {
                    data.minutes[date.toString()]?.let { m ->
                        c.drawText(Hours.clock(m), cx, y + 92, paint(36f, NAVY, bold = true, align = Paint.Align.CENTER))
                        c.drawText(Hours.decimal(m, lang), cx, y + 126, paint(24f, GRAY, align = Paint.Align.CENTER))
                    }
                }
            }
        }

        val total = Weeks.total(data, ym)
        c.drawText(I18n.t(lang, label(data)) + " · " + rangeText(data, ym), margin, footerTop + 40, paint(30f, GRAY))
        c.drawText(Hours.clock(total), margin, footerTop + 110, paint(64f, NAVY, bold = true))
        c.drawText(Hours.decimal(total, lang), margin + 260, footerTop + 110, paint(40f, ORANGE, bold = true))
        c.drawText("${I18n.t(lang, "days")}: ${Weeks.workDays(data, ym)}", w - margin, footerTop + 110, paint(30f, GRAY, align = Paint.Align.RIGHT))
        if (showMoney) {
            c.drawText(I18n.t(lang, "earned"), margin, footerTop + 170, paint(30f, GRAY))
            c.drawText(Hours.money(Hours.earn(total, data.rate!!), data.currency, lang), margin, footerTop + 225, paint(48f, NAVY, bold = true))
        }
        return bmp
    }
}
