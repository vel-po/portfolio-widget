package com.vel.portfoliowidget.data

import com.vel.portfoliowidget.ui.calcPortfolio
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/**
 * Доходность портфеля так, как её считает IBKR (TWR — взвешенная по времени).
 * Ряд стартует с истории счёта из IBKR (17.12.2025–18.12.2026), дальше приложение продолжает его само:
 * индекс растёт и падает вместе со стоимостью портфеля, а когда вы меняете позиции или наличные
 * (докупили, пополнили, продали), индекс не прыгает — меняется только база. Ровно так IBKR
 * отделяет пополнения от заработка.
 */
object Twr {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val START: LocalDate = LocalDate.of(2025, 12, 17)
    private const val SEED = "1.,1.006728,1.022726,1.028726,1.034843,1.038591,1.038555,1.042699,1.037097,1.037621,1.036549,1.036597,1.06201,1.071499,1.083607,1.079601,1.077078,1.089926,1.094963,1.098725,1.096403,1.115812,1.116878,1.112076,1.078297,1.100887,1.104303,1.102225,1.095595,1.092593,1.104353,1.097117,1.088269,1.101799,1.090733,1.058252,1.050673,1.090359,1.095523,1.093894,1.105183,1.085526,1.086053,1.087381,1.085929,1.100797,1.102107,1.112131,1.103363,1.126111,1.132673,1.111358,1.10102,1.111206,1.088109,1.10108,1.089726,1.060573,1.08486,1.092594,1.099694,1.078779,1.082084,1.087963,1.096402,1.090358,1.075798,1.056129,1.067639,1.06165,1.088227,1.055213,1.03614,1.027995,1.065493,1.077759,1.079737,1.081653,1.084903,1.084716,1.11607,1.118053,1.119565,1.127718,1.151275,1.1566,1.158223,1.176613,1.1699,1.164977,1.20402,1.203564,1.239083,1.241476,1.22006,1.22338,1.258976,1.262558,1.257404,1.264289,1.316075,1.299303,1.305701,1.298567,1.289129,1.313056,1.333413,1.297797,1.288981,1.280423,1.311344,1.332032,1.331893,1.327275,1.353201,1.347926,1.365378,1.357883,1.387772,1.376933,1.368775,1.379069,1.321988,1.325742,1.315412,1.27611,1.313089,1.336433,1.380775,1.362976,1.372793,1.410344,1.407942,1.396662,1.357656,1.357216,1.353185,1.343968,1.371129,1.400548,1.383665,1.364623,1.36489,1.393143,1.369212,1.365319,1.377803,1.385477,1.36281,1.374889,1.374118,1.341504,1.32444,1.33903,1.368435,1.366576,1.338334,1.323698,1.32268,1.312233,1.270963,1.308282,1.334631,1.366951,1.393493,1.377247,1.378244,1.37473,1.370124,1.36389,1.374079,1.381688,1.391074,1.38373,1.353195,1.343192,1.333035,1.343609,1.334885,1.350403,1.351388,1.361938,1.350753,1.341125,1.328739,1.346146,1.357768,1.366785,1.365712,1.37417,1.357352,1.346718,1.358918,1.342101,1.333652,1.339711,1.3646,1.371765,1.412429,1.421368,1.400739,1.401735,1.404181,1.375585,1.385309,1.392803,1.413156,1.434452,1.480476,1.48943,1.481906,1.458003,1.475342,1.468507,1.457169,1.42189,1.410356,1.380646,1.392651,1.39546,1.402854,1.3665,1.370809,1.34421,1.36508,1.362759,1.333874,1.290881,1.281577,1.289978,1.29734,1.23993,1.272573,1.293438,1.285977,1.32396,1.31091,1.324002,1.281622,1.259811,1.257729,1.224161,1.151469,1.252906,1.219686,1.211658,1.219625,1.24999,1.281385,1.305958,1.289908,1.294945,1.255207,1.227085,1.218648,1.24128,1.204061,1.213085,1.203663,1.184159,1.210072,1.266154,1.288716"

    fun ms(d: LocalDate): Long = d.atStartOfDay(zone).toInstant().toEpochMilli()
    fun day(t: Long): LocalDate = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate()

    /** История из IBKR: по одной точке на рабочий день. */
    fun seed(): List<Point> {
        val vals = SEED.split(',').map { it.toDouble() }
        val out = ArrayList<Point>(vals.size)
        var d = START
        vals.forEachIndexed { i, v ->
            if (i > 0) { d = d.plusDays(1); while (d.dayOfWeek == DayOfWeek.SATURDAY || d.dayOfWeek == DayOfWeek.SUNDAY) d = d.plusDays(1) }
            out += Point(ms(d), v)
        }
        return out
    }

    /** Что считается «составом» портфеля: если поменялось — это пополнение/сделка, а не доходность. */
    private fun signature(d: AppData, noPrice: List<String>): String = buildString {
        d.stocks.filter { (it.shares ?: 0.0) > 0 }.sortedBy { it.symbol }.forEach { append(it.symbol).append(':').append(it.shares).append(';') }
        append("cash=").append(d.settings.cashEur).append(';')
        d.options.filter { it.covered }.sortedBy { it.id }.forEach { append("opt").append(it.id).append(':').append(it.contracts).append(';') }
        append("np=").append(noPrice.sorted().joinToString(","))
    }

    /** Текущее значение индекса (1.0 = 17.12.2025). */
    fun current(d: AppData): Double? {
        val base = d.twrBaseIdx ?: return d.twr.lastOrNull()?.c
        val bv = d.twrBaseValue ?: return base
        val v = calcPortfolio(d, true).value
        return if (v > 0 && bv > 0) base * v / bv else base
    }

    /** Вызывается при каждом изменении данных: продлевает ряд или переносит базу. */
    fun track(prev: AppData, next: AppData): AppData {
        var d = next
        if (d.twr.isEmpty()) {
            val s = seed()
            d = d.copy(twr = s, twrBaseIdx = s.last().c, twrBaseValue = null)
        }
        val calc = calcPortfolio(d, true)
        if (calc.value <= 0 || d.quotes.isEmpty()) return d
        val sig = signature(d, calc.noPrice)
        if (d.twrBaseValue == null || sig != d.twrSig) {
            val idxNow = if (d.twrBaseValue == null) d.twrBaseIdx ?: d.twr.last().c else current(prev) ?: d.twr.last().c
            return d.copy(twrBaseIdx = idxNow, twrBaseValue = calc.value, twrSig = sig)
        }
        val idx = d.twrBaseIdx!! * calc.value / d.twrBaseValue!!
        val today = LocalDate.now(zone)
        if (today.dayOfWeek == DayOfWeek.SATURDAY || today.dayOfWeek == DayOfWeek.SUNDAY) return d
        val t = ms(today)
        val pts = d.twr.toMutableList()
        if (pts.isNotEmpty() && pts.last().t >= t) pts[pts.size - 1] = Point(pts.last().t, idx) else pts += Point(t, idx)
        return d.copy(twr = pts)
    }

    private fun at(pts: List<Point>, t: Long): Double? = pts.lastOrNull { it.t <= t }?.c ?: pts.firstOrNull()?.c

    /** Доходность за период, %: 1m, ytd, 1y, all. */
    fun ret(d: AppData, period: String): Double? {
        val pts = d.twr.ifEmpty { return null }
        val now = current(d) ?: return null
        val today = LocalDate.now(zone)
        val from = when (period) {
            "1m" -> today.minusMonths(1)
            "ytd" -> LocalDate.of(today.year - 1, 12, 31)
            "1y" -> today.minusYears(1)
            else -> null
        }
        if (from == null) {
            val st = d.settings
            val asOf = parse(st.incepAsOf)
            if (st.incepRet != null && asOf != null) {
                val b = at(pts, ms(asOf)) ?: return null
                return ((1 + st.incepRet / 100) * now / b - 1) * 100
            }
            return (now / pts.first().c - 1) * 100
        }
        val base = at(pts, ms(from)) ?: return null
        return (now / base - 1) * 100
    }

    /** Просадка: (сейчас от пика, худшая за последний год), %. */
    fun drawdown(d: AppData): Pair<Double, Double>? {
        val from = ms(LocalDate.now(zone).minusYears(1))
        val pts = d.twr.filter { it.t >= from }.map { it.c } + listOfNotNull(current(d))
        if (pts.size < 5) return null
        var peak = pts.first(); var worst = 0.0
        pts.forEach { if (it > peak) peak = it; worst = minOf(worst, (it / peak - 1) * 100) }
        return (pts.last() / peak - 1) * 100 to worst
    }

    fun parse(s: String): LocalDate? = runCatching {
        val p = s.trim().split('.', '-', '/')
        if (p[0].length == 4) LocalDate.of(p[0].toInt(), p[1].toInt(), p[2].toInt())
        else LocalDate.of(p[2].toInt(), p[1].toInt(), p[0].toInt())
    }.getOrNull()

    fun startDate(d: AppData): LocalDate =
        (if (d.settings.incepRet != null) parse(d.settings.incepStart) else null)
            ?: d.twr.firstOrNull()?.let { day(it.t) } ?: START
}
