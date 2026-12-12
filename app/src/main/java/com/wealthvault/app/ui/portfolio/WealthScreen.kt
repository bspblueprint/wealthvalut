package com.wealthvault.app.ui.portfolio

import androidx.compose.material.icons.filled.Shield
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.BeachAccess
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.AllocRow
import com.wealthvault.app.domain.calc.AssetSort
import com.wealthvault.app.domain.calc.Bucket
import com.wealthvault.app.domain.calc.BucketGroup
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.calc.ValuedLiability
import com.wealthvault.app.domain.calc.Wealth
import com.wealthvault.app.domain.calc.Usd
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.NetWorthSnapshot
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.AreaLineChart
import com.wealthvault.app.ui.components.DonutChart
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.GainText
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.Slice
import com.wealthvault.app.ui.components.StackedBar
import com.wealthvault.app.ui.components.icon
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
import java.time.format.TextStyle
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs

// ====================================================================== state

data class WealthUi(
    val loaded: Boolean = false,
    val summary: PortfolioSummary? = null,
    val groups: List<BucketGroup> = emptyList(),
    val sort: AssetSort = AssetSort.VALUE,
    val query: String = "",
    val bucket: Bucket? = null,
    val hideAmounts: Boolean = false,
    val target: Map<Bucket, Double> = Wealth.DEFAULT_TARGET,
    val customTarget: Boolean = false,
    /** Your age (from Settings), used for the starting target. */
    val age: Int? = null,
    val monthly: List<Pair<YearMonth, Double>> = emptyList(),
    val snapshots: List<NetWorthSnapshot> = emptyList(),
    val health: com.wealthvault.app.domain.calc.HealthReport = com.wealthvault.app.domain.calc.HealthReport(),
    /** Today's USD → INR, and whether US investments are shown in dollars. */
    val usdInr: Double = 0.0,
    val usdView: Boolean = false,
)

@HiltViewModel
class WealthViewModel @Inject constructor(
    summaryProvider: SummaryProvider,
    repo: FinanceRepository,
    private val settings: SettingsStore,
    healthProvider: com.wealthvault.app.data.repo.HealthProvider,
) : ViewModel() {
    private val sort = MutableStateFlow(AssetSort.VALUE)
    private val query = MutableStateFlow("")
    private val bucket = MutableStateFlow<Bucket?>(null)

    private val view = combine(sort, query, bucket) { s, q, b -> Triple(s, q, b) }
    private val data = combine(repo.transactionsFlow, repo.snapshotsSince(LocalDate.now().minusYears(2)), healthProvider.report) { t, sn, h -> Triple(t, sn, h) }

    val ui: StateFlow<WealthUi> = combine(
        summaryProvider.summary, settings.settings, data, view,
    ) { s, st, (txns, snaps, health), (sort, q, b) ->
        // older saved targets also had Real Estate / Retirement: keep only the investable part, rescaled to 100%
        val target = Wealth.decodeTarget(st.allocationTarget)?.let(Wealth::normalize)
        WealthUi(
            loaded = true, summary = s,
            groups = Wealth.groups(s.assets, sort, q).filter { b == null || it.bucket == b },
            sort = sort, query = q, bucket = b, hideAmounts = st.hideAmounts,
            target = target ?: Wealth.targetFor(st.age()), customTarget = target != null, age = st.age(),
            monthly = Wealth.monthlyInvestments(txns, YearMonth.now()),
            snapshots = snaps,
            health = health,
            usdInr = st.usdInr, usdView = st.usdView,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WealthUi())

    fun setUsdView(on: Boolean) = viewModelScope.launch { settings.setUsdView(on) }

    fun setSort(s: AssetSort) { sort.value = s }
    fun setQuery(q: String) { query.value = q }
    fun setBucket(b: Bucket?) { bucket.value = if (bucket.value == b) null else b }
    fun toggleHide() = viewModelScope.launch { settings.setHideAmounts(!ui.value.hideAmounts) }
    fun saveTarget(t: Map<Bucket, Double>?) = viewModelScope.launch { settings.setAllocationTarget(t?.let(Wealth::encodeTarget).orEmpty()) }
}

// ====================================================================== look

fun Bucket.color(): Color = when (this) {
    Bucket.EQUITY -> Color(0xFF3B82F6)
    Bucket.US -> Color(0xFF7C5CD6)
    Bucket.RETIREMENT -> Color(0xFF14B8A6)
    Bucket.DEBT -> Color(0xFF6366F1)
    Bucket.REAL_ESTATE -> Color(0xFFF59342)
    Bucket.COMMODITIES -> Color(0xFFEAB308)
    Bucket.CASH -> Color(0xFF94A3B8)
    Bucket.OTHER -> Color(0xFF8B5CF6)
}

fun Bucket.icon(): ImageVector = when (this) {
    Bucket.EQUITY -> Icons.AutoMirrored.Filled.TrendingUp
    Bucket.US -> Icons.Filled.Public
    Bucket.RETIREMENT -> Icons.Filled.BeachAccess
    Bucket.DEBT -> Icons.Filled.AccountBalance
    Bucket.REAL_ESTATE -> Icons.Filled.Home
    Bucket.COMMODITIES -> Icons.Filled.Diamond
    Bucket.CASH -> Icons.Filled.Savings
    Bucket.OTHER -> Icons.Filled.MoreHoriz
}

private val TABS = listOf("Assets", "Liabilities", "Insights", "Allocation")

// ====================================================================== screen

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun WealthScreen(
    initialClass: String? = null,
    /** 0 Assets, 1 Liabilities, 2 Insights, 3 Allocation. */
    initialTab: Int? = null,
    onOpenAsset: (Long) -> Unit,
    onAdd: () -> Unit,
    onOpenLoan: (Long) -> Unit,
    onOpenLoans: () -> Unit,
    onOpenKite: () -> Unit,
    onOpenInsurance: () -> Unit = {},
    onOpenGoals: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenForeign: () -> Unit = {},
    onOpenTax: () -> Unit = {},
    vm: WealthViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(initialTab?.coerceIn(0, 3) ?: 0) }
    // opened from a Home allocation slice: show that bucket
    androidx.compose.runtime.LaunchedEffect(initialClass) {
        initialClass?.let { c -> runCatching { com.wealthvault.app.domain.model.AssetClass.valueOf(c) }.getOrNull() }?.let { vm.setBucket(Bucket.forClass(it)); tab = 0 }
    }
    var searching by rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = true,
            topBar = {
                AppTopBar("Wealth") {
                    if (tab == 0) IconButton(onClick = { searching = !searching; if (!searching) vm.setQuery("") }) {
                        Icon(if (searching) Icons.Filled.Close else Icons.Filled.Search, "Search holdings")
                    }
                    IconButton(onClick = onOpenKite) { Icon(Icons.Filled.Sync, "Sync Zerodha Kite holdings") }
                    IconButton(onClick = vm::toggleHide) { Icon(if (ui.hideAmounts) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Hide amounts") }
                }
            },
            floatingActionButton = {
                FloatingActionButton(onClick = if (tab == 1) onOpenLoans else onAdd, containerColor = Brand.Gain, contentColor = Color.White) {
                    Icon(Icons.Filled.Add, if (tab == 1) "Add loan" else "Add asset")
                }
            },
        ) { padding ->
            val s = ui.summary
            Column(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
                PrimaryTabRow(selectedTabIndex = tab, containerColor = MaterialTheme.colorScheme.background) {
                    TABS.forEachIndexed { i, t -> Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) }) }
                }
                // moved here from the old More tab
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.material3.AssistChip(
                        onClick = onOpenInsurance, label = { Text("Insurance") },
                        leadingIcon = { Icon(Icons.Filled.Shield, null, Modifier.size(18.dp)) },
                    )
                    androidx.compose.material3.AssistChip(
                        onClick = onOpenForeign, label = { Text("Foreign investments") },
                        leadingIcon = { Icon(Icons.Filled.Public, null, Modifier.size(18.dp)) },
                    )
                }
                if (!ui.loaded || s == null) return@Column
                when (tab) {
                    0 -> AssetsTab(ui, s, searching, vm, onOpenAsset, onAdd)
                    1 -> LiabilitiesTab(s, onOpenLoan, onOpenLoans)
                    2 -> InsightsTab(ui, s, onOpenAsset) {
                        com.wealthvault.app.ui.components.FinancialHealthCard(ui.health, onOpenLoans, onOpenInsurance, onOpenGoals, onOpenSettings)
                        TextButton(onClick = onOpenTax) { Text("Tax planner for this financial year ›") }
                    }
                    else -> AllocationTab(ui, s, vm, onOpenForeign)
                }
            }
        }
    }
}

// ====================================================================== Assets

@Composable
private fun AssetsTab(ui: WealthUi, s: PortfolioSummary, searching: Boolean, vm: WealthViewModel, onOpenAsset: (Long) -> Unit, onAdd: () -> Unit) {
    var expanded by remember { mutableStateOf(setOf<String>()) }
    var sortMenu by remember { mutableStateOf(false) }
    val noCost = s.assets.count { it.valuation.invested <= 0 && it.valuation.current > 0 }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("summary") {
            val costed = s.assets.filter { it.valuation.invested > 0 }
            val invested = costed.sumOf { it.valuation.invested }
            val gain = costed.sumOf { it.valuation.gain }
            SectionCard {
                Text("${s.assets.size} assets", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row {
                    Column(Modifier.weight(1f)) {
                        Caption("INVESTED")
                        MoneyText(invested, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    Column(Modifier.weight(1f)) {
                        Caption("CURRENT VALUE")
                        MoneyText(s.totalAssets, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Caption("P&L")
                Row(verticalAlignment = Alignment.Bottom) {
                    MoneyText(gain, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (gain >= 0) Brand.Gain else Brand.Loss)
                    Spacer(Modifier.width(8.dp))
                    if (invested > 0) Text(Money.pct(gain / invested * 100, 1).let { if (gain >= 0) "+$it" else it }, style = MaterialTheme.typography.labelLarge,
                        color = if (gain >= 0) Brand.Gain else Brand.Loss, modifier = Modifier.padding(bottom = 3.dp))
                }
                if (noCost > 0) {
                    Spacer(Modifier.height(6.dp))
                    Text("● $noCost assets have no invested amount, so they're left out of P&L", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (searching) item("search") {
            OutlinedTextField(
                ui.query, vm::setQuery, singleLine = true, placeholder = { Text("Search name, type, bank…") },
                leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
            )
        }
        item("filters") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(selected = ui.bucket == null, onClick = { vm.setBucket(null) }, label = { Text("All") }) }
                    items(Wealth.groups(s.assets).map { it.bucket }.sortedBy { it.ordinal }) { b ->
                        FilterChip(selected = ui.bucket == b, onClick = { vm.setBucket(b) }, label = { Text(b.label) },
                            leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(b.color())) })
                    }
                }
                Box {
                    IconButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.SwapVert, "Sort") }
                    DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                        AssetSort.entries.forEach { o ->
                            DropdownMenuItem(
                                text = { Text(o.label, fontWeight = if (o == ui.sort) FontWeight.Bold else null) },
                                onClick = { vm.setSort(o); sortMenu = false },
                            )
                        }
                    }
                }
            }
        }
        if (ui.groups.isEmpty()) {
            item("empty") {
                EmptyState(Icons.AutoMirrored.Filled.TrendingUp, if (ui.query.isBlank()) "No assets yet" else "Nothing matches",
                    "Add mutual funds, stocks, EPF, NPS, gold, property and bank balances.") { TextButton(onClick = onAdd) { Text("Add asset") } }
            }
        }
        items(ui.groups, key = { it.bucket.name }) { g ->
            val open = g.bucket.name in expanded || ui.query.isNotBlank() || ui.bucket != null
            val toggleUsd: (Boolean) -> Unit = { on -> vm.setUsdView(on) }
            BucketCard(
                g, open, onToggle = { expanded = if (g.bucket.name in expanded) expanded - g.bucket.name else expanded + g.bucket.name }, onOpenAsset = onOpenAsset,
                // US investments: switch between ₹ and $
                usdInr = if (g.bucket == Bucket.US && ui.usdView) ui.usdInr else null,
                onUsdView = if (g.bucket == Bucket.US) toggleUsd else null, usdView = ui.usdView,
            )
        }
    }
}

@Composable
private fun Caption(text: String) =
    Text(text, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)

@Composable
private fun BucketCard(
    g: BucketGroup, open: Boolean, onToggle: () -> Unit, onOpenAsset: (Long) -> Unit,
    /** Set when amounts show in dollars (today's rate, or each holding's own). */
    usdInr: Double? = null,
    onUsdView: ((Boolean) -> Unit)? = null,
    usdView: Boolean = false,
) {
    val hide = LocalHideAmounts.current
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceContainer)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f), shape),
    ) {
        Row(Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 12.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(g.bucket.color().copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                Icon(g.bucket.icon(), null, tint = g.bucket.color(), modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Text(g.bucket.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 8.dp, vertical = 2.dp)) {
                Text("${g.assets.size}", style = MaterialTheme.typography.labelMedium)
            }
            Spacer(Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                if (usdInr != null) {
                    Text(if (hide) "$ •••" else Usd.format(g.assets.sumOf { Usd.current(it, usdInr) }), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                } else {
                    MoneyText(g.current, compact = true, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                g.gainPct?.let { PctTrend(it) }
            }
        }
        if (onUsdView != null) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Show in", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(8.dp))
                FilterChip(selected = !usdView, onClick = { onUsdView(false) }, label = { Text("₹ INR") })
                Spacer(Modifier.width(6.dp))
                FilterChip(selected = usdView, onClick = { onUsdView(true) }, label = { Text("$ USD") })
            }
        }
        AnimatedVisibility(open) {
            Column {
                g.assets.forEach { va ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    AssetLine(va, usdInr) { onOpenAsset(va.asset.id) }
                }
            }
        }
    }
}

@Composable
private fun PctTrend(p: Double) {
    val up = p >= 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(if (up) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown, null, tint = if (up) Brand.Gain else Brand.Loss, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(3.dp))
        Text((if (up) "+" else "") + Money.pct(p, 1), style = MaterialTheme.typography.labelMedium, color = if (up) Brand.Gain else Brand.Loss)
    }
}

@Composable
private fun AssetLine(va: ValuedAsset, usdInr: Double? = null, onClick: () -> Unit) {
    val a = va.asset
    val v = va.valuation
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(a.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(a.type.shortLabel, a.institution.takeIf { it.isNotBlank() }, if (a.isRestricted) "not for emergencies" else null).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            FreshBadge(a)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (usdInr != null) {
                Text(if (LocalHideAmounts.current) "$ •••" else Usd.format(Usd.current(va, usdInr)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            } else {
                MoneyText(v.current, compact = true, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            }
            when {
                a.type == AssetType.ESOP_RSU && v.potential > 0 -> Text("+${if (LocalHideAmounts.current) "•••" else Money.compact(v.potential)} unvested",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                v.gainPct != null -> Text((if (v.gain >= 0) "+" else "") + Money.pct(v.gainPct!!, 1), style = MaterialTheme.typography.labelMedium,
                    color = if (v.gain >= 0) Brand.Gain else Brand.Loss)
                else -> Text("no cost", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ====================================================================== Liabilities

@Composable
private fun LiabilitiesTab(s: PortfolioSummary, onOpenLoan: (Long) -> Unit, onOpenLoans: () -> Unit) {
    var desc by rememberSaveable { mutableStateOf(true) }
    val loans = if (desc) s.liabilities.sortedByDescending { it.status.outstanding } else s.liabilities.sortedBy { it.status.outstanding }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item("total") {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Caption("TOTAL LIABILITIES")
                    Spacer(Modifier.weight(1f))
                    MoneyText(s.totalLiabilities, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Brand.Loss)
                }
                if (s.monthlyEmi > 0) {
                    Spacer(Modifier.height(6.dp))
                    Row {
                        Text("Monthly EMIs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        MoneyText(s.monthlyEmi, compact = true, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        if (loans.isEmpty()) {
            item("empty") { EmptyState(Icons.Filled.AccountBalance, "No loans", "Add a home, car or personal loan to track what's left and when it ends.") { TextButton(onClick = onOpenLoans) { Text("Add loan") } } }
            return@LazyColumn
        }
        item("sort") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { desc = !desc }) {
                    Icon(Icons.Filled.SwapVert, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Outstanding ${if (desc) "↓" else "↑"}")
                }
            }
        }
        item("list") {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Caption("NAME"); Spacer(Modifier.weight(1f)); Caption("OUTSTANDING")
                }
                loans.forEach { vl ->
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    LoanLine(vl) { onOpenLoan(vl.liability.id) }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Text("${loans.size}/${s.liabilities.size} liabilities", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
            }
        }
    }
}

@Composable
private fun LoanLine(vl: ValuedLiability, onClick: () -> Unit) {
    val l = vl.liability
    val st = vl.status
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(6.dp))
        IconBadge(l.type.icon(), Color(0xFF3B82F6))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(l.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(horizontal = 6.dp, vertical = 1.dp)) {
                    Text(if (st.usingStatement) "Statement" else "Tracked", style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    listOfNotNull(l.type.label, st.currentRate.takeIf { it > 0 }?.let { Money.pct(it, 2) }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(120.dp)) {
            MoneyText(st.outstanding, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Brand.Loss)
            Spacer(Modifier.height(6.dp))
            ProgressBar((st.principalRepaidPct / 100).toFloat().coerceIn(0f, 1f), Brand.Gain)
            Text("${Money.pct(st.principalRepaidPct, 0)} repaid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ====================================================================== Insights

@Composable
private fun InsightsTab(ui: WealthUi, s: PortfolioSummary, onOpenAsset: (Long) -> Unit, healthCard: @Composable () -> Unit) {
    var sub by rememberSaveable { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segments(listOf("Investments", "Snapshots"), sub) { sub = it }
        if (sub == 0) {
            healthCard()
            val costed = s.assets.filter { it.valuation.invested > 0 }
            val invested = costed.sumOf { it.valuation.invested }
            val gain = costed.sumOf { it.valuation.gain }
            SectionCard {
                Caption("CURRENT VALUE")
                MoneyText(s.totalAssets, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("As of ${Dates.short(LocalDate.now())} · tap ⟳ on Home to refresh prices", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(Modifier.padding(vertical = 12.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Row {
                    Column(Modifier.weight(1f)) { Caption("INVESTED"); MoneyText(invested, compact = true, style = MaterialTheme.typography.titleMedium) }
                    Column(Modifier.weight(1f)) {
                        Caption("OVERALL GAIN")
                        GainText(gain, if (invested > 0) gain / invested * 100 else null, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
            MonthlyInvestmentsCard(ui.monthly)
            Performers(s, onOpenAsset)
        } else {
            SnapshotsView(ui.snapshots)
        }
    }
}

@Composable
private fun MonthlyInvestmentsCard(monthly: List<Pair<YearMonth, Double>>) {
    var picked by remember(monthly) { mutableStateOf(monthly.indexOfLast { it.second > 0 }.takeIf { it >= 0 }) }
    val total = monthly.sumOf { it.second }
    val active = monthly.count { it.second > 0 }
    val hide = LocalHideAmounts.current
    fun amt(v: Double) = if (hide) "•••" else Money.compact(v)
    SectionCard(title = "Monthly investments") {
        Text(
            if (total <= 0) "No investment buys in the last 12 months. Payments tagged Investment or DIGI Gold show here."
            else "${amt(total)} in the last 12 months, about ${amt(total / active.coerceAtLeast(1))} in months you invested",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (total > 0) {
            Spacer(Modifier.height(12.dp))
            val max = monthly.maxOf { it.second }
            val barColor = Color(0xFF6366F1)
            Canvas(
                Modifier.fillMaxWidth().height(150.dp).pointerInput(monthly) {
                    detectTapGestures { o -> picked = (o.x / (size.width / monthly.size)).toInt().coerceIn(0, monthly.lastIndex) }
                },
            ) {
                val slot = size.width / monthly.size
                val bw = slot * 0.45f
                monthly.forEachIndexed { i, (_, v) ->
                    if (v <= 0) return@forEachIndexed
                    val h = (v / max).toFloat() * size.height * 0.95f
                    drawRoundRect(
                        if (i == picked) barColor else barColor.copy(alpha = 0.5f),
                        topLeft = Offset(i * slot + (slot - bw) / 2, size.height - h), size = Size(bw, h), cornerRadius = CornerRadius(bw / 3),
                    )
                }
            }
            Row(Modifier.fillMaxWidth()) {
                monthly.forEachIndexed { i, (m, _) ->
                    Text(
                        if (i % 3 == 0 || i == monthly.lastIndex) m.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + (m.year % 100) else "",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            picked?.let { i ->
                val (m, v) = monthly[i]
                Spacer(Modifier.height(10.dp))
                Text("${m.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${m.year % 100}: ${amt(v)}", style = MaterialTheme.typography.titleMedium)
            }
            Spacer(Modifier.height(6.dp))
            Text("From payments tagged Investment and DIGI Gold. Sales are not subtracted.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Performers(s: PortfolioSummary, onOpenAsset: (Long) -> Unit) {
    val costed = s.assets.filter { it.valuation.invested > 0 && it.valuation.gainPct != null }
    if (costed.size < 2) return
    val best = costed.sortedByDescending { it.valuation.gainPct }.take(3)
    val worst = costed.sortedBy { it.valuation.gainPct }.take(3).filter { it !in best }
    SectionCard(title = "Best & worst performers") {
        (best + worst).forEach { va ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpenAsset(va.asset.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBadge(va.asset.assetClass.icon(), Bucket.display(va.asset).color())
                Spacer(Modifier.width(10.dp))
                Text(va.asset.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                GainText(va.valuation.gain, va.valuation.gainPct)
            }
        }
    }
    SectionCard(title = "Biggest holdings") {
        s.assets.take(5).forEach { va ->
            Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpenAsset(va.asset.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(Bucket.display(va.asset).color()))
                Spacer(Modifier.width(10.dp))
                Text(va.asset.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${Wealth.pct(va.valuation.current, s.totalAssets)}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                MoneyText(va.valuation.current, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun SnapshotsView(snaps: List<NetWorthSnapshot>) {
    if (snaps.size < 2) {
        SectionCard(title = "Net worth snapshots") {
            Text("A snapshot is saved each day you open the app. Come back in a few days to see the trend.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val last = snaps.maxBy { it.date }
    val first = snaps.minBy { it.date }
    SectionCard(title = "Net worth") {
        MoneyText(last.netWorth, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        GainText(last.netWorth - first.netWorth, if (first.netWorth > 0) (last.netWorth - first.netWorth) / first.netWorth * 100 else null)
        Text("since ${Dates.short(first.date)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        AreaLineChart(snaps.sortedBy { it.date }.map { it.netWorth.toFloat() }, Brand.Gain, Modifier.fillMaxWidth().height(140.dp))
    }
    SectionCard(title = "Month-end snapshots") {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Caption("MONTH"); Spacer(Modifier.weight(1f)); Caption("NET WORTH · CHANGE")
        }
        Wealth.monthEnds(snaps).take(12).forEach { (sn, change) ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${sn.date.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH)} ${sn.date.year}", style = MaterialTheme.typography.bodyMedium)
                    Text("Assets ${if (LocalHideAmounts.current) "•••" else Money.compact(sn.totalAssets)} · Loans ${if (LocalHideAmounts.current) "•••" else Money.compact(sn.totalLiabilities)}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(sn.netWorth, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    change?.let { GainText(it, null) }
                }
            }
        }
    }
}

// ====================================================================== Allocation

@Composable
private fun AllocationTab(ui: WealthUi, s: PortfolioSummary, vm: WealthViewModel, onOpenForeign: () -> Unit) {
    var sub by rememberSaveable { mutableStateOf(0) }
    var editing by remember { mutableStateOf(false) }
    // only what you can invest and rebalance: not your home, vehicles, EPF/PPF/NPS or meal/metro cards
    val actual = Wealth.byBucket(Wealth.investable(s.assets))
    val rows = Wealth.allocation(actual, ui.target)
    val off = Wealth.offTarget(rows)
    val total = actual.values.sum()
    val excluded = s.totalAssets - total
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Segments(listOf("Allocation", "Geography", "SIP"), sub) { sub = it }
        when (sub) {
            0 -> {
                SectionCard(title = "Target Allocation", trailing = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!ui.customTarget) Box(Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFEAB308).copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                            Text(ui.age?.let { "For age $it" } ?: "Default", style = MaterialTheme.typography.labelSmall, color = Color(0xFFB8860B))
                        }
                        TextButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("Edit") }
                    }
                }) {
                    StackedBar(ui.target.filterValues { it > 0 }.map { (b, v) -> Slice(v.toFloat(), b.color()) }, height = 12.dp)
                    Spacer(Modifier.height(10.dp))
                    Legend(ui.target.filterValues { it > 0 }.map { (b, v) -> Triple(b, "${v.toInt()}%", null) })
                    if (!ui.customTarget) Text(
                        if (ui.age != null) "Starting point for age ${ui.age}: equity about 100 − age, 10% gold, 5% cash, rest debt. Edit to suit you."
                        else "Add your birth year in Settings › Profile for a target that fits your age.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                SectionCard(title = "Investable assets") {
                    MoneyText(total, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    if (excluded > 0.5) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text("Not counted: ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(excluded, compact = true, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        "Your home, vehicles, EPF / PPF / NPS (locked till retirement) and meal / metro card balances are part of net worth, but you can't rebalance them, so they're left out here.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                    )
                }
                SectionCard(title = "Current Allocation") {
                    AlertBox(off.size)
                    Spacer(Modifier.height(14.dp))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DonutChart(actual.entries.sortedBy { it.key.ordinal }.map { Slice(it.value.toFloat(), it.key.color()) }, size = 170.dp, thickness = 22.dp) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                MoneyText(total, compact = true, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    actual.entries.sortedBy { it.key.ordinal }.forEach { (b, v) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(b.color()))
                            Spacer(Modifier.width(10.dp))
                            Text(b.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(Money.pct(v / total * 100, 1), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(14.dp))
                            MoneyText(v, compact = true, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(72.dp))
                        }
                    }
                }
                SectionCard(title = "Target vs Actual") {
                    Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
                        Caption("CLASS"); Spacer(Modifier.weight(1f)); Caption("TARGET · ACTUAL · DIFF")
                    }
                    rows.forEach { r -> TargetRow(r) }
                    Spacer(Modifier.height(6.dp))
                    Text("Off by more than ${Wealth.REBALANCE_BAND.toInt()} points needs rebalancing. Amounts show what to add or reduce to reach the target.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            1 -> {
                val geo = Wealth.geography(s.assets)
                val gTotal = geo.sumOf { it.second }
                SectionCard(title = "Geography") {
                    if (geo.isEmpty()) { Text("No holdings yet", style = MaterialTheme.typography.bodySmall); return@SectionCard }
                    val colors = listOf(Color(0xFFF59342), Color(0xFF3B82F6))
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        DonutChart(geo.mapIndexed { i, (_, v) -> Slice(v.toFloat(), colors[i % 2]) }, size = 160.dp) {
                            MoneyText(gTotal, compact = true, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    geo.forEachIndexed { i, (name, v) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(colors[i % 2]))
                            Spacer(Modifier.width(10.dp))
                            Text(name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text("${Wealth.pct(v, gTotal)}%", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(14.dp))
                            MoneyText(v, compact = true, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text("International = US stocks, international funds and anything held in another currency.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton(onClick = onOpenForeign) { Text("Foreign investments & remittances (LRS) ›") }
                }
            }
            else -> {
                val sips = s.assets.mapNotNull { va -> va.asset.extras["sipAmount"]?.toDoubleOrNull()?.takeIf { it > 0 }?.let { va to it } }.sortedByDescending { it.second }
                SectionCard(title = "SIPs") {
                    if (sips.isEmpty()) {
                        Text("No SIPs yet. Open a mutual fund and enter its monthly SIP amount.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        return@SectionCard
                    }
                    Row {
                        Column(Modifier.weight(1f)) { Caption("MONTHLY"); MoneyText(sips.sumOf { it.second }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold) }
                        Column(Modifier.weight(1f)) { Caption("PER YEAR"); MoneyText(sips.sumOf { it.second } * 12, compact = true, style = MaterialTheme.typography.titleLarge) }
                    }
                    Spacer(Modifier.height(10.dp))
                    sips.forEach { (va, amt) ->
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(va.asset.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            MoneyText(amt, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
    if (editing) TargetDialog(ui.target, ui.age, onDismiss = { editing = false }, onSave = { vm.saveTarget(it); editing = false })
}

@Composable
private fun AlertBox(offCount: Int) {
    val bad = offCount > 0
    val tint = if (bad) Brand.Loss else Brand.Gain
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.08f)).padding(start = 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(4.dp).height(56.dp).background(tint))
        Spacer(Modifier.width(12.dp))
        Icon(if (bad) Icons.Filled.Warning else Icons.Filled.CheckCircle, null, tint = tint)
        Spacer(Modifier.width(10.dp))
        Text(
            if (bad) "Needs rebalancing. $offCount ${if (offCount == 1) "category is" else "categories are"} off by over ${Wealth.REBALANCE_BAND.toInt()}%."
            else "On target. Every category is within ${Wealth.REBALANCE_BAND.toInt()}% of your plan.",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 10.dp, horizontal = 2.dp),
        )
    }
}

@Composable
private fun TargetRow(r: AllocRow) {
    val off = abs(r.diffPct) > Wealth.REBALANCE_BAND
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(r.bucket.color()))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(r.bucket.label, style = MaterialTheme.typography.bodyMedium)
            if (off) Text(
                (if (r.move > 0) "Add " else "Reduce ") + (if (LocalHideAmounts.current) "•••" else Money.compact(abs(r.move))),
                style = MaterialTheme.typography.labelSmall, color = if (r.move > 0) Brand.Gain else Brand.Loss,
            )
        }
        Text("${r.targetPct.toInt()}%", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(40.dp))
        Text(Money.pct(r.actualPct, 1), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(52.dp))
        Text(
            (if (r.diffPct >= 0) "+" else "") + Money.pct(r.diffPct, 1), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold,
            color = if (!off) MaterialTheme.colorScheme.onSurfaceVariant else if (r.diffPct > 0) Color(0xFFF59342) else Brand.Loss,
            modifier = Modifier.width(56.dp),
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun Legend(items: List<Triple<Bucket, String, String?>>) {
    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { (b, v, _) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(b.color()))
                Spacer(Modifier.width(6.dp))
                Text(b.label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(4.dp))
                Text(v, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun TargetDialog(current: Map<Bucket, Double>, age: Int?, onDismiss: () -> Unit, onSave: (Map<Bucket, Double>?) -> Unit) {
    val buckets = Wealth.INVESTABLE
    val values = remember { mutableStateOf<Map<Bucket, String>>(buckets.associateWith { (current[it] ?: 0.0).toInt().toString() }) }
    val parsed: Map<Bucket, Double> = values.value.mapValues { (_, v) -> v.toDoubleOrNull() ?: 0.0 }
    val sum = parsed.values.sum()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Target allocation") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                buckets.forEach { b ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(RoundedCornerShape(2.dp)).background(b.color()))
                        Spacer(Modifier.width(8.dp))
                        Text(b.label, modifier = Modifier.weight(1f))
                        OutlinedTextField(
                            values.value.getValue(b), { v -> values.value = values.value + (b to v.filter { it.isDigit() }.take(3)) },
                            singleLine = true, suffix = { Text("%") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(96.dp),
                        )
                    }
                }
                Text(
                    "Total ${sum.toInt()}%" + if (abs(sum - 100) > 0.5) " · must add up to 100%" else " ✓",
                    color = if (abs(sum - 100) > 0.5) Brand.Loss else Brand.Gain, style = MaterialTheme.typography.labelLarge,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onSave(parsed.filterValues { it > 0 }) }, enabled = abs(sum - 100) <= 0.5) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(null) }) { Text(if (age != null) "Use age $age default" else "Reset to default") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun Segments(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    SingleChoiceSegmentedButtonRow {
        labels.forEachIndexed { i, l ->
            SegmentedButton(selected = selected == i, onClick = { onSelect(i) }, shape = SegmentedButtonDefaults.itemShape(i, labels.size)) { Text(l, maxLines = 1) }
        }
    }
}

/** "price as of 3 Dec" / "estimate" under a holding; amber when the value is old. */
@Composable
internal fun FreshBadge(a: com.wealthvault.app.domain.model.Asset) {
    val f = remember(a.updatedAt, a.currentPrice, a.extras) { com.wealthvault.app.domain.calc.Fresh.of(a, LocalDate.now()) } ?: return
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
        if (f.stale) {
            Icon(Icons.Filled.Schedule, null, tint = Brand.Gold, modifier = Modifier.size(12.dp))
            Spacer(Modifier.width(3.dp))
        }
        Text(
            (if (f.estimated) "≈ " else "") + f.label + if (f.stale) " · old" else "",
            style = MaterialTheme.typography.labelSmall,
            color = if (f.stale) Brand.Gold else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1,
        )
    }
}
