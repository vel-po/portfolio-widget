package com.vel.portfoliowidget.net

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import java.util.Locale

object LocationHelper {
    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    fun last(ctx: Context): Location? {
        if (!hasPermission(ctx)) return null
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return null
        return runCatching {
            lm.getProviders(true).mapNotNull { p ->
                runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            }.maxByOrNull { it.time }
        }.getOrNull()
    }

    /** Свежая точка (Android 11+), пока приложение открыто. */
    fun current(ctx: Context, onResult: (Location?) -> Unit) {
        if (!hasPermission(ctx)) return onResult(null)
        val lm = ctx.getSystemService(LocationManager::class.java) ?: return onResult(null)
        if (Build.VERSION.SDK_INT >= 30) {
            val provider = when {
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
                lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
                else -> return onResult(last(ctx))
            }
            try {
                lm.getCurrentLocation(provider, null, ctx.mainExecutor) { onResult(it ?: last(ctx)) }
            } catch (e: SecurityException) {
                onResult(null)
            }
        } else {
            onResult(last(ctx))
        }
    }

    @Suppress("DEPRECATION")
    fun cityName(ctx: Context, lat: Double, lon: Double): String? = runCatching {
        if (!Geocoder.isPresent()) return null
        val a = Geocoder(ctx, Locale("ru")).getFromLocation(lat, lon, 1)?.firstOrNull() ?: return null
        a.locality ?: a.subAdminArea ?: a.adminArea
    }.getOrNull()
}
