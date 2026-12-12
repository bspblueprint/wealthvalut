package com.wealthvault.app.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.wealthvault.app.domain.sms.EpfoSms
import com.wealthvault.app.domain.sms.EpfoSmsParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class FoundEpfoSms(val sms: EpfoSms, val receivedAt: Long?)

/**
 * Finds the latest EPFO balance SMS in the inbox. Runs only when the user taps the button;
 * the query is limited to messages mentioning a balance, and message text is never stored.
 */
@Singleton
class EpfoSmsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: com.wealthvault.app.data.prefs.SettingsStore,
) {
    /** Start of the SMS window (Settings › SMS): nothing older is read. */
    private suspend fun windowStart(): Long = com.wealthvault.app.domain.sms.SmsWindow.startMillis(settings.current().smsMonths)


    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun latest(): FoundEpfoSms? = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext null
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ? AND (${Telephony.Sms.BODY} LIKE ? OR ${Telephony.Sms.BODY} LIKE ? OR ${Telephony.Sms.BODY} LIKE ?)",
            arrayOf(windowStart().toString(), "%BALANCE%EPFO%", "%UAN%BALANCE%", "%EPF%BAL%"),
            "${Telephony.Sms.DATE} DESC",
        ) ?: return@withContext null
        cursor.use { c ->
            val bodyCol = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateCol = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            var scanned = 0
            while (c.moveToNext() && scanned < 200) {
                scanned++
                val parsed = EpfoSmsParser.parse(c.getString(bodyCol) ?: continue) ?: continue
                return@withContext FoundEpfoSms(parsed, c.getLong(dateCol))
            }
        }
        null
    }
}
