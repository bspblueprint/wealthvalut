package com.wealthvault.app.ui.settings

import com.wealthvault.app.data.sms.SmsAutoSync
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.backup.LocalBackupManager
import com.wealthvault.app.core.crypto.NotABackupException
import com.wealthvault.app.core.crypto.WrongPasswordException
import com.wealthvault.app.data.prefs.AppSettings
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import com.wealthvault.app.domain.model.FormCodec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** A backup action waiting for the user's password. */
sealed interface PendingBackup {
    data class Export(val uri: Uri) : PendingBackup
    data class Import(val uri: Uri) : PendingBackup
}

data class SettingsTransient(
    val busy: String? = null,
    val message: String? = null,
    val pending: PendingBackup? = null,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val store: SettingsStore,
    private val backup: LocalBackupManager,
    private val repo: FinanceRepository,
    private val smsSync: SmsAutoSync,
    private val market: com.wealthvault.app.data.market.MarketData,
    private val reminders: com.wealthvault.app.data.reminder.ReminderService,
    private val statements: com.wealthvault.app.data.statement.StatementImporter,
    private val notifications: com.wealthvault.app.data.notify.NotificationReader,
    private val rates: com.wealthvault.app.data.market.RatesUpdater,
    private val family: com.wealthvault.app.data.family.FamilyGroup,
) : ViewModel() {

    // ---------------------------------------------------------------- family group
    val familyReviews = MutableStateFlow<List<com.wealthvault.app.data.family.ShareReview>>(emptyList())
    /** Member + bills being chosen to send. */
    val shareDraft = MutableStateFlow<Pair<String, List<com.wealthvault.app.domain.family.SharedBill>>?>(null)
    /** Ready to send: number (null = pick in the SMS app) and text; the screen opens the SMS app. */
    val shareOut = MutableStateFlow<Pair<String?, String>?>(null)

    fun loadFamilyReviews() = viewModelScope.launch { familyReviews.value = family.reviews() }
    fun newFamilyCode() = viewModelScope.launch {
        family.setCode(com.wealthvault.app.domain.family.FamilyShare.newCode())
        say("Code created. Enter the same code on the other phone.")
    }
    fun setFamilyCode(code: String) = viewModelScope.launch {
        val c = com.wealthvault.app.domain.family.FamilyShare.normalizeCode(code)
        if (c.length < 6) { say("Use the 8-character code from the other phone"); return@launch }
        family.setCode(c); say("Group code saved")
    }
    fun addFamilyMember(label: String, number: String) = viewModelScope.launch {
        say(if (family.addMember(label, number)) "$label added" else "Enter a 10-digit mobile number")
    }
    fun removeFamilyMember(label: String) = viewModelScope.launch { family.removeMember(label); say("$label removed") }
    fun startShare(label: String) = viewModelScope.launch { shareDraft.value = label to family.myBills() }
    fun cancelShare() { shareDraft.value = null }
    fun sendShare(bills: List<com.wealthvault.app.domain.family.SharedBill>) = viewModelScope.launch {
        val label = shareDraft.value?.first ?: return@launch
        shareDraft.value = null
        val text = family.shareText(bills) ?: run { say("Set the group code first"); return@launch }
        shareOut.value = family.numberOf(label) to text
    }
    fun shareSent() { shareOut.value = null }
    fun pasteShare(text: String, member: String) = viewModelScope.launch {
        if (family.paste(text, member)) { loadFamilyReviews().join(); say("Ready to review") }
        else say("Not a WealthVault share for your group (check the group code on both phones)")
    }
    fun acceptShare(r: com.wealthvault.app.data.family.ShareReview, chosen: Set<Int>) = viewModelScope.launch {
        val n = family.accept(r, chosen); loadFamilyReviews(); say("Added $n bill(s) from ${r.pending.member}")
    }
    fun ignoreShare(r: com.wealthvault.app.data.family.ShareReview) = viewModelScope.launch { family.dismiss(r); loadFamilyReviews() }


    // ---------------------------------------------------------------- "Check an SMS"
    val smsCheck = MutableStateFlow<List<String>?>(null)
    fun checkSms(body: String, sender: String) = viewModelScope.launch {
        smsCheck.value = com.wealthvault.app.domain.sms.SmsExplain.explain(
            body, sender.trim().ifBlank { null }, java.time.LocalDate.now(), repo.expensesFlow.first(),
        )
    }
    fun clearSmsCheck() { smsCheck.value = null }

    // ---------------------------------------------------------------- bank / UPI app notifications
    fun hasNotificationAccess() = notifications.hasAccess()
    fun setReadNotifications(on: Boolean) = viewModelScope.launch { store.setReadNotifications(on) }


    // ---------------------------------------------------------------- bank statement import
    val statement = MutableStateFlow<StatementPreview?>(null)

    fun pickStatement(uri: Uri) = viewModelScope.launch {
        transient.update { it.copy(busy = "Reading statement…") }
        try {
            val s = statements.read(uri)
            val accounts = statements.accounts()
            if (accounts.isEmpty()) { say("Add the bank account first (Wealth › +), then import its statement."); return@launch }
            val pick = accounts.firstOrNull { com.wealthvault.app.domain.calc.OwnAccounts.same(it.extra(com.wealthvault.app.domain.model.X.ACCOUNT_LAST4), s.accountLast4) }
                ?: accounts.singleOrNull()
            statement.value = StatementPreview(s, accounts, pick, pick?.let { statements.plan(s, it) })
            transient.update { it.copy(busy = null) }
        } catch (e: com.wealthvault.app.domain.statement.StatementException) {
            say(e.message ?: "Couldn't read this file")
        } catch (e: Exception) {
            say("Couldn't read this file: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    fun chooseStatementAccount(a: com.wealthvault.app.domain.model.Asset) = viewModelScope.launch {
        val cur = statement.value ?: return@launch
        statement.value = cur.copy(account = a, plan = statements.plan(cur.statement, a))
    }

    fun confirmStatement() = viewModelScope.launch {
        val cur = statement.value ?: return@launch
        val a = cur.account ?: return@launch
        statement.value = null
        transient.update { it.copy(busy = "Importing…") }
        val c = statements.import(cur.statement, a)
        val added = c.txns.size
        say(if (added == 0 && c.assetsBefore.isEmpty()) "Nothing new in this statement" else "Imported $added transaction(s). See “What changed” on Home to undo.")
    }

    fun cancelStatement() { statement.value = null }


    val settings: StateFlow<AppSettings?> = store.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val transient = MutableStateFlow(SettingsTransient())

    private fun say(msg: String) = transient.update { it.copy(message = msg, busy = null) }
    fun messageShown() = transient.update { it.copy(message = null) }

    fun setName(name: String) = viewModelScope.launch { store.setUserName(name); say("Name saved") }
    fun setBiometric(on: Boolean) = viewModelScope.launch { store.setBiometricLock(on) }
    fun setHideAmounts(on: Boolean) = viewModelScope.launch { store.setHideAmounts(on) }
    fun setWidgetShowAmounts(on: Boolean) = viewModelScope.launch { store.setWidgetShowAmounts(on) }
    fun lockError(msg: String) = say(msg)

    fun saveRates(usdInr: Double?, gold: Double?) = viewModelScope.launch {
        val s = settings.value ?: return@launch
        store.setRates(usdInr?.takeIf { it > 0 } ?: s.usdInr, gold?.takeIf { it > 0 } ?: s.gold24kPerGram)
        // your own figures would be overwritten by the next automatic update
        store.setAutoRates(false)
        store.setRatesSource("Entered by you")
        say("Rates saved and automatic updates turned off. All USD and gold holdings revalued")
    }

    fun setAutoRates(on: Boolean) = viewModelScope.launch {
        store.setAutoRates(on)
        if (on) updateRatesNow()
    }

    fun updateRatesNow() = viewModelScope.launch {
        transient.update { it.copy(busy = "Fetching USD and gold rates…") }
        val r = runCatching { rates.update() }
        say(r.getOrNull()?.note?.replaceFirstChar { it.uppercase() } ?: "Couldn't fetch rates: ${r.exceptionOrNull()?.message}")
    }

    val smsSyncing: StateFlow<Boolean> = smsSync.running
    fun hasSmsPermission() = smsSync.hasPermission()
    fun setSmsAutoSync(on: Boolean) = viewModelScope.launch { store.setSmsAutoSync(on) }

    // ---- payment reminders
    fun setRemindersOn(on: Boolean) = viewModelScope.launch { store.setRemindersOn(on) }
    fun toggleRemindDay(day: Int) = viewModelScope.launch {
        val cur = store.current().remindDays
        store.setRemindDays(if (day in cur) cur - day else cur + day)
    }
    fun canNotify(): Boolean = reminders.canNotify()

    /** Runs the check now; already-sent reminders aren't repeated. */
    fun checkRemindersNow() = viewModelScope.launch {
        val st = store.current()
        val n = runCatching { reminders.check() }.getOrDefault(0)
        say(
            when {
                !reminders.canNotify() -> "Notifications are off for WealthVault: allow them first"
                !st.remindersOn -> "Reminders are off"
                n > 0 -> "Sent $n reminder${if (n == 1) "" else "s"}"
                else -> "Nothing new to remind about: each payment is reminded once per day before"
            },
        )
    }

    /** Saves your own accounts and metro cards, then corrects past transactions. */
    /** Accounts & cards page: each tracked bank account / card with its balance check. */
    val accounts: StateFlow<List<AccountRow>> = kotlinx.coroutines.flow.combine(repo.assetsFlow, repo.balancePointsFlow, repo.transactionsFlow) { assets, points, txns ->
        val zone = java.time.ZoneId.systemDefault()
        assets.filter { it.type == com.wealthvault.app.domain.model.AssetType.BANK_ACCOUNT }.sortedBy { it.name.lowercase() }.map { a ->
            val l4 = a.extra(com.wealthvault.app.domain.model.X.ACCOUNT_LAST4)
            AccountRow(a, l4, l4?.let { com.wealthvault.app.domain.calc.Reconcile.check(it, points, txns, zone) })
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun setBirthYear(y: Int) = viewModelScope.launch { store.setBirthYear(y); say(if (y > 0) "Saved" else "Birth year removed") }

    /** Meal / metro card: kept out of the emergency fund and investable assets. */
    fun setRestricted(a: com.wealthvault.app.domain.model.Asset, on: Boolean) = viewModelScope.launch {
        // "0" rather than removing it, so a name like "… prepaid card" can't turn it back on
        repo.save(a.copy(extras = a.extras + (com.wealthvault.app.domain.model.X.RESTRICTED to if (on) "1" else "0")))
    }

    fun setOwn(last4: String, own: Boolean, transit: Boolean) = viewModelScope.launch {
        val s = settings.value ?: return@launch
        val t = if (transit) s.transitCards + last4 else s.transitCards - last4
        val o = if (own || transit) s.ownAccounts + last4 else s.ownAccounts - last4
        store.setOwnAccounts(o, t)
        val n = repo.applyAccountFixes(o, t)
        say("Saved" + if (n > 0) " · corrected $n past transaction(s)" else "")
    }

    /** Records the balance-check gap as one entry of your own, so the account's totals match the bank. */
    fun addAdjustment(c: com.wealthvault.app.domain.calc.BalanceCheck) = viewModelScope.launch {
        val out = c.unexplained < 0
        repo.save(
            com.wealthvault.app.domain.model.Transaction(
                date = com.wealthvault.app.domain.calc.Reconcile.date(c.to, java.time.ZoneId.systemDefault()),
                amount = kotlin.math.abs(c.unexplained),
                direction = if (out) com.wealthvault.app.domain.model.TxnDirection.OUT else com.wealthvault.app.domain.model.TxnDirection.IN,
                category = if (out) com.wealthvault.app.domain.model.TxnCategory.OTHER else com.wealthvault.app.domain.model.TxnCategory.OTHER_INCOME,
                merchant = "Balance adjustment", accountLast4 = c.accountLast4,
                note = "Not seen in SMS (balance check)", createdAt = System.currentTimeMillis(),
            ),
        )
        say("Added. Give it a category in Money if you know what it was.")
    }

    fun setOwnAccounts(ownText: String, transitText: String) = viewModelScope.launch {
        val transit = com.wealthvault.app.domain.calc.OwnAccounts.parse(transitText)
        val own = com.wealthvault.app.domain.calc.OwnAccounts.parse(ownText) + transit
        store.setOwnAccounts(own, transit)
        val n = repo.applyAccountFixes(own, transit)
        say("Saved ${own.size} account(s)" + if (n > 0) " · corrected $n past transaction(s)" else "")
    }
    fun smsDenied() = say("SMS permission not granted. If Allow is greyed out: App info → ⋮ → Allow restricted settings.")
    /** SMS entries older than the SMS window (you can delete them). */
    val olderSms: StateFlow<Int> = kotlinx.coroutines.flow.combine(repo.transactionsFlow, store.settings) { all, s ->
        com.wealthvault.app.ui.money.olderSmsCount(all, s.smsMonths, java.time.LocalDate.now())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun deleteOlderSms() = viewModelScope.launch {
        val n = runCatching { smsSync.deleteOlder() }.getOrElse { say("Couldn't delete: ${it.message}"); return@launch }
        say(if (n == 0) "No older SMS entries" else "Deleted $n older SMS " + if (n == 1) "entry" else "entries")
    }

    /** How many months of SMS to read; a longer window reads the extra months. Nothing is deleted. */
    fun setSmsMonths(months: Int) = viewModelScope.launch {
        transient.update { it.copy(busy = "Reading SMS…") }
        val r = runCatching { smsSync.setWindow(months) }.getOrElse { say("Couldn't change it: ${it.message}"); return@launch }
        say(r.summary)
    }

    fun syncSmsNow() = viewModelScope.launch {
        val r = runCatching { smsSync.run(force = true) }.getOrElse { say("Couldn't read SMS: ${it.message}"); return@launch }
        say(
            when {
                r == null -> "SMS permission is needed"
                r.changed -> r.summary
                else -> "You're up to date — no new bank SMS"
            },
        )
    }

    fun setThemeMode(mode: String) = viewModelScope.launch { store.setThemeMode(mode) }
    val hasBseToken = MutableStateFlow(false)
    init { viewModelScope.launch { hasBseToken.value = store.hasBseToken() } }

    /** token: null = keep the saved one, "" = remove. */
    fun saveBseSource(url: String, tool: String, token: String?, test: Boolean) = viewModelScope.launch {
        val u = url.trim()
        if (u.isNotEmpty() && !u.startsWith("https://")) { say("The BSE server URL must start with https://"); return@launch }
        store.setBseSource(u, tool, token)
        hasBseToken.value = store.hasBseToken()
        if (!test || u.isEmpty()) { say(if (u.isEmpty()) "BSE source removed" else "BSE source saved"); return@launch }
        transient.update { it.copy(busy = "Testing BSE source…") }
        say(runCatching { market.testBseSource() }.getOrElse { "Couldn't use that server: ${it.message}" })
    }

    fun addCustomCategory(name: String, income: Boolean) = viewModelScope.launch {
        val c = com.wealthvault.app.domain.model.Cat.custom(name, income)
        if (c.custom.isNullOrBlank()) return@launch
        if (com.wealthvault.app.domain.model.Cat.choices(income, emptyList()).any { it.label.equals(c.label, true) }) {
            say("“${c.label}” is already a built-in category"); return@launch
        }
        store.addCustomCategory(c)
        say("Added “${c.label}”")
    }

    fun removeCustomCategory(c: com.wealthvault.app.domain.model.Cat) = viewModelScope.launch {
        store.removeCustomCategory(c)
        say("Removed “${c.label}”. Transactions already in it keep the name.")
    }


    fun setGoldImportDuty(pct: Double?) = viewModelScope.launch {
        if (pct == null || pct < 0 || pct > 50) { say("Enter a duty between 0 and 50%"); return@launch }
        store.setGoldImportDuty(pct)
        market.clearGold()
        say("Gold import duty set to ${FormCodec.plain(pct)}%")
    }

    fun saveExpense(v: Double?) = viewModelScope.launch { store.setMonthlyExpense(v ?: 0.0); say("Monthly expenses saved") }

    // ------------------------------------------------------------------ backup file

    fun suggestedFileName() = backup.suggestedFileName()
    fun exportTo(uri: Uri) = transient.update { it.copy(pending = PendingBackup.Export(uri)) }
    fun importFrom(uri: Uri) = transient.update { it.copy(pending = PendingBackup.Import(uri)) }
    fun cancelPending() = transient.update { it.copy(pending = null) }

    fun runPending(password: String) = viewModelScope.launch {
        val p = transient.value.pending ?: return@launch
        transient.update { it.copy(pending = null) }
        when (p) {
            is PendingBackup.Export -> {
                transient.update { it.copy(busy = "Encrypting and saving backup…") }
                backup.export(p.uri, password.toCharArray())
                    .onSuccess { n -> say("Backup saved ($n items). Keep the file and password safe.") }
                    .onFailure { say("Export failed: ${it.message}") }
            }
            is PendingBackup.Import -> {
                transient.update { it.copy(busy = "Restoring backup…") }
                backup.import(p.uri, password.toCharArray())
                    .onSuccess { b -> say("Restored ${b.assets.size} assets, ${b.liabilities.size} liabilities, ${b.goals.size} goals") }
                    .onFailure { e ->
                        say(
                            when (e) {
                                is WrongPasswordException -> "Wrong password, or the file is damaged"
                                is NotABackupException -> "That file isn't a WealthVault backup"
                                else -> "Restore failed: ${e.message}"
                            },
                        )
                    }
            }
        }
    }

    /** Deletes everything on this phone and returns to the welcome screen. */
    fun eraseAll() = viewModelScope.launch {
        transient.update { it.copy(busy = "Erasing…") }
        repo.wipeLocalData()
        store.clearAll()
        transient.update { it.copy(busy = null) }
    }
}

data class AccountRow(val asset: com.wealthvault.app.domain.model.Asset, val last4: String?, val check: com.wealthvault.app.domain.calc.BalanceCheck?)

data class StatementPreview(
    val statement: com.wealthvault.app.domain.statement.Statement,
    val accounts: List<com.wealthvault.app.domain.model.Asset>,
    val account: com.wealthvault.app.domain.model.Asset?,
    val plan: com.wealthvault.app.domain.statement.StatementPlan?,
)
