package com.vel.portfoliowidget

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.vel.portfoliowidget.data.Store
import com.vel.portfoliowidget.logic.Event
import com.vel.portfoliowidget.logic.Notifier
import com.vel.portfoliowidget.logic.Scheduler
import com.vel.portfoliowidget.net.LocationHelper
import com.vel.portfoliowidget.ui.Actions
import com.vel.portfoliowidget.ui.AppRoot
import com.vel.portfoliowidget.ui.ImageUtil
import com.vel.portfoliowidget.widget.WidgetRenderer
import kotlin.concurrent.thread

class MainActivity : ComponentActivity() {
    private val openSymbol = mutableStateOf<String?>(null)

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val locationPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
            updateLocation()
        }

    private val pickAppImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) thread {
            val ok = ImageUtil.saveAppBackground(this, uri)
            runOnUiThread {
                if (ok) Store.editSettings(this) { it.copy(appBgImage = true, appBgStamp = System.currentTimeMillis()) }
                else Toast.makeText(this, "Не удалось открыть картинку", Toast.LENGTH_SHORT).show()
            }
        }
    }

    private val pickImage = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) thread {
            val ok = ImageUtil.saveWidgetBackground(this, uri)
            runOnUiThread {
                if (ok) Store.editSettings(this) { it.copy(widgetBgImage = true) }
                else Toast.makeText(this, "Не удалось открыть картинку", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Notifier.createChannels(this)
        Scheduler.ensure(this)
        handleIntent(intent)

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Store.get(this).settings.liveMode) com.vel.portfoliowidget.logic.LiveService.start(this)

        val actions = Actions(
            requestLocation = ::requestLocation,
            pickImage = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            clearImage = {
                ImageUtil.clear(this)
                Store.editSettings(this) { it.copy(widgetBgImage = false) }
            },
            openFullScreenSettings = ::openFullScreenSettings,
            openBatterySettings = ::openBatterySettings,
            openAppSettings = ::openAppSettings,
            refresh = {
                Scheduler.refreshNow(this)
                Toast.makeText(this, "Обновляю котировки и погоду…", Toast.LENGTH_SHORT).show()
            },
            pickAppImage = { pickAppImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            clearAppImage = {
                ImageUtil.clearApp(this)
                Store.editSettings(this) { it.copy(appBgImage = false) }
            },
            testAlarm = {
                Notifier.alarm(
                    this,
                    listOf(Event("test", 2, "🔔 Тест будильника", "Так будет звучать сигнал об идеальной цене.")),
                    withSound = true,
                )
            },
        )

        setContent {
            AppRoot(openSymbol = openSymbol.value, onSymbolShown = { openSymbol.value = null }, actions = actions)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        updateLocation()
        WidgetRenderer.updateAll(this)
    }

    private fun handleIntent(intent: Intent?) {
        val s = intent?.getStringExtra(EXTRA_SYMBOL)
        if (!s.isNullOrBlank()) openSymbol.value = s
    }

    private fun requestLocation() {
        locationPermission.launch(
            arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
        )
    }

    /** Пока приложение открыто, запоминаем точку: фоновая проверка возьмёт её для погоды. */
    private fun updateLocation() {
        if (!Store.get(this).settings.useGps || !LocationHelper.hasPermission(this)) return
        LocationHelper.current(this) { loc ->
            if (loc == null) return@current
            thread {
                val city = LocationHelper.cityName(this, loc.latitude, loc.longitude)
                Store.update(this) {
                    it.copy(gpsLat = loc.latitude, gpsLon = loc.longitude, gpsCity = city ?: it.gpsCity)
                }
                if (Store.get(this).weather == null) Scheduler.refreshNow(this)
            }
        }
    }

    private fun openFullScreenSettings() {
        if (Build.VERSION.SDK_INT >= 34) {
            runCatching {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            }.onFailure { openAppSettings() }
        } else {
            Toast.makeText(this, "На этой версии Android разрешение уже есть", Toast.LENGTH_SHORT).show()
        }
    }

    @Suppress("BatteryLife")
    private fun openBatterySettings() {
        runCatching {
            startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")))
        }.onFailure { openAppSettings() }
    }

    private fun openAppSettings() {
        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    companion object {
        const val EXTRA_SYMBOL = "symbol"
    }
}
