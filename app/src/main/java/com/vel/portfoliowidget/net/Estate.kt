package com.vel.portfoliowidget.net

import com.vel.portfoliowidget.data.Point
import com.vel.portfoliowidget.data.Property
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneId

/**
 * Недвижимость: где находится объект и сколько стоит.
 * Нидерланды — открытые данные государства: адрес (PDOK/Kadaster), оценка WOZ, индекс цен на жильё
 * и средние цены по общине (CBS). Другие страны — место ищется через OpenStreetMap, цена — ваша.
 */
object Estate {
    private val zone = ZoneId.systemDefault()
    private fun ms(d: LocalDate) = d.atStartOfDay(zone).toInstant().toEpochMilli()

    /** Найти адрес и обновить данные объекта. */
    fun refresh(p: Property): Property {
        var x = p.copy(error = null)
        val nl = runCatching { pdok(p.address) }.getOrNull()
        if (nl != null) {
            val ll = nl.optString("centroide_ll").removePrefix("POINT(").removeSuffix(")").trim().split(' ')
            x = x.copy(
                found = nl.optString("weergavenaam"), country = "Нидерланды",
                city = nl.optString("woonplaatsnaam").ifBlank { null },
                municipality = nl.optString("gemeentenaam").ifBlank { null },
                municipalityCode = nl.optString("gemeentecode").ifBlank { null },
                lon = ll.getOrNull(0)?.toDoubleOrNull(), lat = ll.getOrNull(1)?.toDoubleOrNull(),
            )
            nl.optString("nummeraanduiding_id").takeIf { it.isNotBlank() }?.let { id ->
                runCatching { woz(id) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { x = x.copy(woz = it) }
            }
            x.municipalityCode?.let { gm ->
                runCatching { regionAvg(gm) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { x = x.copy(regionAvg = it) }
            }
            if (x.woz.isEmpty() && x.purchasePrice == null && x.manualValue == null)
                x = x.copy(error = "WOZ не загрузилась — впишите цену покупки или свою оценку")
            return x
        }
        val osm = runCatching { nominatim(p.address) }.getOrNull()
        return if (osm != null) {
            val a = osm.optJSONObject("address")
            x.copy(
                found = osm.optString("display_name"),
                lat = osm.optString("lat").toDoubleOrNull(), lon = osm.optString("lon").toDoubleOrNull(),
                city = a?.let { it.optString("city").ifBlank { it.optString("town") }.ifBlank { it.optString("village") } }?.ifBlank { null },
                country = a?.optString("country")?.ifBlank { null },
                error = if (x.manualValue == null && x.purchasePrice == null) "Для этой страны цену впишите сами" else null,
            )
        } else x.copy(error = "Адрес не найден — проверьте написание")
    }

    private fun pdok(q: String): JSONObject? {
        val url = "https://api.pdok.nl/bzk/locatieserver/search/v3_1/free?fq=type:adres&rows=1&q=${Http.enc(q)}"
        val docs = JSONObject(Http.get(url)).getJSONObject("response").getJSONArray("docs")
        return if (docs.length() > 0) docs.getJSONObject(0) else null
    }

    private fun nominatim(q: String): JSONObject? {
        val arr = JSONArray(Http.get("https://nominatim.openstreetmap.org/search?format=json&limit=1&addressdetails=1&q=${Http.enc(q)}"))
        return if (arr.length() > 0) arr.getJSONObject(0) else null
    }

    /** WOZ-оценки по годам (публичный WOZ-waardeloket). */
    private fun woz(nummeraanduiding: String): List<Point> {
        val j = JSONObject(Http.get("https://api.kadaster.nl/lvwoz/wozwaardeloket-api/v1/wozwaarde/nummeraanduiding/$nummeraanduiding"))
        val arr = j.optJSONArray("wozWaarden") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val date = runCatching { LocalDate.parse(o.optString("peildatum").take(10)) }.getOrNull() ?: return@mapNotNull null
            val v = o.optDouble("vastgesteldeWaarde").takeIf { !it.isNaN() } ?: return@mapNotNull null
            Point(ms(date), v)
        }.sortedBy { it.t }
    }

    /** Первое числовое поле строки CBS, кроме служебных. */
    private fun firstNumber(o: JSONObject, prefer: String): Double? {
        if (o.has(prefer) && !o.isNull(prefer)) return o.optDouble(prefer).takeIf { !it.isNaN() }
        o.keys().forEach { k ->
            if (k == "ID" || k == "Perioden" || k == "RegioS") return@forEach
            val v = o.opt(k)
            if (v is Number) return v.toDouble()
        }
        return null
    }

    /** Средняя цена продажи жилья в общине по годам (CBS 83625NED). */
    private fun regionAvg(gm: String): List<Point> {
        val code = "GM" + gm.filter { it.isDigit() }.padStart(4, '0')
        val url = "https://opendata.cbs.nl/ODataApi/odata/83625NED/TypedDataSet?\$filter=${Http.enc("substringof('$code',RegioS)")}"
        val arr = JSONObject(Http.get(url)).getJSONArray("value")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val per = o.optString("Perioden")
            if (!per.contains("JJ")) return@mapNotNull null
            val y = per.take(4).toIntOrNull() ?: return@mapNotNull null
            val v = firstNumber(o, "GemiddeldeVerkoopprijs_1") ?: return@mapNotNull null
            Point(ms(LocalDate.of(y, 1, 1)), v)
        }.sortedBy { it.t }
    }

    /** Индекс цен на существующее жильё в Нидерландах по месяцам (CBS 85773NED, 2020 = 100). */
    fun pbk(): List<Point> {
        val url = "https://opendata.cbs.nl/ODataApi/odata/85773NED/TypedDataSet?\$filter=${Http.enc("substringof('MM',Perioden)")}"
        val arr = JSONObject(Http.get(url)).getJSONArray("value")
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val per = o.optString("Perioden")
            val y = per.take(4).toIntOrNull() ?: return@mapNotNull null
            val m = per.takeLast(2).toIntOrNull()?.takeIf { it in 1..12 } ?: return@mapNotNull null
            val v = firstNumber(o, "PrijsindexVerkoopprijzen_1") ?: return@mapNotNull null
            Point(ms(LocalDate.of(y, m, 1)), v)
        }.sortedBy { it.t }
    }

    private fun idxAt(pbk: List<Point>, t: Long): Double? = pbk.lastOrNull { it.t <= t }?.c ?: pbk.firstOrNull()?.c

    fun parseDate(s: String): LocalDate? = runCatching {
        val p = s.trim().split('.', '-', '/')
        if (p[0].length == 4) LocalDate.of(p[0].toInt(), p[1].toInt(), p.getOrNull(2)?.toInt() ?: 1)
        else LocalDate.of(p[2].toInt(), p[1].toInt(), p[0].toInt())
    }.getOrNull()

    /** Оценка стоимости сейчас и откуда она. */
    fun estimate(p: Property, pbk: List<Point>): Pair<Double, String>? {
        p.manualValue?.let { return it to "ваша оценка" }
        val nl = p.country == "Нидерланды" && pbk.isNotEmpty()
        val last = pbk.lastOrNull()
        p.woz.lastOrNull()?.let { w ->
            val year = java.time.Instant.ofEpochMilli(w.t).atZone(zone).year
            if (nl && last != null) {
                val base = idxAt(pbk, w.t) ?: return w.c to "WOZ на 1.1.$year"
                return w.c * last.c / base to "WOZ на 1.1.$year × рост цен до ${monthName(last.t)}"
            }
            return w.c to "WOZ на 1.1.$year"
        }
        val price = p.purchasePrice ?: return null
        val bought = parseDate(p.purchaseDate)
        if (nl && last != null && bought != null) {
            val base = idxAt(pbk, ms(bought.withDayOfMonth(1))) ?: return price to "цена покупки"
            return price * last.c / base to "цена покупки × рост цен в NL"
        }
        return price to "цена покупки"
    }

    fun monthName(t: Long): String {
        val d = java.time.Instant.ofEpochMilli(t).atZone(zone).toLocalDate()
        val m = listOf("янв", "фев", "мар", "апр", "мая", "июн", "июл", "авг", "сен", "окт", "ноя", "дек")[d.monthValue - 1]
        return "$m ${d.year}"
    }

    /** Рынок: изменение индекса за месяц и за год, %. */
    fun market(pbk: List<Point>): Pair<Double?, Double?> {
        if (pbk.size < 2) return null to null
        val l = pbk.last()
        val m = (l.c / pbk[pbk.size - 2].c - 1) * 100
        val y = if (pbk.size >= 13) (l.c / pbk[pbk.size - 13].c - 1) * 100 else null
        return m to y
    }
}
