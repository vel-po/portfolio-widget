package com.vel.crypto

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

object C {
    val Bg = Color(0xFF0B1020)
    val Card = Color(0xFF131A2E)
    val Card2 = Color(0xFF1A2340)
    val Line = Color(0xFF26314F)
    val Text = Color(0xFFE8ECF6)
    val Sub = Color(0xFF8C98B4)
    val Up = Color(0xFF22C55E)
    val Down = Color(0xFFEF4444)
    val Gold = Color(0xFFF7931A)
    val Mono = FontFamily.Monospace
    val scheme = darkColorScheme(
        primary = Gold, background = Bg, surface = Card, surfaceVariant = Card2,
        onBackground = Text, onSurface = Text, onSurfaceVariant = Sub, outline = Line,
    )
}

class MainActivity : ComponentActivity() {
    private val notif = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Engine.channels(this)
        Scheduler.ensure(this)
        Scheduler.refreshNow(this)
        if (Build.VERSION.SDK_INT >= 33) notif.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent { MaterialTheme(colorScheme = C.scheme) { CryptoApp() } }
    }
}

@Composable
fun CryptoApp() {
    val ctx = LocalContext.current
    val d by CryptoStore.state(ctx).collectAsState()
    var tab by remember { mutableIntStateOf(0) }
    var edit by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    Scaffold(
        containerColor = C.Bg,
        topBar = {
            Column(Modifier.statusBarsPadding()) {
                TabRow(selectedTabIndex = tab, containerColor = C.Bg) {
                    listOf("Монеты", "Новости", "Журнал", "Настройки").forEachIndexed { i, t ->
                        Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) })
                    }
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> CoinsScreen(d, onEdit = { edit = it }, onAdd = { adding = true })
                1 -> NewsScreen(d)
                2 -> LazyColumn(Modifier.padding(12.dp)) {
                    if (d.log.isEmpty()) item { Text("Сигналов пока не было", color = C.Sub) }
                    items(d.log) { Text(it, fontSize = 13.sp, modifier = Modifier.padding(vertical = 6.dp)) }
                }
                else -> SettingsScreen(d)
            }
        }
    }
    edit?.let { id -> d.coins.firstOrNull { it.id == id }?.let { CoinDialog(d, it) { edit = null } } ?: run { edit = null } }
    if (adding) AddCoinDialog { adding = false }
}

@Composable
fun CoinLogo(url: String?, symbol: String, size: Int = 40) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(C.Card2), contentAlignment = Alignment.Center) {
        Text(symbol.take(3), fontSize = (size / 3.4).sp, fontWeight = FontWeight.Bold, color = C.Sub)
        if (url != null) AsyncImage(model = url, contentDescription = symbol, modifier = Modifier.size(size.dp).clip(CircleShape))
    }
}

@Composable
fun Sparkline(values: List<Double>, color: Color, modifier: Modifier) {
    if (values.size < 2) { Box(modifier); return }
    Canvas(modifier) {
        val min = values.min(); val max = values.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            val y = (size.height * (1 - (v - min) / span)).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        val fill = Path().apply { addPath(path); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
        drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.3f), Color.Transparent)))
        drawPath(path, color, style = Stroke(width = 3f))
    }
}

@Composable
fun FlashPrice(price: Double, size: Int = 16) {
    var last by remember { mutableStateOf<Double?>(null) }
    val bg = remember { Animatable(Color.Transparent) }
    LaunchedEffect(price) {
        val prev = last; last = price
        if (prev != null && prev != price) {
            bg.snapTo((if (price > prev) C.Up else C.Down).copy(alpha = 0.45f))
            bg.animateTo(Color.Transparent, tween(1200))
        }
    }
    Text(
        Fmt.eur(price), Modifier.background(bg.value, RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
        fontFamily = C.Mono, fontWeight = FontWeight.Bold, fontSize = size.sp,
    )
}

@Composable
fun Chip(pct: Double?) {
    if (pct == null) return
    val c = if (pct >= 0) C.Up else C.Down
    Text(
        (if (pct >= 0) "▲ " else "▼ ") + String.format(Locale.US, "%.2f%%", abs(pct)),
        Modifier.background(c.copy(alpha = 0.16f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        color = c, fontFamily = C.Mono, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
    )
}

/** Полукруглая шкала индекса страха и жадности. */
@Composable
fun FearGreedGauge(value: Int?, text: String?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.size(120.dp, 66.dp)) {
            val stroke = 16f
            val rect = Size(size.width - stroke, (size.width - stroke))
            val tl = Offset(stroke / 2, stroke / 2)
            val colors = listOf(Color(0xFFEF4444), Color(0xFFF97316), Color(0xFFF5C542), Color(0xFF9BD770), Color(0xFF22C55E))
            colors.forEachIndexed { i, c -> drawArc(c, 180f + i * 36f, 34f, false, tl, rect, style = Stroke(stroke, cap = StrokeCap.Butt)) }
            value?.let {
                val a = Math.toRadians(180.0 + it / 100.0 * 180.0)
                val cx = size.width / 2; val cy = stroke / 2 + rect.height / 2
                val r = rect.width / 2 - 14f
                drawLine(C.Text, Offset(cx, cy), Offset((cx + r * Math.cos(a)).toFloat(), (cy + r * Math.sin(a)).toFloat()), strokeWidth = 5f, cap = StrokeCap.Round)
                drawCircle(C.Text, 7f, Offset(cx, cy))
            }
        }
        Text(value?.toString() ?: "—", fontFamily = C.Mono, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Text(FearGreed.ru(text), fontSize = 11.sp, color = C.Sub)
    }
}

@Composable
fun CoinsScreen(d: CryptoData, onEdit: (String) -> Unit, onAdd: () -> Unit) {
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        // Карточка рынка
        item {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 10.dp)
                    .background(Brush.linearGradient(listOf(Color(0xFF2A1E0B), Color(0xFF121A2E))), RoundedCornerShape(20.dp))
                    .border(1.dp, C.Line, RoundedCornerShape(20.dp)).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Крипторынок за сутки", fontSize = 12.sp, color = C.Sub)
                    Text(Fmt.pct(d.marketCapChange), fontFamily = C.Mono, fontWeight = FontWeight.Bold, fontSize = 24.sp,
                        color = if ((d.marketCapChange ?: 0.0) >= 0) C.Up else C.Down)
                    d.btcDominance?.let { Text(String.format(Locale.US, "Доля биткоина %.1f%%", it), fontSize = 12.sp, color = C.Sub) }
                    // Мои монеты
                    val mine = d.coins.filter { (it.amount ?: 0.0) > 0 && d.quotes[it.id] != null }
                    if (mine.isNotEmpty()) {
                        val v = mine.sumOf { it.amount!! * d.quotes[it.id]!!.price }
                        val cost = mine.sumOf { (it.avgCost ?: 0.0) * it.amount!! }
                        Spacer(Modifier.height(8.dp))
                        Text("Мои монеты", fontSize = 12.sp, color = C.Sub)
                        Text(Fmt.eur(v), fontFamily = C.Mono, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        if (cost > 0) Text(String.format(Locale.US, "%+.2f%%", (v / cost - 1) * 100), fontFamily = C.Mono, fontSize = 12.sp, color = if (v >= cost) C.Up else C.Down)
                    }
                }
                FearGreedGauge(d.fearGreed, d.fearGreedText)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Монеты", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("обновлено " + (if (d.lastUpdate > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(d.lastUpdate)) else "—") + " · график за 7 дней",
                        fontSize = 11.sp, color = C.Sub)
                }
                TextButton(onClick = { Scheduler.refreshNow(ctx) }) { Text("Обновить") }
            }
        }
        items(d.coins, key = { it.id }) { c ->
            val q = d.quotes[c.id]
            val lvl = q?.let { Engine.level(c, it) } ?: 0
            Column(
                Modifier.fillMaxWidth().padding(vertical = 4.dp)
                    .background(C.Card, RoundedCornerShape(16.dp))
                    .border(1.dp, if (lvl == 2) C.Up else C.Line.copy(alpha = 0.6f), RoundedCornerShape(16.dp))
                    .clickable { onEdit(c.id) }.padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CoinLogo(q?.image, c.symbol)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(c.symbol, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(c.name + (q?.rank?.let { " · #$it" } ?: ""), fontSize = 11.sp, color = C.Sub, maxLines = 1)
                    }
                    Sparkline(q?.spark ?: emptyList(), if ((q?.change7d ?: 0.0) >= 0) C.Up else C.Down, Modifier.width(70.dp).height(32.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(horizontalAlignment = Alignment.End) {
                        if (q != null) FlashPrice(q.price) else Text("…", color = C.Sub)
                        Chip(q?.change24h)
                    }
                }
                if (q != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(when (lvl) { 2 -> C.Up; 1 -> Color(0xFFF5C542); else -> C.Sub }, CircleShape))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            (q.athChange?.let { String.format(Locale.US, "От максимума %.0f%%", it) } ?: "") +
                                " · 7 дней ${Fmt.pct(q.change7d)}",
                            fontSize = 12.sp, color = C.Sub, modifier = Modifier.weight(1f), maxLines = 1,
                        )
                        Text(
                            c.buyBelow?.let { "сигнал < ${Fmt.eur(it)}" } ?: "сигнал при −${c.dropAlertPct.toInt()}%",
                            fontSize = 11.sp, color = if (lvl == 2) C.Up else C.Sub,
                        )
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = onAdd, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Text("+ Добавить монету") }
            Text(
                "Будильник звенит один раз: когда монета падает за сутки на заданный процент или опускается ниже вашего уровня. Это сигнал присмотреться, а не совет покупать.",
                fontSize = 11.sp, color = C.Sub, modifier = Modifier.padding(bottom = 24.dp),
            )
        }
    }
}

@Composable
fun NumField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
}

private fun num(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()
private fun trim(v: Double?): String = v?.let { if (it == Math.floor(it)) it.toLong().toString() else it.toString() } ?: ""

@Composable
fun CoinDialog(d: CryptoData, c: Coin, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val q = d.quotes[c.id]
    var drop by remember { mutableStateOf(trim(c.dropAlertPct)) }
    var below by remember { mutableStateOf(trim(c.buyBelow)) }
    var amount by remember { mutableStateOf(trim(c.amount)) }
    var cost by remember { mutableStateOf(trim(c.avgCost)) }
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoinLogo(q?.image, c.symbol, 32); Spacer(Modifier.width(10.dp)); Text("${c.name} (${c.symbol})")
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (q != null) {
                    Text("Цена ${Fmt.eur(q.price)} · сутки ${Fmt.pct(q.change24h)}", fontFamily = C.Mono, fontSize = 13.sp)
                    q.low24h?.let { lo -> q.high24h?.let { hi -> Text("За сутки: ${Fmt.eur(lo)} – ${Fmt.eur(hi)}", fontSize = 12.sp, color = C.Sub) } }
                    q.ath?.let { Text("Исторический максимум ${Fmt.eur(it)} (${Fmt.pct(q.athChange)})", fontSize = 12.sp, color = C.Sub) }
                    q.marketCap?.let { Text("Капитализация ${Fmt.big(it)}", fontSize = 12.sp, color = C.Sub) }
                    Sparkline(q.spark, if ((q.change7d ?: 0.0) >= 0) C.Up else C.Down, Modifier.fillMaxWidth().height(90.dp).padding(vertical = 8.dp))
                }
                Text("Сигналы", fontWeight = FontWeight.SemiBold)
                NumField("Будильник при падении за сутки, %", drop) { drop = it }
                NumField("Будильник, если цена ниже, €", below) { below = it }
                Text("Мои монеты", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                NumField("Сколько у меня", amount) { amount = it }
                NumField("Средняя цена покупки, €", cost) { cost = it }
                TextButton(onClick = {
                    CryptoStore.update(ctx) { it.copy(coins = it.coins.filter { x -> x.id != c.id }) }
                    onClose()
                }) { Text("Удалить монету", color = C.Down) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                CryptoStore.update(ctx) { s ->
                    s.copy(
                        coins = s.coins.map {
                            if (it.id != c.id) it else it.copy(
                                dropAlertPct = num(drop) ?: it.dropAlertPct, buyBelow = num(below),
                                amount = num(amount), avgCost = num(cost),
                            )
                        },
                        alerts = s.alerts - c.id,
                    )
                }
                CryptoWidget.updateAll(ctx)
                onClose()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } },
    )
}

@Composable
fun AddCoinDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Triple<String, String, String>>>(emptyList()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Добавить монету") },
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(q, { q = it }, label = { Text("Название или тикер") }, singleLine = true, modifier = Modifier.weight(1f))
                    Spacer(Modifier.width(6.dp))
                    Button(onClick = { scope.launch { results = withContext(Dispatchers.IO) { Gecko.search(q) } } }) { Text("Найти") }
                }
                results.forEach { (id, sym, name) ->
                    Text(
                        "$sym — $name",
                        Modifier.fillMaxWidth().clickable {
                            CryptoStore.update(ctx) { s -> if (s.coins.any { it.id == id }) s else s.copy(coins = s.coins + Coin(id, sym, name)) }
                            Scheduler.refreshNow(ctx)
                            onClose()
                        }.padding(vertical = 10.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("Закрыть") } },
    )
}

@Composable
fun NewsScreen(d: CryptoData) {
    val ctx = LocalContext.current
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale("ru")) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Text("🟢 хороший сигнал · 🟡 следить · 🔴 плохой сигнал. Оценка по ключевым словам — ориентир, не вердикт.",
                fontSize = 11.sp, color = C.Sub, modifier = Modifier.padding(vertical = 10.dp))
        }
        if (d.news.isEmpty()) item { Text("Новости загружаются раз в час", color = C.Sub) }
        items(d.news, key = { it.link + it.time }) { n ->
            val coin = d.coins.firstOrNull { it.symbol == n.topic }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).background(C.Card, RoundedCornerShape(12.dp))
                    .clickable { runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(n.link))) } }.padding(10.dp),
            ) {
                Box {
                    CoinLogo(coin?.let { d.quotes[it.id]?.image }, n.topic, 38)
                    Box(Modifier.align(Alignment.BottomEnd).size(12.dp)
                        .background(when (n.rating) { 2 -> C.Up; 0 -> C.Down; else -> Color(0xFFF5C542) }, CircleShape)
                        .border(2.dp, C.Card, CircleShape))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val host = runCatching { java.net.URI(n.sourceUrl).host }.getOrNull()
                        if (host != null) {
                            AsyncImage(model = "https://www.google.com/s2/favicons?domain=$host&sz=64", contentDescription = null,
                                modifier = Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)))
                            Spacer(Modifier.width(5.dp))
                        }
                        Text("${n.topic} · ${n.source} · ${fmt.format(Date(n.time))}", fontSize = 11.sp, color = C.Sub)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
fun SettingsScreen(d: CryptoData) {
    val ctx = LocalContext.current
    fun set(f: (CryptoData) -> CryptoData) { CryptoStore.update(ctx, f); CryptoWidget.updateAll(ctx) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Звук будильника", Modifier.weight(1f)); Switch(d.soundOn, { v -> set { it.copy(soundOn = v) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Уведомления", Modifier.weight(1f)); Switch(d.notificationsOn, { v -> set { it.copy(notificationsOn = v) } })
        }
        Text("Ночью (с 23:00 до 07:00) сигналы не приходят, а если причина останется, сработают утром.", fontSize = 12.sp, color = C.Sub)
        OutlinedButton(onClick = {
            Engine.notify(ctx, 1000, "🔔 Тест будильника", "Так будет звучать сигнал по крипте", alarm = true, sound = d.soundOn)
        }) { Text("Тест будильника") }
        OutlinedButton(onClick = {
            runCatching { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))) }
        }) { Text("Настройки приложения (автозапуск, батарея)") }
        Text(
            "Цены — CoinGecko, обновление раз в 15 минут или по кнопке «Обновить». Индекс страха и жадности — alternative.me. Новости — Google News с переводом на русский.",
            fontSize = 12.sp, color = C.Sub,
        )
    }
}
