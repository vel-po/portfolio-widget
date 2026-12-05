package com.vel.shifts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.util.concurrent.TimeUnit

/**
 * Резервная копия на почту. Android не даёт приложению отправлять письма молча,
 * поэтому в назначенный день приходит уведомление, а по нажатию открывается
 * готовое письмо: адрес, тема, табель картинкой и файл копии уже вложены.
 */
object Backup {
    const val EXTRA_SEND = "send_backup"
    private const val CHANNEL = "backup_v1"

    fun schedule(ctx: Context) {
        val req = PeriodicWorkRequestBuilder<BackupWorker>(3, TimeUnit.HOURS).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("backup_check", ExistingPeriodicWorkPolicy.KEEP, req)
    }

    /** Какой период сейчас пора отправить (или null). */
    fun dueKey(d: ShiftData, today: LocalDate = LocalDate.now(), now: LocalTime = LocalTime.now()): Pair<String, YearMonth>? {
        if (d.backupEmail.isBlank()) return null
        return when (d.backupFreq) {
            "week" -> if (today.dayOfWeek == DayOfWeek.SUNDAY && now.hour >= 17) "w$today" to YearMonth.from(today) else null
            "month" -> if (today.dayOfMonth == 1 && now.hour >= 9) YearMonth.from(today.minusDays(1)).let { "m$it" to it } else null
            else -> null
        }
    }

    fun notify(ctx: Context, ym: YearMonth, lang: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, I18n.t(lang, "email_backup"), NotificationManager.IMPORTANCE_DEFAULT))
        val open = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_SEND, ym.toString())
        }
        val pi = PendingIntent.getActivity(ctx, 5, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_send)
            .setContentTitle(I18n.t(lang, "notif_title"))
            .setContentText(I18n.t(lang, "notif_text") + " · " + monthTitle(ym, lang))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(55, n)
    }

    /** Открыть готовое письмо: табель картинкой + файл резервной копии. */
    fun sendEmail(ctx: Context, d: ShiftData, ym: YearMonth) {
        val lang = d.lang
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        val json = File(dir, "timesheet-vel-backup-${LocalDate.now()}.json").apply { writeText(ShiftStore.exportJson(ctx)) }
        val png = File(dir, "timesheet-$ym.png")
        png.outputStream().use { ShareReport.render(ctx, d, ym, withMoney = true).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uris = arrayListOf<Uri>(
            FileProvider.getUriForFile(ctx, ctx.packageName + ".files", png),
            FileProvider.getUriForFile(ctx, ctx.packageName + ".files", json),
        )
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            if (d.backupEmail.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(d.backupEmail.trim()))
            putExtra(Intent.EXTRA_SUBJECT, "Shift Timesheet.Vel — " + I18n.t(lang, "backup") + " — " + monthTitle(ym, lang))
            putExtra(Intent.EXTRA_TEXT, ShareReport.text(d, ym, withMoney = true))
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            clipData = ClipData.newRawUri("", uris[0]).apply { addItem(ClipData.Item(uris[1])) }
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(intent, I18n.t(lang, "email_backup")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val ctx = applicationContext
        val d = ShiftStore.state(ctx).value
        val (key, ym) = Backup.dueKey(d) ?: return Result.success()
        if (key != d.lastBackupKey) {
            Backup.notify(ctx, ym, d.lang)
            ShiftStore.update(ctx) { it.copy(lastBackupKey = key) }
        }
        return Result.success()
    }
}
