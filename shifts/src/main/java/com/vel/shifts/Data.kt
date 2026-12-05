package com.vel.shifts

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.util.Locale

@Serializable
data class ShiftData(
    val minutes: Map<String, Int> = emptyMap(), // дата yyyy-MM-dd -> отработано минут
    val rate: Double? = null,                   // стоимость часа
    val currency: String = "€",
    val lang: String = "ru",
    val background: Boolean = false,
    val logo: Boolean = true,          // логотип за календарём
    val theme: String = "system",      // system / light / dark
    val textColor: Long? = null,       // цвет текста календаря, null — по теме
    val accentColor: Long? = null,     // цвет значков, стрелок и воскресных итогов
    val logoAlpha: Float = 0.6f,      // видимость логотипа
    val logoBlur: Float = 0f,        // размытие логотипа, dp
    val logoBias: Float = -0.55f,       // высота логотипа: -1 верх, 1 низ
    val cellAlpha: Float = 0.6f,       // плотность ячеек
    val bgColor: Long? = null,         // цвет фона приложения, null — по теме
    val weekdayTemplates: List<Int> = listOf(600, 615, 630, 645, 660),  // пн–пт: 10:00…11:00
    val saturdayTemplates: List<Int> = listOf(300, 315, 330, 345, 360), // сб: 5:00…6:00
    val filledColor: Long = 0xFF2EB85C,  // цвет заполненных дней
    val backupEmail: String = "",
    val backupFreq: String = "off",      // off / week (воскресенье) / month (1-е число)
    val lastBackupKey: String? = null,
    val pinHash: String? = null,         // хеш пароля; null — пароль по умолчанию
    val totalMode: String = "month",
    val unlockedInstall: Long? = null,
    val lockOnOpen: Boolean = false,
    val useBiometric: Boolean = false,    // открывать отпечатком пальца или лицом      // спрашивать пароль при каждом открытии   // время установки, для которой пароль уже введён     // month — с 1-го по последнее число; weeks — все недели листа
)

/** Блокировка паролем при открытии. Пароль хранится только в виде хеша. */
object Lock {
    const val DEFAULT_PIN = "2407"
    var unlocked = false                 // до закрытия приложения
    var pendingBackup: String? = null    // письмо из уведомления ждёт ввода пароля

    fun hash(pin: String): String =
        java.security.MessageDigest.getInstance("SHA-256")
            .digest(("vel-o:" + pin.trim()).toByteArray())
            .joinToString("") { "%02x".format(it) }

    fun check(d: ShiftData, pin: String): Boolean = hash(pin) == (d.pinHash ?: hash(DEFAULT_PIN))

    /** Время последней установки/обновления приложения: меняется при каждом обновлении. */
    fun installTime(ctx: Context): Long =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime }.getOrDefault(0L)

    /** Пароль нужен только один раз после установки или обновления. */
    /** Пароль один раз после установки/обновления, а дальше — только если включён «при открытии». */
    fun needed(ctx: Context, d: ShiftData): Boolean =
        !unlocked && (d.lockOnOpen || d.unlockedInstall != installTime(ctx))
}

object ShiftStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private var flow: MutableStateFlow<ShiftData>? = null

    @Synchronized
    fun state(ctx: Context): StateFlow<ShiftData> {
        flow?.let { return it }
        val raw = ctx.getSharedPreferences("shifts", Context.MODE_PRIVATE).getString("data", null)
        val d = raw?.let { runCatching { json.decodeFromString(ShiftData.serializer(), it) }.getOrNull() } ?: ShiftData()
        return MutableStateFlow(d).also { flow = it }
    }

    @Synchronized
    fun update(ctx: Context, change: (ShiftData) -> ShiftData) {
        val f = state(ctx) as MutableStateFlow
        val next = change(f.value)
        ctx.getSharedPreferences("shifts", Context.MODE_PRIVATE).edit()
            .putString("data", json.encodeToString(ShiftData.serializer(), next)).apply()
        f.value = next
    }

    /** Резервная копия: все часы и настройки в JSON. */
    fun exportJson(ctx: Context): String = json.encodeToString(ShiftData.serializer(), state(ctx).value)

    fun importJson(ctx: Context, text: String): Boolean {
        val d = runCatching { json.decodeFromString(ShiftData.serializer(), text) }.getOrNull() ?: return false
        update(ctx) { cur -> d.copy(background = cur.background) }
        return true
    }

    fun setDay(ctx: Context, date: LocalDate, minutes: Int?) = update(ctx) { d ->
        val m = d.minutes.toMutableMap()
        if (minutes == null || minutes <= 0) m.remove(date.toString()) else m[date.toString()] = minutes
        d.copy(minutes = m)
    }
}

object Hours {
    /** «10.45», «10,45», «10:45» → 645 минут; «8» → 480. Минут должно быть меньше 60. */
    fun parse(input: String): Int? {
        val s = input.trim().replace(',', '.').replace(':', '.')
        if (s.isEmpty()) return null
        val parts = s.split('.')
        val h = parts[0].ifEmpty { "0" }.toIntOrNull() ?: return null
        val m = when (parts.size) {
            1 -> 0
            2 -> {
                val raw = parts[1]
                if (raw.isEmpty()) 0 else if (raw.length == 1) raw.toInt() * 10 else raw.take(2).toIntOrNull() ?: return null
            }
            else -> return null
        }
        if (h !in 0..24 || m !in 0..59) return null
        val total = h * 60 + m
        return if (total in 0..24 * 60) total else null
    }

    /** 645 → «10:45» */
    fun clock(min: Int): String = "${min / 60}:${(min % 60).toString().padStart(2, '0')}"

    /** 645 → «10,75» (в английском — «10.75») */
    fun decimal(min: Int, lang: String): String {
        val s = String.format(Locale.US, "%.2f", min / 60.0)
        return if (lang == "en") s else s.replace('.', ',')
    }

    /** Заработок с точным округлением до цента (половина цента — вверх). */
    fun earn(minutes: Int, rate: Double): Double =
        java.math.BigDecimal(minutes).multiply(java.math.BigDecimal.valueOf(rate))
            .divide(java.math.BigDecimal(60), 2, java.math.RoundingMode.HALF_UP).toDouble()

    fun money(v: Double, currency: String, lang: String): String {
        val s = String.format(Locale.US, "%,.2f", v)
        val local = if (lang == "en") s else s.replace(',', ' ').replace('.', ',')
        return "$local $currency"
    }
}

object Weeks {
    fun monday(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** Сумма за неделю, понедельник–суббота. */
    fun weekTotal(data: ShiftData, anyDayOfWeek: LocalDate): Int {
        val mon = monday(anyDayOfWeek)
        return (0..5).sumOf { data.minutes[mon.plusDays(it.toLong()).toString()] ?: 0 }
    }

    /** Первый понедельник и последнее воскресенье на листе месяца. */
    fun sheetRange(ym: YearMonth): Pair<LocalDate, LocalDate> {
        val start = monday(ym.atDay(1))
        val end = monday(ym.atEndOfMonth()).plusDays(6)
        return start to end
    }

    // ---- 4-недельные периоды: недели 1–4 года — период 1, 5–8 — период 2 … 49–52(53) — период 13 ----

    private val iso = java.time.temporal.WeekFields.ISO

    fun isoWeek(d: LocalDate): Int = d.get(iso.weekOfWeekBasedYear())

    fun weeksInYear(year: Int): Int =
        LocalDate.of(year, 12, 28).get(iso.weekOfWeekBasedYear()) // 28 декабря всегда в последней неделе

    fun weekYear(d: LocalDate): Int = d.get(iso.weekBasedYear())

    private fun mondayOfWeek(year: Int, week: Int): LocalDate =
        LocalDate.of(year, 1, 4).with(iso.weekOfWeekBasedYear(), week.toLong()).with(DayOfWeek.MONDAY)

    data class Period(val year: Int, val number: Int, val start: LocalDate, val end: LocalDate, val firstWeek: Int, val lastWeek: Int) {
        val weeks get() = lastWeek - firstWeek + 1
    }

    /** Блок из 4 недель подряд: 1–4, 5–8 … 49–52. 53-я неделя (если есть) — отдельный блок 14. */
    fun periodRange(year: Int, number: Int): Period {
        val firstWeek = (number - 1) * 4 + 1
        val lastWeek = minOf(number * 4, weeksInYear(year))
        return Period(year, number, mondayOfWeek(year, firstWeek), mondayOfWeek(year, lastWeek).plusDays(6), firstWeek, lastWeek)
    }

    private fun blocksOf(year: Int): List<Period> =
        (1..(if (weeksInYear(year) == 53) 14 else 13)).map { periodRange(year, it) }

    /** Блоки, которые заканчиваются в этом месяце: каждый блок считается ровно один раз. */
    fun periodsFor(ym: YearMonth): List<Period> =
        (ym.year - 1..ym.year + 1).flatMap { blocksOf(it) }
            .filter { YearMonth.from(it.end) == ym }
            .sortedBy { it.start }

    /** Блок, который заканчивается на неделе с этим понедельником (или null). */
    fun periodEndingAt(monday: LocalDate): Period? {
        val w = isoWeek(monday)
        val y = weekYear(monday)
        return if (w % 4 == 0 || w == weeksInYear(y)) periodRange(y, (w - 1) / 4 + 1) else null
    }

    /** Сумма минут за пн–сб в диапазоне дат. */
    fun sumRange(data: ShiftData, from: LocalDate, to: LocalDate): Int =
        data.minutes.entries.sumOf { (k, v) ->
            val d = runCatching { LocalDate.parse(k) }.getOrNull()
            if (d != null && !d.isBefore(from) && !d.isAfter(to) && d.dayOfWeek != DayOfWeek.SUNDAY) v else 0
        }

    fun periodLabel(ym: YearMonth): String? {
        val ps = periodsFor(ym)
        if (ps.isEmpty()) return null
        return ps.joinToString(" + ") { if (it.firstWeek == it.lastWeek) "${it.firstWeek}" else "${it.firstWeek}–${it.lastWeek}" }
    }

    /** Период итога по выбранному режиму. */
    fun period(data: ShiftData, ym: YearMonth): Pair<LocalDate, LocalDate> {
        if (data.totalMode == "weeks") {
            val ps = periodsFor(ym)
            if (ps.isNotEmpty()) return ps.first().start to ps.last().end
        }
        return ym.atDay(1) to ym.atEndOfMonth()
    }

    /** Итог по выбранному режиму: по месяцу или по неделям листа (пн–сб). */
    fun total(data: ShiftData, ym: YearMonth): Int {
        val (from, to) = period(data, ym)
        return data.minutes.entries.sumOf { (k, v) ->
            val d = runCatching { LocalDate.parse(k) }.getOrNull()
            if (d != null && !d.isBefore(from) && !d.isAfter(to) && d.dayOfWeek != java.time.DayOfWeek.SUNDAY) v else 0
        }
    }

    fun workDays(data: ShiftData, ym: YearMonth): Int {
        val (from, to) = period(data, ym)
        return data.minutes.keys.count { k ->
            val d = runCatching { LocalDate.parse(k) }.getOrNull()
            d != null && !d.isBefore(from) && !d.isAfter(to) && d.dayOfWeek != java.time.DayOfWeek.SUNDAY
        }
    }

    fun monthTotal(data: ShiftData, year: Int, month: Int): Int =
        data.minutes.entries.sumOf { (k, v) ->
            val d = runCatching { LocalDate.parse(k) }.getOrNull()
            if (d != null && d.year == year && d.monthValue == month) v else 0
        }
}
