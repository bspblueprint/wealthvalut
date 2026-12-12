package com.wealthvault.app.data.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wealthvault.app.MainActivity
import com.wealthvault.app.R
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.Reminder
import com.wealthvault.app.domain.calc.Reminders
import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.widget.WidgetRenderer
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.first
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Schedules the morning check for payments due soon (WorkManager keeps it across reboots). */
object ReminderScheduler {
    private const val DAILY = "payment-reminders-daily"
    private const val NOW = "payment-reminders-now"
    private val AT: LocalTime = LocalTime.of(9, 0)

    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(AT)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val req = PeriodicWorkRequestBuilder<PaymentReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(DAILY, ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    /** Check right away (app opened, or settings changed). Each reminder still goes out only once. */
    fun runNow(context: Context) {
        WorkManager.getInstance(context).enqueueUniqueWork(NOW, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<PaymentReminderWorker>().build())
    }
}

class PaymentReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val deps = EntryPointAccessors.fromApplication(applicationContext, ReminderEntryPoint::class.java)
        runCatching { deps.reminderService().check() }
        // dates like "Tomorrow" on the widgets move on each day too
        runCatching { deps.widgetRenderer().updateAll() }
        return Result.success()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface ReminderEntryPoint {
    fun reminderService(): ReminderService
    fun widgetRenderer(): WidgetRenderer
}

@Singleton
class ReminderService @Inject constructor(
    @ApplicationContext private val context: Context,
    private val summaryProvider: SummaryProvider,
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
) {
    /** Posts a notification for payments due in the chosen number of days; returns how many. */
    suspend fun check(today: LocalDate = LocalDate.now()): Int {
        val st = settings.current()
        if (!st.remindersOn || st.remindDays.isEmpty() || !canNotify()) return 0
        val events = Upcoming.build(summaryProvider.summary.first().upcoming, repo.expensesFlow.first(), repo.expensePaymentsFlow.first(), today, txns = repo.transactionsFlow.first())
        val sent = Reminders.prune(st.remindedKeys, today)
        val due = Reminders.due(events, today, st.remindDays, sent)
        if (due.isEmpty()) { if (sent != st.remindedKeys) settings.setRemindedKeys(sent); return 0 }
        notify(due, hide = st.hideAmounts)
        settings.setRemindedKeys(sent + due.map { it.key })
        return due.size
    }

    fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun notify(due: List<Reminder>, hide: Boolean) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Payment reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Bills, EMIs, recharges and premiums due in the next couple of days"
            },
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val amount: (Double) -> String = { if (hide) "₹ •••" else Money.inr(it) }
        val title = if (due.size == 1) "${due[0].whenText()}: ${due[0].event.title}" else "${due.size} payments due soon"
        val text = if (due.size == 1) due[0].event.amount?.let(amount) ?: due[0].event.subtitle
        else due.joinToString(" · ") { it.event.title }
        // lock screen: no names or amounts
        val public = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (due.size == 1) "A payment is due soon" else "${due.size} payments due soon")
            .setContentText("Open WealthVault to see them")
            .build()
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.InboxStyle().also { s -> due.forEach { r -> s.addLine("${r.whenText()} · ${Reminders.line(r, amount)}") } })
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(public)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }

    companion object {
        const val CHANNEL = "payment_reminders"
        private const val NOTIFICATION_ID = 4201
    }
}
