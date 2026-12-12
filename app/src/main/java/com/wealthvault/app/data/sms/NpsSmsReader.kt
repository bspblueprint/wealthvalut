package com.wealthvault.app.data.sms

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Telephony
import androidx.core.content.ContextCompat
import com.wealthvault.app.domain.sms.NpsSms
import com.wealthvault.app.domain.sms.NpsSmsParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

data class FoundNpsSms(val sms: NpsSms, val receivedAt: Long?)

/**
 * Finds the latest NPS balance SMS (reply to the 9212993399 missed call) in the inbox.
 * Runs only when the user taps the button; message text is never stored.
 */
@Singleton
class NpsSmsReader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val settings: com.wealthvault.app.data.prefs.SettingsStore,
) {
    /** Start of the SMS window (Settings › SMS): nothing older is read. */
    private suspend fun windowStart(): Long = com.wealthvault.app.domain.sms.SmsWindow.startMillis(settings.current().smsMonths)


    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    suspend fun latest(): FoundNpsSms? = withContext(Dispatchers.IO) {
        if (!hasPermission()) return@withContext null
        val cursor = context.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI,
            arrayOf(Telephony.Sms.BODY, Telephony.Sms.DATE),
            "${Telephony.Sms.DATE} > ? AND ${Telephony.Sms.BODY} LIKE ?",
            arrayOf(windowStart().toString(), "%PRAN%"),
            "${Telephony.Sms.DATE} DESC",
        ) ?: return@withContext null
        cursor.use { c ->
            val bodyCol = c.getColumnIndexOrThrow(Telephony.Sms.BODY)
            val dateCol = c.getColumnIndexOrThrow(Telephony.Sms.DATE)
            var scanned = 0
            while (c.moveToNext() && scanned < 200) {
                scanned++
                val parsed = NpsSmsParser.parse(c.getString(bodyCol) ?: continue) ?: continue
                return@withContext FoundNpsSms(parsed, c.getLong(dateCol))
            }
        }
        null
    }
}
