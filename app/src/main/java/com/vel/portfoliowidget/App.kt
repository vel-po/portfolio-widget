package com.vel.portfoliowidget

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.vel.portfoliowidget.logic.Engine
import com.vel.portfoliowidget.logic.Notifier
import com.vel.portfoliowidget.logic.Scheduler
import com.vel.portfoliowidget.widget.WidgetRenderer

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannels(this)
        Scheduler.ensure(this)
    }
}

/** Кнопки в уведомлении будильника: «Понял», «Через час», «Завтра». */
class ActionReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val keys = intent.getStringArrayExtra(EXTRA_KEYS)?.toList() ?: emptyList()
        Notifier.cancelAlarm(ctx)
        when (intent.action) {
            ACT_SNOOZE_HOUR -> Engine.snooze(ctx, keys, tomorrow = false)
            ACT_SNOOZE_TOMORROW -> Engine.snooze(ctx, keys, tomorrow = true)
        }
        WidgetRenderer.updateAll(ctx)
    }

    companion object {
        const val EXTRA_KEYS = "keys"
        const val ACT_DISMISS = "com.vel.portfoliowidget.DISMISS"
        const val ACT_SNOOZE_HOUR = "com.vel.portfoliowidget.SNOOZE_HOUR"
        const val ACT_SNOOZE_TOMORROW = "com.vel.portfoliowidget.SNOOZE_TOMORROW"
    }
}
