package com.vel.crypto

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Виджет: слева биткоин и индекс страха/жадности, справа монеты с изменением за сутки. */
class CryptoWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        render(ctx, mgr, ids)
        Scheduler.ensure(ctx)
    }

    override fun onEnabled(ctx: Context) = Scheduler.refreshNow(ctx)

    override fun onReceive(ctx: Context, intent: Intent) {
        super.onReceive(ctx, intent)
        if (intent.action == ACT_REFRESH) Scheduler.refreshNow(ctx)
    }

    companion object {
        const val ACT_REFRESH = "com.vel.crypto.REFRESH"

        fun updateAll(ctx: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, CryptoWidget::class.java))
                if (ids.isNotEmpty()) render(ctx, mgr, ids)
            }
        }

        private fun render(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
            val d = CryptoStore.get(ctx)
            val rv = RemoteViews(ctx.packageName, R.layout.widget_crypto)
            val btc = d.quotes["bitcoin"]
            rv.setTextViewText(R.id.w_btc, btc?.let { Fmt.eur(it.price) } ?: "—")
            rv.setTextViewText(R.id.w_btc_ch, btc?.let { "BTC  " + Fmt.pct(it.change24h) } ?: "BTC")
            rv.setTextColor(R.id.w_btc_ch, if ((btc?.change24h ?: 0.0) >= 0) 0xFF22C55E.toInt() else 0xFFEF4444.toInt())
            rv.setTextViewText(R.id.w_fg, d.fearGreed?.let { "Страх/жадность: $it · ${FearGreed.ru(d.fearGreedText)}" } ?: "")
            rv.setTextViewText(
                R.id.w_upd,
                "обновлено " + (if (d.lastUpdate > 0) SimpleDateFormat("HH:mm", Locale.US).format(Date(d.lastUpdate)) else "—"),
            )
            rv.removeAllViews(R.id.w_list)
            d.coins.filter { it.id != "bitcoin" }.take(6).forEach { c ->
                val q = d.quotes[c.id]
                val row = RemoteViews(ctx.packageName, R.layout.widget_crypto_row)
                row.setTextViewText(R.id.r_sym, c.symbol)
                row.setTextViewText(R.id.r_ch, q?.let { Fmt.pct(it.change24h) } ?: "…")
                row.setTextColor(R.id.r_ch, if ((q?.change24h ?: 0.0) >= 0) 0xFF22C55E.toInt() else 0xFFEF4444.toInt())
                row.setImageViewResource(
                    R.id.r_dot,
                    when (q?.let { Engine.level(c, it) }) { 2 -> R.drawable.dot_strong; 1 -> R.drawable.dot_over; else -> R.drawable.dot_none },
                )
                rv.addView(R.id.w_list, row)
            }
            val open = PendingIntent.getActivity(ctx, 1, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            rv.setOnClickPendingIntent(R.id.w_root, open)
            val refresh = PendingIntent.getBroadcast(
                ctx, 2, Intent(ctx, CryptoWidget::class.java).setAction(ACT_REFRESH), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            rv.setOnClickPendingIntent(R.id.w_refresh, refresh)
            ids.forEach { mgr.updateAppWidget(it, rv) }
        }
    }
}
