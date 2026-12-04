package com.vel.portfoliowidget.logic

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.vel.portfoliowidget.data.AlertState
import com.vel.portfoliowidget.data.LogEntry
import com.vel.portfoliowidget.data.Mode
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.net.LocationHelper
import com.vel.portfoliowidget.net.Market
import com.vel.portfoliowidget.net.Weather
import com.vel.portfoliowidget.widget.WidgetRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.concurrent.TimeUnit

object Scheduler {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensure(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).setConstraints(net).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("pw_update", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun refreshNow(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(net).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("pw_now", ExistingWorkPolicy.REPLACE, req)
    }
}

class UpdateWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        runCatching { Engine.fetch(applicationContext) }
        runCatching { Engine.evaluate(applicationContext) }
        WidgetRenderer.updateAll(applicationContext)
        Result.success()
    }
}

object Engine {

    /** Загрузить котировки, погоду и даты отчётов. */
    fun fetch(ctx: Context) {
        val d = Store.get(ctx)
        val today = LocalDate.now().toString()

        val symbols = (d.stocks.map { it.symbol } + d.options.map { it.symbol }).distinct()
        val quotes = d.quotes.toMutableMap()
        for (s in symbols) Market.quote(s)?.let { quotes[s] = it }

        // Погода: геопозиция, если разрешена, иначе город из настроек.
        val st = d.settings
        var lat = st.cityLat
        var lon = st.cityLon
        var city = st.city
        var gpsLat = d.gpsLat
        var gpsLon = d.gpsLon
        var gpsCity = d.gpsCity
        if (st.useGps) {
            val loc = LocationHelper.last(ctx)
            if (loc != null) {
                gpsLat = loc.latitude
                gpsLon = loc.longitude
                gpsCity = LocationHelper.cityName(ctx, loc.latitude, loc.longitude) ?: gpsCity
            }
            if (gpsLat != null && gpsLon != null) {
                lat = gpsLat
                lon = gpsLon
                city = gpsCity ?: "Моё место"
            }
        }
        val weather = Weather.fetch(lat, lon, city) ?: d.weather

        // Отчёты: раз в день.
        var earnings: Map<String, String>? = null
        if (d.lastEarningsFetchDay != today) {
            val auto = d.stocks.filter { it.earningsAuto && !it.symbol.contains('.') }.map { it.symbol }
            earnings = Market.earnings(auto)
        }

        Store.update(ctx) { cur ->
            cur.copy(
                quotes = quotes,
                weather = weather,
                gpsLat = gpsLat,
                gpsLon = gpsLon,
                gpsCity = gpsCity,
                lastUpdate = System.currentTimeMillis(),
                lastEarningsFetchDay = if (earnings != null) today else cur.lastEarningsFetchDay,
                stocks = if (earnings == null) cur.stocks else cur.stocks.map { s ->
                    val date = earnings[s.symbol]
                    if (s.earningsAuto && date != null) s.copy(earningsDate = date) else s
                },
            )
        }
    }

    /** Проверить все сигналы и отправить уведомления. */
    fun evaluate(ctx: Context) {
        val d = Store.get(ctx)
        val st = d.settings
        val now = System.currentTimeMillis()
        val today = LocalDate.now()
        val quiet = Calc.isQuiet(st)
        val deliver = st.notificationsOn && !quiet

        val alerts = d.alerts.toMutableMap()
        val notified = d.notifiedKeys.toMutableSet()
        val events = mutableListOf<Event>()

        // --- Акции и ETF ---
        val liveKeys = mutableSetOf<String>()
        for (s in d.stocks) {
            val q = d.quotes[s.symbol] ?: continue
            val key = "stk:" + s.symbol
            val lvl = Calc.level(s, q.price, st)
            if (lvl < 0) continue
            liveKeys += key
            val prev = alerts[key] ?: AlertState()
            val t = Fmt.ticker(s.symbol)
            val priceTxt = Fmt.money(q.price, q.currency)
            val detail = if (s.mode == Mode.FAIR && s.fairValue != null) {
                val disc = (1 - q.price / s.fairValue) * 100
                "$priceTxt — на ${String.format(java.util.Locale.US, "%.0f", disc)}% ниже справедливой (${Fmt.money(s.fairValue, q.currency)})"
            } else {
                val lv = if (lvl == 2) s.strongLevel else s.buyLevel
                "$priceTxt — ниже уровня ${lv?.let { Fmt.money(it, q.currency) } ?: ""}"
            }
            fun make(level: Int, again: Boolean = false) = Event(
                key, level,
                if (level == 2) "🔔 $t — идеальная цена" + (if (again) " (напоминание)" else "") else "$t в зоне покупки",
                detail, s.symbol,
            )
            when {
                lvl > prev.level -> if (deliver) {
                    events += make(lvl)
                    alerts[key] = AlertState(lvl, null)
                }
                lvl < prev.level -> {
                    // небольшой запас, чтобы сигнал не дёргался у самого порога
                    if (Calc.level(s, q.price, st, slack = 1.0) < prev.level) alerts[key] = AlertState(lvl, null)
                }
                lvl == 2 && prev.remindAt != null && now >= prev.remindAt -> if (deliver) {
                    events += make(2, again = true)
                    alerts[key] = prev.copy(remindAt = null)
                }
            }
        }

        // --- Опционы ---
        for (o in d.options) {
            val q = d.quotes[o.symbol] ?: continue
            val days = Calc.daysLeft(o.expiry, today) ?: continue
            if (days < 0) continue
            val key = "opt:" + o.id
            liveKeys += key
            val lvl = Calc.optionLevel(o, q.price)
            val prev = alerts[key] ?: AlertState()
            val name = "${Fmt.ticker(o.symbol)} ${o.type} ${trim(o.strike)}"
            val left = "до экспирации $days ${Calc.daysWord(days)}"
            fun make(level: Int) = Event(
                key, level,
                if (level == 2) "⚠️ $name — пора действовать" else "$name — в деньгах",
                "Цена ${Fmt.money(q.price, q.currency)}, страйк ${trim(o.strike)}, сигнал ${trim(Calc.optionAlertPrice(o))} · $left",
                o.symbol,
            )
            when {
                lvl > prev.level -> if (deliver) {
                    events += make(lvl)
                    alerts[key] = AlertState(lvl, null)
                }
                lvl < prev.level -> {
                    if (Calc.optionLevel(o, q.price, slackPct = 1.0) < prev.level) alerts[key] = AlertState(lvl, null)
                }
                lvl == 2 && prev.remindAt != null && now >= prev.remindAt -> if (deliver) {
                    events += make(2)
                    alerts[key] = prev.copy(remindAt = null)
                }
            }
            // Напоминание за день до экспирации и в день экспирации.
            if (days <= 1 && deliver) {
                val k = "exp:${o.id}:${o.expiry}:$days"
                if (k !in notified) {
                    notified += k
                    val itm = Calc.inTheMoney(o, q.price)
                    events += Event(
                        k, if (itm) 2 else 1,
                        "$name — экспирация " + (if (days == 0L) "сегодня" else "завтра"),
                        if (itm) "Опцион в деньгах: цена ${Fmt.money(q.price, q.currency)}" else "Опцион вне денег: цена ${Fmt.money(q.price, q.currency)}",
                        o.symbol,
                    )
                }
            }
        }
        alerts.keys.retainAll(liveKeys)

        // --- Отчёты компаний ---
        if (deliver) {
            for (s in d.stocks) {
                val date = s.earningsDate ?: continue
                val days = Calc.daysLeft(date, today) ?: continue
                if (days < 0 || days > st.earningsDaysBefore) continue
                val k = "ern:${s.symbol}:$date"
                if (k in notified) continue
                notified += k
                val whenTxt = when (days) { 0L -> "сегодня"; 1L -> "завтра"; else -> "через $days ${Calc.daysWord(days)}" }
                events += Event(k, 0, "${Fmt.ticker(s.symbol)}: отчёт $whenTxt", "${s.name} отчитывается $date. В эти дни цена может сильно скакать.", s.symbol)
            }
        }

        // --- Отправка ---
        val loud = events.filter { it.level == 2 }
        val soft = events.filter { it.level == 1 }
        val info = events.filter { it.level == 0 }
        Notifier.alarm(ctx, loud, st.soundOn)
        soft.forEach { Notifier.quiet(ctx, it) }
        info.forEach { Notifier.quiet(ctx, it, Notifier.CH_INFO) }

        // --- Утренняя сводка ---
        var summaryDay = d.lastSummaryDay
        val minute = LocalTime.now().let { it.hour * 60 + it.minute }
        if (st.summaryEnabled && deliver && minute >= st.summaryTime && summaryDay != today.toString()) {
            summaryDay = today.toString()
            val (title, text) = summaryText(d)
            Notifier.summary(ctx, title, text)
            events += Event("summary", 0, title, text)
        }

        val newLogs = events.map { LogEntry(now, it.title + " — " + it.text) }
        Store.update(ctx) { cur ->
            cur.copy(
                alerts = alerts,
                notifiedKeys = notified.toList().takeLast(300),
                lastSummaryDay = summaryDay,
                log = (newLogs.reversed() + cur.log).take(300),
            )
        }
    }

    fun summaryText(d: com.vel.portfoliowidget.data.AppData): Pair<String, String> {
        val st = d.settings
        val w = d.weather
        val title = if (w != null) {
            "Доброе утро · ${Weather.icon(w.code)} ${Math.round(w.temp)}° ${w.city}"
        } else "Доброе утро"
        val inZone = d.stocks.mapNotNull { s ->
            val q = d.quotes[s.symbol] ?: return@mapNotNull null
            val v = Calc.view(s, q, st)
            if (v.level >= 1) "${Fmt.ticker(s.symbol)} ${v.value}" else null
        }
        val movers = d.stocks.mapNotNull { s ->
            val q = d.quotes[s.symbol] ?: return@mapNotNull null
            val pc = q.prevClose ?: return@mapNotNull null
            val ch = (q.price / pc - 1) * 100
            if (ch <= -2) Fmt.ticker(s.symbol) to ch else null
        }.sortedBy { it.second }.take(5)
        val parts = mutableListOf<String>()
        if (w != null) parts += "${Weather.describe(w.code)}, днём ${Math.round(w.todayMax)}°/${Math.round(w.todayMin)}°."
        parts += if (inZone.isEmpty()) "В зоне покупки пока ничего." else "В зоне покупки: " + inZone.joinToString(", ") + "."
        if (movers.isNotEmpty()) parts += "Подешевели за день: " + movers.joinToString(", ") { "${it.first} ${Fmt.pct(it.second, 1)}" } + "."
        val soon = d.stocks.mapNotNull { s ->
            val date = s.earningsDate ?: return@mapNotNull null
            val days = Calc.daysLeft(date) ?: return@mapNotNull null
            if (days in 0..7) "${Fmt.ticker(s.symbol)} ($date)" else null
        }
        if (soon.isNotEmpty()) parts += "Отчёты на неделе: " + soon.joinToString(", ") + "."
        return title to parts.joinToString(" ")
    }

    /** Отложить сигнал: на час или до утра. */
    fun snooze(ctx: Context, keys: List<String>, tomorrow: Boolean) {
        val st = Store.get(ctx).settings
        val at = if (tomorrow) {
            val m = maxOf(st.summaryTime, if (st.quietEnabled) st.quietEnd else 0)
            LocalDateTime.of(LocalDate.now().plusDays(1), LocalTime.of(m / 60, m % 60))
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        } else System.currentTimeMillis() + 60 * 60 * 1000
        Store.update(ctx) { cur ->
            val a = cur.alerts.toMutableMap()
            keys.filter { it.startsWith("stk:") || it.startsWith("opt:") }.forEach { k ->
                val s = a[k] ?: AlertState(2)
                a[k] = s.copy(remindAt = at)
            }
            cur.copy(
                alerts = a,
                log = (listOf(LogEntry(System.currentTimeMillis(), "Отложено " + (if (tomorrow) "до утра" else "на час") + ": " + keys.joinToString { it.substringAfter(':') })) + cur.log).take(300),
            )
        }
    }

    private fun trim(v: Double): String =
        if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.2f", v)
}
