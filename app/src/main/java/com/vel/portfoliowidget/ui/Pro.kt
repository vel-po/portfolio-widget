package com.vel.portfoliowidget.ui

import com.vel.portfoliowidget.data.yahooSymbol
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
    // проданные (покрытые) коллы — обязательство: вычитаем их текущую стоимость, как IBKR
    data.options.filter { it.covered }.forEach { o ->
        val oq = o.yahooSymbol()?.let { data.quotes[it] } ?: return@forEach
        val v = toEur(oq.price * o.contracts * 100, "USD", eurusd)
        value -= v
        oq.prevClose?.let { day -= toEur((oq.price - it) * o.contracts * 100, "USD", eurusd) }
        o.premium?.let { cost -= toEur(it * o.contracts * 100, "USD", eurusd) }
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
    val targets = remember { androidx.compose.runtime.mutableStateListOf<String>().apply { data.stocks.forEach { add(it.targetPct?.let(::trimNum) ?: "") } } }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Мои позиции и цели") },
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
                            androidx.compose.material3.OutlinedTextField(
                                targets[i], { targets[i] = it }, label = { Text("Цель %") }, singleLine = true, modifier = Modifier.weight(0.8f),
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
                                    targetPct = targets[i].trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 },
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
        item { BenchmarkCard(data) }
        item { DrawdownCard(data) }
        item { TargetsCard(data) }
        item { CurrencyCard(data) }
        item { DividendsCard(data) }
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

// ================= Сравнение с рынком, дивиденды, валюты, целевые доли =================

@Composable
private fun ProCard(title: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(20.dp))
            .border(1.dp, Pro.Line, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Text(title, fontSize = 13.sp, color = Pro.Sub)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

/** Цена на дату: последняя известная не позже t. */
private fun priceAt(points: List<com.vel.portfoliowidget.data.Point>, t: Long): Double? {
    var lo = 0; var hi = points.size - 1; var ans: Double? = null
    while (lo <= hi) {
        val mid = (lo + hi) / 2
        if (points[mid].t <= t) { ans = points[mid].c; lo = mid + 1 } else hi = mid - 1
    }
    return ans ?: points.firstOrNull()?.c
}

/** Доходность индекса за период из дневной истории. */
private fun indexReturn(h: List<com.vel.portfoliowidget.data.Point>?, period: String, live: Double? = null): Double? {
    if (h == null || h.size < 5) return null
    val lastC = live ?: h.last().c
    val now = java.time.LocalDate.now()
    val start = when (period) {
        "1m" -> now.minusMonths(1)
        "ytd" -> java.time.LocalDate.of(now.year, 1, 1).minusDays(1)
        else -> now.minusYears(1)
    }.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
    val base = priceAt(h, start) ?: return null
    return (lastC / base - 1) * 100
}

/**
 * Моя доходность «вживую»: цифра из IBKR на дату + изменение стоимости портфеля с той даты.
 * (1 + r) × (стоимость сейчас / стоимость в IBKR на дату) − 1. Пополнения после даты исказят — тогда обновите цифры.
 */
fun liveMine(base: Double?, data: AppData): Double? {
    base ?: return null
    val nav = data.settings.myNavAsOf ?: return base
    val now = calcPortfolio(data, true)
    if (now.noPrice.isNotEmpty() || now.value <= 0) return base
    return ((1 + base / 100) * (now.value / nav) - 1) * 100
}

/** Бенчмарк: моя доходность из IBKR против S&P 500, Nasdaq и среднего частного инвестора. */
@Composable
fun BenchmarkCard(data: AppData) {
    val st = data.settings
    var period by remember { mutableStateOf("1y") }
    val since = runCatching {
        val p = st.firstDeposit.trim().split('.', '-', '/')
        if (p.size == 3 && p[0].length == 4) java.time.LocalDate.of(p[0].toInt(), p[1].toInt(), p[2].toInt())
        else java.time.LocalDate.of(p[2].toInt(), p[1].toInt(), p[0].toInt())
    }.getOrNull()
    val allValue = calcPortfolio(data, true).value
    val mine = when (period) {
        "1m" -> liveMine(st.myRet1m, data); "ytd" -> liveMine(st.myRetYtd, data); "1y" -> liveMine(st.myRet1y, data)
        else -> if (st.deposits > 0 && allValue > 0) (allValue / st.deposits - 1) * 100 else null
    }
    fun allTime(sym: String): Double? {
        val h = data.history["all:$sym"] ?: return null
        val from = since?.atStartOfDay(java.time.ZoneId.systemDefault())?.toInstant()?.toEpochMilli() ?: return null
        val base = priceAt(h, from) ?: return null
        return ((data.quotes[sym]?.price ?: h.last().c) / base - 1) * 100
    }
    val spx = if (period == "all") allTime("^GSPC") else indexReturn(data.history["^GSPC"], period, data.quotes["^GSPC"]?.price)
    val ndx = if (period == "all") allTime("^IXIC") else indexReturn(data.history["^IXIC"], period, data.quotes["^IXIC"]?.price)
    // DALBAR QAIB 2026: в 2025 году средний частный инвестор в акциях получил +17,16% при S&P 500 +17,88%.
    val rows = listOfNotNull(
        Triple("Мой портфель", mine, Pro.Accent),
        Triple("S&P 500", spx, Color(0xFF94A3B8)),
        Triple("Nasdaq", ndx, Color(0xFFA855F7)),
        if (period == "1y") Triple("Средний инвестор*", 17.16, Color(0xFFF59E0B)) else null,
    )
    val maxAbs = rows.mapNotNull { it.second }.maxOfOrNull { abs(it) }?.coerceAtLeast(1.0) ?: 1.0
    ProCard("Моя доходность против рынка") {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf("1m" to "1 мес", "ytd" to "С нач. года", "1y" to "1 год", "all" to "Всё время").forEach { (k, label) ->
                TextButton(onClick = { period = k }) { Text(label, fontSize = 12.sp, color = if (period == k) Pro.Accent else Pro.Sub) }
            }
        }
        rows.forEach { (name, v, c) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 13.sp, modifier = Modifier.width(118.dp), maxLines = 1,
                    fontWeight = if (name == "Мой портфель") FontWeight.Bold else FontWeight.Normal)
                Box(Modifier.weight(1f).height(14.dp)) {
                    if (v != null) {
                        val frac = (abs(v) / maxAbs).toFloat().coerceIn(0.02f, 1f)
                        Box(Modifier.fillMaxWidth(frac).fillMaxSize().background(if (v >= 0) c else Pro.Down, RoundedCornerShape(4.dp)))
                    }
                }
                Spacer(Modifier.width(8.dp))
                Text(v?.let { String.format(Locale.US, "%+.1f%%", it) } ?: "…", fontFamily = Pro.Mono, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    color = when { v == null -> Pro.Sub; v >= 0 -> Pro.Up; else -> Pro.Down }, modifier = Modifier.width(62.dp))
            }
        }
        if (mine != null && spx != null) {
            val diff = mine - spx
            Text(
                (if (diff >= 0) "Вы обгоняете S&P 500 на " else "Вы отстаёте от S&P 500 на ") + String.format(Locale.US, "%.1f п.п.", abs(diff)),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (diff >= 0) Pro.Up else Pro.Down,
            )
        }
        Text(
            (if (period == "all") "За всё время: (стоимость портфеля − пополнения ${Fmt.money(st.deposits, "EUR")}) / пополнения. " +
                (if (since == null) "Чтобы сравнить с индексами, укажите дату первого пополнения в ⚙ → «Мой портфель». " else "Индексы — с ${st.firstDeposit}. ")
            else "Ваша доходность — TWR из IBKR в евро на ${st.myRetAsOf}, дальше пересчитывается по текущим ценам. Индексы — в долларах, по текущей цене. ") +
                "*Средний частный инвестор в фонды акций — DALBAR, 2025 год: +17,16% при S&P 500 +17,88%.",
            fontSize = 10.sp, color = Pro.Sub,
        )
    }
}

/** Просадка индекса за год: (сейчас от максимума, худшее падение). */
private fun drawdown(h: List<com.vel.portfoliowidget.data.Point>?): Pair<Double, Double>? {
    if (h == null || h.size < 20) return null
    var peak = h.first().c
    var worst = 0.0
    h.forEach { p ->
        if (p.c > peak) peak = p.c
        worst = minOf(worst, (p.c / peak - 1) * 100)
    }
    return (h.last().c / peak - 1) * 100 to worst
}

private fun drawdownLive(h: List<com.vel.portfoliowidget.data.Point>?, live: Double?): Pair<Double, Double>? =
    drawdown(if (h != null && live != null) h + com.vel.portfoliowidget.data.Point(System.currentTimeMillis(), live) else h)

/** Просадка: насколько портфель ниже своего максимума и худшее падение за год — против индексов. */
@Composable
fun DrawdownCard(data: AppData) {
    val st = data.settings
    val spx = drawdownLive(data.history["^GSPC"], data.quotes["^GSPC"]?.price)
    val ndx = drawdownLive(data.history["^IXIC"], data.quotes["^IXIC"]?.price)
    val rows = listOf(
        Triple("Мой портфель", liveMine(st.myDdNow, data)?.coerceAtMost(0.0), st.myDdMax?.let { m -> minOf(m, liveMine(st.myDdNow, data) ?: m) }),
        Triple("S&P 500", spx?.first, spx?.second),
        Triple("Nasdaq", ndx?.first, ndx?.second),
    )
    val worst = rows.mapNotNull { it.third }.minOrNull()?.let { abs(it) }?.coerceAtLeast(1.0) ?: 1.0
    ProCard("Просадка за год") {
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(118.dp))
            Text("сейчас от пика", fontSize = 10.sp, color = Pro.Sub, modifier = Modifier.weight(1f))
            Text("худшая", fontSize = 10.sp, color = Pro.Sub, modifier = Modifier.width(62.dp))
        }
        rows.forEach { (name, now, max) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, fontSize = 13.sp, modifier = Modifier.width(118.dp), maxLines = 1,
                    fontWeight = if (name == "Мой портфель") FontWeight.Bold else FontWeight.Normal)
                Box(Modifier.weight(1f).height(14.dp)) {
                    // светлая полоса — худшая просадка, тёмная — текущая
                    max?.let { Box(Modifier.fillMaxWidth((abs(it) / worst).toFloat().coerceIn(0.02f, 1f)).fillMaxSize().background(Pro.Down.copy(alpha = 0.3f), RoundedCornerShape(4.dp))) }
                    now?.let { Box(Modifier.fillMaxWidth((abs(it) / worst).toFloat().coerceIn(0.02f, 1f)).fillMaxSize().background(Pro.Down, RoundedCornerShape(4.dp))) }
                }
                Spacer(Modifier.width(6.dp))
                Text(now?.let { String.format(Locale.US, "%.1f%%", it) } ?: "…", fontFamily = Pro.Mono, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    color = Pro.Down, modifier = Modifier.width(52.dp))
                Text(max?.let { String.format(Locale.US, "%.1f%%", it) } ?: "…", fontFamily = Pro.Mono, fontSize = 12.sp, color = Pro.Sub, modifier = Modifier.width(52.dp))
            }
        }
        Text(
            "Тёмная полоса — насколько ниже максимума сейчас, светлая — худшее падение за год. Ваши цифры — по IBKR на ${st.myRetAsOf}, меняются в ⚙ → «Мой портфель».",
            fontSize = 10.sp, color = Pro.Sub,
        )
    }
}

/** Дивиденды: сколько примерно придёт за год и когда следующие выплаты. */
@Composable
fun DividendsCard(data: AppData) {
    val eurusd = data.quotes["EURUSD=X"]?.price
    val yearAgo = System.currentTimeMillis() - 365L * 24 * 3600 * 1000
    val rows = data.stocks.filter { (it.shares ?: 0.0) > 0 }.mapNotNull { s ->
        val divs = data.dividends[s.symbol]?.filter { it.t >= yearAgo } ?: return@mapNotNull null
        if (divs.isEmpty()) return@mapNotNull null
        val perShare = divs.sumOf { it.amount }
        val cur = currencyOf(s, data.quotes[s.symbol])
        val annual = toEur(perShare * s.shares!!, cur, eurusd)
        val gaps = divs.zipWithNext { a, b -> b.t - a.t }
        val gap = if (gaps.isNotEmpty()) gaps.sorted()[gaps.size / 2] else 91L * 24 * 3600 * 1000
        var next = divs.last().t + gap
        while (next < System.currentTimeMillis()) next += gap
        Triple(s, annual, next)
    }.sortedBy { it.third }
    if (rows.isEmpty()) return
    val total = rows.sumOf { it.second }
    val value = calcPortfolio(data, true).value
    val hide = data.settings.hideAmounts
    ProCard("Дивиденды за год (оценка по прошлым 12 месяцам)") {
        Text(
            (if (hide) "" else "≈ " + Fmt.money(total, "EUR") + " в год · ") + String.format(Locale.US, "доходность %.2f%%", total / value * 100),
            fontFamily = Pro.Mono, fontWeight = FontWeight.Bold, fontSize = 18.sp,
        )
        Spacer(Modifier.height(6.dp))
        val fmt = SimpleDateFormat("dd.MM", Locale.US)
        rows.forEach { (s, annual, next) ->
            Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Logo(s, Fmt.ticker(s.symbol), 24)
                Spacer(Modifier.width(8.dp))
                Text(Fmt.ticker(s.symbol), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("след. ~" + fmt.format(Date(next)), fontSize = 12.sp, color = Pro.Sub)
                if (!hide) {
                    Spacer(Modifier.width(10.dp))
                    Text(Fmt.money(annual, "EUR"), fontFamily = Pro.Mono, fontSize = 12.sp)
                }
            }
        }
        Text("Даты следующих выплат — примерные, по прошлому графику. Накопительные ETF (например VUAA) дивиденды не платят.", fontSize = 10.sp, color = Pro.Sub)
    }
}

/** Валютный разрез: доллары против евро и влияние курса. */
@Composable
fun CurrencyCard(data: AppData) {
    val eurusd = data.quotes["EURUSD=X"]?.price
    var usd = 0.0; var eur = data.settings.cashEur
    data.stocks.filter { (it.shares ?: 0.0) > 0 }.forEach { s ->
        val q = data.quotes[s.symbol]
        val price = q?.price ?: s.avgCost ?: return@forEach
        val cur = currencyOf(s, q)
        val v = toEur(s.shares!! * price, cur, eurusd)
        if (cur == "EUR") eur += v else usd += v
    }
    val total = usd + eur
    if (total <= 0) return
    val hide = data.settings.hideAmounts
    ProCard("Валюты портфеля") {
        Row(Modifier.fillMaxWidth().height(14.dp).clip(RoundedCornerShape(7.dp))) {
            Box(Modifier.weight((usd / total).toFloat().coerceAtLeast(0.01f)).fillMaxSize().background(Color(0xFF22C55E)))
            Box(Modifier.weight((eur / total).toFloat().coerceAtLeast(0.01f)).fillMaxSize().background(Color(0xFF3B82F6)))
        }
        Spacer(Modifier.height(6.dp))
        Row {
            Text(String.format(Locale.US, "🇺🇸 Доллар %.0f%%", usd / total * 100), color = Color(0xFF22C55E), fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(String.format(Locale.US, "🇪🇺 Евро %.0f%%", eur / total * 100), color = Color(0xFF3B82F6), fontSize = 13.sp)
        }
        Text(
            "Если доллар подешевеет к евро на 5%, портфель в евро потеряет примерно " +
                (if (hide) String.format(Locale.US, "%.1f%%", usd / total * 5) else Fmt.money(usd * 0.05, "EUR")) +
                eurusd?.let { String.format(Locale.US, " · курс EUR/USD %.4f", it) }.orEmpty(),
            fontSize = 11.sp, color = Pro.Sub,
        )
    }
}

/** Целевые доли: сколько докупить, чтобы выйти на цель. */
@Composable
fun TargetsCard(data: AppData) {
    val withTarget = data.stocks.filter { (it.targetPct ?: 0.0) > 0 }
    if (withTarget.isEmpty()) return
    val eurusd = data.quotes["EURUSD=X"]?.price
    val total = calcPortfolio(data, true).value
    if (total <= 0) return
    val hide = data.settings.hideAmounts
    val sumTargets = withTarget.sumOf { it.targetPct!! }
    ProCard("Целевые доли") {
        withTarget.sortedByDescending { s ->
            val q = data.quotes[s.symbol]
            val v = (s.shares ?: 0.0) * (q?.price ?: s.avgCost ?: 0.0)
            s.targetPct!! - toEur(v, currencyOf(s, q), eurusd) / total * 100
        }.forEach { s ->
            val q = data.quotes[s.symbol]
            val v = toEur((s.shares ?: 0.0) * (q?.price ?: s.avgCost ?: 0.0), currencyOf(s, q), eurusd)
            val now = v / total * 100
            val target = s.targetPct!!
            val need = target / 100 * total - v
            Column(Modifier.padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Logo(s, Fmt.ticker(s.symbol), 24)
                    Spacer(Modifier.width(8.dp))
                    Text(Fmt.ticker(s.symbol), fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(String.format(Locale.US, "%.1f%% → %.0f%%", now, target), fontFamily = Pro.Mono, fontSize = 12.sp, color = Pro.Sub)
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (need > 0) "докупить " + (if (hide) String.format(Locale.US, "%.1f%%", target - now) else Fmt.money(need, "EUR")) else "✓ выше цели",
                        fontSize = 12.sp, color = if (need > 0) Pro.Warn else Pro.Up,
                    )
                }
                Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(5.dp).background(Pro.Line, RoundedCornerShape(3.dp))) {
                    Box(Modifier.fillMaxWidth((now / target).toFloat().coerceIn(0f, 1f)).fillMaxSize().background(if (need > 0) Pro.Accent else Pro.Up, RoundedCornerShape(3.dp)))
                }
            }
        }
        if (kotlin.math.abs(sumTargets - 100) > 0.5) {
            Text(String.format(Locale.US, "Сумма целей %.0f%% — остальное без цели.", sumTargets), fontSize = 10.sp, color = Pro.Sub)
        }
    }
}
