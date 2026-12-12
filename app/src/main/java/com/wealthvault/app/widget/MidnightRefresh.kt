package com.wealthvault.app.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Redraws the widgets just after midnight, so "Tomorrow" becomes "Today" (and due dates, this month's
 * spending and the 30-day total move on) when the date changes, not at the next hourly update.
 * One alarm a day, no special permission: Android may hold it a few minutes while the phone sleeps.
 * Rescheduled each time it fires, whenever the app or a widget updates, and when the clock or time zone changes.
 */
object MidnightRefresh {
    private const val ACTION = "com.wealthvault.app.action.MIDNIGHT_WIDGETS"

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val at = LocalDate.now().plusDays(1).atTime(0, 1).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(
            context, 7, Intent(context, MidnightReceiver::class.java).setAction(ACTION),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) }
    }
}

/** The midnight alarm, and the system's "time set" / "time zone changed". */
class MidnightReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            try {
                EntryPointAccessors.fromApplication(app, WidgetEntryPoint::class.java).widgetRenderer().updateAll()
            } catch (_: Exception) {
            } finally {
                MidnightRefresh.schedule(app)
                pending.finish()
            }
        }
    }
}
