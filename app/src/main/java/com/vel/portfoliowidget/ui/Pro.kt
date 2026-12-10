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

/** Карточка портфеля: стоимость, прибыль за день и всего, круговая диаграмма. */
@Composable
fun PortfolioCard(data: AppData) {
    val eurusd = data.quotes["EURUSD=X"]?.price
    val held = data.stocks.filter { (it.shares ?: 0.0) > 0 && data.quotes[it.symbol] != null }
    if (held.isEmpty()) return
    var bySector by remember { mutableStateOf(true) }
    var value = 0.0; var day = 0.0; var cost = 0.0
    val parts = mutableMapOf<String, Double>()
    held.forEach { s ->
        val q = data.quotes[s.symbol]!!
        val n = s.shares!!
        val v = toEur(n * q.price, q.currency, eurusd)
        value += v
        q.prevClose?.let { day += toEur(n * (q.price - it), q.currency, eurusd) }
        s.avgCost?.let { cost += toEur(n * it, q.currency, eurusd) }
        val key = if (bySector) (s.sector ?: "Другое") else Fmt.ticker(s.symbol)
        parts[key] = (parts[key] ?: 0.0) + v
    }
    val total = value - cost
    val slices = parts.entries.sortedByDescending { it.value }

    Column(
        Modifier.fillMaxWidth().padding(vertical = 6.dp)
            .background(Brush.linearGradient(listOf(Color(0xFF1A2A4D), Color(0xFF111A2E))), RoundedCornerShape(20.dp))
            .border(1.dp, Pro.Line, RoundedCornerShape(20.dp))
            .padding(16.dp),
    ) {
        Text("Мой портфель", fontSize = 13.sp, color = Pro.Sub)
        Text(Fmt.money(value, "EUR"), fontFamily = Pro.Mono, fontWeight = FontWeight.Bold, fontSize = 28.sp, color = Pro.Text)
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            PnL("За день", day, if (value - day > 0) day / (value - day) * 100 else null)
            if (cost > 0) PnL("Всего", total, total / cost * 100)
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(110.dp)) {
                var start = -90f
                slices.forEachIndexed { i, e ->
                    val sweep = (e.value / value * 360).toFloat()
                    drawArc(Pro.sectorColors[i % Pro.sectorColors.size], start, sweep - 1.5f, false,
                        topLeft = Offset(10f, 10f), size = Size(size.width - 20f, size.height - 20f), style = Stroke(width = 26f))
                    start += sweep
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                slices.take(7).forEachIndexed { i, e ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(Pro.sectorColors[i % Pro.sectorColors.size], CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(e.key, fontSize = 12.sp, color = Pro.Text, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(String.format(Locale.US, "%.0f%%", e.value / value * 100), fontFamily = Pro.Mono, fontSize = 12.sp, color = Pro.Sub)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { bySector = true }) { Text("По секторам", color = if (bySector) Pro.Accent else Pro.Sub, fontSize = 12.sp) }
            TextButton(onClick = { bySector = false }) { Text("По бумагам", color = if (!bySector) Pro.Accent else Pro.Sub, fontSize = 12.sp) }
        }
    }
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
            if (q != null && (s.shares ?: 0.0) > 0) {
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
