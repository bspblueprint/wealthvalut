package com.wealthvault.app.data.notify

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationManagerCompat
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.calc.OwnAccounts
import com.wealthvault.app.domain.calc.TxnCategorizer
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.model.merchantKey
import com.wealthvault.app.domain.sms.BankBalanceSms
import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.NotificationTwins
import com.wealthvault.app.domain.sms.NotificationTxnParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Payments from bank and UPI app notifications, when you've turned it on. Fills the gaps the bank's SMS
 * leaves (small UPI payments). The notification text is never kept: only amount, direction, a short
 * payee and the account's last digits. If the bank's SMS for the same payment comes too, the SMS wins.
 */
@Singleton
class NotificationReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
) {
    private val lock = Mutex()

    /** Android's notification access is granted to this app. */
    fun hasAccess(): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

    fun componentName() = ComponentName(context, PaymentNotificationService::class.java)

    private fun label(pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, PackageManager.GET_META_DATA)).toString()
    }.getOrNull()

    suspend fun handle(pkg: String, title: String?, text: String, postTime: Long) = lock.withLock {
        val st = settings.current()
        if (!st.readNotifications || pkg == context.packageName) return@withLock
        val appLabel = NotificationTxnParser.UPI_APPS[pkg] ?: label(pkg)
        if (!NotificationTxnParser.allowed(pkg, appLabel)) return@withLock
        val zone = ZoneId.systemDefault()
        val date = Instant.ofEpochMilli(postTime).atZone(zone).toLocalDate()
        val body = listOfNotNull(title, text).joinToString(". ")

        // a bank app's notification may show the balance
        if (pkg !in NotificationTxnParser.UPI_APPS) BankSmsParser.parse(body, appLabel)?.let { b ->
            val acct = repo.assetsFlow.first().firstOrNull {
                it.type == AssetType.BANK_ACCOUNT && BankBalanceSms.sameAccount(it.extra(X.ACCOUNT_LAST4), b.accountLast4)
            }
            if (acct != null && postTime > acct.updatedAt) repo.save(acct.copy(currentValue = b.balance, updatedAt = postTime, extras = acct.extras - X.BALANCE_EST))
        }

        val p = NotificationTxnParser.parse(pkg, appLabel, title, text, date) ?: return@withLock
        val recent = repo.transactionsFlow.first().filter { !it.date.isBefore(date.minusDays(1)) && !it.date.isAfter(date.plusDays(1)) }
        // already here from the bank's SMS (or an earlier copy of this notification)
        if (NotificationTwins.twin(p.direction, p.amount, postTime, recent) != null) return@withLock
        val fp = NotificationTwins.fingerprint(postTime, p.amount, p.direction, pkg)
        if (fp in st.deletedFingerprints) return@withLock
        val own = st.ownAccounts + st.transitCards + repo.assetsFlow.first().mapNotNull { it.extra(X.ACCOUNT_LAST4) }
        val cat = p.merchant?.let { repo.txnRules()[merchantKey(it)] }
            ?: Cat(if (OwnAccounts.isTransfer(p.accountLast4, p.text, own)) TxnCategory.SELF_TRANSFER else TxnCategorizer.categorize(p.direction, p.text, p.merchant))
        repo.importTransactionId(
            Transaction(
                date = date, amount = p.amount, direction = p.direction, category = cat.base, custom = cat.custom,
                merchant = p.merchant.orEmpty().take(40), accountLast4 = p.accountLast4, bank = p.bank ?: appLabel,
                source = NotificationTwins.SOURCE, note = "From ${appLabel ?: "app"} notification", fingerprint = fp, createdAt = System.currentTimeMillis(),
                details = com.wealthvault.app.domain.model.TxnDetails.forSms(body, appLabel, postTime, java.time.ZoneId.systemDefault()),
            ),
        )
    }
}
