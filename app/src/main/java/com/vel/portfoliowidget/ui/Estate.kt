package com.vel.portfoliowidget.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vel.portfoliowidget.data.AppData
import com.vel.portfoliowidget.data.Property
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.logic.Fmt
import com.vel.portfoliowidget.logic.Scheduler
import com.vel.portfoliowidget.net.Estate
import java.util.Locale

private fun eur(v: Double) = "€" + String.format(Locale.GERMANY, "%,.0f", v)
private fun money(v: Double, cur: String) = when (cur) {
    "RUB" -> String.format(Locale.GERMANY, "%,.0f", v) + " ₽"
    "USD" -> "$" + String.format(Locale.US, "%,.0f", v)
    else -> eur(v)
}

/** Сумма в евро: рубли — по курсу ЦБ РФ. */
private fun toEurP(v: Double, p: Property, data: AppData): Double? =
    when (p.currency) {
        "RUB" -> data.rubPerEur?.let { v / it }
        "USD" -> data.quotes["EURUSD=X"]?.price?.let { v / it }
        else -> v
    }
private fun pct(v: Double) = String.format(Locale.US, "%+.1f%%", v)

/** Ваша часть: стоимость × доля − ипотека. */
private fun equity(p: Property, data: AppData): Double? =
    Estate.estimate(p, data.pbk)?.first?.let { it * p.share / 100 - (p.mortgage ?: 0.0) }

private fun equityEur(p: Property, data: AppData): Double? = equity(p, data)?.let { toEurP(it, p, data) }

@Composable
fun RealEstateScreen(data: AppData) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Property?>(null) }
    var adding by remember { mutableStateOf(false) }
    val hide = data.settings.hideAmounts
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            val total = data.properties.mapNotNull { equityEur(it, data) }.sum()
            val port = calcPortfolio(data, true).value
            ProCard("Недвижимость") {
                if (data.properties.isEmpty()) {
                    Text(
                        "Добавьте объект: впишите адрес — приложение само найдёт, где это, и оценит цену. " +
                            "В Нидерландах — по официальной оценке WOZ и индексу цен на жильё CBS, раз в день. " +
                            "В других странах место найдётся на карте, а цену впишете сами.",
                        fontSize = 13.sp,
                    )
                } else {
                    // итог по каждой валюте — виден даже без курса
                    val byCur = data.properties.groupBy { it.currency }.mapValues { (_, l) -> l.mapNotNull { equity(it, data) }.sum() }.filter { it.value > 0 }
                    val noRate = data.properties.any { it.currency != "EUR" && equity(it, data) != null && equityEur(it, data) == null }
                    if (byCur.keys.any { it != "EUR" }) byCur.forEach { (c, v) ->
                        Text(if (hide) "•••" else money(v, c), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Pro.Mono)
                    }
                    if (total > 0) Text((if (byCur.keys.any { it != "EUR" }) "≈ " else "") + (if (hide) "•••" else eur(total)), fontSize = if (byCur.keys.any { it != "EUR" }) 15.sp else 26.sp, fontWeight = FontWeight.Bold, fontFamily = Pro.Mono)
                    if (noRate) Text("Курс рубля загружается — евро появятся после обновления.", fontSize = 11.sp, color = Pro.Warn)
                    if (byCur.isEmpty()) Text("Стоимость пока не посчитана: укажите площадь и проверьте цену за м², или впишите цену покупки.", fontSize = 12.sp, color = Pro.Warn)
                    Text("ваша доля за вычетом ипотеки" + (data.rubPerEur?.takeIf { data.properties.any { p -> p.currency == "RUB" } }?.let { ", рубли по курсу ЦБ ${String.format(Locale.US, "%.2f", it)} ₽/€" } ?: ""), fontSize = 11.sp, color = Pro.Sub)
                    Spacer(Modifier.height(6.dp))
                    Text("Капитал всего (акции + недвижимость): " + if (hide) "•••" else eur(total + port), fontSize = 13.sp)
                    val (m, y) = Estate.market(data.pbk)
                    if (m != null) Text(
                        "Цены на жильё в Нидерландах: ${pct(m)} за месяц" + (y?.let { ", ${pct(it)} за год" } ?: "") +
                            " (CBS, ${Estate.monthName(data.pbk.last().t)})",
                        fontSize = 12.sp, color = if (m >= 0) Pro.Up else Pro.Down,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Button(onClick = { adding = true }) { Text("+ Добавить объект") }
            }
        }
        items(data.properties, key = { it.id }) { p -> PropertyCard(p, data, hide) { editing = p } }
        item { Spacer(Modifier.height(80.dp)) }
    }
    if (adding || editing != null) PropertyDialog(editing, onDismiss = { adding = false; editing = null }) { saved, delete ->
        Store.edit(ctx) { d ->
            val rest = d.properties.filter { it.id != saved.id }
            d.copy(properties = if (delete) rest else (d.properties.map { if (it.id == saved.id) saved else it }.takeIf { d.properties.any { it.id == saved.id } } ?: (rest + saved)))
        }
        if (!delete) Scheduler.refreshNow(ctx)
        adding = false; editing = null
    }
}

/** Сайты объявлений для страны объекта, с подставленным адресом, комнатами и площадью. */
private fun sitesFor(p: Property): List<Pair<String, String>> {
    val addr = Estate.cleanAddress(p.address)
    val cc = p.countryCode.ifEmpty { if (p.currency == "RUB" || p.country == "Россия") "RU" else if (p.country == "Украина") "UA" else "" }
    return when (cc) {
        "RU" -> {
            val rq = when (p.rooms) { null -> ""; 0 -> "студия "; else -> "${p.rooms}-к. квартира " }
            val cianRooms = p.rooms?.let { if (it == 0) "&room9=1" else "&room${it.coerceAtMost(6)}=1" } ?: ""
            val cianArea = p.area?.let { "&minarea=${(it * 0.8).toInt()}&maxarea=${(it * 1.2).toInt() + 1}" } ?: ""
            listOf(
                "Авито" to "https://www.avito.ru/rossiya/kvartiry/prodam?q=" + Uri.encode(rq + addr),
                "ЦИАН" to "https://www.cian.ru/cat.php?deal_type=sale&engine_version=2&offer_type=flat$cianRooms$cianArea",
                "Домклик" to "https://domclick.ru/search?deal_type=sale&category=living&offer_type=flat",
                "Яндекс Недвижимость" to "https://realty.yandex.ru/",
            )
        }
        "UA" -> listOf(
            "DOM.RIA" to "https://dom.ria.com/uk/prodazha-kvartir/",
            "OLX" to "https://www.olx.ua/uk/nedvizhimost/kvartiry/prodazha-kvartir/?q=" + Uri.encode(addr),
        )
        "PL" -> listOf("Otodom" to "https://www.otodom.pl/pl/wyniki/sprzedaz/mieszkanie/cala-polska", "OLX" to "https://www.olx.pl/nieruchomosci/mieszkania/sprzedaz/?q=" + Uri.encode(addr))
        "DE" -> listOf("ImmoScout24" to "https://www.immobilienscout24.de/", "Kleinanzeigen" to "https://www.kleinanzeigen.de/s-wohnung-kaufen/" + Uri.encode(addr) + "/k0c196")
        "ES" -> listOf("Idealista" to "https://www.idealista.com/", "Fotocasa" to "https://www.fotocasa.es/")
        else -> emptyList()
    }
}

@Composable
private fun PropertyCard(p: Property, data: AppData, hide: Boolean, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    val est = Estate.estimate(p, data.pbk)
    ProCard(p.name.ifBlank { "Объект" }) {
        Text(p.found ?: p.address, fontSize = 12.sp, color = Pro.Sub)
        listOfNotNull(p.rooms?.let { if (it == 0) "студия" else "$it-комн." }, p.area?.let { "${trimNum(it)} м²" }).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), fontSize = 12.sp)
        }
        listOfNotNull(p.municipality?.let { "община $it" }, p.country).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), fontSize = 11.sp, color = Pro.Sub)
        }
        Spacer(Modifier.height(6.dp))
        when {
            est != null -> {
                p.purchasePrice?.let { b ->
                    Text("Цена покупки: " + (if (hide) "•••" else money(b, p.currency)) + (p.purchaseDate.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""), fontSize = 13.sp)
                }
                Text("Примерная стоимость сейчас:", fontSize = 13.sp, modifier = Modifier.padding(top = 2.dp))
                Text(if (hide) "•••" else money(est.first, p.currency), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Pro.Mono)
                Text("оценка: ${est.second}", fontSize = 11.sp, color = Pro.Sub)
                p.purchasePrice?.let { buy ->
                    val diff = est.first - buy
                    Text(
                        (if (hide) "" else (if (diff >= 0) "+" else "−") + money(kotlin.math.abs(diff), p.currency) + "  ") + pct((est.first / buy - 1) * 100) + " к цене покупки",
                        fontSize = 13.sp, color = if (diff >= 0) Pro.Up else Pro.Down, fontWeight = FontWeight.SemiBold,
                    )
                    Estate.parseDate(p.purchaseDate)?.let { d ->
                        val yrs = java.time.temporal.ChronoUnit.DAYS.between(d, java.time.LocalDate.now()) / 365.25
                        if (yrs >= 0.5 && est.first > 0) Text(
                            String.format(Locale.US, "За %.1f г. — в среднем %+.1f%% в год", yrs, (Math.pow(est.first / buy, 1 / yrs) - 1) * 100),
                            fontSize = 11.sp, color = Pro.Sub,
                        )
                    }
                }
                if (p.share != 100.0 || p.mortgage != null) equity(p, data)?.let {
                    Text("Ваша часть: " + (if (hide) "•••" else money(it, p.currency)) + " (доля ${trimNum(p.share)}%" + (p.mortgage?.let { m -> ", ипотека " + (if (hide) "•••" else money(m, p.currency)) } ?: "") + ")", fontSize = 12.sp)
                }
            }
            p.found == null && p.error == null -> Text("Ищу адрес…", fontSize = 13.sp, color = Pro.Sub)
            else -> Text(
                when {
                    p.area == null -> "Нет итоговой стоимости: впишите площадь в «✎ Изменить»."
                    p.ppm.isEmpty() -> "Нет итоговой стоимости: нажмите «Проверить все источники» или впишите цену за м²."
                    else -> "Нет итоговой стоимости: впишите цену покупки или свою оценку."
                }, fontSize = 13.sp, color = Pro.Warn,
            )
        }
        p.error?.let { Text(it, fontSize = 12.sp, color = Pro.Warn) }
        if (p.currency != "EUR" && !hide) est?.let { e -> toEurP(e.first, p, data)?.let { Text("≈ " + eur(it), fontSize = 12.sp, color = Pro.Sub) } }
        if (p.ppm.isNotEmpty()) {
            val l = p.ppm.last()
            Spacer(Modifier.height(6.dp))
            Text("Цена м² по объявлениям: ${money(l.c, p.currency)}" + (p.area?.let { " × ${trimNum(it)} м²" } ?: " — впишите площадь"), fontSize = 12.sp)
            if (p.ppmLow != null && p.ppmHigh != null) {
                Text(
                    "Обычно от ${money(p.ppmLow, p.currency)} до ${money(p.ppmHigh, p.currency)} за м²" +
                        (p.area?.let { a -> if (hide) "" else " → квартира ${money(p.ppmLow * a, p.currency)} – ${money(p.ppmHigh * a, p.currency)}" } ?: ""),
                    fontSize = 11.sp, color = Pro.Sub,
                )
            }
            p.ppmSources.forEach { (k, v) -> Text("• $k: $v", fontSize = 11.sp, color = Pro.Sub) }
            Text(p.ppmNote ?: "", fontSize = 11.sp, color = Pro.Sub)
            Text("Это цены в объявлениях — реальные сделки обычно на 5–10% ниже.", fontSize = 11.sp, color = Pro.Sub)
            if (p.ppm.size >= 2) {
                val prev = p.ppm[p.ppm.size - 2]; val first = p.ppm.first()
                Text(
                    "С прошлого замера: ${pct((l.c / prev.c - 1) * 100)} · с первого (${java.text.SimpleDateFormat("dd.MM.yy", Locale.US).format(java.util.Date(first.t))}): ${pct((l.c / first.c - 1) * 100)}",
                    fontSize = 12.sp, color = if (l.c >= prev.c) Pro.Up else Pro.Down,
                )
                Sparkline(p.ppm.map { it.c }, Pro.Accent, Modifier.fillMaxWidth().height(36.dp))
            }
        }
        if (p.woz.size >= 2) {
            Spacer(Modifier.height(6.dp))
            val first = p.woz.first(); val last = p.woz.last()
            val y0 = java.time.Instant.ofEpochMilli(first.t).atZone(java.time.ZoneId.systemDefault()).year
            val y1 = java.time.Instant.ofEpochMilli(last.t).atZone(java.time.ZoneId.systemDefault()).year
            Text("WOZ $y0–$y1: " + (if (hide) "" else "${eur(first.c)} → ${eur(last.c)}, ") + pct((last.c / first.c - 1) * 100), fontSize = 12.sp)
            Sparkline(p.woz.map { it.c }, Pro.Accent, Modifier.fillMaxWidth().height(36.dp))
            val prev = p.woz[p.woz.size - 2]
            Text("За последний год оценки: ${pct((last.c / prev.c - 1) * 100)}", fontSize = 11.sp, color = Pro.Sub)
        }
        if (p.regionAvg.size >= 2) {
            val l = p.regionAvg.last(); val pr = p.regionAvg[p.regionAvg.size - 2]
            val y = java.time.Instant.ofEpochMilli(l.t).atZone(java.time.ZoneId.systemDefault()).year
            Text(
                "Средняя цена продажи в общине за $y: ${eur(l.c)} (${pct((l.c / pr.c - 1) * 100)} за год)",
                fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (p.country == "Нидерланды" && data.pbk.size > 3) {
            Text("Индекс цен на жильё NL, 2 года:", fontSize = 11.sp, color = Pro.Sub, modifier = Modifier.padding(top = 6.dp))
            Sparkline(data.pbk.takeLast(24).map { it.c }, Pro.Up, Modifier.fillMaxWidth().height(36.dp))
        }
        if (p.country != "Нидерланды" && p.countryCode != "NL") {
            var pick by remember { mutableStateOf(false) }
            val sites = sitesFor(p)
            if (autoSources(p).isNotEmpty()) {
                val old = p.ppm.lastOrNull()?.let { System.currentTimeMillis() - it.t > 7L * 24 * 3600 * 1000 } ?: true
                if (old) Text("Цена давно не проверялась — нажмите кнопку ниже.", fontSize = 12.sp, color = Pro.Warn, modifier = Modifier.padding(top = 6.dp))
                Button(onClick = { SweepActivity.open(ctx, p.id) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Text("Проверить все источники сейчас")
                }
            }
            if (sites.isNotEmpty()) TextButton(onClick = { pick = true }) {
                Text("…или открыть сайт вручную (" + sites.joinToString(", ") { it.first } + ")", fontSize = 12.sp)
            }
            if (pick) AlertDialog(
                onDismissRequest = { pick = false },
                title = { Text("Где искать цену") },
                text = {
                    Column {
                        Text("Откроется сайт. Найдите квартиры в вашем доме или рядом, похожей площади, и нажмите «Взять цену со страницы» — приложение посчитает среднюю цену за м². Повторяйте раз в месяц — будет видно, как меняется цена.", fontSize = 12.sp)
                        if (p.area == null || p.rooms == null) Text("Впишите площадь и комнаты в «✎ Изменить» — тогда цена считается только по похожим квартирам.", fontSize = 12.sp, color = Pro.Warn)
                        sites.forEach { (name, url) ->
                            TextButton(onClick = { pick = false; PriceBrowserActivity.open(ctx, p.id, url, name, p.area, p.rooms) }) { Text(name) }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { pick = false }) { Text("Закрыть") } },
            )
        }
        var manualPpm by remember { mutableStateOf(false) }
        if (p.country != "Нидерланды" && p.countryCode != "NL") TextButton(onClick = { manualPpm = true }) {
            Text("Вписать цену за м² самому / убрать неверный замер", fontSize = 12.sp)
        }
        if (manualPpm) {
            var v by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { manualPpm = false },
                title = { Text("Цена за м² сейчас") },
                text = {
                    Column {
                        Text("Средняя цена за м² похожих квартир в объявлениях, в валюте объекта. Сохранится как новый замер — от него считается стоимость и рост.", fontSize = 12.sp)
                        NumberField("Цена за м²", v) { v = it }
                        if (p.ppm.isNotEmpty()) TextButton(onClick = {
                            Store.edit(ctx) { d -> d.copy(properties = d.properties.map { x -> if (x.id != p.id) x else x.copy(ppm = x.ppm.dropLast(1), ppmLow = null, ppmHigh = null, ppmSources = emptyMap(), ppmNote = "последний замер удалён") }) }
                            manualPpm = false
                        }) { Text("Удалить последний замер (" + money(p.ppm.last().c, p.currency) + ")", color = Pro.Down) }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        Fmt.num(v)?.takeIf { it > 0 }?.let { n ->
                            val note = "вписано вручную, " + java.text.SimpleDateFormat("dd.MM.yyyy", Locale.US).format(java.util.Date())
                            Store.edit(ctx) { d -> d.copy(properties = d.properties.map { x -> if (x.id != p.id) x else x.copy(ppm = x.ppm + com.vel.portfoliowidget.data.Point(System.currentTimeMillis(), n), ppmLow = null, ppmHigh = null, ppmSources = emptyMap(), ppmNote = note) }) }
                        }
                        manualPpm = false
                    }) { Text("Сохранить") }
                },
                dismissButton = { TextButton(onClick = { manualPpm = false }) { Text("Отмена") } },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
            OutlinedButton(onClick = onEdit) { Text("✎ Изменить") }
            if (p.lat != null && p.lon != null) OutlinedButton(onClick = {
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${p.lat},${p.lon}?q=${p.lat},${p.lon}(${Uri.encode(p.name)})")))
                }
            }) { Text("На карте") }
        }
    }
}

@Composable
private fun PropertyDialog(p: Property?, onDismiss: () -> Unit, onSave: (Property, Boolean) -> Unit) {
    var name by remember { mutableStateOf(p?.name ?: "") }
    var address by remember { mutableStateOf(p?.address ?: "") }
    var buy by remember { mutableStateOf(p?.purchasePrice?.let(::trimNum) ?: "") }
    var date by remember { mutableStateOf(p?.purchaseDate ?: "") }
    var manual by remember { mutableStateOf(p?.manualValue?.let(::trimNum) ?: "") }
    var share by remember { mutableStateOf(p?.share?.let(::trimNum) ?: "100") }
    var mortgage by remember { mutableStateOf(p?.mortgage?.let(::trimNum) ?: "") }
    var currency by remember { mutableStateOf(p?.currency ?: "EUR") }
    var country by remember { mutableStateOf(p?.countryCode ?: "") }
    var area by remember { mutableStateOf(p?.area?.let(::trimNum) ?: "") }
    var rooms by remember { mutableStateOf(p?.rooms?.toString() ?: "") }
    val cs = when (currency) { "RUB" -> "₽"; "USD" -> "$"; else -> "€" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p == null) "Новый объект" else "Изменить объект") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название (дом, квартира…)") }, singleLine = true)
                OutlinedTextField(address, { address = it }, label = { Text("Адрес: улица дом, индекс, город") })
                Text("Нидерланды: хватит индекса и номера дома (5085 AA 12). Россия: город, улица, дом — номер квартиры можно не писать.", fontSize = 11.sp, color = Pro.Sub)
                Text("Страна:", fontSize = 13.sp)
                (Estate.COUNTRIES.entries.map { it.key to it.value } + ("" to "Другая")).chunked(3).forEach { rowItems -> Row {
                    rowItems.forEach { (k, l) ->
                        TextButton(onClick = {
                            country = k
                            currency = when (k) { "RU" -> "RUB"; "UA" -> "USD"; "" -> currency; else -> "EUR" }
                        }) { Text(l, color = if (country == k) Pro.Accent else Pro.Sub) }
                    }
                } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Валюта: ", fontSize = 13.sp)
                    listOf("EUR" to "€", "RUB" to "₽", "USD" to "$").forEach { (k, l) ->
                        TextButton(onClick = { currency = k }) { Text(l, color = if (currency == k) Pro.Accent else Pro.Sub) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f)) { NumberField("Площадь, м²", area) { area = it } }
                    Box(Modifier.weight(1f)) { NumberField("Комнат", rooms) { rooms = it } }
                }
                NumberField("Цена покупки, $cs", buy) { buy = it }
                OutlinedTextField(date, { date = it }, label = { Text("Дата покупки (ДД.ММ.ГГГГ)") }, singleLine = true)
                NumberField("Своя оценка, $cs (необязательно)", manual) { manual = it }
                NumberField("Ваша доля, %", share) { share = it }
                NumberField("Остаток ипотеки, $cs (необязательно)", mortgage) { mortgage = it }
            }
        },
        confirmButton = {
            TextButton(enabled = address.isNotBlank(), onClick = {
                val changedAddr = p == null || p.address != address.trim() || p.countryCode != country
                val base = p ?: Property(id = System.currentTimeMillis(), name = "", address = "")
                val saved = base.copy(
                    name = name.trim(), address = address.trim(),
                    purchasePrice = Fmt.num(buy), purchaseDate = date.trim(), manualValue = Fmt.num(manual),
                    share = Fmt.num(share)?.coerceIn(0.0, 100.0) ?: 100.0, mortgage = Fmt.num(mortgage),
                    currency = currency, area = Fmt.num(area), rooms = rooms.trim().toIntOrNull(), countryCode = country,
                ).let { if (changedAddr) it.copy(found = null, error = null, woz = emptyList(), regionAvg = emptyList(), lat = null, lon = null) else it }
                onSave(saved, false)
            }) { Text("Сохранить") }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (p != null) TextButton(onClick = { onSave(p, true) }) { Text("Удалить", color = Pro.Down) }
                TextButton(onClick = onDismiss) { Text("Отмена") }
            }
        },
    )
}
