package com.wealthvault.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.doublePreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.wealthvault.app.domain.model.MarketContext
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "wealthvault_settings")

data class AppSettings(
    val userName: String? = null,
    val onboardingComplete: Boolean = false,
    val biometricLock: Boolean = false,
    val hideAmounts: Boolean = false,
    /** Off by default: widgets sit on the home screen where anyone can see them. */
    val widgetShowAmounts: Boolean = false,
    /** Notification-bar reminders for upcoming payments. */
    val remindersOn: Boolean = true,
    /** Days before the due date to remind: 2 and 1 by default; 0 = on the day. */
    val remindDays: Set<Int> = setOf(1, 2),
    /** Reminders already sent (so each goes out once). */
    val remindedKeys: Set<String> = emptySet(),
    /** Bank-SMS entries you deleted (their fingerprints), so reading older SMS doesn't bring them back. */
    val deletedFingerprints: Set<String> = emptySet(),
    /** We've asked once for notification permission (Android 13+). */
    val notificationsAsked: Boolean = false,
    val lastBackupAt: Long = 0,
    val usdInr: Double = DEFAULT_USD_INR,
    val gold24kPerGram: Double = DEFAULT_GOLD,
    val monthlyExpense: Double = 0.0,
    val ratesUpdatedAt: Long = 0,
    /** Family group: the shared code (same on both phones), members, shares waiting for review, and shares already handled. */
    val familyCode: String = "",
    val familyMembers: List<com.wealthvault.app.domain.family.FamilyMember> = emptyList(),
    val familyPending: List<com.wealthvault.app.domain.family.PendingShare> = emptyList(),
    val familyHandled: Set<String> = emptySet(),
    /** Members' numbers for sending, encrypted on the phone (label → encrypted number). */
    val familyNumbers: Set<String> = emptySet(),
    /** Show US investments in dollars in the Wealth tab. */
    val usdView: Boolean = false,
    /** Fetch USD → INR and the 24K gold rate from the internet when the app opens (every few hours). */
    val autoRates: Boolean = true,
    /** Where the last rates came from, e.g. "USD: ECB reference rate 4 Dec · Gold: NSE EGR 999". */
    val ratesSource: String = "",
    /** Read new SMS each time the app opens. */
    val smsAutoSync: Boolean = true,
    /** Read payments from bank and UPI app notifications (needs notification access). Off until you turn it on. */
    val readNotifications: Boolean = false,
    /** SYSTEM, LIGHT, DARK or BLACK (true-black dark, like Kite). */
    val themeMode: String = "SYSTEM",
    /** NONE, ALPHA, CHANGE, LTP or EXCHANGE. */
    /** Change measured from today's open instead of the previous close. */
    /** Optional MCP server for BSE stock quotes (BSE has no official public one). */
    val bseMcpUrl: String = "",
    /** Gold import duty (%) used to turn the international spot price into the Indian rate. */
    val goldImportDutyPct: Double = 15.0,
    val bseQuoteTool: String = "",
    /** Time of the newest SMS already processed by auto-sync. */
    val lastSmsSyncAt: Long = 0,
    val lastSmsSyncSummary: String = "",
    /** How many months of SMS are read and kept (1–12). Older entries added from SMS are removed. */
    val smsMonths: Int = com.wealthvault.app.domain.sms.SmsWindow.DEFAULT_MONTHS,
    /** Last-4 digits of bank accounts the user deleted, so auto-sync doesn't add them back. */
    val ignoredAccounts: Set<String> = emptySet(),
    /** Last-4 digits of your own accounts: money between them is a transfer, not income or spend. */
    val ownAccounts: Set<String> = emptySet(),
    /** Last-4 digits of metro / transit prepaid cards: spends are Transport, top-ups are transfers. */
    val transitCards: Set<String> = emptySet(),
    /** Target asset allocation for the Wealth tab ("EQUITY=55;DEBT=20;…"); blank = default. */
    val allocationTarget: String = "",
    /** Your own spend / income categories, in the order added. */
    val customCategories: List<com.wealthvault.app.domain.model.Cat> = emptyList(),
    /** Year you were born: sets the starting target allocation (0 = not set). */
    val birthYear: Int = 0,
    /** Home cards in your order ("NEEDS,MONEY,…"); blank = default. */
    val homeCards: String = "",
    /** Home cards you've hidden. */
    val homeHidden: Set<String> = emptySet(),
    /** Home cards you've collapsed. */
    val homeCollapsed: Set<String> = emptySet(),
    /** The one-time setup checklist on Home was dismissed. */
    val setupDismissed: Boolean = false,
    /** OLD or NEW income-tax regime, for the Tax view. */
    val taxRegime: String = "NEW",
    /** Your jeweller's rate vs the market rate, in % (shown on the gold page; never used to value your gold). */
    val goldPremiumPct: Double = 0.0,
) {
    /** Your age this year, if you've set your birth year. */
    fun age(today: java.time.LocalDate = java.time.LocalDate.now()): Int? = birthYear.takeIf { it in 1900..today.year }?.let { today.year - it }

    val market: MarketContext get() = MarketContext(usdInr, gold24kPerGram)

    companion object {
        const val DEFAULT_USD_INR = 88.0
        const val DEFAULT_GOLD = 13_000.0
    }
}

@Singleton
class SettingsStore @Inject constructor(@ApplicationContext private val context: Context) {

    private object Keys {
        val NAME = stringPreferencesKey("user_name")
        val ONBOARDED = booleanPreferencesKey("onboarding_complete")
        val BIOMETRIC = booleanPreferencesKey("biometric_lock")
        val HIDE = booleanPreferencesKey("hide_amounts")
        val WIDGET_AMOUNTS = booleanPreferencesKey("widget_show_amounts")
        val REMINDERS_ON = booleanPreferencesKey("reminders_on")
        val REMIND_DAYS = stringSetPreferencesKey("remind_days")
        val REMINDED = stringSetPreferencesKey("reminded_keys")
        val NOTIF_ASKED = booleanPreferencesKey("notifications_asked")
        val DELETED_FPS = stringSetPreferencesKey("deleted_txn_fingerprints")
        val LAST_BACKUP_AT = longPreferencesKey("last_backup_at")
        val USD_INR = doublePreferencesKey("usd_inr")
        val GOLD = doublePreferencesKey("gold_24k")
        val EXPENSE = doublePreferencesKey("monthly_expense")
        val RATES_AT = longPreferencesKey("rates_updated_at")
        val AUTO_RATES = booleanPreferencesKey("auto_rates")
        val FAMILY_CODE = stringPreferencesKey("family_code")
        val FAMILY_MEMBERS = stringSetPreferencesKey("family_members")
        val FAMILY_PENDING = stringSetPreferencesKey("family_pending")
        val FAMILY_HANDLED = stringSetPreferencesKey("family_handled")
        val FAMILY_NUMBERS = stringSetPreferencesKey("family_numbers")
        val USD_VIEW = booleanPreferencesKey("usd_view")
        val RATES_SOURCE = stringPreferencesKey("rates_source")
        val SMS_AUTO = booleanPreferencesKey("sms_auto_sync")
        val READ_NOTIFS = booleanPreferencesKey("read_notifications")
        val THEME = stringPreferencesKey("theme_mode")
        val BSE_URL = stringPreferencesKey("bse_mcp_url")
        val GOLD_DUTY = doublePreferencesKey("gold_import_duty")
        val GOLD_PREMIUM = doublePreferencesKey("gold_local_premium")
        val BSE_TOOL = stringPreferencesKey("bse_quote_tool")
        val BSE_TOKEN = stringPreferencesKey("bse_mcp_token_enc")
        val SMS_SYNC_AT = longPreferencesKey("sms_last_sync_at")
        val SMS_SYNC_SUMMARY = stringPreferencesKey("sms_last_sync_summary")
        val SMS_MONTHS = intPreferencesKey("sms_months")
        val IGNORED_ACCOUNTS = stringSetPreferencesKey("ignored_accounts")
        val OWN_ACCOUNTS = stringSetPreferencesKey("own_accounts")
        val TRANSIT_CARDS = stringSetPreferencesKey("transit_cards")
        val CUSTOM_CATEGORIES = stringPreferencesKey("custom_categories")
        val ALLOCATION_TARGET = stringPreferencesKey("allocation_target")
        val BIRTH_YEAR = androidx.datastore.preferences.core.intPreferencesKey("birth_year")
        val HOME_CARDS = stringPreferencesKey("home_cards_v2")
        val HOME_HIDDEN = stringSetPreferencesKey("home_hidden")
        val HOME_COLLAPSED = stringSetPreferencesKey("home_collapsed")
        val SETUP_DISMISSED = booleanPreferencesKey("setup_dismissed")
        val TAX_REGIME = stringPreferencesKey("tax_regime")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            userName = p[Keys.NAME],
            onboardingComplete = p[Keys.ONBOARDED] ?: false,
            biometricLock = p[Keys.BIOMETRIC] ?: false,
            hideAmounts = p[Keys.HIDE] ?: false,
            widgetShowAmounts = p[Keys.WIDGET_AMOUNTS] ?: false,
            remindersOn = p[Keys.REMINDERS_ON] ?: true,
            remindDays = p[Keys.REMIND_DAYS]?.mapNotNull { it.toIntOrNull() }?.toSet() ?: setOf(1, 2),
            remindedKeys = p[Keys.REMINDED] ?: emptySet(),
            notificationsAsked = p[Keys.NOTIF_ASKED] ?: false,
            deletedFingerprints = p[Keys.DELETED_FPS] ?: emptySet(),
            lastBackupAt = p[Keys.LAST_BACKUP_AT] ?: 0,
            usdInr = p[Keys.USD_INR] ?: AppSettings.DEFAULT_USD_INR,
            gold24kPerGram = p[Keys.GOLD] ?: AppSettings.DEFAULT_GOLD,
            monthlyExpense = p[Keys.EXPENSE] ?: 0.0,
            ratesUpdatedAt = p[Keys.RATES_AT] ?: 0,
            autoRates = p[Keys.AUTO_RATES] ?: true,
            familyCode = p[Keys.FAMILY_CODE].orEmpty(),
            familyMembers = (p[Keys.FAMILY_MEMBERS] ?: emptySet()).mapNotNull(com.wealthvault.app.domain.family.FamilyMember::decode).sortedBy { it.label },
            familyPending = (p[Keys.FAMILY_PENDING] ?: emptySet()).mapNotNull(com.wealthvault.app.domain.family.PendingShare::decode).sortedBy { it.at },
            familyHandled = p[Keys.FAMILY_HANDLED] ?: emptySet(),
            familyNumbers = p[Keys.FAMILY_NUMBERS] ?: emptySet(),
            usdView = p[Keys.USD_VIEW] ?: false,
            ratesSource = p[Keys.RATES_SOURCE].orEmpty(),
            smsAutoSync = p[Keys.SMS_AUTO] ?: true,
            readNotifications = p[Keys.READ_NOTIFS] ?: false,
            themeMode = p[Keys.THEME] ?: "SYSTEM",
            bseMcpUrl = p[Keys.BSE_URL].orEmpty(),
            goldImportDutyPct = p[Keys.GOLD_DUTY] ?: 15.0,
            goldPremiumPct = p[Keys.GOLD_PREMIUM] ?: 0.0,
            bseQuoteTool = p[Keys.BSE_TOOL].orEmpty(),
            lastSmsSyncAt = p[Keys.SMS_SYNC_AT] ?: 0,
            lastSmsSyncSummary = p[Keys.SMS_SYNC_SUMMARY].orEmpty(),
            smsMonths = com.wealthvault.app.domain.sms.SmsWindow.clamp(p[Keys.SMS_MONTHS] ?: com.wealthvault.app.domain.sms.SmsWindow.DEFAULT_MONTHS),
            ignoredAccounts = p[Keys.IGNORED_ACCOUNTS] ?: emptySet(),
            ownAccounts = p[Keys.OWN_ACCOUNTS] ?: emptySet(),
            transitCards = p[Keys.TRANSIT_CARDS] ?: emptySet(),
            allocationTarget = p[Keys.ALLOCATION_TARGET].orEmpty(),
            birthYear = p[Keys.BIRTH_YEAR] ?: 0,
            homeCards = p[Keys.HOME_CARDS].orEmpty(),
            homeHidden = p[Keys.HOME_HIDDEN] ?: emptySet(),
            homeCollapsed = p[Keys.HOME_COLLAPSED] ?: emptySet(),
            setupDismissed = p[Keys.SETUP_DISMISSED] ?: false,
            taxRegime = p[Keys.TAX_REGIME] ?: "NEW",
            customCategories = p[Keys.CUSTOM_CATEGORIES].orEmpty().split('\n')
                .mapNotNull { com.wealthvault.app.domain.model.Cat.parse(it) }.filter { it.isCustom }.distinctBy { it.key.lowercase() },
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setUserName(name: String?) = context.dataStore.edit {
        val n = name?.trim().orEmpty()
        if (n.isNotEmpty()) it[Keys.NAME] = n else it.remove(Keys.NAME)
    }

    suspend fun setOnboardingComplete(done: Boolean) = context.dataStore.edit { it[Keys.ONBOARDED] = done }
    suspend fun setBiometricLock(on: Boolean) = context.dataStore.edit { it[Keys.BIOMETRIC] = on }
    suspend fun setHideAmounts(on: Boolean) = context.dataStore.edit { it[Keys.HIDE] = on }
    suspend fun setWidgetShowAmounts(on: Boolean) = context.dataStore.edit { it[Keys.WIDGET_AMOUNTS] = on }
    suspend fun setRemindersOn(on: Boolean) = context.dataStore.edit { it[Keys.REMINDERS_ON] = on }
    suspend fun setRemindDays(days: Set<Int>) = context.dataStore.edit { it[Keys.REMIND_DAYS] = days.map { d -> d.toString() }.toSet() }
    suspend fun setRemindedKeys(keys: Set<String>) = context.dataStore.edit { it[Keys.REMINDED] = keys }
    suspend fun markNotificationsAsked() = context.dataStore.edit { it[Keys.NOTIF_ASKED] = true }
    suspend fun addDeletedFingerprint(fp: String) = context.dataStore.edit { it[Keys.DELETED_FPS] = (it[Keys.DELETED_FPS] ?: emptySet()) + fp }
    suspend fun setMonthlyExpense(v: Double) = context.dataStore.edit { it[Keys.EXPENSE] = v }
    suspend fun recordBackup(at: Long) = context.dataStore.edit { it[Keys.LAST_BACKUP_AT] = at }

    suspend fun setFamilyCode(code: String) = context.dataStore.edit { it[Keys.FAMILY_CODE] = code }

    /** Adds or replaces a member (by label); [encryptedNumber] is kept only for sending. */
    suspend fun putFamilyMember(m: com.wealthvault.app.domain.family.FamilyMember, encryptedNumber: String) = context.dataStore.edit { p ->
        p[Keys.FAMILY_MEMBERS] = (p[Keys.FAMILY_MEMBERS] ?: emptySet()).filterNot { it.startsWith(m.label + "|") }.toSet() + m.encode()
        p[Keys.FAMILY_NUMBERS] = (p[Keys.FAMILY_NUMBERS] ?: emptySet()).filterNot { it.startsWith(m.label + "|") }.toSet() + "${m.label}|$encryptedNumber"
    }

    suspend fun removeFamilyMember(label: String) = context.dataStore.edit { p ->
        p[Keys.FAMILY_MEMBERS] = (p[Keys.FAMILY_MEMBERS] ?: emptySet()).filterNot { it.startsWith("$label|") }.toSet()
        p[Keys.FAMILY_NUMBERS] = (p[Keys.FAMILY_NUMBERS] ?: emptySet()).filterNot { it.startsWith("$label|") }.toSet()
    }

    suspend fun addFamilyPending(s: com.wealthvault.app.domain.family.PendingShare) = context.dataStore.edit { p ->
        p[Keys.FAMILY_PENDING] = (p[Keys.FAMILY_PENDING] ?: emptySet()) + s.encode()
    }

    /** Done with a share (added or dismissed): it won't come back when old SMS are read again. */
    suspend fun resolveFamilyPending(s: com.wealthvault.app.domain.family.PendingShare, tag: String?) = context.dataStore.edit { p ->
        p[Keys.FAMILY_PENDING] = (p[Keys.FAMILY_PENDING] ?: emptySet()) - s.encode()
        if (tag != null) p[Keys.FAMILY_HANDLED] = (p[Keys.FAMILY_HANDLED] ?: emptySet()) + tag
    }

    suspend fun setUsdView(on: Boolean) = context.dataStore.edit { it[Keys.USD_VIEW] = on }
    suspend fun setAutoRates(on: Boolean) = context.dataStore.edit { it[Keys.AUTO_RATES] = on }
    suspend fun setRatesSource(s: String) = context.dataStore.edit { it[Keys.RATES_SOURCE] = s }

    /** Live gold only (every few minutes while the app is open); leaves the USD rate's update time alone. */
    suspend fun setGoldRate(gold: Double) = context.dataStore.edit { it[Keys.GOLD] = gold }
    suspend fun setGoldPremium(pct: Double) = context.dataStore.edit { it[Keys.GOLD_PREMIUM] = pct.coerceIn(-10.0, 20.0) }

    suspend fun setRates(usdInr: Double, gold: Double) = context.dataStore.edit {
        it[Keys.USD_INR] = usdInr
        it[Keys.GOLD] = gold
        it[Keys.RATES_AT] = System.currentTimeMillis()
    }

    suspend fun setSmsAutoSync(on: Boolean) = context.dataStore.edit { it[Keys.SMS_AUTO] = on }
    suspend fun setSmsMonths(months: Int) = context.dataStore.edit { it[Keys.SMS_MONTHS] = com.wealthvault.app.domain.sms.SmsWindow.clamp(months) }
    suspend fun setReadNotifications(on: Boolean) = context.dataStore.edit { it[Keys.READ_NOTIFS] = on }
    suspend fun setGoldImportDuty(pct: Double) = context.dataStore.edit { it[Keys.GOLD_DUTY] = pct.coerceIn(0.0, 50.0) }
    /** Blank resets to the default target. */
    suspend fun setAllocationTarget(encoded: String) = context.dataStore.edit {
        if (encoded.isBlank()) it.remove(Keys.ALLOCATION_TARGET) else it[Keys.ALLOCATION_TARGET] = encoded
        Unit
    }

    /** Adds one of your own categories (no-op if the name already exists for that type). */
    suspend fun addCustomCategory(c: com.wealthvault.app.domain.model.Cat) = context.dataStore.edit {
        val list = it[Keys.CUSTOM_CATEGORIES].orEmpty().split('\n').filter { k -> k.isNotBlank() }
        if (c.isCustom && list.none { k -> k.equals(c.key, ignoreCase = true) }) it[Keys.CUSTOM_CATEGORIES] = (list + c.key).joinToString("\n")
        Unit
    }

    /** Removes it from the pickers; transactions already in it keep the name. */
    suspend fun removeCustomCategory(c: com.wealthvault.app.domain.model.Cat) = context.dataStore.edit {
        it[Keys.CUSTOM_CATEGORIES] = it[Keys.CUSTOM_CATEGORIES].orEmpty().split('\n').filter { k -> k.isNotBlank() && !k.equals(c.key, ignoreCase = true) }.joinToString("\n")
        Unit
    }

    suspend fun setBirthYear(y: Int) = context.dataStore.edit { if (y > 0) it[Keys.BIRTH_YEAR] = y else it.remove(Keys.BIRTH_YEAR); Unit }
    suspend fun setHomeLayout(order: List<String>, hidden: Set<String>) = context.dataStore.edit {
        it[Keys.HOME_CARDS] = order.joinToString(",")
        it[Keys.HOME_HIDDEN] = hidden
    }
    suspend fun setHomeCollapsed(collapsed: Set<String>) = context.dataStore.edit { it[Keys.HOME_COLLAPSED] = collapsed }
    suspend fun setSetupDismissed(on: Boolean) = context.dataStore.edit { it[Keys.SETUP_DISMISSED] = on }
    suspend fun setTaxRegime(r: String) = context.dataStore.edit { it[Keys.TAX_REGIME] = r }

    suspend fun setThemeMode(mode: String) = context.dataStore.edit { it[Keys.THEME] = mode }
    suspend fun setBseSource(url: String, tool: String, token: String?) = context.dataStore.edit {
        it[Keys.BSE_URL] = url.trim()
        it[Keys.BSE_TOOL] = tool.trim()
        // null = keep the saved token, blank = remove it
        val enc = token?.trim()?.let { t -> if (t.isEmpty()) "" else com.wealthvault.app.data.kite.KeystoreCipher.encrypt(t) }
        if (enc != null) {
            if (enc.isEmpty()) it.remove(Keys.BSE_TOKEN) else it.set(Keys.BSE_TOKEN, enc)
        }
        Unit
    }
    suspend fun bseMcpToken(): String? = com.wealthvault.app.data.kite.KeystoreCipher.decrypt(context.dataStore.data.first()[Keys.BSE_TOKEN])
    suspend fun hasBseToken(): Boolean = context.dataStore.data.first()[Keys.BSE_TOKEN] != null
    suspend fun recordSmsSync(newestSmsAt: Long, summary: String) = context.dataStore.edit {
        if (newestSmsAt > (it[Keys.SMS_SYNC_AT] ?: 0L)) it[Keys.SMS_SYNC_AT] = newestSmsAt
        if (summary.isNotBlank()) it[Keys.SMS_SYNC_SUMMARY] = summary
    }
    suspend fun ignoreAccount(last4: String) = context.dataStore.edit {
        it[Keys.IGNORED_ACCOUNTS] = (it[Keys.IGNORED_ACCOUNTS] ?: emptySet()) + last4
    }
    suspend fun setOwnAccounts(own: Set<String>, transit: Set<String>) = context.dataStore.edit {
        it[Keys.OWN_ACCOUNTS] = own + transit
        it[Keys.TRANSIT_CARDS] = transit
    }

    suspend fun unignoreAccount(last4: String) = context.dataStore.edit {
        it[Keys.IGNORED_ACCOUNTS] = (it[Keys.IGNORED_ACCOUNTS] ?: emptySet()) - last4
    }

    /** Factory reset of preferences (used by "Erase all data"). */
    suspend fun clearAll() = context.dataStore.edit { it.clear() }
}

