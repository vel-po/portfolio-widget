package com.vel.portfoliowidget.net

import com.vel.portfoliowidget.data.DayForecast
import com.vel.portfoliowidget.data.Quote
import com.vel.portfoliowidget.data.WeatherData
import org.json.JSONObject
import java.io.IOException
import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

object Http {
    private const val UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Mobile Safari/537.36"

    fun get(url: String, ua: String = UA, lang: String? = null): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", ua)
        c.setRequestProperty("Accept", "*/*")
        lang?.let { c.setRequestProperty("Accept-Language", it) }
        try {
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val body = stream?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("HTTP $code")
            return body
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/** Котировки и история цен: бесплатный Yahoo Finance (задержка около 15 минут). */
object Market {
    fun quote(symbol: String): Quote? = runCatching {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/${Http.enc(symbol)}?range=1d&interval=15m"
        val meta = JSONObject(Http.get(url)).getJSONObject("chart").getJSONArray("result")
            .getJSONObject(0).getJSONObject("meta")
        val price = meta.getDouble("regularMarketPrice")
        val prev = when {
            meta.has("previousClose") -> meta.getDouble("previousClose")
            meta.has("chartPreviousClose") -> meta.getDouble("chartPreviousClose")
            else -> null
        }
        val t = meta.optLong("regularMarketTime", 0L).takeIf { it > 0 }?.times(1000) ?: System.currentTimeMillis()
        Quote(price, prev, meta.optString("currency", "USD"), t)
    }.getOrNull()

    /** Дневные цены закрытия за полгода, для графика. */
    fun history(symbol: String): List<Double> = runCatching {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/${Http.enc(symbol)}?range=6mo&interval=1d"
        val r = JSONObject(Http.get(url)).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val closes = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).getJSONArray("close")
        (0 until closes.length()).mapNotNull { i -> if (closes.isNull(i)) null else closes.getDouble(i) }
    }.getOrDefault(emptyList())

    @Volatile private var crumbCache: String? = null

    /** Yahoo требует cookie + crumb для части данных. */
    private fun crumb(): String {
        crumbCache?.let { return it }
        if (CookieHandler.getDefault() == null) {
            CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        }
        runCatching { Http.get("https://fc.yahoo.com") } // ставит cookie, сам ответ не нужен
        val c = Http.get("https://query2.finance.yahoo.com/v1/test/getcrumb").trim()
        require(c.isNotEmpty() && !c.contains("<"))
        crumbCache = c
        return c
    }

    data class Analyst(
        val target: Double?, val count: Int?, val rec: String?,
        val epsActual: Double? = null, val epsEstimate: Double? = null, val epsSurprise: Double? = null, val epsQuarter: String? = null,
    )

    /** Дневные цены за год и дивиденды за год. */
    fun yearHistory(symbol: String, range: String = "1y"): Pair<List<com.vel.portfoliowidget.data.Point>, List<com.vel.portfoliowidget.data.Div>>? = runCatching {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/${Http.enc(symbol)}?range=$range&interval=1d&events=div"
        val r = JSONObject(Http.get(url)).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val ts = r.getJSONArray("timestamp")
        val closes = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).getJSONArray("close")
        val pts = (0 until ts.length()).mapNotNull { i ->
            if (closes.isNull(i)) null else com.vel.portfoliowidget.data.Point(ts.getLong(i) * 1000, closes.getDouble(i))
        }
        val divs = mutableListOf<com.vel.portfoliowidget.data.Div>()
        r.optJSONObject("events")?.optJSONObject("dividends")?.let { d ->
            d.keys().forEach { k -> val o = d.getJSONObject(k); divs += com.vel.portfoliowidget.data.Div(o.getLong("date") * 1000, o.getDouble("amount")) }
        }
        pts to divs.sortedBy { it.t }
    }.getOrNull()

    /** Почасовые цены за 5 дней — для мини-графика. */
    fun spark(symbol: String): List<Double> = runCatching {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/${Http.enc(symbol)}?range=5d&interval=1h"
        val r = JSONObject(Http.get(url)).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val closes = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).getJSONArray("close")
        (0 until closes.length()).mapNotNull { i -> if (closes.isNull(i)) null else closes.getDouble(i) }
    }.getOrDefault(emptyList())

    /** Средняя цель аналитиков, их число и рекомендация (раз в день). */
    fun analysts(symbols: List<String>): Map<String, Analyst> {
        val out = mutableMapOf<String, Analyst>()
        val c = runCatching { crumb() }.getOrNull() ?: return out
        for (sym in symbols) runCatching {
            val url = "https://query2.finance.yahoo.com/v10/finance/quoteSummary/${Http.enc(sym)}?modules=financialData,earningsHistory&crumb=${Http.enc(c)}"
            val res = JSONObject(Http.get(url)).getJSONObject("quoteSummary").getJSONArray("result").getJSONObject(0)
            val fd = res.getJSONObject("financialData")
            fun raw(o: JSONObject?, k: String): Double? = o?.optJSONObject(k)?.let { if (it.has("raw")) it.getDouble("raw") else null }
            val last = res.optJSONObject("earningsHistory")?.optJSONArray("history")?.let { h -> if (h.length() > 0) h.getJSONObject(h.length() - 1) else null }
            out[sym] = Analyst(
                raw(fd, "targetMeanPrice"), raw(fd, "numberOfAnalystOpinions")?.toInt(), fd.optString("recommendationKey").ifBlank { null },
                raw(last, "epsActual"), raw(last, "epsEstimate"), raw(last, "surprisePercent")?.times(100),
                last?.optJSONObject("quarter")?.optString("fmt")?.ifBlank { null },
            )
        }
        return out
    }

    /** Даты ближайших отчётов. Возвращает символ -> yyyy-MM-dd, либо null при ошибке. */
    fun earnings(symbols: List<String>): Map<String, String>? = runCatching {
        if (symbols.isEmpty()) return emptyMap()
        val crumb = crumb()
        val url = "https://query2.finance.yahoo.com/v7/finance/quote?symbols=" +
            Http.enc(symbols.joinToString(",")) + "&crumb=" + Http.enc(crumb)
        val arr = JSONObject(Http.get(url)).getJSONObject("quoteResponse").getJSONArray("result")
        val today = LocalDate.now()
        val out = mutableMapOf<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val ts = listOf("earningsTimestampStart", "earningsTimestamp")
                .firstOrNull { o.has(it) }?.let { o.getLong(it) } ?: continue
            val date = Instant.ofEpochSecond(ts).atZone(ZoneId.systemDefault()).toLocalDate()
            if (!date.isBefore(today)) out[o.getString("symbol")] = date.toString()
        }
        out
    }.getOrNull()
}

/** Новости: Google News RSS, перевод заголовков на русский и простая цветовая оценка. */
object News {
    data class Raw(val title: String, val link: String, val source: String, val time: Long, val sourceUrl: String = "")

    fun rss(query: String, max: Int = 6): List<Raw> = runCatching {
        val url = "https://news.google.com/rss/search?q=${Http.enc(query)}+when:7d&hl=en-US&gl=US&ceid=US:en"
        val parser = android.util.Xml.newPullParser()
        parser.setInput(java.io.StringReader(Http.get(url)))
        val out = mutableListOf<Raw>()
        var inItem = false
        var tag = ""
        var title = ""; var link = ""; var src = ""; var date = ""; var srcUrl = ""
        var ev = parser.eventType
        while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT && out.size < max) {
            when (ev) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    tag = parser.name
                    if (tag == "item") { inItem = true; title = ""; link = ""; src = ""; date = ""; srcUrl = "" }
                    if (tag == "source" && inItem) srcUrl = parser.getAttributeValue(null, "url") ?: ""
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> if (inItem) when (tag) {
                    "title" -> title += parser.text
                    "link" -> link += parser.text
                    "source" -> src += parser.text
                    "pubDate" -> date += parser.text
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if (parser.name == "item") {
                        inItem = false
                        val t = runCatching {
                            java.time.ZonedDateTime.parse(date.trim(), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                        }.getOrDefault(System.currentTimeMillis())
                        // Google добавляет « - Источник» в конец заголовка
                        val clean = title.trim().removeSuffix(" - " + src.trim())
                        if (clean.isNotBlank()) out += Raw(clean, link.trim(), src.trim(), t, srcUrl.trim())
                    }
                    tag = ""
                }
            }
            ev = parser.next()
        }
        out
    }.getOrDefault(emptyList())

    /** Перевод на русский (бесплатный сервис Google Translate). При ошибке — оригинал. */
    fun translate(texts: List<String>): List<String> {
        if (texts.isEmpty()) return texts
        return runCatching {
            val joined = texts.joinToString("\n")
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=ru&dt=t&q=" + Http.enc(joined)
            val arr = org.json.JSONArray(Http.get(url)).getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until arr.length()) sb.append(arr.getJSONArray(i).optString(0))
            val lines = sb.toString().split("\n").map { it.trim() }
            if (lines.size == texts.size) lines else texts
        }.getOrDefault(texts)
    }

    private val good = listOf(
        "beat", "beats", "tops", "record", "raises", "raised", "upgrade", "upgraded", "surge", "soar", "jump", "rally",
        "approval", "approved", "wins", "strong", "growth", "buyback", "outperform", "rate cut", "cuts rates", "bullish", "higher target",
    )
    private val bad = listOf(
        "miss", "misses", "cut", "cuts", "downgrade", "downgraded", "plunge", "tumble", "slump", "fall", "falls", "drop", "sink",
        "probe", "investigation", "lawsuit", "sue", "fraud", "delay", "late", "ban", "tariff", "recall", "warning", "weak",
        "layoff", "short seller", "bearish", "rate hike", "hikes", "default", "resign",
    )

    /** 2 — хорошо (зелёный), 1 — следить (жёлтый), 0 — плохо (красный). */
    fun rate(englishTitle: String): Int {
        val t = " " + englishTitle.lowercase().replace(Regex("[^a-z0-9 ]"), " ") + " "
        val g = good.count { t.contains(" $it ") }
        val b = bad.count { t.contains(" $it ") }
        return when {
            g > b -> 2
            b > g -> 0
            else -> 1
        }
    }
}

/** Погода: бесплатный Open-Meteo, без ключей. */
object Weather {
    fun fetch(lat: Double, lon: Double, city: String): WeatherData? = runCatching {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=auto&forecast_days=5"
        val j = JSONObject(Http.get(url))
        val cur = j.getJSONObject("current")
        val d = j.getJSONObject("daily")
        val dates = d.getJSONArray("time")
        val max = d.getJSONArray("temperature_2m_max")
        val min = d.getJSONArray("temperature_2m_min")
        val codes = d.getJSONArray("weather_code")
        val days = (0 until dates.length()).map {
            DayForecast(dates.getString(it), max.getDouble(it), min.getDouble(it), codes.getInt(it))
        }
        WeatherData(
            city = city,
            temp = cur.getDouble("temperature_2m"),
            code = cur.getInt("weather_code"),
            todayMax = days.firstOrNull()?.max ?: 0.0,
            todayMin = days.firstOrNull()?.min ?: 0.0,
            days = days.drop(1),
            time = System.currentTimeMillis(),
        )
    }.getOrNull()

    /** Поиск города по названию: (название, широта, долгота). */
    fun geocode(name: String): Triple<String, Double, Double>? = runCatching {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${Http.enc(name)}&count=1&language=ru"
        val r = JSONObject(Http.get(url)).getJSONArray("results").getJSONObject(0)
        Triple(r.getString("name"), r.getDouble("latitude"), r.getDouble("longitude"))
    }.getOrNull()

    fun describe(code: Int): String = when (code) {
        0 -> "Ясно"
        1 -> "Малооблачно"
        2 -> "Переменная облачность"
        3 -> "Облачно"
        45, 48 -> "Туман"
        51, 53, 55, 56, 57 -> "Морось"
        61, 63, 65, 66, 67 -> "Дождь"
        71, 73, 75, 77 -> "Снег"
        80, 81, 82 -> "Ливень"
        85, 86 -> "Снегопад"
        95, 96, 99 -> "Гроза"
        else -> ""
    }

    fun icon(code: Int): String = when (code) {
        0 -> "☀️"
        1, 2 -> "⛅"
        3 -> "☁️"
        45, 48 -> "🌫️"
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> "🌧️"
        71, 73, 75, 77, 85, 86 -> "🌨️"
        95, 96, 99 -> "⛈️"
        else -> "🌡️"
    }
}
