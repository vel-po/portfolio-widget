package com.vel.crypto

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object Http {
    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Crypto.Vel")
        c.setRequestProperty("Accept", "application/json, */*")
        try {
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) throw IOException("HTTP $code")
            return body
        } finally {
            c.disconnect()
        }
    }

    fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
}

/** Цены: бесплатный CoinGecko (без ключа, обновление раз в 1–2 минуты). */
object Gecko {
    private fun d(o: JSONObject, k: String): Double? = if (o.isNull(k)) null else o.optDouble(k).takeIf { !it.isNaN() }

    fun markets(ids: List<String>): Map<String, CoinQuote> = runCatching {
        if (ids.isEmpty()) return emptyMap()
        val url = "https://api.coingecko.com/api/v3/coins/markets?vs_currency=eur&ids=" + Http.enc(ids.joinToString(",")) +
            "&sparkline=true&price_change_percentage=24h,7d"
        val arr = JSONArray(Http.get(url))
        val now = System.currentTimeMillis()
        (0 until arr.length()).associate { i ->
            val o = arr.getJSONObject(i)
            val sp = o.optJSONObject("sparkline_in_7d")?.optJSONArray("price")
            val spark = sp?.let { a -> (0 until a.length()).map { a.getDouble(it) } } ?: emptyList()
            o.getString("id") to CoinQuote(
                price = o.getDouble("current_price"),
                change24h = d(o, "price_change_percentage_24h_in_currency") ?: d(o, "price_change_percentage_24h"),
                change7d = d(o, "price_change_percentage_7d_in_currency"),
                high24h = d(o, "high_24h"),
                low24h = d(o, "low_24h"),
                ath = d(o, "ath"),
                athChange = d(o, "ath_change_percentage"),
                marketCap = d(o, "market_cap"),
                rank = if (o.isNull("market_cap_rank")) null else o.optInt("market_cap_rank"),
                image = o.optString("image").ifBlank { null },
                // 168 часовых точек — для мини-графика берём каждую 4-ю
                spark = spark.filterIndexed { idx, _ -> idx % 4 == 0 },
                time = now,
            )
        }
    }.getOrDefault(emptyMap())

    /** Весь рынок: изменение капитализации за 24 ч и доля биткоина. */
    fun global(): Pair<Double?, Double?> = runCatching {
        val o = JSONObject(Http.get("https://api.coingecko.com/api/v3/global")).getJSONObject("data")
        d(o, "market_cap_change_percentage_24h_usd") to o.optJSONObject("market_cap_percentage")?.let { d(it, "btc") }
    }.getOrDefault(null to null)

    /** Поиск монеты по названию: (id, символ, название). */
    fun search(q: String): List<Triple<String, String, String>> = runCatching {
        val arr = JSONObject(Http.get("https://api.coingecko.com/api/v3/search?query=" + Http.enc(q))).getJSONArray("coins")
        (0 until minOf(arr.length(), 8)).map {
            val o = arr.getJSONObject(it)
            Triple(o.getString("id"), o.getString("symbol").uppercase(), o.getString("name"))
        }
    }.getOrDefault(emptyList())
}

/** Индекс страха и жадности (alternative.me). */
object FearGreed {
    fun get(): Pair<Int, String>? = runCatching {
        val o = JSONObject(Http.get("https://api.alternative.me/fng/?limit=1")).getJSONArray("data").getJSONObject(0)
        o.getString("value").toInt() to o.getString("value_classification")
    }.getOrNull()

    fun ru(en: String?): String = when (en?.lowercase()) {
        "extreme fear" -> "Сильный страх"
        "fear" -> "Страх"
        "neutral" -> "Нейтрально"
        "greed" -> "Жадность"
        "extreme greed" -> "Сильная жадность"
        else -> en ?: "—"
    }
}

/** Новости: Google News RSS, перевод на русский, простая цветовая оценка. */
object News {
    data class Raw(val title: String, val link: String, val source: String, val sourceUrl: String, val time: Long)

    fun rss(query: String, max: Int = 5): List<Raw> = runCatching {
        val url = "https://news.google.com/rss/search?q=${Http.enc(query)}+when:7d&hl=en-US&gl=US&ceid=US:en"
        val p = android.util.Xml.newPullParser()
        p.setInput(java.io.StringReader(Http.get(url)))
        val out = mutableListOf<Raw>()
        var inItem = false; var tag = ""
        var title = ""; var link = ""; var src = ""; var srcUrl = ""; var date = ""
        var ev = p.eventType
        while (ev != org.xmlpull.v1.XmlPullParser.END_DOCUMENT && out.size < max) {
            when (ev) {
                org.xmlpull.v1.XmlPullParser.START_TAG -> {
                    tag = p.name
                    if (tag == "item") { inItem = true; title = ""; link = ""; src = ""; srcUrl = ""; date = "" }
                    if (tag == "source" && inItem) srcUrl = p.getAttributeValue(null, "url") ?: ""
                }
                org.xmlpull.v1.XmlPullParser.TEXT -> if (inItem) when (tag) {
                    "title" -> title += p.text
                    "link" -> link += p.text
                    "source" -> src += p.text
                    "pubDate" -> date += p.text
                }
                org.xmlpull.v1.XmlPullParser.END_TAG -> {
                    if (p.name == "item") {
                        inItem = false
                        val t = runCatching {
                            java.time.ZonedDateTime.parse(date.trim(), java.time.format.DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toEpochMilli()
                        }.getOrDefault(System.currentTimeMillis())
                        val clean = title.trim().removeSuffix(" - " + src.trim())
                        if (clean.isNotBlank()) out += Raw(clean, link.trim(), src.trim(), srcUrl.trim(), t)
                    }
                    tag = ""
                }
            }
            ev = p.next()
        }
        out
    }.getOrDefault(emptyList())

    fun translate(texts: List<String>): List<String> {
        if (texts.isEmpty()) return texts
        return runCatching {
            val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=ru&dt=t&q=" + Http.enc(texts.joinToString("\n"))
            val arr = JSONArray(Http.get(url)).getJSONArray(0)
            val sb = StringBuilder()
            for (i in 0 until arr.length()) sb.append(arr.getJSONArray(i).optString(0))
            val lines = sb.toString().split("\n").map { it.trim() }
            if (lines.size == texts.size) lines else texts
        }.getOrDefault(texts)
    }

    private val good = listOf(
        "surge", "soar", "jump", "rally", "record", "approval", "approved", "etf inflows", "inflows", "adoption",
        "bullish", "breakout", "upgrade", "wins", "rebound", "gains", "rate cut", "all time high",
    )
    private val bad = listOf(
        "crash", "plunge", "tumble", "slump", "drop", "falls", "sink", "hack", "hacked", "exploit", "scam", "fraud",
        "ban", "lawsuit", "sec sues", "probe", "outflows", "liquidation", "liquidations", "bearish", "collapse", "warning", "rate hike",
    )

    fun rate(en: String): Int {
        val t = " " + en.lowercase().replace(Regex("[^a-z0-9 ]"), " ") + " "
        val g = good.count { t.contains(" $it ") }
        val b = bad.count { t.contains(" $it ") }
        return when { g > b -> 2; b > g -> 0; else -> 1 }
    }
}
