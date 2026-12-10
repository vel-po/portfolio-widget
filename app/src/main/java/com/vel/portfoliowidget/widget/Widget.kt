package com.vel.portfoliowidget.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.vel.portfoliowidget.MainActivity
import com.vel.portfoliowidget.R
import com.vel.portfoliowidget.data.Stock
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.logic.Calc
import com.vel.portfoliowidget.logic.StockView
import com.vel.portfoliowidget.logic.Fmt
import com.vel.portfoliowidget.logic.Markets
import android.os.SystemClock
import com.vel.portfoliowidget.logic.Scheduler
import java.io.File
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

class PortfolioWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        WidgetRenderer.render(ctx, mgr, ids)
        Scheduler.ensure(ctx)
    }

    override fun onEnabled(ctx: Context) {
        Scheduler.refreshNow(ctx)
    }

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        when (intent.action) {
            ACT_SOUND -> Store.editSettings(ctx) { it.copy(soundOn = !it.soundOn) }
            ACT_NOTIF -> Store.editSettings(ctx) { it.copy(notificationsOn = !it.notificationsOn) }
            ACT_RENDER -> WidgetRenderer.updateAll(ctx)
            ACT_REFRESH -> {
                Scheduler.refreshNow(ctx)
                WidgetRenderer.updateAll(ctx)
            }
        }
    }

    companion object {
        const val ACT_SOUND = "com.vel.portfoliowidget.W_SOUND"
        const val ACT_NOTIF = "com.vel.portfoliowidget.W_NOTIF"
        const val ACT_REFRESH = "com.vel.portfoliowidget.W_REFRESH"
        const val ACT_RENDER = "com.vel.portfoliowidget.W_RENDER"
    }
}

object Fonts {
    data class Font(val key: String, val label: String, val main: Int, val row: Int)

    val all = listOf(
        Font("sans", "Обычный", R.layout.widget_main_sans, R.layout.widget_row_sans),
        Font("light", "Тонкий", R.layout.widget_main_light, R.layout.widget_row_light),
        Font("condensed", "Узкий", R.layout.widget_main_condensed, R.layout.widget_row_condensed),
        Font("serif", "С засечками", R.layout.widget_main_serif, R.layout.widget_row_serif),
        Font("mono", "Моноширинный", R.layout.widget_main_mono, R.layout.widget_row_mono),
    )

    fun get(key: String) = all.firstOrNull { it.key == key } ?: all[0]
}

object WidgetRenderer {
    /** Перерисовать виджет, когда какая-то биржа откроется или закроется. */
    fun scheduleNextChange(ctx: Context, at: java.time.ZonedDateTime) {
        runCatching {
            val am = ctx.getSystemService(android.app.AlarmManager::class.java)
            val pi = PendingIntent.getBroadcast(
                ctx, 704, Intent(ctx, PortfolioWidget::class.java).setAction(PortfolioWidget.ACT_RENDER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            am.setAndAllowWhileIdle(android.app.AlarmManager.RTC, at.toInstant().toEpochMilli() + 2000, pi)
        }
    }

    fun updateAll(ctx: Context) {
        runCatching {
            val mgr = AppWidgetManager.getInstance(ctx)
            val ids = mgr.getAppWidgetIds(ComponentName(ctx, PortfolioWidget::class.java))
            if (ids.isNotEmpty()) render(ctx, mgr, ids)
        }
    }

    fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val views = runCatching { build(ctx) }.getOrElse { RemoteViews(ctx.packageName, R.layout.widget_main_sans) }
        ids.forEach { mgr.updateAppWidget(it, views) }
    }

    private fun bcast(ctx: Context, action: String, req: Int): PendingIntent =
        PendingIntent.getBroadcast(
            ctx, req,
            Intent(ctx, PortfolioWidget::class.java).setAction(action),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    private fun open(ctx: Context, symbol: String?, req: Int): PendingIntent =
        PendingIntent.getActivity(
            ctx, req,
            Intent(ctx, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MainActivity.EXTRA_SYMBOL, symbol ?: "")
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    fun build(ctx: Context): RemoteViews {
        val d = Store.get(ctx)
        val s = d.settings
        val font = Fonts.get(s.widgetFont)
        val rv = RemoteViews(ctx.packageName, font.main)
        val textColor = s.widgetTextColor.toInt()
        val dim = (textColor and 0x00FFFFFF) or (0xC0 shl 24)

        // Фон: цвет с прозрачностью и, если выбрана, картинка.
        val bgFile = File(ctx.filesDir, "widget_bg.png")
        if (s.widgetBgImage && bgFile.exists()) {
            val opts = BitmapFactory.Options().apply { inSampleSize = 1 }
            BitmapFactory.decodeFile(bgFile.absolutePath, opts)?.let {
                rv.setImageViewBitmap(R.id.bg_image, it)
                rv.setViewVisibility(R.id.bg_image, View.VISIBLE)
            }
        } else {
            rv.setViewVisibility(R.id.bg_image, View.GONE)
        }
        rv.setInt(R.id.bg_color, "setColorFilter", s.widgetBgColor.toInt() or (0xFF shl 24))
        rv.setInt(R.id.bg_color, "setImageAlpha", s.widgetBgAlpha.coerceIn(0, 255))

        // Слева: часы, дата и три биржи с живым обратным отсчётом.
        val small = s.widgetTextSize
        rv.setTextColor(R.id.w_clock, textColor)
        rv.setTextViewTextSize(R.id.w_clock, TypedValue.COMPLEX_UNIT_SP, s.widgetTempSize * 0.85f)
        rv.setTextColor(R.id.w_date, dim)
        rv.setTextViewTextSize(R.id.w_date, TypedValue.COMPLEX_UNIT_SP, small - 2)
        val now = java.time.ZonedDateTime.now()
        val marketRows = listOf(
            Triple(R.id.m1_name, R.id.m1_dot, R.id.m1_timer) to R.id.m1_text,
            Triple(R.id.m2_name, R.id.m2_dot, R.id.m2_timer) to R.id.m2_text,
            Triple(R.id.m3_name, R.id.m3_dot, R.id.m3_timer) to R.id.m3_text,
        )
        Markets.all.forEachIndexed { i, m ->
            val (ids, textId) = marketRows[i]
            val (nameId, dotId, timerId) = ids
            val st = Markets.status(m, now)
            rv.setTextViewText(nameId, "${m.flag} ${m.name}")
            rv.setTextColor(nameId, textColor)
            rv.setTextViewTextSize(nameId, TypedValue.COMPLEX_UNIT_SP, small - 1)
            rv.setImageViewResource(dotId, if (st.open) R.drawable.dot_strong else R.drawable.dot_none)
            val ms = java.time.Duration.between(now, st.next).toMillis()
            if (ms in 0 until 12 * 60 * 60 * 1000L) {
                // Живой обратный отсчёт: тикает сам, без обновления виджета
                rv.setViewVisibility(timerId, View.VISIBLE)
                rv.setViewVisibility(textId, View.GONE)
                rv.setChronometer(timerId, SystemClock.elapsedRealtime() + ms, if (st.open) "закр. %s" else "откр. %s", true)
                rv.setChronometerCountDown(timerId, true)
                rv.setTextColor(timerId, if (st.open) 0xFF7CFC9A.toInt() else dim)
                rv.setTextViewTextSize(timerId, TypedValue.COMPLEX_UNIT_SP, small - 2)
            } else {
                val local = st.next.withZoneSameInstant(java.time.ZoneId.systemDefault())
                val dow = local.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale("ru"))
                rv.setViewVisibility(timerId, View.GONE)
                rv.setViewVisibility(textId, View.VISIBLE)
                rv.setTextViewText(textId, (if (st.open) "закр. " else "откр. ") + "$dow " + String.format(Locale.US, "%02d:%02d", local.hour, local.minute))
                rv.setTextColor(textId, dim)
                rv.setTextViewTextSize(textId, TypedValue.COMPLEX_UNIT_SP, small - 2)
            }
        }
        rv.setOnClickPendingIntent(R.id.weather_block, open(ctx, null, 500))
        scheduleNextChange(ctx, Markets.nextChange(now))

        // Акции справа: самые интересные сверху.
        rv.removeAllViews(R.id.stocks)
        val rows = d.stocks.filter { it.showInWidget }
            .map { it to Calc.view(it, d.quotes[it.symbol], s) }
            .sortedWith(
                compareByDescending<Pair<Stock, StockView>> { it.second.level }
                    .thenByDescending { it.second.discount ?: -999.0 },
            )
            .take(s.widgetMaxRows)
        rows.forEachIndexed { i, (stock, v) ->
            val row = RemoteViews(ctx.packageName, font.row)
            row.setTextViewText(R.id.r_ticker, Fmt.ticker(stock.symbol))
            row.setTextViewText(R.id.r_value, v.value)
            row.setTextColor(R.id.r_ticker, textColor)
            row.setTextColor(
                R.id.r_value,
                when {
                    v.level == 2 -> 0xFF7CFC9A.toInt()
                    v.level == 1 -> 0xFFC8F59B.toInt()
                    v.overvalued -> 0xFFFFC48A.toInt()
                    else -> dim
                },
            )
            row.setTextViewTextSize(R.id.r_ticker, TypedValue.COMPLEX_UNIT_SP, small)
            row.setTextViewTextSize(R.id.r_value, TypedValue.COMPLEX_UNIT_SP, small)
            row.setImageViewResource(
                R.id.r_dot,
                when {
                    v.level == 2 -> R.drawable.dot_strong
                    v.level == 1 -> R.drawable.dot_buy
                    v.overvalued -> R.drawable.dot_over
                    else -> R.drawable.dot_none
                },
            )
            row.setOnClickPendingIntent(R.id.r_root, open(ctx, stock.symbol, 600 + i))
            rv.addView(R.id.stocks, row)
        }
        if (rows.isEmpty()) {
            val row = RemoteViews(ctx.packageName, font.row)
            row.setTextViewText(R.id.r_ticker, "Нет бумаг")
            row.setTextViewText(R.id.r_value, "")
            row.setTextColor(R.id.r_ticker, dim)
            rv.addView(R.id.stocks, row)
        }

        // Кнопки: звук, уведомления, обновить.
        rv.setImageViewResource(R.id.btn_sound, if (s.soundOn) R.drawable.ic_sound_on else R.drawable.ic_sound_off)
        rv.setImageViewResource(R.id.btn_notif, if (s.notificationsOn) R.drawable.ic_bell_on else R.drawable.ic_bell_off)
        listOf(R.id.btn_sound, R.id.btn_notif, R.id.btn_refresh).forEach {
            rv.setInt(it, "setColorFilter", textColor)
        }
        rv.setInt(R.id.btn_sound, "setImageAlpha", if (s.soundOn) 255 else 140)
        rv.setInt(R.id.btn_notif, "setImageAlpha", if (s.notificationsOn) 255 else 140)
        rv.setOnClickPendingIntent(R.id.btn_sound, bcast(ctx, PortfolioWidget.ACT_SOUND, 701))
        rv.setOnClickPendingIntent(R.id.btn_notif, bcast(ctx, PortfolioWidget.ACT_NOTIF, 702))
        rv.setOnClickPendingIntent(R.id.btn_refresh, bcast(ctx, PortfolioWidget.ACT_REFRESH, 703))

        val quiet = Calc.isQuiet(s)
        val upd = if (d.lastUpdate > 0) java.text.SimpleDateFormat("HH:mm", Locale.US).format(java.util.Date(d.lastUpdate)) else "—"
        rv.setTextViewText(
            R.id.w_night,
            when {
                quiet -> "🌙 ночной режим · $upd"
                s.liveMode && Markets.tradingNow() -> "● онлайн · $upd"
                else -> "обновлено $upd"
            },
        )
        rv.setViewVisibility(R.id.w_night, View.VISIBLE)
        rv.setTextColor(R.id.w_night, dim)
        rv.setTextViewTextSize(R.id.w_night, TypedValue.COMPLEX_UNIT_SP, small - 3)
        return rv
    }
}
