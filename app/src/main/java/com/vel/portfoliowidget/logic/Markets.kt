package com.vel.portfoliowidget.logic

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * Часы бирж: США (NYSE/Nasdaq), Европа (Xetra), Азия (Токио, с обеденным перерывом).
 * Праздничные дни бирж не учитываются.
 */
object Markets {
    data class Market(
        val key: String,
        val flag: String,
        val name: String,
        val zone: ZoneId,
        val sessions: List<Pair<LocalTime, LocalTime>>,
    )

    data class Status(val open: Boolean, val next: ZonedDateTime)

    val all = listOf(
        Market("us", "🇺🇸", "США", ZoneId.of("America/New_York"), listOf(LocalTime.of(9, 30) to LocalTime.of(16, 0))),
        Market("eu", "🇪🇺", "Европа", ZoneId.of("Europe/Berlin"), listOf(LocalTime.of(9, 0) to LocalTime.of(17, 30))),
        Market(
            "asia", "🇯🇵", "Азия", ZoneId.of("Asia/Tokyo"),
            listOf(LocalTime.of(9, 0) to LocalTime.of(11, 30), LocalTime.of(12, 30) to LocalTime.of(15, 30)),
        ),
    )

    fun status(m: Market, now: ZonedDateTime = ZonedDateTime.now()): Status {
        val t = now.withZoneSameInstant(m.zone)
        for (offset in 0L..8L) {
            val day = t.toLocalDate().plusDays(offset)
            if (day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY) continue
            for ((a, b) in m.sessions) {
                val start = day.atTime(a).atZone(m.zone)
                val end = day.atTime(b).atZone(m.zone)
                if (!t.isBefore(start) && t.isBefore(end)) return Status(true, end)
                if (t.isBefore(start)) return Status(false, start)
            }
        }
        return Status(false, t.plusDays(1))
    }

    fun isOpen(key: String): Boolean = all.firstOrNull { it.key == key }?.let { status(it).open } ?: false

    /** Для режима реального времени нужны рынки, где торгуются ваши бумаги: США и Европа. */
    fun tradingNow(): Boolean = isOpen("us") || isOpen("eu")

    /** Ближайший момент, когда какая-то биржа откроется или закроется. */
    fun nextChange(now: ZonedDateTime = ZonedDateTime.now()): ZonedDateTime = all.minOf { status(it, now).next }
}
