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
import com.vel.portfoliowidget.logic.Scheduler
import com.vel.portfoliowidget.net.Weather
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

        // Погода слева.
        val w = d.weather
        val big = s.widgetTempSize
        val small = s.widgetTextSize
        if (w != null) {
            rv.setTextViewText(R.id.w_temp, "${Math.round(w.temp)}°")
            rv.setTextViewText(R.id.w_city, w.city)
            rv.setTextViewText(R.id.w_cond, "${Weather.icon(w.code)} ${Weather.describe(w.code)} ${Math.round(w.todayMax)}°/${Math.round(w.todayMin)}°")
            val fc = w.days.take(3).joinToString("   ") { day ->
                val dow = runCatching {
                    LocalDate.parse(day.date).dayOfWeek.getDisplayName(TextStyle.SHORT, Locale("ru"))
                }.getOrDefault("")
                "$dow ${Math.round(day.max)}°/${Math.round(day.min)}°"
            }
            rv.setTextViewText(R.id.w_forecast, fc)
        } else {
            rv.setTextViewText(R.id.w_temp, "—")
            rv.setTextViewText(R.id.w_city, "Погода загружается")
            rv.setTextViewText(R.id.w_cond, "")
            rv.setTextViewText(R.id.w_forecast, "")
        }
        rv.setTextViewTextSize(R.id.w_temp, TypedValue.COMPLEX_UNIT_SP, big)
        rv.setTextViewTextSize(R.id.w_city, TypedValue.COMPLEX_UNIT_SP, small + 2)
        rv.setTextViewTextSize(R.id.w_cond, TypedValue.COMPLEX_UNIT_SP, small)
        rv.setTextViewTextSize(R.id.w_forecast, TypedValue.COMPLEX_UNIT_SP, small - 2)
        listOf(R.id.w_temp, R.id.w_city).forEach { rv.setTextColor(it, textColor) }
        listOf(R.id.w_cond, R.id.w_forecast).forEach { rv.setTextColor(it, dim) }
        rv.setOnClickPendingIntent(R.id.weather_block, open(ctx, null, 500))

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
        rv.setViewVisibility(R.id.w_night, if (quiet) View.VISIBLE else View.GONE)
        rv.setTextColor(R.id.w_night, dim)
        rv.setTextViewTextSize(R.id.w_night, TypedValue.COMPLEX_UNIT_SP, small - 3)
        return rv
    }
}
