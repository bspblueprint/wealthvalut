package com.wealthvault.app.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.wealthvault.app.domain.sms.BankBalanceSms
import com.wealthvault.app.domain.sms.BankSmsParser
import com.wealthvault.app.domain.sms.DebitSms
import com.wealthvault.app.domain.sms.DebitSmsParser
import java.time.Instant
import java.time.ZoneId
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class FoundBankSms(val sms: BankBalanceSms, val receivedAt: Long)

/**
 * Finds the most recent balance message for each bank account in the inbox (within the SMS window).
 * Runs only on demand; message text is parsed in memory and never stored.
 */
@Singleton
class BankSmsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: com.wealthvault.app.data.prefs.SettingsStore,
) {
    /** Start of the SMS window (Settings › SMS): nothing older is read. */
    private suspend fun windowStart(): Long = com.wealthvault.app.domain.sms.SmsWindow.startMillis(settings.current().smsMonths)


    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun latestPerAccount(maxMessages: Int = 1500): List<FoundBankSms> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val since = windowStart()
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ? AND ${Telephony.Sms.BODY} LIKE ?",
            arrayOf(since.toString(), "%bal%"),
            "${Telephony.Sms.DATE} DESC",
        ) ?: return@withContext emptyList()
        val latest = LinkedHashMap<String, FoundBankSms>()
        cursor.use { c ->
            val addrCol = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyCol = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateCol = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            var scanned = 0
            while (c.moveToNext() && scanned < maxMessages) {
                scanned++
                val body = c.getString(bodyCol) ?: continue
                val parsed = BankSmsParser.parse(body, c.getString(addrCol)) ?: continue
                // newest first, so the first message seen for an account is its latest balance
                latest.putIfAbsent(parsed.key, FoundBankSms(parsed, c.getLong(dateCol)))
            }
        }
        latest.values.toList()
    }

    /** Money-out transactions (UPI, NACH/ECS, card, net-banking) from the last [days] days (within the SMS window), newest first. */
    suspend fun debitsSince(days: Int = 400, maxMessages: Int = 6000): List<DebitSms> = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext emptyList()
        val since = maxOf(System.currentTimeMillis() - days * 24L * 60 * 60 * 1000, windowStart())
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ? AND (${Telephony.Sms.BODY} LIKE ? OR ${Telephony.Sms.BODY} LIKE ? OR ${Telephony.Sms.BODY} LIKE ?)",
            arrayOf(since.toString(), "%Rs%", "%INR%", "%₹%"),
            "${Telephony.Sms.DATE} DESC",
        ) ?: return@withContext emptyList()
        val zone = ZoneId.systemDefault()
        val out = ArrayList<DebitSms>()
        cursor.use { c ->
            val addrCol = c.getColumnIndexOrThrow(Telephony.Sms.ADDRESS)
            val bodyCol = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateCol = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            var scanned = 0
            while (c.moveToNext() && scanned < maxMessages) {
                scanned++
                val body = c.getString(bodyCol) ?: continue
                val date = Instant.ofEpochMilli(c.getLong(dateCol)).atZone(zone).toLocalDate()
                DebitSmsParser.parse(body, c.getString(addrCol), date)?.let { out += it }
            }
        }
        out
    }

}
