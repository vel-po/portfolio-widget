package com.vel.portfoliowidget.ui

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.vel.portfoliowidget.data.AppData
import com.vel.portfoliowidget.data.Mode
import com.vel.portfoliowidget.data.OptionPos
import com.vel.portfoliowidget.data.Stock
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.data.yahooSymbol
import com.vel.portfoliowidget.logic.Calc
import com.vel.portfoliowidget.logic.Fmt
import com.vel.portfoliowidget.logic.Scheduler
import com.vel.portfoliowidget.net.Market
import com.vel.portfoliowidget.net.Weather
import com.vel.portfoliowidget.widget.Fonts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

class Actions(
    val requestLocation: () -> Unit,
    val pickImage: () -> Unit,
    val clearImage: () -> Unit,
    val openFullScreenSettings: () -> Unit,
    val openBatterySettings: () -> Unit,
    val openAppSettings: () -> Unit,
    val refresh: () -> Unit,
    val testAlarm: () -> Unit,
    val pickAppImage: () -> Unit,
    val clearAppImage: () -> Unit,
)

private val Green = Color(0xFF2EB85C)
private val LightGreen = Color(0xFF9BD770)
private val Orange = Color(0xFFF0954A)
private val Gray = Color(0xFF9AA0A6)

@Composable
fun AppTheme(pro: Boolean = false, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = isSystemInDarkTheme()
    val scheme = when {
        pro -> Pro.scheme
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme(primary = Color(0xFF3A5FAD))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun AppRoot(openSymbol: String?, onSymbolShown: () -> Unit, actions: Actions) {
    val ctx = LocalContext.current
    val data by Store.flow(ctx).collectAsState()
    AppTheme(pro = data.settings.proTheme) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        var detail by rememberSaveable { mutableStateOf<String?>(null) }
        var adding by remember { mutableStateOf(false) }
        LaunchedEffect(openSymbol) {
            if (openSymbol != null) {
                if (data.stocks.any { it.symbol == openSymbol }) { tab = 0; detail = openSymbol }
                onSymbolShown()
            }
        }
        val bg = remember(data.settings.appBgImage, data.settings.appBgStamp) {
            if (data.settings.appBgImage) ImageUtil.loadAppBackground(ctx) else null
        }
        val tabs = listOf("Акции", "Цены", "Новости", "Опционы", "Журнал", "Настройки")
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            bg?.let {
                androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = data.settings.appBgDim)))
            }
            Scaffold(
                containerColor = if (bg != null) Color.Transparent else MaterialTheme.colorScheme.background,
                topBar = {
                    Column(Modifier.statusBarsPadding()) {
                        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp, containerColor = Color.Transparent) {
                            tabs.forEachIndexed { i, t ->
                                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) })
                            }
                        }
                    }
                },
            ) { pad ->
                Box(Modifier.padding(pad).fillMaxSize()) {
                    when (tab) {
                        0 -> if (data.settings.proTheme) ProStocksScreen(data, actions, { detail = it }, { adding = true })
                             else StocksScreen(data, actions) { detail = it }
                        1 -> PricesScreen(data) { detail = it }
                        2 -> NewsScreen(data)
                        3 -> OptionsScreen(data)
                        4 -> LogScreen(data)
                        else -> SettingsScreen(data, actions)
                    }
                }
            }
        }
        if (adding) AddStockDialog(onClose = { adding = false })
        detail?.let { sym ->
            data.stocks.firstOrNull { it.symbol == sym }?.let { s ->
                StockDialog(data, s, onClose = { detail = null })
            } ?: run { detail = null }
        }
    }
}

// ================= Акции =================

@Composable
fun Dot(level: Int, over: Boolean, size: Int = 10) {
    val c = when {
        level == 2 -> Green
        level == 1 -> LightGreen
        over -> Orange
        else -> Gray
    }
    Box(Modifier.size(size.dp).background(c, CircleShape))
}

@Composable
fun StocksScreen(data: AppData, actions: Actions, onOpen: (String) -> Unit) {
    val st = data.settings
    var adding by remember { mutableStateOf(false) }
    val sorted = data.stocks
        .map { it to Calc.view(it, data.quotes[it.symbol], st) }
        .sortedWith(compareByDescending<Pair<Stock, com.vel.portfoliowidget.logic.StockView>> { it.second.level }
            .thenByDescending { it.second.discount ?: -999.0 })
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Скидка к справедливой цене", fontWeight = FontWeight.SemiBold)
                    val upd = if (data.lastUpdate > 0) {
                        SimpleDateFormat("dd.MM HH:mm", Locale("ru")).format(Date(data.lastUpdate))
                    } else "ещё не обновлялось"
                    Text(
                        "Купить при −${st.buyPct.toInt()}%, будильник при −${st.strongPct.toInt()}% · обновлено $upd",
                        fontSize = 12.sp, color = Gray,
                    )
                }
                TextButton(onClick = actions.refresh) { Text("Обновить") }
            }
        }
        items(sorted, key = { it.first.symbol }) { (s, v) ->
            val q = data.quotes[s.symbol]
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { onOpen(s.symbol) }) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Dot(v.level, v.overvalued)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.ticker(s.symbol), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Text(
                            s.name + when (s.mode) {
                                Mode.FAIR -> s.fairValue?.let { " · справедл. ${Fmt.money(it, q?.currency ?: "USD")}" } ?: ""
                                Mode.LEVELS -> " · по уровням"
                                else -> " · без сигналов"
                            },
                            fontSize = 12.sp, color = Gray, maxLines = 1,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            v.value, fontWeight = FontWeight.SemiBold,
                            color = when { v.level == 2 -> Green; v.level == 1 -> LightGreen; v.overvalued -> Orange; else -> MaterialTheme.colorScheme.onSurface },
                        )
                        q?.let { Text(Fmt.money(it.price, it.currency), fontSize = 12.sp, color = Gray) }
                    }
                }
            }
        }
        item {
            OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("+ Добавить бумагу")
            }
        }
    }
    if (adding) AddStockDialog(onClose = { adding = false })
}

@Composable
fun AddStockDialog(onClose: () -> Unit) {
    val ctx = LocalContext.current
    var symbol by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var fv by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Новая бумага") },
        text = {
            Column {
                OutlinedTextField(symbol, { symbol = it.uppercase().trim() }, label = { Text("Тикер (как на Yahoo: AAPL, VUAA.DE)") }, singleLine = true)
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true)
                OutlinedTextField(fv, { fv = it }, label = { Text("Справедливая цена (можно пусто)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        },
        confirmButton = {
            TextButton(enabled = symbol.isNotBlank(), onClick = {
                val f = Fmt.num(fv)
                Store.edit(ctx) { d ->
                    if (d.stocks.any { it.symbol == symbol }) d else d.copy(
                        stocks = d.stocks + Stock(symbol, name.ifBlank { symbol }, if (f != null) Mode.FAIR else Mode.NONE, fairValue = f),
                    )
                }
                Scheduler.refreshNow(ctx)
                onClose()
            }) { Text("Добавить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } },
    )
}

@Composable
fun StockDialog(data: AppData, s: Stock, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val st = data.settings
    val q = data.quotes[s.symbol]
    val cur = q?.currency ?: "USD"
    var mode by remember(s.symbol) { mutableStateOf(s.mode) }
    var fv by remember(s.symbol) { mutableStateOf(s.fairValue?.toString() ?: "") }
    var buy by remember(s.symbol) { mutableStateOf(s.buyLevel?.toString() ?: "") }
    var strong by remember(s.symbol) { mutableStateOf(s.strongLevel?.toString() ?: "") }
    var name by remember(s.symbol) { mutableStateOf(s.name) }
    var shares by remember(s.symbol) { mutableStateOf(s.shares?.let { trimNum(it) } ?: "") }
    var sector by remember(s.symbol) { mutableStateOf(s.sector ?: "") }
    var avgCost by remember(s.symbol) { mutableStateOf(s.avgCost?.let { trimNum(it) } ?: "") }
    var earn by remember(s.symbol) { mutableStateOf(s.earningsDate ?: "") }
    var inWidget by remember(s.symbol) { mutableStateOf(s.showInWidget) }
    var confirmDelete by remember { mutableStateOf(false) }
    val history = remember(s.symbol) { mutableStateListOf<Double>() }
    LaunchedEffect(s.symbol) {
        val h = withContext(Dispatchers.IO) { Market.history(s.symbol) }
        history.clear(); history.addAll(h)
    }

    val preview = s.copy(mode = mode, fairValue = Fmt.num(fv), buyLevel = Fmt.num(buy), strongLevel = Fmt.num(strong))
    val v = Calc.view(preview, q, st)

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxWidth(0.94f), shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(v.level, v.overvalued, 14)
                    Spacer(Modifier.width(10.dp))
                    Text(Fmt.ticker(s.symbol), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(v.value, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(s.name, color = Gray)
                Spacer(Modifier.height(10.dp))
                if (q != null) {
                    val ch = q.prevClose?.let { " (${Fmt.pct((q.price / it - 1) * 100, 1)} за день)" } ?: ""
                    Text("Цена: ${Fmt.money(q.price, cur)}$ch")
                }
                Calc.buyPrice(preview, st)?.let { Text("Зона покупки: ниже ${Fmt.money(it, cur)}", color = LightGreen) }
                Calc.strongPrice(preview, st)?.let { Text("Идеальная цена (будильник): ниже ${Fmt.money(it, cur)}", color = Green) }
                s.earningsDate?.let { Text("Отчёт: $it") }

                Spacer(Modifier.height(12.dp))
                PriceChart(
                    history, Modifier.fillMaxWidth().height(150.dp),
                    lines = listOfNotNull(
                        preview.fairValue?.takeIf { mode == Mode.FAIR }?.let { it to Gray },
                        Calc.buyPrice(preview, st)?.let { it to LightGreen },
                        Calc.strongPrice(preview, st)?.let { it to Green },
                    ),
                )
                Text("Полгода · линии: справедливая цена, зона покупки, идеальная цена", fontSize = 11.sp, color = Gray)

                Spacer(Modifier.height(14.dp))
                HorizontalDivider()
                Spacer(Modifier.height(10.dp))
                Text("Сигналы", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Choice("Справедл. цена", mode == Mode.FAIR) { mode = Mode.FAIR }
                    Choice("Уровни", mode == Mode.LEVELS) { mode = Mode.LEVELS }
                    Choice("Нет", mode == Mode.NONE) { mode = Mode.NONE }
                }
                when (mode) {
                    Mode.FAIR -> NumberField("Справедливая цена", fv) { fv = it }
                    Mode.LEVELS -> {
                        NumberField("Уровень «купить»", buy) { buy = it }
                        NumberField("Уровень «идеал» (будильник)", strong) { strong = it }
                    }
                }
                OutlinedTextField(name, { name = it }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(earn, { earn = it }, label = { Text("Дата отчёта (ГГГГ-ММ-ДД)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(
                    if (s.earningsAuto) "Дата отчёта обновляется автоматически раз в день" else "Дата отчёта задана вручную",
                    fontSize = 11.sp, color = Gray,
                )
                Text("Моя позиция", fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                NumberField("Сколько штук", shares) { shares = it }
                NumberField("Средняя цена покупки", avgCost) { avgCost = it }
                OutlinedTextField(sector, { sector = it }, label = { Text("Сектор (для диаграммы)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                SwitchRow("Показывать в виджете", inWidget) { inWidget = it }

                Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { confirmDelete = true }) { Text("Удалить", color = Orange) }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onClose) { Text("Отмена") }
                    Button(onClick = {
                        val earnValid = earn.isBlank() || runCatching { LocalDate.parse(earn.trim()) }.isSuccess
                        Store.edit(ctx) { d ->
                            d.copy(stocks = d.stocks.map {
                                if (it.symbol != s.symbol) it else it.copy(
                                    name = name, mode = mode,
                                    fairValue = Fmt.num(fv), buyLevel = Fmt.num(buy), strongLevel = Fmt.num(strong),
                                    showInWidget = inWidget,
                                    shares = Fmt.num(shares), avgCost = Fmt.num(avgCost), sector = sector.trim().ifBlank { null },
                                    earningsDate = if (earnValid) earn.trim().ifBlank { null } else it.earningsDate,
                                    earningsAuto = if (earnValid && earn.trim() != (it.earningsDate ?: "")) earn.isBlank() else it.earningsAuto,
                                )
                            })
                        }
                        onClose()
                    }) { Text("Сохранить") }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить ${Fmt.ticker(s.symbol)}?") },
            text = { Text("Бумага пропадёт из списка и виджета.") },
            confirmButton = {
                TextButton(onClick = {
                    Store.edit(ctx) { d -> d.copy(stocks = d.stocks.filter { it.symbol != s.symbol }) }
                    confirmDelete = false
                    onClose()
                }) { Text("Удалить") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}

@Composable
fun PriceChart(values: List<Double>, modifier: Modifier, lines: List<Pair<Double, Color>>) {
    val lineColor = MaterialTheme.colorScheme.primary
    if (values.size < 2) {
        Box(modifier, contentAlignment = Alignment.Center) { Text("График загружается…", color = Gray, fontSize = 12.sp) }
        return
    }
    Canvas(modifier) {
        val all = values + lines.map { it.first }
        val min = all.min()
        val max = all.max()
        val span = (max - min).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = (size.height * (1 - (v - min) / span)).toFloat()
        lines.forEach { (v, c) ->
            drawLine(c, Offset(0f, y(v)), Offset(size.width, y(v)), strokeWidth = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)))
        }
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = size.width * i / (values.size - 1)
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        drawPath(path, lineColor, style = Stroke(width = 5f))
    }
}

// ================= Опционы =================

@Composable
fun OptionsScreen(data: AppData) {
    var editing by remember { mutableStateOf<OptionPos?>(null) }
    var adding by remember { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Text(
                "Приложение следит за ценой акции: тихо сообщит, когда опцион уйдёт в деньги, и включит будильник, " +
                    "когда цена дойдёт до вашей цены сигнала. За день до экспирации тоже напомнит.",
                fontSize = 13.sp, color = Gray, modifier = Modifier.padding(vertical = 10.dp),
            )
        }
        items(data.options, key = { it.id }) { o ->
            val q = data.quotes[o.symbol]
            val days = Calc.daysLeft(o.expiry)
            val lvl = q?.let { Calc.optionLevel(o, it.price) } ?: -1
            Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { editing = o }) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Dot(if (lvl == 2) 2 else if (lvl == 1) 1 else 0, false)
                        Spacer(Modifier.width(10.dp))
                        Text("${Fmt.ticker(o.symbol)} ${o.type} ${trimNum(o.strike)}" + (if (o.covered) " · покрытый" else ""), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Spacer(Modifier.weight(1f))
                        Text(
                            when {
                                days == null -> "дата?"
                                days < 0 -> "истёк"
                                days == 0L -> "сегодня"
                                else -> "$days ${Calc.daysWord(days)}"
                            },
                            fontWeight = FontWeight.SemiBold,
                            color = if (days != null && days in 0..3) Orange else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    Text(
                        "Экспирация ${o.expiry} · сигнал при ${trimNum(Calc.optionAlertPrice(o))}" +
                            (if (o.alertPrice == null) " (${trimNum(o.alertPct)}%)" else "") +
                            (if (o.contracts != 1) " · ${o.contracts} контр." else ""),
                        fontSize = 12.sp, color = Gray,
                    )
                    Text(
                        if (q == null) "Цена загружается" else "Цена ${Fmt.money(q.price, q.currency)} · " + when {
                            o.covered && lvl == 2 -> "у страйка — акции могут забрать!"
                            o.covered && lvl == 1 -> "подходит к страйку"
                            o.covered -> "до страйка ещё " + Fmt.pct((o.strike / q.price - 1) * 100, 1)
                            lvl == 2 -> "дошла до цены сигнала!"
                            lvl == 1 -> "в деньгах"
                            else -> "вне денег"
                        },
                        fontSize = 13.sp,
                        color = when {
                            o.covered && lvl == 2 -> Orange
                            o.covered -> MaterialTheme.colorScheme.onSurface
                            lvl == 2 -> Green; lvl == 1 -> LightGreen; else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    if (o.covered && o.premium != null) {
                        val shares = o.contracts * 100
                        val got = o.premium * shares
                        val oq = o.yahooSymbol()?.let { data.quotes[it] }
                        Text(
                            "Премия получена: \$" + String.format(Locale.US, "%.2f", got) +
                                (oq?.let {
                                    val pnl = (o.premium - it.price) * shares
                                    " · опцион сейчас \$" + String.format(Locale.US, "%.2f", it.price) +
                                        " · " + (if (pnl >= 0) "в плюсе \$" else "в минусе \$") + String.format(Locale.US, "%.2f", kotlin.math.abs(pnl))
                                } ?: ""),
                            fontSize = 12.sp, color = Green,
                        )
                        data.stocks.firstOrNull { it.symbol == o.symbol }?.avgCost?.let { cost ->
                            val max = (o.strike - cost) * shares + got
                            Text(
                                "Если акции заберут по \$${trimNum(o.strike)}: максимум \$" + String.format(Locale.US, "%.0f", max) +
                                    " прибыли (рост акций до страйка + премия).",
                                fontSize = 11.sp, color = Gray,
                            )
                        }
                    }
                    if (o.note.isNotBlank()) Text(o.note, fontSize = 12.sp, color = Gray)
                }
            }
        }
        item {
            Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text("+ Добавить опцион")
            }
        }
    }
    if (adding) OptionDialog(null) { adding = false }
    editing?.let { OptionDialog(it) { editing = null } }
}

@Composable
fun OptionDialog(o: OptionPos?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var symbol by remember { mutableStateOf(o?.symbol ?: "") }
    var type by remember { mutableStateOf(o?.type ?: "PUT") }
    var strike by remember { mutableStateOf(o?.strike?.let(::trimNum) ?: "") }
    var expiry by remember { mutableStateOf(o?.expiry ?: "") }
    var pct by remember { mutableStateOf(trimNum(o?.alertPct ?: 3.0)) }
    var price by remember { mutableStateOf(o?.alertPrice?.let(::trimNum) ?: "") }
    var contracts by remember { mutableStateOf((o?.contracts ?: 1).toString()) }
    var note by remember { mutableStateOf(o?.note ?: "") }
    var covered by remember { mutableStateOf(o?.covered ?: false) }
    var premium by remember { mutableStateOf(o?.premium?.let(::trimNum) ?: "") }

    val k = Fmt.num(strike)
    val p = Fmt.num(pct) ?: 3.0
    val auto = k?.let { if (covered) it * (1 - p / 100) else if (type == "PUT") it * (1 - p / 100) else it * (1 + p / 100) }
    val dateOk = runCatching { LocalDate.parse(expiry.trim()) }.isSuccess
    val valid = symbol.isNotBlank() && k != null && dateOk

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (o == null) "Новый опцион" else "Опцион") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(symbol, { symbol = it.uppercase().trim() }, label = { Text("Тикер акции") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    Choice("PUT (пут)", type == "PUT") { type = "PUT" }
                    Choice("CALL (колл)", type == "CALL") { type = "CALL" }
                }
                SwitchRow("Покрытый колл (я продал)", covered) { covered = it; if (it) type = "CALL" }
                if (covered) NumberField("Полученная премия за акцию, $", premium) { premium = it }
                NumberField("Страйк", strike) { strike = it }
                OutlinedTextField(expiry, { expiry = it }, label = { Text("Экспирация (ГГГГ-ММ-ДД)") }, singleLine = true, isError = expiry.isNotBlank() && !dateOk)
                NumberField("Сигнал, % от страйка", pct) { pct = it }
                NumberField("Или своя цена сигнала", price) { price = it }
                Text(
                    "Сигнал сработает при цене " + (Fmt.num(price)?.let(::trimNum) ?: auto?.let(::trimNum) ?: "—"),
                    fontSize = 12.sp, color = Gray,
                )
                NumberField("Контрактов", contracts) { contracts = it }
                OutlinedTextField(note, { note = it }, label = { Text("Заметка") }, singleLine = true)
                if (o != null) {
                    TextButton(onClick = {
                        Store.edit(ctx) { d -> d.copy(options = d.options.filter { it.id != o.id }) }
                        onClose()
                    }) { Text("Удалить опцион", color = Orange) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                val item = OptionPos(
                    id = o?.id ?: System.currentTimeMillis(),
                    symbol = symbol, type = type, strike = k!!, expiry = expiry.trim(),
                    alertPct = p, alertPrice = Fmt.num(price),
                    contracts = contracts.toIntOrNull() ?: 1, note = note,
                    covered = covered, premium = Fmt.num(premium),
                )
                Store.edit(ctx) { d ->
                    d.copy(
                        options = if (o == null) d.options + item else d.options.map { if (it.id == o.id) item else it },
                        alerts = if (o == null) d.alerts else d.alerts - ("opt:" + o.id),
                    )
                }
                Scheduler.refreshNow(ctx)
                onClose()
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Отмена") } },
    )
}

// ================= Журнал =================

@Composable
fun LogScreen(data: AppData) {
    val ctx = LocalContext.current
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale("ru")) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Когда и по какой цене срабатывали сигналы", fontSize = 13.sp, color = Gray, modifier = Modifier.weight(1f))
                if (data.log.isNotEmpty()) TextButton(onClick = { Store.update(ctx) { it.copy(log = emptyList()) } }) { Text("Очистить") }
            }
        }
        if (data.log.isEmpty()) item { Text("Пока пусто", color = Gray, modifier = Modifier.padding(16.dp)) }
        items(data.log) { e ->
            Column(Modifier.padding(vertical = 6.dp)) {
                Text(fmt.format(Date(e.time)), fontSize = 11.sp, color = Gray)
                Text(e.text, fontSize = 14.sp)
            }
            HorizontalDivider()
        }
    }
}

// ================= Настройки =================

@Composable
fun SettingsScreen(data: AppData, actions: Actions) {
    val ctx = LocalContext.current
    val st = data.settings
    val scope = rememberCoroutineScope()
    fun set(f: (com.vel.portfoliowidget.data.Settings) -> com.vel.portfoliowidget.data.Settings) = Store.editSettings(ctx, f)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Section("Сигналы по акциям")
        NumberField("«Купить» при скидке, %", trimNum(st.buyPct)) { v -> Fmt.num(v)?.let { n -> set { it.copy(buyPct = n) } } }
        NumberField("Будильник при скидке, %", trimNum(st.strongPct)) { v -> Fmt.num(v)?.let { n -> set { it.copy(strongPct = n) } } }
        SwitchRow("Звук будильника", st.soundOn) { v -> set { it.copy(soundOn = v) } }
        SwitchRow("Уведомления", st.notificationsOn) { v -> set { it.copy(notificationsOn = v) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = actions.testAlarm) { Text("Тест будильника") }
            OutlinedButton(onClick = actions.refresh) { Text("Обновить сейчас") }
        }

        Section("Ночной режим")
        SwitchRow("Не будить ночью", st.quietEnabled) { v -> set { it.copy(quietEnabled = v) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeField("С", st.quietStart, Modifier.weight(1f)) { m -> set { it.copy(quietStart = m) } }
            TimeField("До", st.quietEnd, Modifier.weight(1f)) { m -> set { it.copy(quietEnd = m) } }
        }
        Text("Ночью сигналы не приходят: если цена останется в зоне, сработают утром.", fontSize = 12.sp, color = Gray)

        Section("Сводки и напоминания")
        SwitchRow("Утренняя сводка", st.summaryEnabled) { v -> set { it.copy(summaryEnabled = v) } }
        TimeField("Время сводки", st.summaryTime, Modifier.fillMaxWidth()) { m -> set { it.copy(summaryTime = m) } }
        NumberField("Напомнить об отчёте за, дней", st.earningsDaysBefore.toString()) { v ->
            v.toIntOrNull()?.let { n -> set { it.copy(earningsDaysBefore = n.coerceIn(0, 14)) } }
        }

        Section("Мой портфель")
        Text("Данные портфеля ваши: приложение не синхронизируется с IBKR и ничего не перезаписывает. Меняйте сами.", fontSize = 12.sp, color = Gray)
        var posOpen by remember { mutableStateOf(false) }
        OutlinedButton(onClick = { posOpen = true }, modifier = Modifier.fillMaxWidth()) { Text("✎ Позиции: количество, цена покупки, тикеры") }
        if (posOpen) PositionsDialog(data) { posOpen = false }
        NumberField("Наличные на счёте, €", trimNum(st.cashEur)) { v -> Fmt.num(v)?.let { n -> set { it.copy(cashEur = n) } } }
        SwitchRow("Скрыть суммы (показывать только состав)", st.hideAmounts) { v -> set { it.copy(hideAmounts = v) } }
        Text("Моя доходность из IBKR (TWR, %): Portfolio → Performance", fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) { NumberField("1 месяц", st.myRet1m?.let(::trimNum) ?: "") { v -> set { it.copy(myRet1m = Fmt.num(v)) } } }
            Box(Modifier.weight(1f)) { NumberField("С нач. года", st.myRetYtd?.let(::trimNum) ?: "") { v -> set { it.copy(myRetYtd = Fmt.num(v)) } } }
            Box(Modifier.weight(1f)) { NumberField("1 год", st.myRet1y?.let(::trimNum) ?: "") { v -> set { it.copy(myRet1y = Fmt.num(v)) } } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) { NumberField("Просадка сейчас, %", st.myDdNow?.let(::trimNum) ?: "") { v -> set { it.copy(myDdNow = Fmt.num(v)) } } }
            Box(Modifier.weight(1f)) { NumberField("Худшая за год, %", st.myDdMax?.let(::trimNum) ?: "") { v -> set { it.copy(myDdMax = Fmt.num(v)) } } }
        }
        OutlinedTextField(st.myRetAsOf, { v -> set { it.copy(myRetAsOf = v) } }, label = { Text("По состоянию на") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        NumberField("Стоимость счёта в IBKR на эту дату, €", st.myNavAsOf?.let(::trimNum) ?: "") { v -> set { it.copy(myNavAsOf = Fmt.num(v)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) { NumberField("Всего пополнено, €", trimNum(st.deposits)) { v -> Fmt.num(v)?.let { n -> set { it.copy(deposits = n) } } } }
            Box(Modifier.weight(1f)) {
                OutlinedTextField(st.firstDeposit, { v -> set { it.copy(firstDeposit = v) } }, label = { Text("Первое пополнение (ДД.ММ.ГГГГ)") }, singleLine = true)
            }
        }
        Text("Сравнивать портфель с:", fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("^GSPC" to "S&P 500", "^IXIC" to "Nasdaq", "URTH" to "MSCI World").forEach { (sym, label) ->
                Choice(label, st.benchmark == sym) { set { it.copy(benchmark = sym) }; Scheduler.refreshNow(ctx) }
            }
        }
        Text("Целевые доли задаются в «✎ Позиции» — поле «Цель %».", fontSize = 12.sp, color = Gray)

        Section("Оформление")
        SwitchRow("Тёмная «биржевая» тема", st.proTheme) { v -> set { it.copy(proTheme = v) } }

        Section("Котировки в реальном времени")
        SwitchRow("Обновлять каждые ${st.liveIntervalSec} с", st.liveMode) { v ->
            set { it.copy(liveMode = v) }
            if (v) com.vel.portfoliowidget.logic.LiveService.start(ctx) else com.vel.portfoliowidget.logic.LiveService.stop(ctx)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(15, 30, 60, 120, 300).forEach { sec ->
                Choice(if (sec < 60) "${sec}с" else "${sec / 60}м", st.liveIntervalSec == sec) { set { it.copy(liveIntervalSec = sec) } }
            }
        }
        SwitchRow("Только когда открыты биржи США/Европы", st.liveMarketHoursOnly) { v -> set { it.copy(liveMarketHoursOnly = v) } }
        Text(
            "Пока режим включён, в шторке висит тихое уведомление — так Android разрешает обновлять цены чаще, чем раз в 15 минут. " +
                "Цены США почти мгновенные, европейские ETF — с задержкой около 15 минут. Чем чаще обновление, тем больше расход батареи.",
            fontSize = 12.sp, color = Gray,
        )

        Section("Фон приложения")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = actions.pickAppImage) { Text("Выбрать картинку") }
            if (st.appBgImage) OutlinedButton(onClick = actions.clearAppImage) { Text("Убрать") }
        }
        if (st.appBgImage) {
            Text("Затемнение картинки: ${(st.appBgDim * 100).toInt()}%")
            Slider(value = st.appBgDim, onValueChange = { v -> set { it.copy(appBgDim = v) } }, valueRange = 0f..0.95f)
        }

        Section("Вид виджета")
        Text("Цвет фона")
        ColorRow(listOf(0xFF4A72C4, 0xFF2B4C8C, 0xFF1E1E1E, 0xFF2E7D5B, 0xFF6A4C93, 0xFFB5654A, 0xFF37474F, 0xFFFFFFFF), st.widgetBgColor) { c ->
            set { it.copy(widgetBgColor = c) }
        }
        Text("Прозрачность фона")
        Slider(value = st.widgetBgAlpha.toFloat(), onValueChange = { v -> set { it.copy(widgetBgAlpha = v.toInt()) } }, valueRange = 0f..255f)
        Text("Цвет текста")
        ColorRow(listOf(0xFFFFFFFF, 0xFF000000, 0xFFFFE082, 0xFFB2DFDB, 0xFFE1BEE7), st.widgetTextColor) { c ->
            set { it.copy(widgetTextColor = c) }
        }
        Text("Шрифт")
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Fonts.all.chunked(2).forEach { rowFonts ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    rowFonts.forEach { f -> Choice(f.label, st.widgetFont == f.key) { set { it.copy(widgetFont = f.key) } } }
                }
            }
        }
        Text("Размер текста: ${st.widgetTextSize.toInt()}")
        Slider(value = st.widgetTextSize, onValueChange = { v -> set { it.copy(widgetTextSize = v) } }, valueRange = 10f..20f, steps = 9)
        Text("Размер температуры: ${st.widgetTempSize.toInt()}")
        Slider(value = st.widgetTempSize, onValueChange = { v -> set { it.copy(widgetTempSize = v) } }, valueRange = 28f..64f)
        Text("Строк с акциями: ${st.widgetMaxRows}")
        Slider(value = st.widgetMaxRows.toFloat(), onValueChange = { v -> set { it.copy(widgetMaxRows = v.toInt()) } }, valueRange = 3f..10f, steps = 6)
        Text("Картинка на фоне")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = actions.pickImage) { Text("Выбрать картинку") }
            if (st.widgetBgImage) OutlinedButton(onClick = actions.clearImage) { Text("Убрать") }
        }
        Text("С картинкой цвет фона работает как затемнение — подвиньте прозрачность.", fontSize = 12.sp, color = Gray)

        Section("Чтобы будильник точно сработал")
        Text(
            "На Xiaomi и некоторых других телефонах система «усыпляет» приложения. Разрешите работу в фоне " +
                "и включите автозапуск для «Портфель» в настройках приложения.",
            fontSize = 12.sp, color = Gray,
        )
        OutlinedButton(onClick = actions.openBatterySettings, modifier = Modifier.fillMaxWidth()) { Text("Не ограничивать батарею") }
        OutlinedButton(onClick = actions.openFullScreenSettings, modifier = Modifier.fillMaxWidth()) { Text("Разрешить будильник на весь экран") }
        OutlinedButton(onClick = actions.openAppSettings, modifier = Modifier.fillMaxWidth()) { Text("Настройки приложения (автозапуск)") }
        Spacer(Modifier.height(40.dp))
    }
}

// ================= Мелкие элементы =================

@Composable
fun Section(title: String) {
    Spacer(Modifier.height(18.dp))
    Text(title, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(6.dp))
}

@Composable
fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@Composable
fun Choice(label: String, selected: Boolean, onClick: () -> Unit) {
    if (selected) Button(onClick = onClick) { Text(label, fontSize = 13.sp) }
    else OutlinedButton(onClick = onClick) { Text(label, fontSize = 13.sp) }
}

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    var text by remember(label) { mutableStateOf(value) }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; onChange(it) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun TimeField(label: String, minutes: Int, modifier: Modifier, onChange: (Int) -> Unit) {
    var text by remember(label) { mutableStateOf(Fmt.time(minutes)) }
    val parsed = Fmt.parseTime(text)
    OutlinedTextField(
        value = text,
        onValueChange = { text = it; Fmt.parseTime(it)?.let(onChange) },
        label = { Text("$label (ЧЧ:ММ)") },
        singleLine = true,
        isError = parsed == null,
        modifier = modifier,
    )
}

@Composable
fun ColorRow(colors: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
        colors.forEach { c ->
            Box(
                Modifier.size(34.dp)
                    .background(Color(c.toInt()), CircleShape)
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Gray, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

fun trimNum(v: Double): String =
    if (v == Math.floor(v) && kotlin.math.abs(v) < 1e9) v.toLong().toString()
    else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

// ================= Цены =================

@Composable
fun PricesScreen(data: AppData, onOpen: (String) -> Unit) {
    val st = data.settings
    val rows = data.stocks.filter { it.mode != Mode.NONE }
        .sortedByDescending { s -> data.quotes[s.symbol]?.let { q -> Calc.buyPrice(s, st)?.let { (it / q.price - 1) * 100 } } ?: -999.0 }
    val surface = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item {
            Text(
                "Цель аналитиков — средняя по Yahoo Finance, обновляется раз в день. Докупка — ваш порог «купить» (−${st.buyPct.toInt()}% к справедливой) или уровень для ETF.",
                fontSize = 12.sp, color = Gray, modifier = Modifier.padding(8.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                listOf("Тикер" to 1.1f, "Аналитики" to 1.3f, "Справедл." to 1.1f, "Сейчас" to 1.1f, "Докупка" to 1.1f).forEach { (t, w) ->
                    Text(t, Modifier.weight(w), fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Gray)
                }
            }
        }
        items(rows, key = { it.symbol }) { s ->
            val q = data.quotes[s.symbol]
            val cur = q?.currency ?: if (s.symbol.contains('.')) "EUR" else "USD"
            val buy = Calc.buyPrice(s, st)
            val inZone = q != null && buy != null && q.price <= buy
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp)
                    .background(surface, RoundedCornerShape(12.dp))
                    .clickable { onOpen(s.symbol) }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(Modifier.weight(1.1f), verticalAlignment = Alignment.CenterVertically) {
                    Logo(s, Fmt.ticker(s.symbol), 22)
                    Spacer(Modifier.width(4.dp))
                    Text(Fmt.ticker(s.symbol), fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                }
                Column(Modifier.weight(1.3f)) {
                    Text(s.analystTarget?.let { Fmt.money(it, cur) } ?: "—", fontSize = 13.sp)
                    if (s.analystTarget != null && q != null) {
                        Text(
                            Fmt.pct((s.analystTarget / q.price - 1) * 100) + (s.analystCount?.let { " · $it" } ?: ""),
                            fontSize = 10.sp, color = Gray,
                        )
                    }
                }
                Text(s.fairValue?.takeIf { s.mode == Mode.FAIR }?.let { Fmt.money(it, cur) } ?: "—", Modifier.weight(1.1f), fontSize = 13.sp)
                Text(q?.let { Fmt.money(it.price, cur) } ?: "…", Modifier.weight(1.1f), fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    color = if (inZone) Green else MaterialTheme.colorScheme.onSurface)
                Text(buy?.let { Fmt.money(it, cur) } ?: "—", Modifier.weight(1.1f), fontSize = 13.sp, color = LightGreen)
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

// ================= Новости и отчёты =================

@Composable
fun NewsScreen(data: AppData) {
    val ctx = LocalContext.current
    var onlyRed by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd.MM HH:mm", Locale("ru")) }
    val surface = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
    val earnings = data.stocks.mapNotNull { s -> s.earningsDate?.let { d -> Calc.daysLeft(d)?.takeIf { it >= 0 }?.let { Triple(s, d, it) } } }
        .sortedBy { it.third }
    val news = data.news.filter { !onlyRed || it.rating == 0 }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
        // Окошко: сводка за сутки (приходит в 8:00)
        item {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f), RoundedCornerShape(16.dp)).padding(14.dp)) {
                val (title, text) = if (data.summaryText != null) (data.summaryTitle ?: "Сводка") to data.summaryText
                else com.vel.portfoliowidget.logic.Engine.summaryText(data)
                Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                if (data.summaryTime > 0) Text("от " + fmt.format(Date(data.summaryTime)), fontSize = 11.sp, color = Gray)
                Spacer(Modifier.height(6.dp))
                Text(text, fontSize = 13.sp)
            }
        }
        // Отчёты компаний
        item { Text("Отчёты компаний", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)) }
        if (earnings.isEmpty()) item { Text("Даты пока не загружены", color = Gray, fontSize = 13.sp) }
        items(earnings, key = { "e" + it.first.symbol }) { (s, date, days) ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 2.dp).background(surface, RoundedCornerShape(10.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Logo(s, Fmt.ticker(s.symbol), 34)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(Fmt.ticker(s.symbol), fontWeight = FontWeight.Bold)
                    if (s.epsActual != null && s.epsEstimate != null) {
                        val beat = s.epsActual >= s.epsEstimate
                        Text(
                            (if (beat) "🟢 " else "🔴 ") + "прошлый отчёт${s.epsQuarter?.let { " $it" } ?: ""}: EPS " +
                                String.format(Locale.US, "%.2f против %.2f", s.epsActual, s.epsEstimate) +
                                (s.epsSurprise?.let { String.format(Locale.US, " (%+.1f%%)", it) } ?: ""),
                            fontSize = 11.sp, color = if (beat) Green else Color(0xFFE5484D), maxLines = 2,
                        )
                    } else Text(s.name, fontSize = 12.sp, color = Gray, maxLines = 1)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(LocalDate.parse(date).let { String.format(Locale.US, "%02d.%02d.%d", it.dayOfMonth, it.monthValue, it.year) }, fontSize = 13.sp)
                    Text(
                        when (days) { 0L -> "сегодня"; 1L -> "завтра"; else -> "через $days ${Calc.daysWord(days)}" },
                        fontSize = 11.sp, color = if (days <= 3) Orange else Gray,
                    )
                }
            }
        }
        // Новости
        item {
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Новости за неделю", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                Choice(if (onlyRed) "Все" else "Только 🔴", false) { onlyRed = !onlyRed }
            }
            Text("🟢 хороший сигнал · 🟡 следить · 🔴 плохой сигнал. Оценка по ключевым словам, это ориентир, а не вердикт.", fontSize = 11.sp, color = Gray)
        }
        if (news.isEmpty()) item { Text("Новости загружаются раз в час", color = Gray, fontSize = 13.sp, modifier = Modifier.padding(vertical = 8.dp)) }
        items(news, key = { "n" + it.link + it.time }) { n ->
            Row(
                Modifier.fillMaxWidth().padding(vertical = 3.dp).background(surface, RoundedCornerShape(10.dp))
                    .clickable { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(n.link))) } }
                    .padding(10.dp),
            ) {
                Box {
                    Logo(data.stocks.firstOrNull { Fmt.ticker(it.symbol) == n.topic }, n.topic, 38)
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(12.dp)
                            .background(when (n.rating) { 2 -> Green; 0 -> Color(0xFFE5484D); else -> Color(0xFFF5C542) }, CircleShape)
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(n.title, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (n.sourceUrl.isNotBlank()) { SourceIcon(n.sourceUrl, 14); Spacer(Modifier.width(5.dp)) }
                        Text("${n.topic} · ${n.source} · ${fmt.format(Date(n.time))}", fontSize = 11.sp, color = Gray)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}
