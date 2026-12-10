package com.vel.portfoliowidget.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.compose.ui.graphics.asImageBitmap
import java.io.File

object ImageUtil {
    private fun file(ctx: Context) = File(ctx.filesDir, "widget_bg.png")

    private fun appFile(ctx: Context) = File(ctx.filesDir, "app_bg.jpg")

    fun saveAppBackground(ctx: Context, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 1200 && bounds.outHeight / (sample * 2) >= 1200) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false
        appFile(ctx).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        true
    }.getOrDefault(false)

    fun loadAppBackground(ctx: Context): androidx.compose.ui.graphics.ImageBitmap? =
        runCatching { BitmapFactory.decodeFile(appFile(ctx).absolutePath)?.asImageBitmap() }.getOrNull()

    fun clearApp(ctx: Context) {
        appFile(ctx).delete()
    }

    fun clear(ctx: Context) {
        file(ctx).delete()
    }

    /** Обрезает картинку под пропорции виджета (примерно 2.2:1), уменьшает и скругляет углы. */
    fun saveWidgetBackground(ctx: Context, uri: Uri): Boolean = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 900) sample *= 2
        val src = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return false

        val targetRatio = 2.2f
        val srcRatio = src.width.toFloat() / src.height
        val crop = if (srcRatio > targetRatio) {
            val w = (src.height * targetRatio).toInt()
            Rect((src.width - w) / 2, 0, (src.width + w) / 2, src.height)
        } else {
            val h = (src.width / targetRatio).toInt()
            Rect(0, (src.height - h) / 2, src.width, (src.height + h) / 2)
        }
        val outW = minOf(880, crop.width())
        val outH = (outW / targetRatio).toInt()
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val radius = outH * 0.16f
        canvas.drawRoundRect(RectF(0f, 0f, outW.toFloat(), outH.toFloat()), radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        paint.isFilterBitmap = true
        canvas.drawBitmap(src, crop, Rect(0, 0, outW, outH), paint)
        file(ctx).outputStream().use { out.compress(Bitmap.CompressFormat.PNG, 100, it) }
        true
    }.getOrDefault(false)
}
