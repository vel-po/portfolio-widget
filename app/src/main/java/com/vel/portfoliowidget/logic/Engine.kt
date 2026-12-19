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
import com.vel.portfoliowidget.data.yahooSymbol
import com.vel.portfoliowidget.data.AlertState
import com.vel.portfoliowidget.data.LogEntry
import com.vel.portfoliowidget.data.Mode
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.net.LocationHelper
import com.vel.portfoliowidget.net.Market
import com.vel.portfoliowidget.net.Weather
import com.vel.portfoliowidget.widget.WidgetRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import com.vel.portfoliowidget.data.Defaults
import com.vel.portfoliowidget.data.NewsItem
import com.vel.portfoliowidget.net.News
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

    /** Только котировки, параллельно — для режима реального времени. */
    suspend fun fetchQuotes(ctx: Context) = coroutineScope {
        val d = Store.get(ctx)
        val symbols = (d.stocks.map { it.symbol } + d.options.map { it.symbol } + d.options.mapNotNull { it.yahooSymbol() } +
            Defaults.pulse.map { it.first }).distinct()
        val got = symbols.map { s -> async(Dispatchers.IO) { s to Market.quote(s) } }.awaitAll()
            .mapNotNull { (s, q) -> q?.let { s to it } }.toMap()
        Store.update(ctx) { cur -> cur.copy(quotes = cur.quotes + got, lastUpdate = System.currentTimeMillis()) }
    }

    /** Полное обновление: котировки, раз в день цели аналитиков и даты отчётов, раз в час новости. */
    /** Недвижимость: раз в день или сразу после добавления объекта. */
    fun fetchEstate(ctx: Context) {
        val d = Store.get(ctx)
        if (d.properties.isEmpty()) return
        val today = LocalDate.now().toString()
        val fresh = d.lastPropFetchDay != today
        val todo = d.properties.filter { fresh || it.found == null && it.error == null }
        val needRub = d.properties.any { it.currency == "RUB" } && (fresh || d.rubPerEur == null)
        if (todo.isEmpty() && !needRub) return
        val pbk = if (fresh || d.pbk.isEmpty()) runCatching { com.vel.portfoliowidget.net.Estate.pbk() }.getOrNull()?.takeIf { it.isNotEmpty() } else null
        val rub = if (needRub) com.vel.portfoliowidget.net.Estate.rubPerEur() else null
        val upd = todo.associate { it.id to runCatching { com.vel.portfoliowidget.net.Estate.refresh(it) }.getOrElse { e -> it.copy(error = "Нет связи: ${e.message}") } }
        Store.update(ctx) { cur ->
            cur.copy(
                properties = cur.properties.map { p -> upd[p.id]?.let { u -> u.copy(name = p.name, address = p.address, purchasePrice = p.purchasePrice, purchaseDate = p.purchaseDate, manualValue = p.manualValue, share = p.share, mortgage = p.mortgage, currency = p.currency, area = p.area, rooms = p.rooms, ppm = p.ppm, ppmNote = p.ppmNote) } ?: p },
                rubPerEur = rub ?: cur.rubPerEur,
                pbk = pbk ?: cur.pbk,
                lastPropFetchDay = if (fresh) today else cur.lastPropFetchDay,
            )
        }
    }

    suspend fun fetch(ctx: Context) {
        Store.update(ctx) { Defaults.migrate(it) }
        fetchQuotes(ctx)
        val d = Store.get(ctx)
        val today = LocalDate.now().toString()
        val usStocks = d.stocks.filter { !it.symbol.contains('.') && it.mode != Mode.LEVELS }

        // Отчёты: раз в день.
        var earnings: Map<String, String>? = null
        if (d.lastEarningsFetchDay != today) {
            earnings = Market.earnings(d.stocks.filter { it.earningsAuto && !it.symbol.contains('.') }.map { it.symbol })
        }
        // Цели аналитиков: раз в день.
        var analysts: Map<String, Market.Analyst>? = null
        if (d.lastAnalystFetchDay != today) {
            analysts = Market.analysts(usStocks.map { it.symbol }).takeIf { it.isNotEmpty() }
        }
        // Цены за год и дивиденды: раз в день (для сравнения с рынком и дивидендов).
        var hist: Map<String, Pair<List<com.vel.portfoliowidget.data.Point>, List<com.vel.portfoliowidget.data.Div>>>? = null
        if (d.lastHistoryDay != today) {
            val syms = (d.stocks.filter { (it.shares ?: 0.0) > 0 }.map { it.symbol } + listOf(d.settings.benchmark, "^GSPC", "^IXIC", "EURUSD=X")).distinct()
            hist = coroutineScope {
                syms.map { s -> async(Dispatchers.IO) { s to Market.yearHistory(s) } }.awaitAll()
            }.mapNotNull { (s, h) -> h?.let { s to it } }.toMap().takeIf { it.isNotEmpty() }
                ?.let { m ->
                    // индексы за 10 лет — для сравнения «за всё время»
                    m + listOf("^GSPC", "^IXIC").mapNotNull { s -> Market.yearHistory(s, "10y")?.let { "all:$s" to (it.first.filterIndexed { i, _ -> i % 5 == 0 || i == it.first.size - 1 } to emptyList()) } }
                }
        }
        // Мини-графики: раз в час.
        var sparks: Map<String, List<Double>>? = null
        if (System.currentTimeMillis() - d.lastSparkFetch > 60 * 60 * 1000L) {
            sparks = coroutineScope {
                d.stocks.map { s -> async(Dispatchers.IO) { s.symbol to Market.spark(s.symbol) } }.awaitAll()
            }.filter { it.second.size > 2 }.toMap().takeIf { it.isNotEmpty() }
        }
        // Новости: раз в час.
        var news: List<NewsItem>? = null
        fetchEstate(ctx)
        if (System.currentTimeMillis() - d.lastNewsFetch > 60 * 60 * 1000L) {
            news = fetchNews(d)
        }

        Store.update(ctx) { cur ->
            cur.copy(
                lastEarningsFetchDay = if (earnings != null) today else cur.lastEarningsFetchDay,
                lastAnalystFetchDay = if (analysts != null) today else cur.lastAnalystFetchDay,
                news = news ?: cur.news,
                sparks = sparks ?: cur.sparks,
                history = hist?.mapValues { it.value.first } ?: cur.history,
                dividends = hist?.mapValues { it.value.second } ?: cur.dividends,
                lastHistoryDay = if (hist != null) today else cur.lastHistoryDay,
                lastSparkFetch = if (sparks != null) System.currentTimeMillis() else cur.lastSparkFetch,
                lastNewsFetch = if (news != null) System.currentTimeMillis() else cur.lastNewsFetch,
                stocks = cur.stocks.map { s ->
                    var x = s
                    val date = earnings?.get(s.symbol)
                    if (s.earningsAuto && date != null) x = x.copy(earningsDate = date)
                    analysts?.get(s.symbol)?.let { a ->
                        x = x.copy(
                            analystTarget = a.target, analystCount = a.count, analystRec = a.rec,
                            epsActual = a.epsActual, epsEstimate = a.epsEstimate, epsSurprise = a.epsSurprise, epsQuarter = a.epsQuarter,
                        )
                    }
                    x
                },
            )
        }
    }

    private fun fetchNews(d: com.vel.portfoliowidget.data.AppData): List<NewsItem>? {
        val topics = d.stocks.filter { it.mode != Mode.NONE || it.symbol == "RXRX" }
            .map { Fmt.ticker(it.symbol) to newsQuery(it) } + Defaults.macroTopics
        val raw = topics.flatMap { (topic, q) -> News.rss(q, max = 4).map { topic to it } }
        if (raw.isEmpty()) return null
        val unique = raw.distinctBy { it.second.title }.sortedByDescending { it.second.time }.take(60)
        val ru = unique.chunked(15).flatMap { chunk -> News.translate(chunk.map { it.second.title }) }
        return unique.mapIndexed { i, (topic, r) ->
            NewsItem(ru.getOrElse(i) { r.title }, r.title, r.link, r.source, r.time, topic, News.rate(r.title), r.sourceUrl)
        }
    }

    private fun newsQuery(s: com.vel.portfoliowidget.data.Stock): String = when (Fmt.ticker(s.symbol)) {
        "NU" -> "Nu Holdings Nubank"
        "TSM" -> "TSMC stock"
        "GOOGL" -> "Alphabet Google stock"
        "VUAA" -> "S&P 500"
        "GRID" -> "smart grid stocks"
        "EGLN" -> "gold price"
        "UNIC" -> "memory chip stocks DRAM HBM"
        else -> "${s.name} stock"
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
                when {
                    o.covered && level == 2 -> "⚠️ $name — цена у страйка, акции могут забрать"
                    o.covered -> "$name — цена подходит к страйку"
                    level == 2 -> "⚠️ $name — пора действовать"
                    else -> "$name — в деньгах"
                },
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
            Store.update(ctx) { it.copy(summaryTitle = title, summaryText = text, summaryTime = System.currentTimeMillis()) }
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
        val title = "Сводка за сутки · " + java.time.format.DateTimeFormatter.ofPattern("d MMMM", java.util.Locale("ru")).format(LocalDate.now())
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
        val dayAgo = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        val fresh = d.news.filter { it.time >= dayAgo }
        if (fresh.isNotEmpty()) {
            parts += "Новости: 🟢 ${fresh.count { it.rating == 2 }} · 🟡 ${fresh.count { it.rating == 1 }} · 🔴 ${fresh.count { it.rating == 0 }}."
            fresh.filter { it.rating == 0 }.take(3).forEach { parts += "🔴 ${it.topic}: ${it.title}" }
            fresh.filter { it.rating == 2 }.take(2).forEach { parts += "🟢 ${it.topic}: ${it.title}" }
        }
        parts += if (inZone.isEmpty()) "В зоне покупки пока ничего." else "В зоне покупки: " + inZone.joinToString(", ") + "."
        if (movers.isNotEmpty()) parts += "Подешевели за день: " + movers.joinToString(", ") { "${it.first} ${Fmt.pct(it.second, 1)}" } + "."
        val soon = d.stocks.mapNotNull { s ->
            val date = s.earningsDate ?: return@mapNotNull null
            val days = Calc.daysLeft(date) ?: return@mapNotNull null
            if (days in 0..7) "${Fmt.ticker(s.symbol)} ($date)" else null
        }
        if (soon.isNotEmpty()) parts += "Отчёты на неделе: " + soon.joinToString(", ") + "."
        return title to parts.joinToString("\n")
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
