package com.vel.portfoliowidget.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.vel.portfoliowidget.data.Point
import com.vel.portfoliowidget.data.Property
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.net.Estate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun cityOf(p: Property): String = Estate.cleanAddress(p.address).split(',').firstOrNull()?.trim()?.removePrefix("г.")?.removePrefix("город")?.trim().orEmpty()
fun streetOf(p: Property): String? = Estate.cleanAddress(p.address).split(',').map { it.trim() }
    .firstOrNull { s -> s.any { it.isLetter() } && s.any { it.isDigit() } }
    ?.replace(Regex("(?iu)(ул\\.?|улица|пр-т|проспект|пер\\.?|переулок|б-р|бульвар|ш\\.|шоссе)\\s*"), "")
    ?.replace(Regex("\\s*(д\\.|дом)?\\s*\\d+[а-яА-Яa-zA-Z/\\-]*\\s*$"), "")?.trim()?.split(' ')?.maxByOrNull { it.length }

/** Все источники объявлений для объекта: (название, ссылка). Поиск уже по городу/адресу, комнатам и площади. */
fun autoSources(p: Property): List<Pair<String, String>> {
    val addr = Estate.cleanAddress(p.address)
    val city = p.city ?: addr.split(',').firstOrNull()?.trim().orEmpty()
    val street = addr.split(',').map { it.trim() }.firstOrNull { s -> s.any { it.isLetter() } && s != city && s.any { it.isDigit() } }
        ?.replace(Regex("\\s*\\d+[а-яА-Яa-zA-Z/\\-]*\\s*$"), "") ?: ""
    val cc = p.countryCode.ifEmpty { if (p.currency == "RUB" || p.country == "Россия") "RU" else if (p.country == "Украина") "UA" else "" }
    val rq = when (p.rooms) { null -> ""; 0 -> "студия "; else -> "${p.rooms}-к. квартира " }
    val box = if (p.lat != null && p.lon != null) {
        val dLat = 0.018; val dLon = 0.03   // примерно 2 км вокруг дома
        listOf(p.lat - dLat, p.lon - dLon, p.lat + dLat, p.lon + dLon)
    } else null
    return when (cc) {
        "RU" -> listOfNotNull(
            "Авито (дом)" to "https://www.avito.ru/rossiya/kvartiry/prodam?q=" + Uri.encode("$rq$addr"),
            if (street.isNotBlank()) "Авито (улица)" to "https://www.avito.ru/rossiya/kvartiry/prodam?q=" + Uri.encode("$rq$city $street") else null,
            box?.let { (s, w, n, e) ->
                val poly = listOf("${w}_$s", "${e}_$s", "${e}_$n", "${w}_$n", "${w}_$s").joinToString(",")
                val rooms = p.rooms?.let { if (it == 0) "&room9=1" else "&room${it.coerceAtMost(6)}=1" } ?: ""
                "ЦИАН (район)" to "https://www.cian.ru/cat.php?deal_type=sale&engine_version=2&offer_type=flat$rooms&in_polygon%5B1%5D=$poly"
            },
            box?.let { (s, w, n, e) ->
                "Яндекс (район)" to "https://realty.yandex.ru/rossiya/kupit/kvartira/?leftLongitude=$w&rightLongitude=$e&topLatitude=$n&bottomLatitude=$s"
            },
        )
        "UA" -> listOf(
            "OLX" to "https://www.olx.ua/uk/nedvizhimost/kvartiry/prodazha-kvartir/?q=" + Uri.encode("$city $street".trim()),
        )
        "PL" -> listOf("OLX" to "https://www.olx.pl/nieruchomosci/mieszkania/sprzedaz/?q=" + Uri.encode("$city $street".trim()))
        else -> emptyList()
    }
}

/**
 * Проверка всех источников подряд: открывает каждый сайт, прокручивает объявления,
 * собирает цены за м² похожих квартир и сохраняет итог. Сайт с проверкой «я не робот»
 * можно пройти руками и нажать «Повторить».
 */
class SweepActivity : Activity() {
    companion object {
        fun open(ctx: Context, id: Long) = ctx.startActivity(Intent(ctx, SweepActivity::class.java).putExtra("id", id))
    }

    private val h = Handler(Looper.getMainLooper())
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var retry: Button
    private lateinit var prop: Property
    private var sources: List<Pair<String, String>> = emptyList()
    private var i = 0
    private var token = 0
    private val rows = mutableListOf<PriceBrowserActivity.Companion.Row>()
    private val report = linkedMapOf<String, String>()

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0)
        prop = Store.get(this).properties.firstOrNull { it.id == id } ?: run { finish(); return }
        sources = autoSources(prop)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.parseColor("#0B1220")) }
        status = TextView(this).apply { setTextColor(Color.parseColor("#E6EDF7")); textSize = 13f; setPadding(24, 20, 24, 12) }
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.userAgentString = settings.userAgentString.replace("; wv", "")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) { scheduleRead(token) }
            }
        }
        val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(8, 8, 8, 8) }
        retry = Button(this).apply { text = "Повторить"; visibility = android.view.View.GONE; setOnClickListener { visibility = android.view.View.GONE; read(token) } }
        val skip = Button(this).apply { text = "Пропустить"; setOnClickListener { done("пропущен") } }
        val stop = Button(this).apply { text = "Готово"; setOnClickListener { i = sources.size; finishSweep() } }
        listOf(retry, skip, stop).forEach { bar.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
        root.addView(status)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(bar)
        setContentView(root)
        if (sources.isEmpty()) {
            status.text = "Для этой страны автоматических источников пока нет — впишите цену сами."
            return
        }
        next()
    }

    private fun next() {
        if (i >= sources.size) { finishSweep(); return }
        val (name, url) = sources[i]
        token++
        val t = token
        status.text = "Проверяю ${i + 1} из ${sources.size}: $name…"
        web.loadUrl(url)
        h.postDelayed({ if (t == token) read(t) }, 30_000)   // если сайт долго грузится — читаем, что есть
    }

    private fun scheduleRead(t: Int) {
        h.postDelayed({ if (t == token) web.evaluateJavascript("window.scrollTo(0, document.body.scrollHeight/3)", null) }, 3_000)
        h.postDelayed({ if (t == token) web.evaluateJavascript("window.scrollTo(0, document.body.scrollHeight*2/3)", null) }, 5_000)
        h.postDelayed({ if (t == token) read(t) }, 7_500)
    }

    private fun read(t: Int) {
        if (t != token || i >= sources.size) return
        val city = (prop.city ?: "").lowercase().replace("'", "")
        val check = "(function(){var t=(document.body?document.body.innerText:'').toLowerCase();" +
            "return JSON.stringify({captcha:/капч|captcha|не робот|i'm not a robot|подтвердите, что вы человек/.test(t)," +
            "city:'$city'.length==0||t.indexOf('$city')>=0});})()"
        web.evaluateJavascript(check) { r ->
            if (t != token) return@evaluateJavascript
            val o = runCatching { org.json.JSONObject(org.json.JSONTokener(r).nextValue() as String) }.getOrNull()
            web.evaluateJavascript(PriceBrowserActivity.JS) { raw ->
                if (t != token) return@evaluateJavascript
                val all = PriceBrowserActivity.parse(raw)
                val (localRows, enough) = PriceBrowserActivity.local(all, prop.city ?: cityOf(prop), streetOf(prop))
                val got = if (enough) localRows else emptyList()
                if (all.isNotEmpty() && !enough) { done("объявления не из вашего города — не учтены"); return@evaluateJavascript }
                when {
                    got.isEmpty() && o?.optBoolean("captcha") == true -> {
                        status.text = "${sources[i].first}: сайт просит подтвердить, что вы не робот. Пройдите проверку и нажмите «Повторить» — или «Пропустить»."
                        retry.visibility = android.view.View.VISIBLE
                    }
                    got.isNotEmpty() && o?.optBoolean("city") == false -> done("не ваш город — не учтён")
                    got.isEmpty() -> done("объявлений с ценой за м² не найдено")
                    else -> {
                        rows += got.filter { r -> rows.none { it.ppm == r.ppm && it.area == r.area } }   // одно объявление на разных сайтах — один раз
                        val inHouse = got.count { houseMatch(it.text) }
                        val med = got.map { it.ppm }.sorted().let { it[it.size / 2] }
                        done("${got.size} объявл." + (if (inHouse > 0) ", в вашем доме: $inHouse" else "") + ", медиана " + String.format(Locale.GERMANY, "%,.0f", med) + " за м²")
                    }
                }
            }
        }
    }

    private fun done(result: String) {
        if (i >= sources.size) return
        report[sources[i].first] = result
        i++
        retry.visibility = android.view.View.GONE
        next()
    }

    private val streetKey by lazy { streetOf(prop)?.takeIf { it.length >= 4 }?.let(PriceBrowserActivity::stem) }
    private val house by lazy {
        Regex("(\\d+[а-яА-Я]?)(?:\\s*(?:к|корп\\.?|/)\\s*\\d+)?\\s*$").find(
            Estate.cleanAddress(prop.address).split(',').map { it.trim() }.firstOrNull { s -> s.any { it.isLetter() } && s.any { it.isDigit() } } ?: ""
        )?.groupValues?.get(1)?.lowercase()
    }

    /** Карточка про ваш дом: та же улица и тот же номер дома. */
    private fun houseMatch(t: String): Boolean {
        val k = streetKey ?: return false; val h = house ?: return false
        val i = t.indexOf(k); if (i < 0) return false
        return Regex("(^|[^0-9])" + Regex.escape(h) + "([^0-9]|$)").containsMatchIn(t.substring(i, minOf(t.length, i + k.length + 40)))
    }

    private fun finishSweep() {
        token++
        // Сначала ваш дом, потом ваша улица, потом весь район/город — берём самый близкий уровень, где хватает объявлений.
        val tiers = listOf(
            Triple("ваш дом", rows.filter { houseMatch(it.text) }, 2),
            Triple("ваша улица", rows.filter { r -> streetKey?.let { r.text.contains(it) } == true }, 3),
            Triple("район/город", rows.toList(), 3),
        )
        fun similar(l: List<PriceBrowserActivity.Companion.Row>) = PriceBrowserActivity.pick(l.map { Triple(it.ppm, it.area, it.rooms) }, prop.area, prop.rooms).first.size
        val (level, base, _) = tiers.firstOrNull { (_, l, min) -> similar(l) >= min } ?: tiers.last()
        val (picked, how0) = PriceBrowserActivity.pick(base.map { Triple(it.ppm, it.area, it.rooms) }, prop.area, prop.rooms)
        val how = "$level, $how0"
        val nums = picked.sorted()
        val date = SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date())
        sources.drop(report.size).forEach { (n, _) -> report.putIfAbsent(n, "не проверен") }
        val text = StringBuilder()
        if (nums.size >= 2 && level == "ваш дом" || nums.size >= 3) {
            val cut = (nums.size * 0.1).toInt()
            val core = nums.subList(cut, nums.size - cut).ifEmpty { nums }
            val med = core[core.size / 2]
            val lo = core[core.size / 4]; val hi = core[(core.size * 3) / 4]
            Store.edit(this) { d ->
                d.copy(properties = d.properties.map { p ->
                    if (p.id != prop.id) p else p.copy(
                        ppm = p.ppm + Point(System.currentTimeMillis(), med), ppmLow = lo, ppmHigh = hi,
                        ppmNote = "${nums.size} похожих объявлений ($how), $date", ppmSources = report.toMap(), error = null,
                    )
                })
            }
            val fmt = { v: Double -> String.format(Locale.GERMANY, "%,.0f", v) }
            text.append("Цена за м²: ${fmt(med)} (обычно от ${fmt(lo)} до ${fmt(hi)})\n")
            prop.area?.let { a -> text.append("Ваша квартира сейчас: около ${fmt(med * a)} (от ${fmt(lo * a)} до ${fmt(hi * a)})\n") }
            prop.purchasePrice?.let { b -> prop.area?.let { a -> text.append(String.format(Locale.US, "С цены покупки: %+.1f%%\n", (med * a / b - 1) * 100)) } }
            text.append("\n")
        } else {
            text.append("Похожих объявлений набралось мало (${nums.size}) — цена не сохранена.\n\n")
            Store.edit(this) { d -> d.copy(properties = d.properties.map { p -> if (p.id != prop.id) p else p.copy(ppmSources = report.toMap()) }) }
        }
        report.forEach { (k, v) -> text.append("$k: $v\n") }
        AlertDialog.Builder(this).setTitle("Проверка источников").setMessage(text.toString())
            .setPositiveButton("ОК") { _, _ -> finish() }.setOnCancelListener { finish() }.show()
    }

    override fun onDestroy() { h.removeCallbacksAndMessages(null); super.onDestroy() }
}
