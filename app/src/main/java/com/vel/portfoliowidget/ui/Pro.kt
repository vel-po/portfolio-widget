package com.vel.portfoliowidget.ui

import androidx.compose.animation.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.vel.portfoliowidget.data.AppData
import com.vel.portfoliowidget.data.Defaults
import com.vel.portfoliowidget.data.Mode
import com.vel.portfoliowidget.data.Quote
import com.vel.portfoliowidget.data.Stock
import com.vel.portfoliowidget.logic.Calc
import com.vel.portfoliowidget.logic.Fmt
import com.vel.portfoliowidget.logic.StockView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Цвета «биржевого терминала». */
object Pro {
    val Bg = Color(0xFF0B1220)
    val Card = Color(0xFF121B2E)
    val Card2 = Color(0xFF17233B)
    val Line = Color(0xFF22304D)
    val Text = Color(0xFFE6EDF7)
    val Sub = Color(0xFF8A99B3)
    val Up = Color(0xFF22C55E)
    val Down = Color(0xFFEF4444)
    val Warn = Color(0xFFF5C542)
    val Accent = Color(0xFF3B82F6)
    val Mono = FontFamily.Monospace

    val scheme = darkColorScheme(
        primary = Accent, background = Bg, surface = Card, surfaceVariant = Card2,
        onBackground = Text, onSurface = Text, onSurfaceVariant = Sub, outline = Line,
    )

    val sectorColors = listOf(
        Color(0xFF3B82F6), Color(0xFF22C55E), Color(0xFFF59E0B), Color(0xFFA855F7), Color(0xFFEF4444),
        Color(0xFF14B8A6), Color(0xFFEC4899), Color(0xFF84CC16), Color(0xFF64748B), Color(0xFFF97316),
    )

    fun change(q: Quote?): Double? = q?.prevClose?.takeIf { it > 0 }?.let { (q.price / it - 1) * 100 }
}

/** Логотип компании: иконка сайта в кружке, пока грузится — буквы тикера. */
@Composable
fun Logo(stock: Stock?, ticker: String, size: Int = 40) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color.White),
        contentAlignment = Alignment.Center,
    ) {
        Text(ticker.take(2), fontSize = (size / 3).sp, fontWeight = FontWeight.Bold, color = Color(0xFF1B2A4A))
        stock?.domain?.let { d ->
            AsyncImage(
                model = "https://www.google.com/s2/favicons?domain=$d&sz=128",
                contentDescription = ticker,
                modifier = Modifier.size((size * 0.72).dp).clip(CircleShape),
            )
        }
    }
}

/** Маленький значок издания у новости. */
@Composable
fun SourceIcon(url: String, size: Int = 16) {
    val host = runCatching { java.net.URI(url).host }.getOrNull() ?: return
    AsyncImage(
        model = "https://www.google.com/s2/favicons?domain=$host&sz=64",
        contentDescription = null,
        modifier = Modifier.size(size.dp).clip(RoundedCornerShape(3.dp)),
    )
}

@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier) {
    if (values.size < 2) { Box(modifier); return }
    Canvas(modifier) {
        val min = values.min()
        val max = values.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = (size.height * (1 - (v - min) / span)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fill = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
        drawPath(path, color, style = Stroke(width = 3f))
    }
}

/** Цена со вспышкой: зелёной, если выросла с прошлого обновления, красной — если упала. */
@Composable
fun FlashPrice(price: Double, currency: String, fontSize: Int = 16) {
    var last by remember { mutableStateOf<Double?>(null) }
    val bg = remember { Animatable(Color.Transparent) }
    LaunchedEffect(price) {
        val prev = last
        last = price
        if (prev != null && prev != price) {
            bg.snapTo((if (price > prev) Pro.Up else Pro.Down).copy(alpha = 0.45f))
            bg.animateTo(Color.Transparent, tween(1200))
        }
    }
    Text(
        Fmt.money(price, currency),
        modifier = Modifier.background(bg.value, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
        fontFamily = Pro.Mono, fontWeight = FontWeight.Bold, fontSize = fontSize.sp, color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
fun ChangeChip(pct: Double?) {
    if (pct == null) return
    val c = if (pct >= 0) Pro.Up else Pro.Down
    Text(
        (if (pct >= 0) "▲ " else "▼ ") + String.format(Locale.US, "%.2f%%", abs(pct)),
        modifier = Modifier.background(c.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = c, fontFamily = Pro.Mono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
    )
}

/** Пульс рынка: индексы, валюта, золото, индекс страха. */
@Composable
fun PulseBar(data: AppData) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
        items(Defaults.pulse) { (sym, name) ->
            val q = data.quotes[sym]
            Column(
                Modifier.background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    q?.let { if (sym == "EURUSD=X") String.format(Locale.US, "%.4f", it.price) else String.format(Locale.US, "%,.2f", it.price).replace(',', ' ') } ?: "…",
                    fontFamily = Pro.Mono, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                )
                Pro.change(q)?.let { ch ->
                    val bad = if (sym == "^VIX") ch > 0 else ch < 0 // рост страха — плохо
                    Text(
                        (if (ch >= 0) "+" else "") + String.format(Locale.US, "%.2f%%", ch),
                        fontFamily = Pro.Mono, fontSize = 11.sp, color = if (bad) Pro.Down else Pro.Up,
                    )
                }
            }
        }
    }
}

/** Стоимость позиции в евро (долларовые бумаги пересчитываются по курсу EUR/USD). */
fun toEur(v: Double, currency: String, eurusd: Double?): Double =
    if (currency.uppercase() == "EUR" || eurusd == null || eurusd <= 0) v else v / eurusd

/** Валюта бумаги: по котировке, а если её нет — по бирже в тикере. */
fun currencyOf(s: Stock, q: Quote?): String = q?.currency ?: if (s.symbol.contains('.')) "EUR" else "USD"

data class PortfolioCalc(
    val value: Double, val day: Double, val cost: Double,
    val parts: List<Pair<String, Double>>, val noPrice: List<String>,
)

/** Стоимость портфеля в евро: бумаги без цены считаются по цене покупки, наличные — отдельной долей. */
fun calcPortfolio(data: AppData, bySector: Boolean): PortfolioCalc {
    val eurusd = data.quotes["EURUSD=X"]?.price
    var value = 0.0; var day = 0.0; var cost = 0.0
    val parts = mutableMapOf<String, Double>()
    val noPrice = mutableListOf<String>()
    data.stocks.filter { (it.shares ?: 0.0) > 0 }.forEach { s ->
        val q = data.quotes[s.symbol]
        val cur = currencyOf(s, q)
        val n = s.shares!!
        val price = q?.price ?: s.avgCost ?: return@forEach
        if (q == null) noPrice += Fmt.ticker(s.symbol)
        val v = toEur(n * price, cur, eurusd)
        value += v
        q?.prevClose?.let { day += toEur(n * (q.price - it), cur, eurusd) }
        s.avgCost?.let { cost += toEur(n * it, cur, eurusd) }
        val key = if (bySector) (s.sector ?: "Другое") else Fmt.ticker(s.symbol)
        parts[key] = (parts[key] ?: 0.0) + v
    }
    val cash = data.settings.cashEur
    if (cash > 0) { value += cash; cost += cash; parts["Наличные"] = (parts["Наличные"] ?: 0.0) + cash }
    return PortfolioCalc(value, day, cost, parts.entries.sortedByDescending { it.value }.map { it.key to it.value }, noPrice)
}

@Composable
private fun Donut(slices: List<Pair<String, Double>>, total: Double, size: Int, stroke: Float, center: String? = null) {
    Box(contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size.dp)) {
            var start = -90f
            slices.forEachIndexed { i, (_, v) ->
                val sweep = (v / total * 360).toFloat()
                drawArc(
                    Pro.sectorColors[i % Pro.sectorColors.size], start, (sweep - 1.5f).coerceAtLeast(0.5f), false,
                    topLeft = Offset(stroke / 2, stroke / 2), size = Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(width = stroke),
                )
                start += sweep
            }
        }
        center?.let { Text(it, fontSize = 13.sp, color = Pro.Sub, fontWeight = FontWeight.SemiBold) }
    }
}

/** Карточка портфеля: стоимость, прибыль, круговая диаграмма. Суммы можно скрыть кнопкой 👁. */
@Composable
fun PortfolioCard(data: AppData) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var bySector by remember { mutableStateOf(true) }
    var editing by remember { mutableStateOf(false) }
    val p = calcPortfolio(data, bySector)
    if (p.value <= 0) {
        OutlinedButton(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) { Text("Добавить мои позиции") }
        if (editing) PositionsDialog(data) { editing = false }
        return
    }
    val hide = data.settings.hideAmounts
    val total = p.value - p.cost

    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .background(Brush.linearGradient(listOf(Color(0xFF1A2A4D), Color(0xFF111A2E))), RoundedCornerShape(20.dp))
            .border(1.dp, Pro.Line, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (hide) "Состав портфеля" else "Мой портфель", fontSize = 13.sp, color = Pro.Sub, modifier = Modifier.weight(1f))
            TextButton(onClick = { editing = true }) { Text("✎ Позиции", fontSize = 12.sp, color = Pro.Accent) }
            TextButton(onClick = {
                com.vel.portfoliowidget.data.Store.editSettings(ctx) { it.copy(hideAmounts = !it.hideAmounts) }
            }) { Text(if (hide) "👁 Показать" else "🙈 Скрыть", fontSize = 12.sp, color = Pro.Accent) }
        }
        if (!hide) {
            Text(Fmt.money(p.value, "EUR"), fontFamily = Pro.Mono, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Pro.Text)
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PnL("За день", p.day, if (p.value - p.day > 0) p.day / (p.value - p.day) * 100 else null)
                if (p.cost > 0) PnL("Всего", total, total / p.cost * 100)
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Donut(p.parts, p.value, 110, 26f)
                Spacer(Modifier.width(14.dp))
                Legend(p, Modifier.weight(1f), 7)
            }
        } else {
            // Без сумм: крупная диаграмма и доли в процентах
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Donut(p.parts, p.value, 190, 40f, if (bySector) "${p.parts.size} секторов" else "${p.parts.size} позиций")
            }
            Spacer(Modifier.height(12.dp))
            p.parts.chunked(2).forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { (name, v) ->
                        val i = p.parts.indexOfFirst { it.first == name }
                        Row(Modifier.weight(1f).padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(10.dp).background(Pro.sectorColors[i % Pro.sectorColors.size], CircleShape))
                            Spacer(Modifier.width(6.dp))
                            Text(name, fontSize = 13.sp, color = Pro.Text, modifier = Modifier.weight(1f), maxLines = 1)
                            Text(String.format(Locale.US, "%.1f%%", v / p.value * 100), fontFamily = Pro.Mono, fontSize = 13.sp, color = Pro.Sub)
                            Spacer(Modifier.width(10.dp))
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        if (p.noPrice.isNotEmpty()) {
            Text(
                "≈ Без цены: ${p.noPrice.joinToString()} — посчитаны по цене покупки. Проверьте тикер в «✎ Позиции».",
                fontSize = 11.sp, color = Pro.Warn,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { bySector = true }) { Text("По секторам", color = if (bySector) Pro.Accent else Pro.Sub, fontSize = 12.sp) }
            TextButton(onClick = { bySector = false }) { Text("По бумагам", color = if (!bySector) Pro.Accent else Pro.Sub, fontSize = 12.sp) }
        }
    }
    if (editing) PositionsDialog(data) { editing = false }
}

@Composable
private fun Legend(p: PortfolioCalc, modifier: Modifier, max: Int) {
    Column(modifier) {
        p.parts.take(max).forEachIndexed { i, (name, v) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).background(Pro.sectorColors[i % Pro.sectorColors.size], CircleShape))
                Spacer(Modifier.width(6.dp))
                Text(name, fontSize = 12.sp, color = Pro.Text, modifier = Modifier.weight(1f), maxLines = 1)
                Text(String.format(Locale.US, "%.0f%%", v / p.value * 100), fontFamily = Pro.Mono, fontSize = 12.sp, color = Pro.Sub)
            }
        }
    }
}

/** Редактор позиций: количество, средняя цена, тикер на Yahoo и наличные. Всё сразу пересчитывает диаграмму. */
@Composable
fun PositionsDialog(data: AppData, onClose: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val rows = remember {
        androidx.compose.runtime.mutableStateListOf<Triple<String, String, String>>().apply {
            data.stocks.forEach { add(Triple(it.symbol, it.shares?.let(::trimNum) ?: "", it.avgCost?.let(::trimNum) ?: "")) }
        }
    }
    val symbols = remember { androidx.compose.runtime.mutableStateListOf<String>().apply { data.stocks.forEach { add(it.symbol) } } }
    var cash by remember { mutableStateOf(trimNum(data.settings.cashEur)) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Мои позиции") },
        text = {
            LazyColumn(Modifier.height(460.dp)) {
                item {
                    androidx.compose.material3.OutlinedTextField(
                        cash, { cash = it }, label = { Text("Наличные на счёте, €") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                    )
                    Text("Количество 0 или пусто — бумага не входит в портфель, но остаётся в списке.", fontSize = 11.sp, color = Pro.Sub, modifier = Modifier.padding(vertical = 6.dp))
                }
                items(rows.size) { i ->
                    val (orig, sh, avg) = rows[i]
                    val stock = data.stocks.firstOrNull { it.symbol == orig }
                    val q = data.quotes[orig]
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Logo(stock, Fmt.ticker(orig), 28)
                            Spacer(Modifier.width(8.dp))
                            Text(Fmt.ticker(orig), fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(
                                q?.let { "цена " + Fmt.money(it.price, it.currency) } ?: "нет цены",
                                fontSize = 11.sp, color = if (q == null) Pro.Warn else Pro.Sub,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            androidx.compose.material3.OutlinedTextField(
                                sh, { rows[i] = Triple(orig, it, avg) }, label = { Text("Штук") }, singleLine = true, modifier = Modifier.weight(1f),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                            )
                            androidx.compose.material3.OutlinedTextField(
                                avg, { rows[i] = Triple(orig, sh, it) }, label = { Text("Ср. цена") }, singleLine = true, modifier = Modifier.weight(1f),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                            )
                        }
                        if (q == null || orig.contains('.')) {
                            androidx.compose.material3.OutlinedTextField(
                                symbols[i], { symbols[i] = it.trim().uppercase() }, label = { Text("Тикер на Yahoo (например VUAA.DE)") },
                                singleLine = true, modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                com.vel.portfoliowidget.data.Store.edit(ctx) { d ->
                    d.copy(
                        settings = d.settings.copy(cashEur = cash.trim().replace(',', '.').toDoubleOrNull() ?: d.settings.cashEur),
                        stocks = d.stocks.map { s ->
                            val i = rows.indexOfFirst { it.first == s.symbol }
                            if (i < 0) s else {
                                val (_, sh, avg) = rows[i]
                                val newSym = symbols[i].ifBlank { s.symbol }
                                s.copy(
                                    symbol = newSym,
                                    shares = sh.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 },
                                    avgCost = avg.trim().replace(',', '.').toDoubleOrNull(),
                                )
                            }
                        },
                    )
                }
                com.vel.portfoliowidget.logic.Scheduler.refreshNow(ctx)
                onClose()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } },
    )
}

@Composable
private fun PnL(label: String, eur: Double, pct: Double?) {
    val c = if (eur >= 0) Pro.Up else Pro.Down
    Column {
        Text(label, fontSize = 11.sp, color = Pro.Sub)
        Text(
            (if (eur >= 0) "+" else "−") + Fmt.money(abs(eur), "EUR") + (pct?.let { String.format(Locale.US, "  %+.2f%%", it) } ?: ""),
            fontFamily = Pro.Mono, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = c,
        )
    }
}

/** Строка бумаги в стиле брокерского приложения. */
@Composable
fun ProStockRow(data: AppData, s: Stock, v: StockView, onOpen: (String) -> Unit) {
    val q = data.quotes[s.symbol]
    val ch = Pro.change(q)
    val tint = when { ch == null -> Color.Transparent; ch >= 0 -> Pro.Up.copy(alpha = 0.05f); else -> Pro.Down.copy(alpha = 0.06f) }
    val levelColor = when { v.level == 2 -> Pro.Up; v.level == 1 -> Color(0xFF9BD770); v.overvalued -> Color(0xFFF0954A); else -> Pro.Sub }
    Column(
        Modifier.fillMaxWidth().padding(vertical = 4.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(16.dp))
            .background(tint, RoundedCornerShape(16.dp))
            .border(1.dp, Pro.Line.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
            .clickable { onOpen(s.symbol) }
            .padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Logo(s, Fmt.ticker(s.symbol))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(Fmt.ticker(s.symbol), fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(s.name, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Sparkline(
                data.sparks[s.symbol] ?: emptyList(),
                if ((data.sparks[s.symbol]?.let { it.last() - it.first() } ?: 0.0) >= 0) Pro.Up else Pro.Down,
                Modifier.width(64.dp).height(30.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                if (q != null) FlashPrice(q.price, q.currency) else Text("…", color = Pro.Sub)
                ChangeChip(ch)
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(levelColor, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text(
                when (s.mode) {
                    Mode.FAIR -> "К справедливой ${v.value}" + (s.fairValue?.let { " · ${Fmt.money(it, q?.currency ?: "USD")}" } ?: "")
                    Mode.LEVELS -> "Уровни: ${v.value}"
                    else -> "Без сигналов"
                },
                fontSize = 12.sp, color = levelColor, modifier = Modifier.weight(1f), maxLines = 1,
            )
            if (q != null && (s.shares ?: 0.0) > 0 && !data.settings.hideAmounts) {
                val pos = s.shares!! * q.price
                Text(
                    Fmt.money(pos, q.currency) + (s.avgCost?.let { String.format(Locale.US, "  %+.1f%%", (q.price / it - 1) * 100) } ?: ""),
                    fontFamily = Pro.Mono, fontSize = 12.sp,
                    color = s.avgCost?.let { if (q.price >= it) Pro.Up else Pro.Down } ?: Pro.Sub,
                )
            }
        }
    }
}

/** Главный экран в новом оформлении. */
@Composable
fun ProStocksScreen(data: AppData, actions: Actions, onOpen: (String) -> Unit, onAdd: () -> Unit) {
    val st = data.settings
    val sorted = data.stocks
        .map { it to Calc.view(it, data.quotes[it.symbol], st) }
        .sortedWith(compareByDescending<Pair<Stock, StockView>> { it.second.level }.thenByDescending { it.second.discount ?: -999.0 })
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item { PulseBar(data) }
        item { PortfolioCard(data) }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Бумаги", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    val upd = if (data.lastUpdate > 0) SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(data.lastUpdate)) else "—"
                    Text(
                        (if (st.liveMode) "● онлайн · " else "обновлено ") + upd + " · купить −${st.buyPct.toInt()}%, будильник −${st.strongPct.toInt()}%",
                        fontSize = 11.sp, color = if (st.liveMode) Pro.Up else Pro.Sub,
                    )
                }
                TextButton(onClick = actions.refresh) { Text("Обновить") }
            }
        }
        items(sorted, key = { it.first.symbol }) { (s, v) -> ProStockRow(data, s, v, onOpen) }
        item {
            OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("+ Добавить бумагу") }
        }
    }
}
