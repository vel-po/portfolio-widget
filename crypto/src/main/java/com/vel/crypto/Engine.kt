package com.vel.crypto

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.text.SimpleDateFormat
import java.time.LocalTime
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object Scheduler {
    private val net = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    fun ensure(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
            "crypto_update", ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<UpdateWorker>(15, TimeUnit.MINUTES).setConstraints(net).build(),
        )
    }

    fun refreshNow(ctx: Context) {
        WorkManager.getInstance(ctx).enqueueUniqueWork(
            "crypto_now", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<UpdateWorker>().setConstraints(net).build(),
        )
    }
}

class UpdateWorker(ctx: Context, p: WorkerParameters) : CoroutineWorker(ctx, p) {
    override suspend fun doWork(): Result {
        runCatching { Engine.fetch(applicationContext) }
        runCatching { Engine.evaluate(applicationContext) }
        CryptoWidget.updateAll(applicationContext)
        return Result.success()
    }
}

object Engine {
    fun fetch(ctx: Context) {
        val d = CryptoStore.get(ctx)
        val quotes = Gecko.markets(d.coins.map { it.id })
        val (mcap, dom) = Gecko.global()
        val fg = FearGreed.get()
        var news: List<NewsItem>? = null
        if (System.currentTimeMillis() - d.lastNewsFetch > 60 * 60 * 1000L) news = fetchNews(d)
        CryptoStore.update(ctx) { cur ->
            cur.copy(
                quotes = cur.quotes + quotes,
                marketCapChange = mcap ?: cur.marketCapChange,
                btcDominance = dom ?: cur.btcDominance,
                fearGreed = fg?.first ?: cur.fearGreed,
                fearGreedText = fg?.second ?: cur.fearGreedText,
                news = news ?: cur.news,
                lastNewsFetch = if (news != null) System.currentTimeMillis() else cur.lastNewsFetch,
                lastUpdate = if (quotes.isNotEmpty()) System.currentTimeMillis() else cur.lastUpdate,
            )
        }
    }

    private fun fetchNews(d: CryptoData): List<NewsItem>? {
        val topics = d.coins.take(6).map { it.symbol to "${it.name} crypto" } +
            listOf("Рынок" to "crypto market bitcoin ETF", "Регуляторы" to "crypto regulation SEC")
        val raw = topics.flatMap { (t, q) -> News.rss(q, 4).map { t to it } }.distinctBy { it.second.title }
            .sortedByDescending { it.second.time }.take(50)
        if (raw.isEmpty()) return null
        val ru = raw.chunked(15).flatMap { c -> News.translate(c.map { it.second.title }) }
        return raw.mapIndexed { i, (t, r) -> NewsItem(ru.getOrElse(i) { r.title }, r.title, r.link, r.source, r.sourceUrl, r.time, t, News.rate(r.title)) }
    }

    /** 0 — спокойно, 1 — заметное падение (тихо), 2 — будильник. */
    fun level(c: Coin, q: CoinQuote): Int {
        val ch = q.change24h ?: 0.0
        return when {
            c.buyBelow != null && q.price <= c.buyBelow -> 2
            ch <= -c.dropAlertPct -> 2
            ch <= -c.dropAlertPct / 2 -> 1
            else -> 0
        }
    }

    private fun quiet(d: CryptoData): Boolean {
        val m = LocalTime.now().let { it.hour * 60 + it.minute }
        return if (d.quietStart > d.quietEnd) m >= d.quietStart || m < d.quietEnd else m in d.quietStart until d.quietEnd
    }

    fun evaluate(ctx: Context) {
        val d = CryptoStore.get(ctx)
        val deliver = d.notificationsOn && !quiet(d)
        val alerts = d.alerts.toMutableMap()
        val logs = mutableListOf<String>()
        val loud = mutableListOf<String>()
        for (c in d.coins) {
            val q = d.quotes[c.id] ?: continue
            val lvl = level(c, q)
            val prev = alerts[c.id] ?: 0
            if (lvl > prev && deliver) {
                val why = if (c.buyBelow != null && q.price <= c.buyBelow) "ниже вашего уровня ${Fmt.eur(c.buyBelow)}" else "за сутки ${Fmt.pct(q.change24h)}"
                val text = "${c.symbol} ${Fmt.eur(q.price)} — $why"
                if (lvl == 2) loud += text else notify(ctx, c.id.hashCode(), "${c.symbol} заметно падает", text, alarm = false, sound = false)
                logs += text
                alerts[c.id] = lvl
            } else if (lvl < prev) alerts[c.id] = lvl
        }
        if (loud.isNotEmpty()) notify(ctx, 1000, "🔔 Крипта: сигнал на покупку", loud.joinToString("\n"), alarm = true, sound = d.soundOn)
        val stamp = SimpleDateFormat("dd.MM HH:mm", Locale.US).format(Date())
        CryptoStore.update(ctx) { it.copy(alerts = alerts, log = (logs.map { l -> "$stamp  $l" } + it.log).take(200)) }
    }

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val alarm = NotificationChannel("c_alarm", "Будильник: сигнал на покупку", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
            )
            enableVibration(true)
        }
        val soft = NotificationChannel("c_soft", "Тихие сигналы", NotificationManager.IMPORTANCE_DEFAULT)
        nm.createNotificationChannels(listOf(alarm, soft))
    }

    fun notify(ctx: Context, id: Int, title: String, text: String, alarm: Boolean, sound: Boolean) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        channels(ctx)
        val open = PendingIntent.getActivity(ctx, id, Intent(ctx, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(ctx, if (alarm && sound) "c_alarm" else "c_soft")
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (alarm) NotificationCompat.PRIORITY_MAX else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (alarm) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        if (alarm && sound) n.flags = n.flags or Notification.FLAG_INSISTENT
        ctx.getSystemService(NotificationManager::class.java).notify(id, n)
    }
}
