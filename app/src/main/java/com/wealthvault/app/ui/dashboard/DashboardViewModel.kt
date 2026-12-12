package com.wealthvault.app.ui.dashboard

import com.wealthvault.app.domain.calc.CashFlow
import com.wealthvault.app.domain.calc.MonthFlow
import java.time.YearMonth
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.BillsSummary
import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.calc.GoalCalc
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.model.NetWorthSnapshot
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class DashboardUi(
    val loading: Boolean = true,
    val summary: PortfolioSummary? = null,
    val history: List<NetWorthSnapshot> = emptyList(),
    val firstName: String? = null,
    val hideAmounts: Boolean = false,
    val monthlyExpense: Double = 0.0,
    val goalsOnTrack: Int = 0,
    val goalsTotal: Int = 0,
    /** null when no regular expenses are set up. */
    val bills: BillsSummary? = null,
    /** Bills, premiums, EMIs, maturities and policy end dates in the next 45 days. */
    val upcoming: List<com.wealthvault.app.domain.calc.UpcomingEvent> = emptyList(),
    /** This month's income / spending; null until there are transactions. */
    val thisMonth: MonthFlow? = null,
    /** Last 6 months of income vs expenses, for the Home chart. */
    val trend: List<MonthFlow> = emptyList(),
    /** True when [monthlyExpense] comes from the average SMS spend rather than the user's figure. */
    val expenseFromSms: Boolean = false,
    /** Uncategorised SMS entries in the last 90 days. */
    val toReview: Int = 0,
    /** Bank accounts whose balance moved by more than the recorded transactions explain. */
    val balanceGaps: List<com.wealthvault.app.domain.calc.BalanceCheck> = emptyList(),
    /** Market-priced holdings whose price is several days old. */
    val staleHoldings: Int = 0,
    /** Cards in your order, minus hidden ones. */
    val cards: List<HomeCard> = HomeCard.DEFAULT,
    val hiddenCards: Set<HomeCard> = emptySet(),
    val collapsed: Set<HomeCard> = emptySet(),
    // one-time setup checklist
    val setupDismissed: Boolean = true,
    val ownAccountsSet: Boolean = false,
    val appLock: Boolean = false,
    val backedUp: Boolean = false,
    /** Family members whose shared bills wait for review. */
    val familyFrom: List<String> = emptyList(),
) {
    /** Net-worth change against the snapshot closest to 30 days ago. */
    val monthChange: Pair<Double, Double?>?
        get() {
            val s = summary ?: return null
            val ref = history.lastOrNull { !it.date.isAfter(LocalDate.now().minusDays(30)) } ?: history.firstOrNull() ?: return null
            if (ref.date == LocalDate.now()) return null
            val diff = s.netWorth - ref.netWorth
            return diff to (if (ref.netWorth != 0.0) diff / kotlin.math.abs(ref.netWorth) * 100 else null)
        }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
private data class Extra(
    val goals: List<com.wealthvault.app.domain.model.Goal>,
    val expenses: List<com.wealthvault.app.domain.model.RecurringExpense>,
    val payments: List<com.wealthvault.app.domain.model.ExpensePayment>,
    val txns: List<com.wealthvault.app.domain.model.Transaction>,
    val points: List<com.wealthvault.app.domain.calc.BalancePoint>,
)

/** Home cards below the net worth and "Needs attention" cards; reorderable, hideable and collapsible. */
enum class HomeCard(val label: String) {
    ALLOCATION("Asset allocation"), MONEY("This month's spending"), UPCOMING("Upcoming payments"),
    HOLDINGS("Top holdings"), LOANS("Loans"), BILLS("Regular expenses"), GOLD("Gold rate (live)");

    companion object {
        /** Default order under net worth and Needs attention; change it in Customise Home. */
        val DEFAULT = listOf(GOLD, ALLOCATION, MONEY, UPCOMING, HOLDINGS, LOANS, BILLS)

        /** Saved order, with any card added in a later version put at its default place (gold rate first). */
        fun order(saved: String): List<HomeCard> {
            val list = saved.split(',').mapNotNull { n -> entries.firstOrNull { it.name == n.trim() } }.distinct().toMutableList()
            if (list.isEmpty()) return DEFAULT
            DEFAULT.forEachIndexed { i, c -> if (c !in list) list.add(minOf(i, list.size), c) }
            return list
        }
        fun set(names: Set<String>): Set<HomeCard> = names.mapNotNull { n -> entries.firstOrNull { it.name == n } }.toSet()
    }
}

@OptIn(FlowPreview::class)
@HiltViewModel
class DashboardViewModel @Inject constructor(
    summaryProvider: SummaryProvider,
    private val repo: FinanceRepository,
    private val settings: SettingsStore,
    health: com.wealthvault.app.data.repo.HealthProvider,
    private val autoSync: com.wealthvault.app.data.sms.SmsAutoSync,
    private val rates: com.wealthvault.app.data.market.RatesUpdater,
    goldTicker: com.wealthvault.app.data.market.GoldTicker,
    private val family: com.wealthvault.app.data.family.FamilyGroup,
) : ViewModel() {
    /** Live gold rates (refreshed every 5 minutes while the app is open). */
    val gold: StateFlow<com.wealthvault.app.data.market.GoldLive> = goldTicker.state


    /** Shares from your family group, ready to review (loaded when you tap the Needs attention line). */
    val familyReviews = MutableStateFlow<List<com.wealthvault.app.data.family.ShareReview>>(emptyList())
    fun loadFamilyReviews() = viewModelScope.launch { familyReviews.value = family.reviews() }
    fun acceptShare(r: com.wealthvault.app.data.family.ShareReview, chosen: Set<Int>) = viewModelScope.launch {
        val n = family.accept(r, chosen)
        familyReviews.value = family.reviews()
        message.value = "Added $n bill(s) from ${r.pending.member}"
    }
    fun ignoreShare(r: com.wealthvault.app.data.family.ShareReview) = viewModelScope.launch { family.dismiss(r); familyReviews.value = family.reviews() }

    /** What the last SMS sync changed (for "What changed" / Undo). */
    val lastChanges: StateFlow<com.wealthvault.app.data.sms.SyncChangeSet?> = autoSync.lastChanges
    fun hasSmsPermission() = autoSync.hasPermission()

    val health: StateFlow<com.wealthvault.app.domain.calc.HealthReport> =
        health.report.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.wealthvault.app.domain.calc.HealthReport())

    val refreshing = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)

    val ui: StateFlow<DashboardUi> = combine(
        summaryProvider.summary,
        repo.snapshotsSince(LocalDate.now().minusYears(1)),
        settings.settings,
        combine(repo.goalsFlow, repo.expensesFlow, repo.expensePaymentsFlow, repo.transactionsFlow, repo.balancePointsFlow) { g, e, p, t, b ->
            Extra(g, e, p, t, b)
        },
    ) { summary, history, s, (goals, expenses, payments, txns, points) ->
        val today = LocalDate.now()
        val zone = java.time.ZoneId.systemDefault()
        val avgSpend = if (s.monthlyExpense > 0) null else CashFlow.averageMonthlySpend(txns, LocalDate.now())
        val tracked = summary.assets.mapNotNull { it.asset.takeIf { a -> a.type == com.wealthvault.app.domain.model.AssetType.BANK_ACCOUNT }?.extra(com.wealthvault.app.domain.model.X.ACCOUNT_LAST4) }
        val hidden = HomeCard.set(s.homeHidden)
        DashboardUi(
            loading = false,
            summary = summary,
            history = history,
            firstName = s.userName?.substringBefore(' '),
            hideAmounts = s.hideAmounts,
            monthlyExpense = if (s.monthlyExpense > 0) s.monthlyExpense else avgSpend ?: 0.0,
            expenseFromSms = avgSpend != null,
            thisMonth = if (txns.isEmpty()) null else CashFlow.month(txns, YearMonth.now()),
            trend = if (txns.isEmpty()) emptyList() else CashFlow.trend(txns, YearMonth.now(), 6),
            goalsOnTrack = goals.count { GoalCalc.status(it, LocalDate.now(), summary.assets).onTrack },
            goalsTotal = goals.size,
            bills = if (expenses.isEmpty()) null else ExpenseSchedule.summary(expenses, payments, LocalDate.now()),
            upcoming = com.wealthvault.app.domain.calc.Upcoming.build(summary.upcoming, expenses, payments, LocalDate.now(), txns = txns),
            toReview = com.wealthvault.app.domain.calc.Review.pending(txns, today).size,
            balanceGaps = tracked.mapNotNull { com.wealthvault.app.domain.calc.Reconcile.check(it, points, txns, zone) }.filter { !it.matches },
            staleHoldings = summary.assets.count { com.wealthvault.app.domain.calc.Fresh.of(it.asset, today)?.stale == true && it.asset.type.method == com.wealthvault.app.domain.model.ValuationMethod.MARKET },
            cards = HomeCard.order(s.homeCards).filter { it !in hidden },
            hiddenCards = hidden,
            collapsed = HomeCard.set(s.homeCollapsed),
            setupDismissed = s.setupDismissed,
            ownAccountsSet = s.ownAccounts.isNotEmpty(),
            appLock = s.biometricLock,
            backedUp = s.lastBackupAt > 0,
            familyFrom = s.familyPending.map { it.member },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DashboardUi())

    init {
        // Persist a daily net-worth point whenever totals settle, building the trend chart over time.
        summaryProvider.summary
            .map { it.totalAssets to it.totalLiabilities }
            .distinctUntilChanged()
            .debounce(1_500)
            .onEach { (a, l) -> if (a > 0 || l > 0) repo.recordSnapshot(a, l) }
            .launchIn(viewModelScope)
    }

    fun toggleHide() = viewModelScope.launch { settings.setHideAmounts(!ui.value.hideAmounts) }

    fun refreshPrices() = viewModelScope.launch {
        refreshing.value = true
        val mf = runCatching { repo.refreshMutualFundNavs() }
        val stocks = runCatching { repo.refreshNsePrices() }
        // USD → INR and the Indian 24K rate (excl. GST), used to value US holdings, physical gold and SGBs
        val fx = runCatching { rates.update() }
        message.value = buildList {
            fx.onSuccess { r -> r.gold?.let { add("gold ₹${Math.round(it)}/g") }; r.usd?.let { add("USD ₹${"%.2f".format(java.util.Locale.ENGLISH, it)}") } }
            mf.onSuccess { n -> if (n > 0) add("NAV for $n fund(s) from AMFI") }.onFailure { add("AMFI failed: ${it.message}") }
            stocks.onSuccess { (n, failed) ->
                if (n > 0) add("price for $n stock(s) from NSE")
                if (failed.isNotEmpty()) add("no NSE price for ${failed.take(3).joinToString()}")
            }.onFailure { add("NSE failed: ${it.message}") }
        }.joinToString(" · ").ifEmpty { "Nothing to refresh: add AMFI scheme codes or NSE symbols to your holdings" }
            .replaceFirstChar { it.uppercase() }
        refreshing.value = false
    }

    init {
        // quietly bring NSE prices up to date when Home opens (cached for a minute)
        viewModelScope.launch { runCatching { repo.refreshNsePrices() } }
        // USD → INR and gold from the internet, if more than a few hours old
        viewModelScope.launch { runCatching { rates.updateIfStale() } }
        // one regular bill per insurance premium (also after a restore, or a policy's next due date moving on)
        viewModelScope.launch { runCatching { repo.syncInsuranceBills() } }
        // digital gold SIP: add the grams bought on each SIP date since last time, at today's live 24K rate
        viewModelScope.launch {
            runCatching {
                val rate = runCatching { repo.gold(10 * 60_000L).quote.lastPrice }.getOrNull()?.takeIf { it > 0 } ?: settings.current().gold24kPerGram
                val buys = repo.applyGoldSips(rate)
                if (buys.isNotEmpty()) {
                    val g = buys.sumOf { it.second.grams }
                    message.value = "Gold SIP: +${String.format(java.util.Locale.ENGLISH, "%.4f", g)} g added " +
                        buys.joinToString(", ", "(", ")") { java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.ENGLISH).format(it.second.date) }
                }
            }
        }
    }

    fun messageShown() { message.value = null }

    fun undoSync() = viewModelScope.launch {
        message.value = if (autoSync.undoLast()) "Undone. Those SMS won't be added again." else "Nothing to undo"
    }

    fun dismissSetup() = viewModelScope.launch { settings.setSetupDismissed(true) }

    fun toggleCollapsed(c: HomeCard) = viewModelScope.launch {
        val cur = ui.value.collapsed
        settings.setHomeCollapsed((if (c in cur) cur - c else cur + c).map { it.name }.toSet())
    }

    /** From "Customise Home": full order (shown and hidden) and which are hidden. */
    fun saveLayout(order: List<HomeCard>, hidden: Set<HomeCard>, collapsed: Set<HomeCard>) = viewModelScope.launch {
        settings.setHomeLayout(order.map { it.name }, hidden.map { it.name }.toSet())
        settings.setHomeCollapsed(collapsed.map { it.name }.toSet())
    }
}
