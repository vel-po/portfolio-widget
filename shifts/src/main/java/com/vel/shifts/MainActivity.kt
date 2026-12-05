package com.vel.shifts

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.compose.ui.text.input.PasswordVisualTransformation
import android.Manifest
import android.widget.Toast
import androidx.compose.ui.BiasAlignment
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Slider
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Backup.schedule(this)
        handleIntent(intent)
        setContent { ShiftsApp() }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        if (intent == null) return
        val ym = intent.getStringExtra(Backup.EXTRA_SEND) ?: return
        intent.removeExtra(Backup.EXTRA_SEND)
        if (Lock.needed(this, ShiftStore.state(this).value)) { Lock.pendingBackup = ym; return }
        val month = runCatching { YearMonth.parse(ym) }.getOrElse { YearMonth.now() }
        runCatching { Backup.sendEmail(this, ShiftStore.state(this).value, month) }
    }
}

@Composable
fun ShiftsTheme(mode: String, accent: Long? = null, text: Long? = null, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = when (mode) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    var scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme()
        else -> lightColorScheme(primary = Color(0xFF3A5FAD))
    }
    if (accent != null) scheme = scheme.copy(primary = Color(accent.toInt()))
    if (text != null) {
        val c = Color(text.toInt())
        scheme = scheme.copy(onBackground = c, onSurface = c, onSurfaceVariant = c.copy(alpha = 0.75f))
    }
    MaterialTheme(colorScheme = scheme) {
        CompositionLocalProvider(LocalContentColor provides scheme.onBackground, content = content)
    }
}

private const val CENTER = 1200 // страница текущего месяца; влево и вправо по 100 лет

private fun bgFile(ctx: Context) = File(ctx.filesDir, "background.jpg")

private fun loadBackground(ctx: Context): ImageBitmap? =
    runCatching { BitmapFactory.decodeFile(bgFile(ctx).absolutePath)?.asImageBitmap() }.getOrNull()

private fun saveBackground(ctx: Context, uri: Uri): Boolean = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 1200 && bounds.outHeight / (sample * 2) >= 1200) sample *= 2
    val bmp = ctx.contentResolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: return false
    bgFile(ctx).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
    true
}.getOrDefault(false)

@Composable
fun ShiftsApp() {
    val ctx = LocalContext.current
    val data by ShiftStore.state(ctx).collectAsState()
    val lang = data.lang
    val scope = rememberCoroutineScope()
    val pager = rememberPagerState(initialPage = CENTER) { CENTER * 2 }
    val now = YearMonth.now()
    var editing by remember { mutableStateOf<LocalDate?>(null) }
    var settings by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf<YearMonth?>(null) }
    var bg by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(data.background) { bg = if (data.background) loadBackground(ctx) else null }

    var unlocked by remember { mutableStateOf(!Lock.needed(ctx, data)) }
    if (!unlocked) {
        ShiftsTheme(data.theme) {
            LockScreen(data) {
                Lock.unlocked = true
                unlocked = true
                ShiftStore.update(ctx) { it.copy(unlockedInstall = Lock.installTime(ctx)) }
                Lock.pendingBackup?.let { p ->
                    Lock.pendingBackup = null
                    runCatching { Backup.sendEmail(ctx, data, YearMonth.parse(p)) }
                }
            }
        }
        return
    }

    ShiftsTheme(data.theme) {
    Box(Modifier.fillMaxSize().background(data.bgColor?.let { Color(it.toInt()) } ?: MaterialTheme.colorScheme.background)) {
        val custom = bg
        if (custom != null) {
            Image(custom, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background.copy(alpha = 0.55f)))
        } else if (data.logo) {
            // Логотип за календарём: бледный и размытый, чтобы не мешал заполнять ячейки
            Image(
                painterResource(R.drawable.bg_logo), null,
                Modifier.align(BiasAlignment(0f, data.logoBias)).fillMaxWidth().padding(24.dp)
                    .blur(data.logoBlur.dp).alpha(data.logoAlpha),
                contentScale = ContentScale.Fit,
            )
        }
        ShiftsTheme(data.theme, data.accentColor, data.textColor) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // Шапка: месяц и год, стрелки, настройки
            val shown = now.plusMonths((pager.currentPage - CENTER).toLong())
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }) { Text("‹", fontSize = 28.sp) }
                Text(
                    monthTitle(shown, lang),
                    modifier = Modifier.weight(1f).clickable { scope.launch { pager.animateScrollToPage(CENTER) } },
                    textAlign = TextAlign.Center, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                )
                TextButton(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text("›", fontSize = 28.sp) }
                TextButton(onClick = { sharing = shown }) { Text("📤", fontSize = 20.sp) }
                TextButton(onClick = { settings = true }) { Text("⚙", fontSize = 22.sp) }
            }
            HorizontalPager(state = pager, modifier = Modifier.fillMaxSize(), beyondViewportPageCount = 1) { page ->
                val ym = now.plusMonths((page - CENTER).toLong())
                MonthPage(ym, data, onEdit = { editing = it })
            }
        }
        }
    }

    editing?.let { date -> EditDialog(date, data, onClose = { editing = null }) }
    sharing?.let { ym -> ShareDialog(ym, data, onClose = { sharing = null }) }
    if (settings) SettingsDialog(data, onClose = { settings = false }, onBgChanged = { bg = if (it) loadBackground(ctx) else null })
    }
}

fun monthTitle(ym: YearMonth, lang: String): String {
    val name = ym.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale(lang))
    return name.replaceFirstChar { it.titlecase(Locale(lang)) } + " " + ym.year
}

@Composable
fun MonthPage(ym: YearMonth, data: ShiftData, onEdit: (LocalDate) -> Unit) {
    val lang = data.lang
    val today = LocalDate.now()
    val first = ym.atDay(1)
    val start = Weeks.monday(first)
    val last = ym.atEndOfMonth()
    val weeks = ((last.toEpochDay() - start.toEpochDay()) / 7 + 1).toInt()
    val sundayColor = MaterialTheme.colorScheme.primary
    val cellBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
    val line = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 6.dp)) {
        // Дни недели
        Row(Modifier.fillMaxWidth()) {
            Spacer(Modifier.width(18.dp))
            DayOfWeek.values().forEach { dow ->
                Text(
                    dow.getDisplayName(TextStyle.SHORT_STANDALONE, Locale(lang)).replaceFirstChar { it.titlecase(Locale(lang)) },
                    modifier = Modifier.weight(1f).padding(vertical = 4.dp),
                    textAlign = TextAlign.Center, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    color = if (dow == DayOfWeek.SUNDAY) sundayColor else MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        // Недели
        for (w in 0 until weeks) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                // Номер недели на листе: маленький и бледный
                Text(
                    Weeks.isoWeek(start.plusDays((w * 7).toLong())).toString(), // сквозной номер недели в году
                    modifier = Modifier.width(18.dp),
                    textAlign = TextAlign.Center,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.4f),
                )
                for (d in 0..6) {
                    val date = start.plusDays((w * 7 + d).toLong())
                    val inMonth = date.month == ym.month
                    val active = inMonth || data.totalMode == "weeks" // в режиме «по неделям» дни соседних месяцев тоже считаются
                    val isSunday = d == 6
                    val isToday = date == today
                    Box(
                        Modifier.weight(1f).aspectRatio(0.72f).padding(1.5.dp)
                            .background(
                                when {
                                    isSunday -> sundayColor.copy(alpha = 0.14f)
                                    active && data.minutes.containsKey(date.toString()) -> Color(data.filledColor.toInt()).copy(alpha = 0.30f)
                                    else -> cellBg.copy(alpha = if (inMonth) data.cellAlpha else data.cellAlpha * 0.45f)
                                },
                                RoundedCornerShape(8.dp),
                            )
                            .border(if (isToday) 2.dp else 0.5.dp, if (isToday) sundayColor else line, RoundedCornerShape(8.dp))
                            .clickable(enabled = active && !isSunday) { onEdit(date) }
                            .padding(3.dp),
                    ) {
                        Text(
                            date.dayOfMonth.toString(),
                            fontSize = 12.sp,
                            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (inMonth) 1f else 0.4f),
                            modifier = Modifier.align(Alignment.TopStart),
                        )
                        if (active && !isSunday && data.minutes.containsKey(date.toString())) {
                            Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(7.dp).background(Color(data.filledColor.toInt()), CircleShape))
                        }
                        if (isSunday) {
                            val total = Weeks.weekTotal(data, date)
                            if (total > 0) {
                                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("Σ", fontSize = 10.sp, color = sundayColor)
                                    Text(Hours.clock(total), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = sundayColor)
                                    Text(Hours.decimal(total, lang), fontSize = 10.sp, color = sundayColor)
                                    data.rate?.let {
                                        Text(
                                            Hours.money(Hours.earn(total, it), data.currency, lang).replace(",00 ", " ").replace(".00 ", " "),
                                            fontSize = 8.sp, color = sundayColor, maxLines = 1,
                                        )
                                    }
                                }
                            }
                        } else if (active) {
                            data.minutes[date.toString()]?.let { m ->
                                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(Hours.clock(m), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    Text(Hours.decimal(m, lang), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
            if (data.totalMode == "weeks") {
                Weeks.periodEndingAt(start.plusDays((w * 7).toLong()))?.let { p ->
                    val t = Weeks.sumRange(data, p.start, p.end)
                    Text(
                        "Σ ${p.weeks} ${I18n.t(lang, "week")} (${if (p.weeks == 1) p.firstWeek.toString() else "${p.firstWeek}–${p.lastWeek}"}): " +
                            "${Hours.clock(t)} · ${Hours.decimal(t, lang)}" + (data.rate?.let { " · " + Hours.money(Hours.earn(t, it), data.currency, lang) } ?: ""),
                        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, top = 2.dp, bottom = 6.dp)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }


        // Итоги месяца и стоимость часа
        MonthSummary(ym, data)
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
fun MonthSummary(ym: YearMonth, data: ShiftData) {
    val ctx = LocalContext.current
    val lang = data.lang
    val total = Weeks.total(data, ym)
    val days = Weeks.workDays(data, ym)
    val (from, to) = Weeks.period(data, ym)
    val range = String.format(Locale.US, "%02d.%02d – %02d.%02d", from.dayOfMonth, from.monthValue, to.dayOfMonth, to.monthValue)
    var rateText by remember(ym) { mutableStateOf(data.rate?.let { trimRate(it) } ?: "") }

    Surface(
        Modifier.fillMaxWidth().padding(top = 12.dp),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = (data.cellAlpha + 0.2f).coerceAtMost(1f)),
        tonalElevation = 2.dp,
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                listOf("month" to "mode_month", "weeks" to "mode_weeks").forEach { (code, key) ->
                    if (data.totalMode == code) Button(onClick = {}) { Text(I18n.t(lang, key), fontSize = 13.sp) }
                    else OutlinedButton(onClick = { ShiftStore.update(ctx) { it.copy(totalMode = code) } }) { Text(I18n.t(lang, key), fontSize = 13.sp) }
                }
            }
            Text(
                I18n.t(lang, if (data.totalMode == "weeks") "weeks_total" else "month_total") + " · " + range +
                    (if (data.totalMode == "weeks") Weeks.periodLabel(ym)?.let { "\n" + I18n.t(lang, "week") + ": " + it } ?: "" else ""),
                fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (data.totalMode == "weeks") {
                Weeks.periodsFor(ym).forEach { p ->
                    val t = Weeks.sumRange(data, p.start, p.end)
                    Text(
                        "${if (p.weeks == 1) p.firstWeek.toString() else "${p.firstWeek}–${p.lastWeek}"} · " +
                            String.format(Locale.US, "%02d.%02d–%02d.%02d", p.start.dayOfMonth, p.start.monthValue, p.end.dayOfMonth, p.end.monthValue) +
                            ":  ${Hours.clock(t)} · ${Hours.decimal(t, lang)}",
                        fontSize = 13.sp,
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(Hours.clock(total), fontSize = 30.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(12.dp))
                Text(Hours.decimal(total, lang), fontSize = 20.sp, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 3.dp))
            }
            Text("${I18n.t(lang, "days")}: $days", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = rateText,
                onValueChange = { v ->
                    rateText = v
                    val r = v.trim().replace(',', '.').toDoubleOrNull()
                    if (v.isBlank() || r != null) ShiftStore.update(ctx) { it.copy(rate = r) }
                },
                label = { Text(I18n.t(lang, "rate") + " (" + data.currency + ")") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
            data.rate?.let { r ->
                Spacer(Modifier.height(10.dp))
                Text(I18n.t(lang, "earned") + " · " + range, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Hours.money(Hours.earn(total, r), data.currency, lang), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private fun trimRate(v: Double): String =
    if (v == Math.floor(v)) v.toLong().toString() else String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')

@Composable
fun EditDialog(date: LocalDate, data: ShiftData, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lang = data.lang
    val existing = data.minutes[date.toString()]
    var text by remember { mutableStateOf(existing?.let { "${it / 60}.${(it % 60).toString().padStart(2, '0')}" } ?: "") }
    val parsed = Hours.parse(text)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val title = date.dayOfMonth.toString() + " " +
        date.month.getDisplayName(TextStyle.FULL, Locale(lang)) + ", " +
        date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale(lang))

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column {
                val templates = if (date.dayOfWeek == DayOfWeek.SATURDAY) data.saturdayTemplates else data.weekdayTemplates
                templates.chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        row.forEach { m ->
                            OutlinedButton(onClick = { ShiftStore.setDay(ctx, date, m); onClose() }) {
                                Text(Hours.clock(m), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(I18n.t(lang, "enter")) },
                    placeholder = { Text("10.45") },
                    singleLine = true,
                    isError = text.isNotBlank() && parsed == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Spacer(Modifier.height(8.dp))
                if (text.isNotBlank() && parsed == null) {
                    Text(I18n.t(lang, "invalid"), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
                } else if (parsed != null) {
                    Text("${Hours.clock(parsed)}  =  ${Hours.decimal(parsed, lang)}  ·  $parsed min", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                } else {
                    Text(I18n.t(lang, "hint"), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null || text.isBlank(), onClick = {
                ShiftStore.setDay(ctx, date, parsed)
                onClose()
            }) { Text(I18n.t(lang, "save")) }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { ShiftStore.setDay(ctx, date, null); onClose() }) {
                    Text(I18n.t(lang, "delete"), color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = onClose) { Text(I18n.t(lang, "cancel")) }
            }
        },
    )
}

@Composable
fun SettingsDialog(data: ShiftData, onClose: () -> Unit, onBgChanged: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val lang = data.lang
    var currency by remember { mutableStateOf(data.currency) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && saveBackground(ctx, uri)) {
            ShiftStore.update(ctx) { it.copy(background = true) }
            onBgChanged(true)
        }
    }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(ShiftStore.exportJson(ctx).toByteArray()) } != null
            }.getOrDefault(false)
            Toast.makeText(ctx, I18n.t(lang, if (ok) "saved" else "import_fail"), Toast.LENGTH_SHORT).show()
        }
    }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val text = runCatching { ctx.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            val ok = text != null && ShiftStore.importJson(ctx, text)
            Toast.makeText(ctx, I18n.t(lang, if (ok) "imported" else "import_fail"), Toast.LENGTH_SHORT).show()
        }
    }
    var email by remember { mutableStateOf(data.backupEmail) }
    var oldPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var tplWeek by remember { mutableStateOf(data.weekdayTemplates.joinToString(", ") { Hours.clock(it).replace(':', '.') }) }
    var tplSat by remember { mutableStateOf(data.saturdayTemplates.joinToString(", ") { Hours.clock(it).replace(':', '.') }) }
    fun parseList(v: String): List<Int>? {
        val items = v.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        val parsed = items.map { Hours.parse(it) }
        return if (parsed.isEmpty() || parsed.any { it == null }) null else parsed.filterNotNull().take(9)
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(I18n.t(lang, "settings")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(I18n.t(lang, "app_pin"), fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(I18n.t(lang, "lock_on_open"), modifier = Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = data.lockOnOpen, onCheckedChange = { v ->
                        ShiftStore.update(ctx) { it.copy(lockOnOpen = v) }
                        if (v) Lock.unlocked = true // текущий сеанс уже открыт
                    })
                }
                if (data.lockOnOpen) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(I18n.t(lang, "use_bio"), modifier = Modifier.weight(1f), fontSize = 14.sp)
                        Switch(checked = data.useBiometric, onCheckedChange = { v ->
                            if (v && !Bio.available(ctx)) Toast.makeText(ctx, I18n.t(lang, "bio_none"), Toast.LENGTH_SHORT).show()
                            else ShiftStore.update(ctx) { it.copy(useBiometric = v) }
                        })
                    }
                }
                OutlinedTextField(
                    value = oldPin, onValueChange = { oldPin = it.take(12) },
                    label = { Text(I18n.t(lang, "old_pin")) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedTextField(
                    value = newPin, onValueChange = { newPin = it.take(12) },
                    label = { Text(I18n.t(lang, "new_pin")) }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                OutlinedButton(enabled = newPin.length >= 4, onClick = {
                    if (Lock.check(data, oldPin)) {
                        ShiftStore.update(ctx) { it.copy(pinHash = Lock.hash(newPin)) }
                        oldPin = ""; newPin = ""
                        Toast.makeText(ctx, I18n.t(lang, "pin_changed"), Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, I18n.t(lang, "wrong_pin"), Toast.LENGTH_SHORT).show()
                    }
                }) { Text(I18n.t(lang, "change_pin"), fontSize = 12.sp) }
                Spacer(Modifier.height(12.dp))
                Text(I18n.t(lang, "templates"), fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = tplWeek,
                    onValueChange = { v -> tplWeek = v; parseList(v)?.let { l -> ShiftStore.update(ctx) { it.copy(weekdayTemplates = l) } } },
                    label = { Text(I18n.t(lang, "tpl_week")) }, isError = parseList(tplWeek) == null,
                )
                OutlinedTextField(
                    value = tplSat,
                    onValueChange = { v -> tplSat = v; parseList(v)?.let { l -> ShiftStore.update(ctx) { it.copy(saturdayTemplates = l) } } },
                    label = { Text(I18n.t(lang, "tpl_sat")) }, isError = parseList(tplSat) == null,
                )
                Text(I18n.t(lang, "tpl_hint"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(12.dp))
                Text(I18n.t(lang, "language"), fontWeight = FontWeight.SemiBold)
                I18n.languages.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 3.dp)) {
                        row.forEach { (code, name) ->
                            if (code == lang) Button(onClick = {}) { Text(name, fontSize = 13.sp) }
                            else OutlinedButton(onClick = { ShiftStore.update(ctx) { it.copy(lang = code) } }) { Text(name, fontSize = 13.sp) }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(I18n.t(lang, "look"), fontWeight = FontWeight.SemiBold)
                Text(I18n.t(lang, "theme"), fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("system" to "t_system", "light" to "t_light", "dark" to "t_dark").forEach { (code, key) ->
                        if (data.theme == code) Button(onClick = {}) { Text(I18n.t(lang, key), fontSize = 11.sp) }
                        else OutlinedButton(onClick = { ShiftStore.update(ctx) { it.copy(theme = code) } }) { Text(I18n.t(lang, key), fontSize = 11.sp) }
                    }
                }
                Text(I18n.t(lang, "text_color"), fontSize = 13.sp)
                Swatches(lang, listOf(0xFFFFFFFF, 0xFF000000, 0xFF1B2A4A, 0xFFE8A33D, 0xFF2E7D5B, 0xFFB3261E), data.textColor) { c ->
                    ShiftStore.update(ctx) { it.copy(textColor = c) }
                }
                Text(I18n.t(lang, "accent"), fontSize = 13.sp)
                Swatches(lang, listOf(0xFFE8A33D, 0xFF1B3F72, 0xFF2E7D5B, 0xFF3A5FAD, 0xFFB3261E, 0xFF7B4BA8), data.accentColor) { c ->
                    ShiftStore.update(ctx) { it.copy(accentColor = c) }
                }
                Text(I18n.t(lang, "filled_color"), fontSize = 13.sp)
                Swatches(lang, listOf(0xFF2EB85C, 0xFFE8A33D, 0xFF3A5FAD, 0xFFB3261E, 0xFF7B4BA8, 0xFF00897B), data.filledColor) { c ->
                    ShiftStore.update(ctx) { it.copy(filledColor = c ?: 0xFF2EB85C) }
                }
                Text(I18n.t(lang, "bg_color"), fontSize = 13.sp)
                Swatches(lang, listOf(0xFFFFFFFF, 0xFFF3EFE6, 0xFFDCE6F2, 0xFF1B2A4A, 0xFF202124, 0xFF2E4A3A), data.bgColor) { c ->
                    ShiftStore.update(ctx) { it.copy(bgColor = c) }
                }
                Text(I18n.t(lang, "cells") + ": " + (data.cellAlpha * 100).toInt() + "%", fontSize = 13.sp)
                Slider(value = data.cellAlpha, onValueChange = { v -> ShiftStore.update(ctx) { it.copy(cellAlpha = v) } }, valueRange = 0.1f..1f)
                if (!data.background) {
                    Text(I18n.t(lang, "logo_vis") + ": " + (data.logoAlpha * 100).toInt() + "%", fontSize = 13.sp)
                    Slider(value = data.logoAlpha, onValueChange = { v -> ShiftStore.update(ctx) { it.copy(logoAlpha = v) } }, valueRange = 0.05f..1f)
                    Text(I18n.t(lang, "logo_blur"), fontSize = 13.sp)
                    Slider(value = data.logoBlur, onValueChange = { v -> ShiftStore.update(ctx) { it.copy(logoBlur = v) } }, valueRange = 0f..8f)
                    Text(I18n.t(lang, "logo_pos"), fontSize = 13.sp)
                    Slider(value = data.logoBias, onValueChange = { v -> ShiftStore.update(ctx) { it.copy(logoBias = v) } }, valueRange = -1f..1f)
                }
                Spacer(Modifier.height(12.dp))
                Text(I18n.t(lang, "background"), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                        Text(I18n.t(lang, "choose"), fontSize = 13.sp)
                    }
                    if (data.background) OutlinedButton(onClick = {
                        bgFile(ctx).delete()
                        ShiftStore.update(ctx) { it.copy(background = false) }
                        onBgChanged(false)
                    }) { Text(I18n.t(lang, "remove"), fontSize = 13.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(I18n.t(lang, "logo"), modifier = Modifier.weight(1f))
                    Switch(checked = data.logo, onCheckedChange = { v -> ShiftStore.update(ctx) { it.copy(logo = v) } })
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = currency,
                    onValueChange = { v -> currency = v.take(4); ShiftStore.update(ctx) { it.copy(currency = v.take(4).ifBlank { "€" }) } },
                    label = { Text(I18n.t(lang, "currency")) },
                    singleLine = true,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("€", "zł", "₴", "$").forEach { c ->
                        TextButton(onClick = { currency = c; ShiftStore.update(ctx) { it.copy(currency = c) } }) { Text(c) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(I18n.t(lang, "backup"), fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { exporter.launch("timesheet-vel-" + LocalDate.now() + ".json") }) { Text(I18n.t(lang, "export"), fontSize = 12.sp) }
                    OutlinedButton(onClick = { importer.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }) { Text(I18n.t(lang, "import"), fontSize = 12.sp) }
                }
                Spacer(Modifier.height(12.dp))
                Text(I18n.t(lang, "email_backup"), fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = email,
                    onValueChange = { v -> email = v; ShiftStore.update(ctx) { it.copy(backupEmail = v.trim()) } },
                    label = { Text(I18n.t(lang, "email")) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("off" to "freq_off", "week" to "freq_week", "month" to "freq_month").forEach { (code, key) ->
                        val pick = {
                            ShiftStore.update(ctx) { it.copy(backupFreq = code) }
                            if (code != "off" && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (data.backupFreq == code) Button(onClick = {}) { Text(I18n.t(lang, key), fontSize = 11.sp) }
                        else OutlinedButton(onClick = pick) { Text(I18n.t(lang, key), fontSize = 11.sp) }
                    }
                }
                Text(I18n.t(lang, "email_hint"), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = { Backup.sendEmail(ctx, data, YearMonth.now()) }) { Text(I18n.t(lang, "send_now"), fontSize = 12.sp) }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(I18n.t(lang, "close")) } },
    )
}

@Composable
fun Swatches(lang: String, colors: List<Long>, selected: Long?, onPick: (Long?) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Box(
            Modifier.size(30.dp).border(if (selected == null) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, CircleShape)
                .clickable { onPick(null) },
            contentAlignment = Alignment.Center,
        ) { Text("A", fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        colors.forEach { c ->
            Box(
                Modifier.size(30.dp).background(Color(c.toInt()), CircleShape)
                    .border(if (c == selected) 3.dp else 1.dp, if (c == selected) MaterialTheme.colorScheme.primary else Color.Gray, CircleShape)
                    .clickable { onPick(c) },
            )
        }
    }
}

@Composable
fun ShareDialog(ym: YearMonth, data: ShiftData, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lang = data.lang
    var withMoney by remember { mutableStateOf(false) }
    val pdfSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            val ok = runCatching {
                ctx.contentResolver.openOutputStream(uri)?.use { ShareReport.writePdf(ctx, data, ym, withMoney, it) } != null
            }.getOrDefault(false)
            Toast.makeText(ctx, I18n.t(lang, if (ok) "saved" else "import_fail"), Toast.LENGTH_SHORT).show()
            onClose()
        }
    }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(I18n.t(lang, "share") + " · " + monthTitle(ym, lang)) },
        text = {
            Column {
                if (data.rate != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(I18n.t(lang, "with_money"), modifier = Modifier.weight(1f))
                        Switch(checked = withMoney, onCheckedChange = { withMoney = it })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    Button(onClick = { ShareReport.share(ctx, data, ym, "image", withMoney); onClose() }) { Text(I18n.t(lang, "as_image"), fontSize = 12.sp) }
                    Button(onClick = { ShareReport.share(ctx, data, ym, "pdf", withMoney); onClose() }) { Text(I18n.t(lang, "as_pdf"), fontSize = 12.sp) }
                    Button(onClick = { ShareReport.share(ctx, data, ym, "text", withMoney); onClose() }) { Text(I18n.t(lang, "as_text"), fontSize = 12.sp) }
                }
                OutlinedButton(onClick = { pdfSaver.launch("timesheet-$ym.pdf") }, modifier = Modifier.fillMaxWidth()) {
                    Text(I18n.t(lang, "save_pdf"))
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(I18n.t(lang, "close")) } },
    )
}

@Composable
fun LockScreen(data: ShiftData, onUnlock: () -> Unit) {
    val lang = data.lang
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    fun tryOpen() {
        if (Lock.check(data, pin)) onUnlock() else { error = true; pin = "" }
    }
    val activity = LocalContext.current as? FragmentActivity
    val bio = data.useBiometric && activity != null && Bio.available(activity)
    LaunchedEffect(bio) { if (bio) Bio.prompt(activity!!, I18n.t(lang, "ip"), I18n.t(lang, "cancel"), onUnlock) }
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).safeDrawingPadding()) {
        Image(
            painterResource(R.drawable.bg_logo), null,
            Modifier.align(BiasAlignment(0f, -0.75f)).fillMaxWidth().padding(48.dp).alpha(0.35f),
            contentScale = ContentScale.Fit,
        )
        Column(
            Modifier.align(Alignment.Center).fillMaxWidth().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("🔒", fontSize = 44.sp)
            Spacer(Modifier.height(12.dp))
            Text(I18n.t(lang, "ip"), fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(I18n.t(lang, "enter_pin"), fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(20.dp))
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it.take(12); error = false },
                label = { Text(I18n.t(lang, "pin")) },
                singleLine = true,
                isError = error,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            if (error) Text(I18n.t(lang, "wrong_pin"), color = MaterialTheme.colorScheme.error, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            Button(onClick = { tryOpen() }, enabled = pin.isNotEmpty(), modifier = Modifier.fillMaxWidth().height(52.dp)) {
                Text(I18n.t(lang, "unlock"), fontSize = 17.sp)
            }
            if (bio) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(onClick = { Bio.prompt(activity!!, I18n.t(lang, "ip"), I18n.t(lang, "cancel"), onUnlock) }, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Text("👆 " + I18n.t(lang, "bio_unlock"), fontSize = 16.sp)
                }
            }
        }
    }
}

/** Вход по отпечатку пальца или лицу (то, что настроено на телефоне). */
object Bio {
    private const val KINDS = BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun available(ctx: android.content.Context): Boolean =
        BiometricManager.from(ctx).canAuthenticate(KINDS) == BiometricManager.BIOMETRIC_SUCCESS

    fun prompt(activity: FragmentActivity, title: String, cancel: String, onOk: () -> Unit) {
        runCatching {
            val p = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
            })
            p.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setNegativeButtonText(cancel)
                    .setAllowedAuthenticators(KINDS)
                    .build(),
            )
        }
    }
}
