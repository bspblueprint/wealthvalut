package com.wealthvault.app.ui.money

import android.Manifest
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material3.Tab
import androidx.compose.material.icons.filled.Category
import androidx.compose.material3.Surface
import androidx.compose.material3.TabRow
import com.wealthvault.app.domain.calc.Insights
import com.wealthvault.app.domain.calc.Period
import com.wealthvault.app.domain.calc.Periods
import com.wealthvault.app.domain.calc.Totals
import com.wealthvault.app.domain.calc.TxnFilters
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import kotlinx.coroutines.flow.update
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.sms.SmsAutoSync
import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.calc.MonthFlow
import com.wealthvault.app.domain.model.Transaction
import com.wealthvault.app.domain.model.TxnCategory
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.domain.model.TxnDirection
import com.wealthvault.app.domain.model.TxnKind
import com.wealthvault.app.domain.model.categoryLabel
import com.wealthvault.app.domain.model.CatSection
import com.wealthvault.app.domain.model.isPayback
import com.wealthvault.app.domain.model.isRefund
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.DateField
import com.wealthvault.app.ui.components.DonutChart
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.Slice
import com.wealthvault.app.ui.components.masked
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

// ---------------------------------------------------------------------------- view model

/** Transactions tab: which kind of money movement to list. */
enum class TxnType(val label: String) {
    EXPENSE("Expense"), INCOME("Income"), TRANSFER("Transfer"), ALL("All");

    fun matches(t: Transaction): Boolean = when (this) {
        EXPENSE -> t.kind == TxnKind.SPEND || t.kind == TxnKind.REFUND
        // paybacks and refunds are listed with income (they're money in) but count only against spending
        INCOME -> t.kind == TxnKind.INCOME || t.isPayback || t.isRefund
        TRANSFER -> t.kind == TxnKind.TRANSFER || t.kind == TxnKind.INVEST || t.kind == TxnKind.DEBT
        ALL -> true
    }

    /** The headline number for this type. */
    fun total(x: Totals): Double = when (this) {
        EXPENSE -> x.spend
        INCOME -> x.income
        TRANSFER -> x.transferred + x.invested
        ALL -> x.income - x.spend - x.invested
    }

    fun sign(v: Double): String = when (this) {
        EXPENSE -> "−"
        INCOME -> "+"
        TRANSFER -> ""
        ALL -> if (v >= 0) "+" else "−"
    }
}

data class DayGroup(val date: LocalDate, val txns: List<Transaction>)
data class MonthGroup(val month: YearMonth, val total: Double, val days: List<DayGroup>, val count: Int)

/** What you're looking at: shared by both tabs. */
data class MoneyView(
    val tab: Int = 0,
    val type: TxnType = TxnType.EXPENSE,
    val period: Period = Periods.lastMonths(12, LocalDate.now()),
    val accounts: Set<String>? = null,
    val categories: Set<String>? = null,
    /** Months opened on the Transactions tab; null = just the newest. */
    val open: Set<YearMonth>? = null,
    val fy: Boolean = false,
    val quarterYear: Int = LocalDate.now().year,
) {
    val filters: TxnFilters get() = TxnFilters(accounts, categories)
}

data class MoneyUi(
    val loaded: Boolean = false,
    val view: MoneyView = MoneyView(),
    val presets: List<Period> = emptyList(),
    // transactions tab
    val groups: List<MonthGroup> = emptyList(),
    val total: Double = 0.0,
    val perMonth: Double = 0.0,
    val entries: Int = 0,
    val topCats: List<Pair<Cat, Double>> = emptyList(),
    val daysSinceLast: Long? = null,
    // insights tab
    val totals: Totals? = null,
    val trend: List<MonthFlow> = emptyList(),
    val years: List<Pair<Period, Totals>> = emptyList(),
    val quarters: List<Pair<Period, Totals>> = emptyList(),
    // filters
    val accountOptions: List<FilterOption> = emptyList(),
    val categoryOptions: List<FilterOption> = emptyList(),
    val hideAmounts: Boolean = false,
    val customs: List<Cat> = emptyList(),
    val hasAny: Boolean = false,
    val lastSyncSummary: String = "",
    /** How many months of SMS are read and shown. */
    val smsMonths: Int = com.wealthvault.app.domain.sms.SmsWindow.DEFAULT_MONTHS,
    /** Entries added from SMS that are older than [smsMonths] (you can delete them). */
    val olderSms: Int = 0,
    /** Uncategorised ("Other") entries in the last 90 days. */
    val toReview: Int = 0,
    val reviewing: Boolean = false,
    val compare: com.wealthvault.app.domain.calc.PeriodCompare? = null,
    /** The 5 biggest single spends in the period (Insights tab only). */
    val biggest: List<Transaction> = emptyList(),
    /** Everything since the first transaction (Insights tab only). */
    val lifetime: Pair<Period, Totals>? = null,
)

@HiltViewModel
class MoneyViewModel @Inject constructor(
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
    private val autoSync: SmsAutoSync,
) : ViewModel() {

    private val view = MutableStateFlow(MoneyView())
    val message = MutableStateFlow<String?>(null)
    val syncing: StateFlow<Boolean> = autoSync.running

    val ui: StateFlow<MoneyUi> = combine(repo.transactionsFlow, repo.assetsFlow, view, settings.settings) { all, assets, v, s ->
        val today = LocalDate.now()
        val p = v.period
        val inPeriod = all.filter { it.date in p && v.filters.matches(it) }

        // ---- transactions tab
        val shown = inPeriod.filter { v.type.matches(it) }
        val agg = Insights.aggregate(shown, p.months(today))
        val top = when (v.type) {
            TxnType.EXPENSE, TxnType.ALL -> agg.byCategory
            TxnType.INCOME -> agg.incomeByCategory
            TxnType.TRANSFER -> shown.filter { it.direction == TxnDirection.OUT }.groupBy { it.cat }
                .map { (c, l) -> c to l.sumOf { it.amount } }.sortedByDescending { it.second }
        }
        val groups = shown.groupBy { YearMonth.from(it.date) }.toSortedMap(compareByDescending { it }).map { (ym, l) ->
            MonthGroup(
                ym, v.type.total(Insights.aggregate(l, 1)),
                l.groupBy { it.date }.toSortedMap(compareByDescending<LocalDate> { it }).map { (d, x) -> DayGroup(d, x) }, l.size,
            )
        }

        // ---- insights tab
        val filtered = all.filter { v.filters.matches(it) }
        val endMonth = YearMonth.from(minOf(p.to, today))
        val trendMonths = p.months(today).coerceIn(1, 12)

        // ---- filter choices
        val names = assets.filter { it.type == AssetType.BANK_ACCOUNT }
            .mapNotNull { a -> a.extra(X.ACCOUNT_LAST4)?.let { it to a.name } }.toMap()
        val accounts = all.map { it.accountLast4 to it.bank }.distinctBy { it.first }.map { (l4, bank) ->
            if (l4 == null) FilterOption(TxnFilters.NO_ACCOUNT, "Cash / added by you")
            else FilterOption(l4, names[l4] ?: names.entries.firstOrNull { it.key.endsWith(l4) || l4.endsWith(it.key) }?.value ?: "${bank?.substringBefore(' ') ?: "A/c"} ••$l4")
        }.sortedBy { it.label }
        val cats = all.map { it.cat }.distinct().sortedBy { it.label }.map { FilterOption(it.key, it.label) }

        MoneyUi(
            loaded = true, view = v, presets = Periods.presets(today) + listOfNotNull(Insights.allTime(all, today)),
            groups = groups, total = v.type.total(agg), perMonth = v.type.total(agg) / agg.months, entries = shown.size, topCats = top,
            daysSinceLast = Insights.daysSinceLast(all.filter { v.filters.matches(it) }, kindsOf(v.type), today),
            totals = Insights.totals(all, p, v.filters, today),
            trend = CashFlow.trend(filtered, endMonth, trendMonths),
            years = Insights.years(filtered, v.fy, TxnFilters(), today),
            quarters = Insights.quarters(filtered, v.quarterYear, v.fy, TxnFilters(), today),
            accountOptions = accounts, categoryOptions = cats,
            hideAmounts = s.hideAmounts, customs = s.customCategories, hasAny = all.isNotEmpty(), lastSyncSummary = s.lastSmsSyncSummary, smsMonths = s.smsMonths,
            olderSms = olderSmsCount(all, s.smsMonths, today),
            toReview = com.wealthvault.app.domain.calc.Review.pending(all, today).size,
            reviewing = v.categories == com.wealthvault.app.domain.calc.Review.KEYS,
            compare = if (v.tab == 1) com.wealthvault.app.domain.calc.Compare.of(all, p, v.filters, today) else null,
            lifetime = if (v.tab == 1) Insights.lifetime(all, v.filters, today) else null,
            biggest = if (v.tab == 1) Insights.biggest(all, p, v.filters) else emptyList(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MoneyUi())

    private fun kindsOf(t: TxnType) = when (t) {
        TxnType.EXPENSE -> setOf(TxnKind.SPEND)
        TxnType.INCOME -> setOf(TxnKind.INCOME)
        TxnType.TRANSFER -> setOf(TxnKind.TRANSFER, TxnKind.INVEST, TxnKind.DEBT)
        TxnType.ALL -> TxnKind.entries.toSet()
    }

    fun hasPermission() = autoSync.hasPermission()
    fun setTab(i: Int) = view.update { it.copy(tab = i) }
    fun setType(t: TxnType) = view.update { it.copy(type = t, open = null) }
    fun setPeriod(p: Period) = view.update { it.copy(period = p, open = null) }
    fun setAccounts(a: Set<String>?) = view.update { it.copy(accounts = a, open = null) }
    fun setCategories(c: Set<String>?) = view.update { it.copy(categories = c, open = null) }
    fun toggleMonth(ym: YearMonth, newest: YearMonth?) = view.update { v ->
        val cur = v.open ?: setOfNotNull(newest)
        v.copy(open = if (ym in cur) cur - ym else cur + ym)
    }
    fun setYearMode(fy: Boolean) = view.update {
        val today = LocalDate.now()
        it.copy(fy = fy, quarterYear = if (fy) Periods.fyStart(today) else today.year)
    }
    fun stepQuarterYear(d: Int) = view.update { it.copy(quarterYear = it.quarterYear + d) }
    fun pickYear(p: Period) = view.update { it.copy(period = p, quarterYear = if (it.fy) Periods.fyStart(p.from) else p.from.year) }

    /** Show the uncategorised entries of the last 3 months, newest first, to give them a category. */
    fun review() = view.update {
        it.copy(tab = 0, type = TxnType.ALL, categories = com.wealthvault.app.domain.calc.Review.KEYS, period = Periods.lastMonths(3, LocalDate.now()), open = null)
    }

    /** From Insights: list the transactions behind a spending category in this period. */
    fun openCategory(c: Cat) = view.update { it.copy(tab = 0, type = TxnType.EXPENSE, categories = setOf(c.key), open = null) }

    /** From Insights: the income entries of a category in this period. */
    fun openIncomeCategory(c: Cat) = view.update { it.copy(tab = 0, type = TxnType.INCOME, categories = setOf(c.key), open = null) }

    /** From Lifetime totals: every spending entry of a category, all time. */
    fun openLifetimeCategory(c: Cat, allTime: Period) =
        view.update { it.copy(tab = 0, type = TxnType.EXPENSE, categories = setOf(c.key), period = allTime, open = null) }

    /** Transactions tab chip: show only this category (tap again to clear). */
    fun toggleCategory(c: Cat) = view.update { v ->
        v.copy(categories = if (v.categories == setOf(c.key)) null else setOf(c.key), open = null)
    }

    fun messageShown() { message.value = null }
    fun permissionDenied() { message.value = "Without SMS access, add transactions with the + button" }

    fun syncNow() = viewModelScope.launch {
        val r = runCatching { autoSync.run(force = true) }.getOrElse { message.value = "Couldn't read SMS: ${it.message}"; return@launch }
        message.value = when {
            r == null -> "SMS permission is needed to sync"
            r.changed -> r.summary
            else -> "You're up to date — no new bank SMS"
        }
    }

    /** How many months of SMS to read. Nothing is deleted. */
    fun setSmsMonths(months: Int) = viewModelScope.launch {
        val r = runCatching { autoSync.setWindow(months) }.getOrElse { message.value = "Couldn't change it: ${it.message}"; return@launch }
        message.value = r.summary
    }

    /** Deletes the SMS entries older than the SMS window, when you choose to. */
    fun deleteOlderSms() = viewModelScope.launch {
        val n = runCatching { autoSync.deleteOlder() }.getOrElse { message.value = "Couldn't delete: ${it.message}"; return@launch }
        message.value = if (n == 0) "No older SMS entries" else "Deleted $n older SMS " + if (n == 1) "entry" else "entries"
    }

    fun recategorize(t: Transaction, c: Cat, applyToPayee: Boolean) = viewModelScope.launch {
        if (c == Cat(TxnCategory.SELF_TRANSFER)) {
            // also the matching entry on your other account, and remember both accounts as yours
            val other = repo.markOwnTransfer(t)
            val moved = if (applyToPayee) repo.recategorize(t.withCat(c), c, true) else 0
            val mine = setOfNotNull(t.accountLast4, other?.accountLast4)
            val s = settings.current()
            if (!s.ownAccounts.containsAll(mine)) settings.setOwnAccounts(s.ownAccounts - s.transitCards + mine, s.transitCards)
            message.value = when {
                other != null -> "Marked as own transfer, with the matching ${Money.inr(other.amount)} on " +
                    (other.accountLast4?.let { "••$it" } ?: "your other account")
                moved > 0 -> "Marked ${moved + 1} transactions as own transfer"
                else -> "Marked as own transfer"
            }
            return@launch
        }
        val moved = repo.recategorize(t, c, applyToPayee)
        message.value = if (moved > 0) "Moved ${moved + 1} transactions to ${c.label}" else "Saved"
    }

    fun saveManual(existing: Transaction?, date: LocalDate, amount: Double, direction: TxnDirection, c: Cat, merchant: String, note: String) =
        viewModelScope.launch {
            val base = existing ?: Transaction(date = date, amount = amount, direction = direction, category = c.base, createdAt = System.currentTimeMillis())
            repo.save(base.withCat(c).copy(date = date, amount = amount, direction = direction, merchant = merchant.trim().take(40), note = note.trim().take(80)))
        }

    /** Creates one of your own categories and returns it, ready to select. */
    fun addCustomCategory(name: String, income: Boolean): Cat? {
        val c = Cat.custom(name, income).takeIf { it.custom!!.isNotBlank() } ?: return null
        val clash = Cat.choices(income, emptyList()).any { it.label.equals(c.label, ignoreCase = true) }
        if (clash) { message.value = "“${c.label}” is already a built-in category"; return null }
        viewModelScope.launch { settings.addCustomCategory(c); message.value = "Added “${c.label}”" }
        return c
    }

    fun delete(t: Transaction) = viewModelScope.launch {
        repo.deleteTransaction(t.id)
        // remember it, so re-reading older SMS doesn't bring it back
        t.fingerprint?.let { settings.addDeletedFingerprint(it) }
        message.value = if (t.source == Transaction.SOURCE_MANUAL) "Deleted" else "Deleted. It won't be re-imported."
    }
}

// ---------------------------------------------------------------------------- screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoneyScreen(vm: MoneyViewModel = hiltViewModel(), onOpenBills: () -> Unit = {}, topCard: @Composable () -> Unit = {}) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val syncing by vm.syncing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var editing by remember { mutableStateOf<Transaction?>(null) }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.messageShown() } }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.syncNow() else vm.permissionDenied()
    }
    val sync: () -> Unit = { if (vm.hasPermission()) vm.syncNow() else permission.launch(Manifest.permission.READ_SMS) }
    val v = ui.view

    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = true,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                AppTopBar("Money") {
                    IconButton(onClick = sync, enabled = !syncing) {
                        if (syncing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Sync, "Read new bank SMS")
                    }
                }
            },
            floatingActionButton = {
                FloatingActionButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, "Add transaction") }
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "tabs") {
                    MoneyTabs(if (v.tab == 0) 0 else 2) { i -> if (i == 1) onOpenBills() else vm.setTab(if (i == 0) 0 else 1) }
                }
                if (!vm.hasPermission()) item(key = "perm") { PermissionCard(onAllow = sync) }
                if (v.tab == 0) item(key = "invest-surplus") { topCard() }
                if (v.tab == 0) transactionsTab(ui, vm) { editing = it } else insightsTab(ui, vm) { editing = it }
            }
        }

        editing?.let { t ->
            if (t.source == Transaction.SOURCE_MANUAL) {
                ManualTxnDialog(t, ui.customs, vm::addCustomCategory, onDismiss = { editing = null },
                    onSave = { d, a, dir, c, m, n -> vm.saveManual(t, d, a, dir, c, m, n); editing = null },
                    onDelete = { vm.delete(t); editing = null })
            } else {
                CategoryDialog(t, ui.customs, vm::addCustomCategory, onDismiss = { editing = null }, onSave = { c, all -> vm.recategorize(t, c, all); editing = null },
                    onDelete = { vm.delete(t); editing = null })
            }
        }
        if (adding) {
            ManualTxnDialog(null, ui.customs, vm::addCustomCategory, onDismiss = { adding = false },
                onSave = { d, a, dir, c, m, n -> vm.saveManual(null, d, a, dir, c, m, n); adding = false }, onDelete = {})
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
private fun LazyListScope.transactionsTab(ui: MoneyUi, vm: MoneyViewModel, onOpen: (Transaction) -> Unit) {
    val v = ui.view
    item(key = "type") {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            TxnType.entries.forEachIndexed { i, t ->
                SegmentedButton(
                    selected = v.type == t, onClick = { vm.setType(t) },
                    shape = SegmentedButtonDefaults.itemShape(i, TxnType.entries.size),
                ) { Text(t.label, maxLines = 1) }
            }
        }
    }
    item(key = "filters") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MultiSelectMenu(Icons.Filled.AccountBalanceWallet, "All accounts", ui.accountOptions, v.accounts, vm::setAccounts, Modifier.weight(1f))
            PeriodMenu(v.period, ui.presets, vm::setPeriod, Modifier.weight(1f))
        }
    }
    item(key = "smswindow") {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            com.wealthvault.app.ui.sync.SmsWindowButton(ui.smsMonths, ui.olderSms, onPick = vm::setSmsMonths, onDeleteOlder = vm::deleteOlderSms)
        }
    }
    if (ui.toReview > 0 && !ui.reviewing) {
        item(key = "review") { ReviewBanner(ui.toReview, vm::review) }
    }
    if (v.categories != null) {
        item(key = "catfilter") {
            val names = ui.categoryOptions.filter { it.key in v.categories }.joinToString { it.label }
            FilterChip(selected = true, onClick = { vm.setCategories(null) }, label = { Text("$names  ✕") })
        }
    }
    ui.daysSinceLast?.takeIf { it > 30 }?.let { d ->
        item(key = "stale") {
            Text("No ${v.type.label.lowercase()} entries in ${d}d", style = MaterialTheme.typography.bodyMedium, color = Brand.Gold)
        }
    }
    item(key = "totals") {
        val color = when (v.type) {
            // neutral; red only when spending is above income for the period
            TxnType.EXPENSE -> if ((ui.totals?.let { it.spend > it.income && it.income > 0 }) == true) Brand.Loss else MaterialTheme.colorScheme.onSurface
            TxnType.INCOME -> Brand.Gain
            TxnType.TRANSFER -> MaterialTheme.colorScheme.onSurface
            TxnType.ALL -> if (ui.total >= 0) Brand.Gain else Brand.Loss
        }
        TotalsRow(ui.total, ui.perMonth, color, v.type.sign(ui.total), v.period.label)
    }
    if (ui.topCats.isNotEmpty()) item(key = "chips") { CategoryChips(ui.topCats.take(10), v.categories, vm::toggleCategory) }
    if (ui.groups.isEmpty()) {
        item(key = "empty") {
            EmptyState(
                Icons.Filled.Sms,
                if (ui.hasAny) "Nothing here" else "No transactions yet",
                if (ui.hasAny) "No ${v.type.label.lowercase()} entries match this period and filter."
                else "Bank and card SMS are read each time you open the app. Spends, salary and refunds appear here automatically. You can also add cash spends with +.",
            )
        }
    }
    val newest = ui.groups.firstOrNull()?.month
    val open = v.open ?: setOfNotNull(newest)
    ui.groups.forEach { g ->
        item(key = "m-${g.month}") {
            MonthHeader(g.month, g.total, v.type.sign(g.total), g.month in open) { vm.toggleMonth(g.month, newest) }
        }
        if (g.month in open) {
            g.days.forEach { day -> item(key = "d-${day.date}") { DayCard(day, onOpen) } }
        }
    }
}

private fun LazyListScope.insightsTab(ui: MoneyUi, vm: MoneyViewModel, onOpen: (Transaction) -> Unit) {
    val v = ui.view
    item(key = "i-filters") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PeriodMenu(v.period, ui.presets, vm::setPeriod, Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MultiSelectMenu(Icons.Filled.AccountBalanceWallet, "Accounts", ui.accountOptions, v.accounts, vm::setAccounts, Modifier.weight(1f))
                MultiSelectMenu(Icons.Filled.FilterList, "Categories", ui.categoryOptions, v.categories, vm::setCategories, Modifier.weight(1f), searchable = true)
            }
            Text(
                "${Dates.short(v.period.from)} to ${Dates.short(minOf(v.period.to, LocalDate.now()))}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    val t = ui.totals ?: return
    item(key = "i-totals") { Column { InsightTotals(t) } }
    ui.compare?.let { c -> if (c.current.count > 0 || c.previous.count > 0) item(key = "i-compare") { CompareCard(c, vm::openCategory) } }
    item(key = "i-cats") { ExpensesByCategory(t, v.period.label, vm::openCategory) }
    if (t.incomeByCategory.isNotEmpty()) item(key = "i-income") { IncomeByCategory(t, v.period.label, vm::openIncomeCategory) }
    if (t.byCategory.isNotEmpty()) {
        item(key = "i-avg") { MonthlyAverages(Insights.monthlyAverages(t), t.months, v.period.label, vm::openCategory) }
    }
    if (ui.trend.size > 1 && ui.trend.any { it.income > 0 || it.spend > 0 }) item(key = "i-trend") { TrendCard(ui.trend, "Month by month") }
    if (ui.quarters.isNotEmpty()) {
        item(key = "i-quarters") {
            val today = LocalDate.now()
            val latest = if (v.fy) Periods.fyStart(today) else today.year
            PeriodBars(
                title = "Quarter by quarter",
                rows = ui.quarters, selected = v.period, onPick = vm::setPeriod,
                shortLabel = { it.label.substringBefore(" ") + " · " + it.label.substringAfter("· ") },
                header = {
                    YearStepper(if (v.fy) Periods.fyLabel(v.quarterYear) else "${v.quarterYear}", { vm.stepQuarterYear(-1) },
                        if (v.quarterYear < latest) ({ vm.stepQuarterYear(1) }) else null)
                },
            )
        }
    }
    if (ui.years.isNotEmpty()) {
        item(key = "i-years") {
            PeriodBars(
                title = "Year by year", rows = ui.years, selected = v.period, onPick = vm::pickYear,
                header = { YearModeSwitch(v.fy, vm::setYearMode) },
            )
        }
    }
    // bottom: biggest single expenses, then lifetime totals (closed until tapped)
    if (ui.biggest.isNotEmpty()) item(key = "i-biggest") { BiggestExpenses(ui.biggest, v.period.label, onOpen) }
    val life: Pair<Period, Totals>? = ui.lifetime
    if (life != null) {
        val allTime: Period = life.first
        item(key = "i-lifetime") {
            LifetimeCard(allTime.from, life.second, v.accounts != null || v.categories != null) { c: Cat -> vm.openLifetimeCategory(c, allTime) }
        }
    }
}

@Composable
private fun PermissionCard(onAllow: () -> Unit) {
    SectionCard(title = "Track spending automatically") {
        Text(
            "Allow SMS access and WealthVault reads new bank and card alerts each time you open it. It logs spends and income, " +
                "updates bank, EPF and NPS balances, and ticks off regular bills. Only amounts, dates, payee names and the last 4 " +
                "digits of accounts are saved. Nothing leaves your phone.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = onAllow, modifier = Modifier.fillMaxWidth()) { Text("Allow SMS access") }
        Text(
            "If Allow is greyed out: App info → ⋮ → Allow restricted settings, then try again.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

/** Income vs spending, month by month. */
@Composable
private fun TrendCard(trend: List<MonthFlow>, title: String) {
    SectionCard(title = title, trailing = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChartKey(Brand.Gain, true); Spacer(Modifier.width(4.dp)); Text("Income", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            ChartKey(Brand.Spend, false); Spacer(Modifier.width(4.dp)); Text("Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        IncomeExpenseChart(trend, Modifier.fillMaxWidth().height(150.dp))
        Text("Tap a month to see its amounts.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Legend(color: Color, label: String) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CategoryBadge(c: Cat, small: Boolean = false) {
    Box(Modifier.size(if (small) 28.dp else 34.dp).clip(CircleShape).background(c.color().copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(c.icon(), null, tint = c.color(), modifier = Modifier.size(if (small) 15.dp else 18.dp))
    }
}

@Composable
private fun DayCard(day: DayGroup, onOpen: (Transaction) -> Unit) {
    val today = LocalDate.now()
    val title = when (day.date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + ", " + Dates.dayMonth(day.date)
    }
    SectionCard {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 4.dp))
        day.txns.forEachIndexed { i, t ->
            if (i > 0) HorizontalDivider(Modifier.padding(start = 44.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            TxnRow(t) { onOpen(t) }
        }
    }
}

/** How an entry reads in every list: sign, colour and a short note, the same for SMS and your own entries. */
private data class TxnLook(val sign: String, val color: Color, val note: String?)

@Composable
private fun lookOf(t: Transaction): TxnLook {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    return when {
        t.isPayback -> TxnLook("+", Brand.Gain, "Paid back · lowers ${t.cat.label}")
        t.isRefund -> TxnLook("+", Brand.Gain, "Refund · lowers spending")
        t.kind == TxnKind.TRANSFER -> TxnLook("⇄ ", muted, if (t.category == TxnCategory.SELF_TRANSFER) "Own account transfer" else t.cat.label)
        t.category == TxnCategory.FRIEND_BORROW -> TxnLook("+", muted, "Borrowed · added to what you owe")
        t.category == TxnCategory.FRIEND_REPAY -> TxnLook("−", muted, "Repaid · lowers what you owe")
        t.kind == TxnKind.INVEST -> TxnLook(if (t.direction == TxnDirection.IN) "+" else "→ ", MaterialTheme.colorScheme.primary, t.cat.label)
        t.kind == TxnKind.INCOME -> TxnLook(if (t.direction == TxnDirection.IN) "+" else "−", if (t.direction == TxnDirection.IN) Brand.Gain else muted, t.cat.label)
        else -> TxnLook("−", MaterialTheme.colorScheme.onSurface, t.cat.label) // spending: neutral, not alarm red
    }
}

@Composable
private fun TxnRow(t: Transaction, onClick: () -> Unit) {
    val look = lookOf(t)
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        CategoryBadge(t.cat)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                t.merchant.ifBlank { look.note ?: t.cat.label }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            val i = t.info
            Text(
                listOfNotNull(
                    look.note.takeIf { t.merchant.isNotBlank() },
                    i[com.wealthvault.app.domain.model.TxnDetails.MODE],
                    i[com.wealthvault.app.domain.model.TxnDetails.TIME],
                    t.accountLast4?.let { "${t.bank?.substringBefore(' ') ?: "A/c"} ••$it" },
                    sourceLabel(t),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            masked(look.sign + Money.inr(t.amount).removePrefix("-")),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = look.color,
        )
    }
}

// ---------------------------------------------------------------------------- dialogs

/**
 * The one category picker, used for bank-SMS entries and the ones you add: quick picks on top, then
 * groups (Spending · Investing · Moved — or Income · Paid back by a friend · Refund · Investing · Moved).
 */
@Composable
private fun CategoryPicker(
    direction: TxnDirection,
    customs: List<Cat>,
    selected: Cat,
    onAdd: (String, Boolean) -> Cat?,
    onPick: (Cat) -> Unit,
) {
    val income = direction == TxnDirection.IN
    val sections = Cat.sections(income, customs).let { s ->
        // an older or unusual category stays visible so it isn't lost
        if (s.any { selected in it.cats }) s else s + CatSection("Current", null, listOf(selected))
    }
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    // which group is open: the one holding the current choice, else the first
    var open by remember(direction) { mutableStateOf(sections.indexOfFirst { selected in it.cats }.coerceAtLeast(0)) }

    val quick = buildList {
        if (income) add(Cat(TxnCategory.SALARY) to "Salary")
        add(Cat(TxnCategory.SELF_TRANSFER) to "Own account transfer")
        if (income) add(null to "Paid back by a friend")
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        quick.forEach { (c, l) ->
            val payback = c == null
            val on = if (payback) selected.kind == TxnKind.SPEND else selected == c
            FilterChip(selected = on, onClick = {
                if (payback) open = sections.indexOfFirst { it.title.startsWith("Paid back") }.coerceAtLeast(0) else c?.let(onPick)
            }, label = { Text(l) })
        }
    }
    if (selected == Cat(TxnCategory.SELF_TRANSFER)) {
        Hint("Not income or spending. The matching entry on your other account (same amount, within 3 days) is marked too.")
    }
    Spacer(Modifier.height(6.dp))
    Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
        sections.forEachIndexed { i, sec ->
            val isOpen = open == i
            val picked = sec.cats.firstOrNull { it == selected }
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { open = if (isOpen) -1 else i }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(sec.title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    if (!isOpen && picked != null) Text(picked.label, style = MaterialTheme.typography.bodySmall)
                }
                Icon(if (isOpen) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
            }
            if (isOpen) {
                sec.note?.let { Hint(it) }
                sec.cats.forEach { c ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(c) }.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = c == selected, onClick = { onPick(c) })
                        CategoryBadge(c, small = true)
                        Spacer(Modifier.width(10.dp))
                        Text(c.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        if (c.isCustom) Text("yours", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        }
        // your own categories
        if (!naming) {
            TextButton(onClick = { naming = true }) {
                Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                Text(if (income) "New income category" else "New spend category")
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    name, { name = it.take(Cat.MAX_NAME) }, singleLine = true, label = { Text("Category name") },
                    keyboardOptions = KeyboardOptions(capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words),
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = {
                    onAdd(name, income)?.let { onPick(it) }
                    name = ""; naming = false
                }, enabled = name.isNotBlank()) { Text("Add") }
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 4.dp))
}

/** SMS transactions: amount and date come from the bank, so only the category can change. */
@Composable
private fun CategoryDialog(
    t: Transaction,
    customs: List<Cat>,
    onAddCustom: (String, Boolean) -> Cat?,
    onDismiss: () -> Unit,
    onSave: (Cat, Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    var cat by remember { mutableStateOf(t.cat) }
    var applyAll by remember { mutableStateOf(t.merchant.isNotBlank()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.merchant.ifBlank { if (t.direction == TxnDirection.IN) "Money received" else "Payment" }, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        text = {
            Column {
                Text(
                    masked((if (t.direction == TxnDirection.IN) "+" else "−") + Money.inr(t.amount)) + " · " + Dates.short(t.date) +
                        (t.accountLast4?.let { " · ••$it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TxnDetailsBlock(t)
                Spacer(Modifier.height(8.dp))
                CategoryPicker(t.direction, customs, cat, onAddCustom) {
                    cat = it
                    // a friend's payback is usually a one-off: don't make it the rule for that person
                    if (t.direction == TxnDirection.IN && it.kind == TxnKind.SPEND) applyAll = false
                }
                if (t.merchant.isNotBlank()) {
                    Row(Modifier.fillMaxWidth().clickable { applyAll = !applyAll }, verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = applyAll, onCheckedChange = { applyAll = it })
                        Text("Always use this for “${t.merchant.take(24)}”", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(cat, applyAll) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Where an entry came from, and the other record of it when an SMS and a statement row matched. */
private fun sourceLabel(t: Transaction): String {
    val also = t.info[com.wealthvault.app.domain.model.TxnDetails.ALSO]
    return when (t.source) {
        Transaction.SOURCE_MANUAL -> "Added by you"
        Transaction.SOURCE_SMS -> if (also == "Statement") "SMS + statement" else "SMS"
        com.wealthvault.app.domain.statement.StatementImport.SOURCE_STATEMENT -> if (also == "SMS") "Statement + SMS" else "Statement"
        com.wealthvault.app.domain.sms.NotificationTwins.SOURCE -> if (also == "Statement") "App notification + statement" else "App notification"
        else -> t.source
    }
}

/** What the SMS / statement said: date, payee, category, mode, reference, account, balance after, time and source. Only what's known. */
@Composable
private fun TxnDetailsBlock(t: Transaction) {
    val i = t.info
    val rows = listOfNotNull(
        "Date" to t.date.format(java.time.format.DateTimeFormatter.ofPattern("EEE, d MMM yyyy", java.util.Locale.ENGLISH)),
        t.merchant.takeIf { it.isNotBlank() }?.let { "Payee" to it },
        i[com.wealthvault.app.domain.model.TxnDetails.SMS_PAYEE]?.let { "SMS payee" to it },
        "Category" to t.cat.label,
        (if (t.direction == TxnDirection.IN) "Money in" else "Money out").let { "Type" to it },
        i[com.wealthvault.app.domain.model.TxnDetails.MODE]?.let { "Mode" to it },
        i[com.wealthvault.app.domain.model.TxnDetails.REF]?.let { "Reference" to it },
        (listOfNotNull(t.bank, t.accountLast4?.let { "••$it" }).joinToString(" ")).takeIf { it.isNotBlank() }?.let { "Account" to it },
        i[com.wealthvault.app.domain.model.TxnDetails.BALANCE]?.toDoubleOrNull()?.let { "Balance after" to masked(Money.inr(it)) },
        i[com.wealthvault.app.domain.model.TxnDetails.TIME]?.let { "Time" to it },
        ("Source" to listOfNotNull(
            when (t.source) {
                Transaction.SOURCE_SMS -> "SMS"
                com.wealthvault.app.domain.statement.StatementImport.SOURCE_STATEMENT -> "Bank statement"
                com.wealthvault.app.domain.sms.NotificationTwins.SOURCE -> "App notification"
                Transaction.SOURCE_MANUAL -> "Added by hand"
                else -> t.source
            },
            i[com.wealthvault.app.domain.model.TxnDetails.VIA]?.takeIf { it != "Statement" }?.let { "from $it" },
        ).joinToString(" ")),
        i[com.wealthvault.app.domain.model.TxnDetails.ALSO]?.let { also ->
            "Matched" to if (also == "SMS") "Also in your SMS (statement details used)" else "Also in your bank statement (statement details used)"
        },
        t.note.takeIf { it.isNotBlank() && !it.startsWith("From ") }?.let { "Note" to it },
    )
    Column(
        Modifier.fillMaxWidth().padding(top = 8.dp).clip(MaterialTheme.shapes.small)
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)).padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        rows.forEach { (k, v) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 1.dp)) {
                Text(k, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(92.dp))
                Text(v, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Add or edit a cash / manual transaction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManualTxnDialog(
    existing: Transaction?,
    customs: List<Cat>,
    onAddCustom: (String, Boolean) -> Cat?,
    onDismiss: () -> Unit,
    onSave: (LocalDate, Double, TxnDirection, Cat, String, String) -> Unit,
    onDelete: () -> Unit,
) {
    var direction by remember { mutableStateOf(existing?.direction ?: TxnDirection.OUT) }
    var amount by remember { mutableStateOf(existing?.amount?.let { Money.units(it, 2).replace(",", "") } ?: "") }
    var date by remember { mutableStateOf((existing?.date ?: LocalDate.now()).toString()) }
    var cat by remember { mutableStateOf(existing?.cat ?: Cat(TxnCategory.FOOD)) }
    var merchant by remember { mutableStateOf(existing?.merchant.orEmpty()) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    val value = amount.toDoubleOrNull()
    val parsedDate = runCatching { LocalDate.parse(date) }.getOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add transaction" else "Edit transaction") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(TxnDirection.OUT to "Spent", TxnDirection.IN to "Received").forEachIndexed { i, (d, label) ->
                        SegmentedButton(
                            selected = direction == d,
                            onClick = {
                                direction = d
                                if (Cat.sections(d == TxnDirection.IN, customs).none { cat in it.cats }) {
                                    cat = Cat(if (d == TxnDirection.IN) TxnCategory.OTHER_INCOME else TxnCategory.OTHER)
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(i, 2),
                        ) { Text(label) }
                    }
                }
                OutlinedTextField(
                    amount, { v -> amount = v.filter { it.isDigit() || it == '.' } }, label = { Text("Amount") }, prefix = { Text("₹ ") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(merchant, { merchant = it.take(40) }, label = { Text(if (direction == TxnDirection.IN) "From" else "Paid to") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                DateField("Date", date, null, null) { date = it }
                Text("Category", style = MaterialTheme.typography.labelLarge)
                CategoryPicker(direction, customs, cat, onAddCustom) { cat = it }
                OutlinedTextField(note, { note = it.take(80) }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(
                onClick = { if (value != null && parsedDate != null) onSave(parsedDate, value, direction, cat, merchant, note) },
                enabled = value != null && value > 0 && parsedDate != null,
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

/** Transactions · Bills · Insights, shared by the Money screen and the Bills page inside it. */
@Composable
fun MoneyTabs(selected: Int, onSelect: (Int) -> Unit) {
    TabRow(selectedTabIndex = selected, containerColor = Color.Transparent) {
        listOf("Transactions", "Bills", "Insights").forEachIndexed { i, l ->
            Tab(selected = selected == i, onClick = { onSelect(i) }, text = { Text(l) })
        }
    }
}

@Composable
private fun ReviewBanner(count: Int, onReview: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.medium, color = Brand.Gold.copy(alpha = 0.12f), modifier = Modifier.fillMaxWidth().clickable(onClick = onReview)) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Category, null, tint = Brand.Gold, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("$count to categorise", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text("Entries left as “Other” in the last 90 days. Tap one to pick a category.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onReview) { Text("Review") }
        }
    }
}

/** Entries added from SMS dated before the SMS window; loans from friends are left out (they'd change what you owe). */
internal fun olderSmsCount(all: List<Transaction>, months: Int, today: LocalDate): Int {
    val start = com.wealthvault.app.domain.sms.SmsWindow.startDay(months, today)
    return all.count {
        it.source == Transaction.SOURCE_SMS && it.date.isBefore(start) &&
            it.category != TxnCategory.FRIEND_BORROW && it.category != TxnCategory.FRIEND_REPAY
    }
}
