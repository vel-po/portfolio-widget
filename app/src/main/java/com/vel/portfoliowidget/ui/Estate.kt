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
private fun pct(v: Double) = String.format(Locale.US, "%+.1f%%", v)

/** Ваша часть: стоимость × доля − ипотека. */
private fun equity(p: Property, data: AppData): Double? =
    Estate.estimate(p, data.pbk)?.first?.let { it * p.share / 100 - (p.mortgage ?: 0.0) }

@Composable
fun RealEstateScreen(data: AppData) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf<Property?>(null) }
    var adding by remember { mutableStateOf(false) }
    val hide = data.settings.hideAmounts
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            val total = data.properties.mapNotNull { equity(it, data) }.sum()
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
                    Text(if (hide) "•••" else eur(total), fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = Pro.Mono)
                    Text("ваша доля за вычетом ипотеки", fontSize = 11.sp, color = Pro.Sub)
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

@Composable
private fun PropertyCard(p: Property, data: AppData, hide: Boolean, onEdit: () -> Unit) {
    val ctx = LocalContext.current
    val est = Estate.estimate(p, data.pbk)
    ProCard(p.name.ifBlank { "Объект" }) {
        Text(p.found ?: p.address, fontSize = 12.sp, color = Pro.Sub)
        listOfNotNull(p.municipality?.let { "община $it" }, p.country).takeIf { it.isNotEmpty() }?.let {
            Text(it.joinToString(" · "), fontSize = 11.sp, color = Pro.Sub)
        }
        Spacer(Modifier.height(6.dp))
        when {
            est != null -> {
                Text(if (hide) "•••" else eur(est.first), fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = Pro.Mono)
                Text("оценка: ${est.second}", fontSize = 11.sp, color = Pro.Sub)
                p.purchasePrice?.let { buy ->
                    val diff = est.first - buy
                    Text(
                        (if (hide) "" else (if (diff >= 0) "+" else "−") + eur(kotlin.math.abs(diff)) + "  ") + pct((est.first / buy - 1) * 100) + " к цене покупки",
                        fontSize = 13.sp, color = if (diff >= 0) Pro.Up else Pro.Down, fontWeight = FontWeight.SemiBold,
                    )
                }
                if (p.share != 100.0 || p.mortgage != null) equity(p, data)?.let {
                    Text("Ваша часть: " + (if (hide) "•••" else eur(it)) + " (доля ${trimNum(p.share)}%" + (p.mortgage?.let { m -> ", ипотека " + (if (hide) "•••" else eur(m)) } ?: "") + ")", fontSize = 12.sp)
                }
            }
            p.found == null && p.error == null -> Text("Ищу адрес и цену…", fontSize = 13.sp, color = Pro.Sub)
        }
        p.error?.let { Text(it, fontSize = 12.sp, color = Pro.Warn) }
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
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p == null) "Новый объект" else "Изменить объект") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Название (дом, квартира…)") }, singleLine = true)
                OutlinedTextField(address, { address = it }, label = { Text("Адрес: улица дом, индекс, город") })
                Text("Для Нидерландов хватит индекса и номера дома, например 5085 AA 12.", fontSize = 11.sp, color = Pro.Sub)
                NumberField("Цена покупки, €", buy) { buy = it }
                OutlinedTextField(date, { date = it }, label = { Text("Дата покупки (ДД.ММ.ГГГГ)") }, singleLine = true)
                NumberField("Своя оценка, € (необязательно)", manual) { manual = it }
                NumberField("Ваша доля, %", share) { share = it }
                NumberField("Остаток ипотеки, € (необязательно)", mortgage) { mortgage = it }
            }
        },
        confirmButton = {
            TextButton(enabled = address.isNotBlank(), onClick = {
                val changedAddr = p == null || p.address != address.trim()
                val base = p ?: Property(id = System.currentTimeMillis(), name = "", address = "")
                val saved = base.copy(
                    name = name.trim(), address = address.trim(),
                    purchasePrice = Fmt.num(buy), purchaseDate = date.trim(), manualValue = Fmt.num(manual),
                    share = Fmt.num(share)?.coerceIn(0.0, 100.0) ?: 100.0, mortgage = Fmt.num(mortgage),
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
