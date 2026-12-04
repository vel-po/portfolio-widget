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

    fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 15_000
        c.setRequestProperty("User-Agent", UA)
        c.setRequestProperty("Accept", "*/*")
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
        Quote(price, prev, meta.optString("currency", "USD"), System.currentTimeMillis())
    }.getOrNull()

    /** Дневные цены закрытия за полгода, для графика. */
    fun history(symbol: String): List<Double> = runCatching {
        val url = "https://query1.finance.yahoo.com/v8/finance/chart/${Http.enc(symbol)}?range=6mo&interval=1d"
        val r = JSONObject(Http.get(url)).getJSONObject("chart").getJSONArray("result").getJSONObject(0)
        val closes = r.getJSONObject("indicators").getJSONArray("quote").getJSONObject(0).getJSONArray("close")
        (0 until closes.length()).mapNotNull { i -> if (closes.isNull(i)) null else closes.getDouble(i) }
    }.getOrDefault(emptyList())

    /** Даты ближайших отчётов. Возвращает символ -> yyyy-MM-dd, либо null при ошибке. */
    fun earnings(symbols: List<String>): Map<String, String>? = runCatching {
        if (symbols.isEmpty()) return emptyMap()
        if (CookieHandler.getDefault() == null) {
            CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ALL))
        }
        runCatching { Http.get("https://fc.yahoo.com") } // ставит cookie, сам ответ не нужен
        val crumb = Http.get("https://query2.finance.yahoo.com/v1/test/getcrumb").trim()
        require(crumb.isNotEmpty() && !crumb.contains("<"))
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
