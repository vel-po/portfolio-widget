package com.vel.portfoliowidget.logic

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
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.vel.portfoliowidget.ActionReceiver
import com.vel.portfoliowidget.AlarmActivity
import com.vel.portfoliowidget.MainActivity
import com.vel.portfoliowidget.R

/** Событие для уведомления. level 1 — тихое, 2 — громкий будильник. */
data class Event(
    val key: String,
    val level: Int,
    val title: String,
    val text: String,
    val symbol: String? = null,
)

object Notifier {
    const val CH_ALARM = "alarm_v1"
    const val CH_SIGNAL = "signals_v1"
    const val CH_INFO = "info_v1"
    const val ALARM_ID = 1000
    const val SUMMARY_ID = 2000

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        val alarmUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        val alarm = NotificationChannel(CH_ALARM, "Будильник: идеальная цена", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Громкий сигнал, когда акция дошла до идеальной цены для покупки"
            setSound(
                alarmUri,
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800)
            setBypassDnd(true)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        val signal = NotificationChannel(CH_SIGNAL, "Зона покупки", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "Тихие сигналы: акция вошла в зону покупки, опцион в деньгах"
        }
        val info = NotificationChannel(CH_INFO, "Сводки и напоминания", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Утренняя сводка, отчёты компаний, экспирация опционов"
        }
        nm.createNotificationChannels(listOf(alarm, signal, info))
    }

    private fun canPost(ctx: Context): Boolean =
        android.os.Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun openApp(ctx: Context, symbol: String?, req: Int): PendingIntent {
        val i = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            symbol?.let { putExtra(MainActivity.EXTRA_SYMBOL, it) }
        }
        return PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun action(ctx: Context, act: String, keys: List<String>, req: Int): PendingIntent {
        val i = Intent(ctx, ActionReceiver::class.java).apply {
            action = act
            putExtra(ActionReceiver.EXTRA_KEYS, keys.toTypedArray())
        }
        return PendingIntent.getBroadcast(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Тихое уведомление. */
    fun quiet(ctx: Context, e: Event, channel: String = CH_SIGNAL) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(e.title)
            .setContentText(e.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(e.text))
            .setContentIntent(openApp(ctx, e.symbol, e.key.hashCode()))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(e.key.hashCode(), n)
    }

    /** Громкий будильник для одного или нескольких событий сразу. */
    fun alarm(ctx: Context, events: List<Event>, withSound: Boolean) {
        if (events.isEmpty() || !canPost(ctx)) return
        val keys = events.map { it.key }
        val title = if (events.size == 1) events[0].title else "🔔 Идеальная цена: " +
            events.joinToString(", ") { it.symbol?.let(Fmt::ticker) ?: "опцион" }
        val text = events.joinToString("\n") { if (events.size == 1) it.text else "${it.title}: ${it.text}" }

        if (!withSound) {
            // Звук выключен кнопкой: приходит обычное уведомление без будильника.
            quiet(ctx, Event("alarm_silent", 2, title, text, events.first().symbol))
            return
        }

        val full = Intent(ctx, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION
            putExtra(AlarmActivity.EXTRA_TITLE, title)
            putExtra(AlarmActivity.EXTRA_TEXT, text)
            putExtra(ActionReceiver.EXTRA_KEYS, keys.toTypedArray())
        }
        val fullPi = PendingIntent.getActivity(ctx, 77, full, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        val n = NotificationCompat.Builder(ctx, CH_ALARM)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(fullPi, true)
            .setContentIntent(fullPi)
            .setOngoing(true)
            .addAction(0, "Понял", action(ctx, ActionReceiver.ACT_DISMISS, keys, 81))
            .addAction(0, "Через час", action(ctx, ActionReceiver.ACT_SNOOZE_HOUR, keys, 82))
            .addAction(0, "Завтра", action(ctx, ActionReceiver.ACT_SNOOZE_TOMORROW, keys, 83))
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT // звук повторяется, пока не нажмёте
        ctx.getSystemService(NotificationManager::class.java).notify(ALARM_ID, n)
    }

    fun summary(ctx: Context, title: String, text: String) {
        if (!canPost(ctx)) return
        val n = NotificationCompat.Builder(ctx, CH_INFO)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx, null, SUMMARY_ID))
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(SUMMARY_ID, n)
    }

    fun cancelAlarm(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).cancel(ALARM_ID)
    }
}
