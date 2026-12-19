package com.vel.portfoliowidget.data

import android.content.Context
import com.vel.portfoliowidget.widget.WidgetRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.Json

/** Все данные приложения хранятся одним JSON в SharedPreferences. */
object Store {
    private const val PREFS = "portfolio_widget"
    private const val KEY = "data"
    val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Volatile
    private var state: MutableStateFlow<AppData>? = null

    @Synchronized
    private fun ensure(ctx: Context): MutableStateFlow<AppData> {
        state?.let { return it }
        val raw = ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        val data = raw?.let { runCatching { json.decodeFromString(AppData.serializer(), it) }.getOrNull() } ?: AppData()
        return MutableStateFlow(data).also { state = it }
    }

    fun flow(ctx: Context): StateFlow<AppData> = ensure(ctx)

    fun get(ctx: Context): AppData = ensure(ctx).value

    @Synchronized
    fun update(ctx: Context, change: (AppData) -> AppData): AppData {
        val flow = ensure(ctx)
        val prev = flow.value
        val changed = change(prev)
        val next = runCatching { Twr.track(prev, changed) }.getOrElse { changed }
        ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, json.encodeToString(AppData.serializer(), next)).apply()
        flow.value = next
        return next
    }

    /** Изменить данные и сразу перерисовать виджет. */
    fun edit(ctx: Context, change: (AppData) -> AppData) {
        update(ctx, change)
        WidgetRenderer.updateAll(ctx)
    }

    fun editSettings(ctx: Context, change: (Settings) -> Settings) =
        edit(ctx) { it.copy(settings = change(it.settings)) }
}
