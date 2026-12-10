package com.vel.portfoliowidget.logic

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.vel.portfoliowidget.MainActivity
import com.vel.portfoliowidget.R
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.widget.WidgetRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Режим реального времени: пока открыты биржи США или Европы, цены обновляются
 * раз в N секунд, сигналы проверяются сразу, виджет перерисовывается.
 * Android требует для этого постоянное (тихое) уведомление.
 */
class LiveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACT_STOP) {
            Store.editSettings(this) { it.copy(liveMode = false) }
            stopSelf()
            return START_NOT_STICKY
        }
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        runCatching { ServiceCompat.startForeground(this, NOTIF_ID, notification("Запуск…"), type) }
            .onFailure { stopSelf(); return START_NOT_STICKY }
        if (job == null) job = scope.launch { loop() }
        return START_STICKY
    }

    private suspend fun loop() {
        var lastFull = 0L
        while (scope.isActive) {
            val st = Store.get(this).settings
            if (!st.liveMode) { stopSelf(); return }
            val trading = Markets.tradingNow()
            if (trading || !st.liveMarketHoursOnly) {
                // раз в 30 минут — полное обновление (новости, аналитики), в остальное время только цены
                if (System.currentTimeMillis() - lastFull > 30 * 60 * 1000L) {
                    runCatching { Engine.fetch(this) }
                    lastFull = System.currentTimeMillis()
                } else {
                    runCatching { Engine.fetchQuotes(this) }
                }
                runCatching { Engine.evaluate(this) }
                WidgetRenderer.updateAll(this)
                update(summaryLine())
                delay(st.liveIntervalSec.coerceIn(15, 600) * 1000L)
            } else {
                update("Биржи закрыты · жду открытия")
                WidgetRenderer.updateAll(this)
                delay(5 * 60 * 1000L)
            }
        }
    }

    private fun summaryLine(): String {
        val d = Store.get(this)
        val top = d.stocks.filter { it.showInWidget }
            .map { it to Calc.view(it, d.quotes[it.symbol], d.settings) }
            .filter { it.second.level >= 0 }
            .sortedByDescending { it.second.discount ?: -999.0 }
            .take(3)
            .joinToString(" · ") { "${Fmt.ticker(it.first.symbol)} ${it.second.value}" }
        val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        return "$top · $t"
    }

    private fun notification(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Цены в реальном времени", NotificationManager.IMPORTANCE_MIN))
        val open = PendingIntent.getActivity(
            this, 90, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this, 91, Intent(this, LiveService::class.java).setAction(ACT_STOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("● Цены в реальном времени")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, "Выключить", stop)
            .build()
    }

    private fun update(text: String) {
        runCatching { getSystemService(NotificationManager::class.java).notify(NOTIF_ID, notification(text)) }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "live_v1"
        private const val NOTIF_ID = 3000
        private const val ACT_STOP = "com.vel.portfoliowidget.LIVE_STOP"

        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, LiveService::class.java)) }
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, LiveService::class.java))
        }
    }
}

/** После перезагрузки телефона снова включаем режим реального времени, если он был включён. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED && Store.get(ctx).settings.liveMode) LiveService.start(ctx)
        Scheduler.ensure(ctx)
    }
}
