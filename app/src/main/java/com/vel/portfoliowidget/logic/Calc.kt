package com.vel.portfoliowidget.logic

import com.vel.portfoliowidget.data.Mode
import com.vel.portfoliowidget.data.OptionPos
import com.vel.portfoliowidget.data.Quote
import com.vel.portfoliowidget.data.Settings
import com.vel.portfoliowidget.data.Stock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

object Fmt {
    fun pct(v: Double, digits: Int = 0): String {
        val s = String.format(Locale.US, "%.${digits}f", abs(v))
        return when {
            s.toDouble() == 0.0 -> "0%"
            v < 0 -> "−$s%"
            else -> "+$s%"
        }
    }

    fun money(v: Double, currency: String): String {
        val sym = when (currency.uppercase()) { "USD" -> "$"; "EUR" -> "€"; "GBP" -> "£"; else -> "" }
        val digits = if (v < 20) 2 else if (v < 1000) 2 else 0
        val num = String.format(Locale.US, "%,.${digits}f", v).replace(',', ' ')
        return if (sym.isEmpty()) "$num $currency" else "$sym$num"
    }

    fun ticker(symbol: String): String = symbol.substringBefore('.')

    fun time(minutes: Int): String = String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60)

    fun parseTime(s: String): Int? {
        val p = s.trim().split(':', '.')
        if (p.size != 2) return null
        val h = p[0].toIntOrNull() ?: return null
        val m = p[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    fun num(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()
}

/** Что показать по акции: уровень сигнала и короткий текст. */
data class StockView(
    val level: Int,        // -1 нет сигналов, 0 вне зоны, 1 зона покупки, 2 идеальная цена
    val value: String,     // текст для виджета
    val overvalued: Boolean,
    val discount: Double?, // % ниже справедливой цены (FV)
)

object Calc {
    fun level(s: Stock, price: Double, set: Settings, slack: Double = 0.0): Int = when (s.mode) {
        Mode.FAIR -> {
            val fv = s.fairValue
            if (fv == null || fv <= 0) -1 else {
                val d = (1 - price / fv) * 100 + slack
                if (d >= set.strongPct) 2 else if (d >= set.buyPct) 1 else 0
            }
        }
        Mode.LEVELS -> {
            val f = 1 + slack / 100
            when {
                s.strongLevel != null && price <= s.strongLevel * f -> 2
                s.buyLevel != null && price <= s.buyLevel * f -> 1
                s.buyLevel == null && s.strongLevel == null -> -1
                else -> 0
            }
        }
        else -> -1
    }

    fun buyPrice(s: Stock, set: Settings): Double? = when (s.mode) {
        Mode.FAIR -> s.fairValue?.let { it * (1 - set.buyPct / 100) }
        Mode.LEVELS -> s.buyLevel
        else -> null
    }

    fun strongPrice(s: Stock, set: Settings): Double? = when (s.mode) {
        Mode.FAIR -> s.fairValue?.let { it * (1 - set.strongPct / 100) }
        Mode.LEVELS -> s.strongLevel
        else -> null
    }

    fun view(s: Stock, q: Quote?, set: Settings): StockView {
        if (q == null) return StockView(-1, "нет данных", false, null)
        val lvl = level(s, q.price, set)
        return when (s.mode) {
            Mode.FAIR -> {
                val fv = s.fairValue ?: return StockView(-1, "—", false, null)
                val rel = (q.price / fv - 1) * 100
                StockView(lvl, Fmt.pct(rel), rel > 0, -rel)
            }
            Mode.LEVELS -> {
                val buy = s.buyLevel
                val text = when {
                    lvl == 2 -> "идеал"
                    lvl == 1 -> "покупка"
                    buy != null -> "ещё " + Fmt.pct((buy / q.price - 1) * 100)
                    else -> "—"
                }
                StockView(lvl, text, false, null)
            }
            else -> {
                val ch = q.prevClose?.let { (q.price / it - 1) * 100 }
                StockView(-1, ch?.let { Fmt.pct(it, 1) + " день" } ?: "—", false, null)
            }
        }
    }

    // ---- Опционы ----

    fun optionAlertPrice(o: OptionPos): Double = o.alertPrice ?: if (o.covered) {
        o.strike * (1 - o.alertPct / 100)   // покрытый колл: заранее, пока цена ещё ниже страйка
    } else if (o.type == "PUT") {
        o.strike * (1 - o.alertPct / 100)
    } else {
        o.strike * (1 + o.alertPct / 100)
    }

    fun inTheMoney(o: OptionPos, price: Double): Boolean =
        if (o.type == "PUT") price < o.strike else price > o.strike

    /** 0 — вне денег, 1 — в деньгах, 2 — дошла до цены сигнала. */
    fun optionLevel(o: OptionPos, price: Double, slackPct: Double = 0.0): Int {
        val alert = optionAlertPrice(o)
        val f = slackPct / 100
        if (o.covered) {
            // 1 — цена подходит к страйку (в 2 раза дальше сигнала), 2 — дошла до цены сигнала: акции могут забрать
            val warn = o.strike - (o.strike - alert) * 2
            return when {
                price >= alert * (1 - f) -> 2
                price >= warn * (1 - f) -> 1
                else -> 0
            }
        }
        return if (o.type == "PUT") {
            when {
                price <= alert * (1 + f) -> 2
                price < o.strike * (1 + f) -> 1
                else -> 0
            }
        } else {
            when {
                price >= alert * (1 - f) -> 2
                price > o.strike * (1 - f) -> 1
                else -> 0
            }
        }
    }

    fun daysLeft(expiry: String, today: LocalDate = LocalDate.now()): Long? =
        runCatching { ChronoUnit.DAYS.between(today, LocalDate.parse(expiry)) }.getOrNull()

    fun daysWord(n: Long): String {
        val a = abs(n) % 100
        val b = a % 10
        return when {
            a in 11..14 -> "дней"
            b == 1L -> "день"
            b in 2..4 -> "дня"
            else -> "дней"
        }
    }

    // ---- Время ----

    fun isQuiet(set: Settings, now: LocalTime = LocalTime.now()): Boolean {
        if (!set.quietEnabled) return false
        val m = now.hour * 60 + now.minute
        val s = set.quietStart
        val e = set.quietEnd
        return if (s == e) false else if (s < e) m in s until e else (m >= s || m < e)
    }
}
