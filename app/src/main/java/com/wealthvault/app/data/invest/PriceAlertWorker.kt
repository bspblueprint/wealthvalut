package com.wealthvault.app.data.invest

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
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wealthvault.app.MainActivity
import com.wealthvault.app.R
import com.wealthvault.app.domain.invest.PriceAlert
import com.wealthvault.app.domain.invest.PriceAlerts
import com.wealthvault.app.domain.market.MarketHours
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Checks price alerts every 15 minutes (Android's shortest repeat) while any alert is on. */
object PriceAlertScheduler {
    private const val WORK = "invest-price-alerts"

    fun sync(context: Context, anyActive: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!anyActive) { wm.cancelUniqueWork(WORK); return }
        val req = PeriodicWorkRequestBuilder<PriceAlertWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

class PriceAlertWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val checker = EntryPointAccessors.fromApplication(applicationContext, InvestEntryPoint::class.java).alertChecker()
        // prices only move in market hours; outside them there's nothing new to check
        if (MarketHours.isOpen()) runCatching { checker.check() }
        return Result.success()
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface InvestEntryPoint {
    fun alertChecker(): PriceAlertChecker
}

@Singleton
class PriceAlertChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: InvestStore,
    private val market: InvestMarket,
) {
    /** Fetches each alerted symbol once, fires the alerts that were hit, and returns them. */
    suspend fun check(): List<PriceAlert> {
        val active = store.current().alerts.filter { it.active }
        if (active.isEmpty()) { PriceAlertScheduler.sync(context, false); return emptyList() }
        val prices = active.map { it.symbol }.distinct().associateWith { s -> runCatching { market.stock(s, 30_000L).quote.lastPrice }.getOrNull() }
        val now = System.currentTimeMillis()
        val fired = active.mapNotNull { a -> prices[a.symbol]?.takeIf { PriceAlerts.hits(a, it) }?.let { a.copy(triggeredAt = now, triggeredPrice = it) } }
        val updated = store.update { d ->
            var next = d
            prices.forEach { (s, p) -> if (p != null) next = PriceAlerts.recordClose(next, s, LocalDate.now(), p) }
            next.copy(alerts = next.alerts.map { a -> fired.firstOrNull { it.id == a.id } ?: a })
        }
        fired.forEach { notify(it) }
        PriceAlertScheduler.sync(context, updated.alerts.any { it.active })
        return fired
    }

    private fun notify(a: PriceAlert) {
        val allowed = (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!allowed) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Price alerts", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "When a stock on your Invest watchlist reaches a price you set"
            },
        )
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val price = a.triggeredPrice?.let { "₹" + "%,.2f".format(Locale.ENGLISH, it) } ?: ""
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("${a.symbol} is at $price")
            .setContentText("Your alert: ${a.describe()} (NSE, delayed a few minutes)")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_BASE + (a.id % 1000).toInt(), n) }
    }

    private companion object {
        const val CHANNEL = "invest_price_alerts"
        const val NOTIFICATION_BASE = 5300
    }
}
