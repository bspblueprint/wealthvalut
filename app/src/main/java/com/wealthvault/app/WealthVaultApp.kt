package com.wealthvault.app

import android.app.Application
import com.wealthvault.app.widget.WidgetRenderer
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltAndroidApp
class WealthVaultApp : Application() {

    @Inject lateinit var widgets: WidgetRenderer
    @Inject lateinit var friendLoans: com.wealthvault.app.data.loans.FriendLoanSync

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Home-screen widgets follow every change made in the app.
        appScope.launch { runCatching { widgets.observe() } }
        // and redraw them when the date changes
        runCatching { com.wealthvault.app.widget.MidnightRefresh.schedule(this) }
        // "Borrowed from friends" / "Repaid to friends" entries keep their interest-free loans up to date
        appScope.launch { runCatching { friendLoans.observe() } }
        // morning check for payments due in the next couple of days (and once now, when the app starts)
        runCatching {
            com.wealthvault.app.data.reminder.ReminderScheduler.schedule(this)
            com.wealthvault.app.data.reminder.ReminderScheduler.runNow(this)
        }
    }
}
