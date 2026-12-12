package com.wealthvault.app.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import java.time.LocalDate
import androidx.compose.material3.TextButton
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.style.TextOverflow
import java.time.temporal.ChronoUnit
import com.wealthvault.app.domain.calc.Upcoming
import com.wealthvault.app.domain.calc.UpcomingKind
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Groups
import com.wealthvault.app.domain.calc.AttentionItem
import com.wealthvault.app.domain.calc.AttentionKind
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.AreaLineChart
import com.wealthvault.app.ui.components.ColorDot
import com.wealthvault.app.ui.components.DonutChart
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.GainText
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.Slice
import com.wealthvault.app.ui.components.icon
import com.wealthvault.app.ui.components.masked
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import java.time.LocalTime

@Composable
fun DashboardScreen(
    onOpenClass: (AssetClass) -> Unit,
    onOpenAsset: (Long) -> Unit,
    onOpenLoans: () -> Unit,
    onOpenInsurance: () -> Unit,
    onOpenGoals: () -> Unit,
    onAddAsset: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenMoney: () -> Unit,
    onOpenHealth: () -> Unit = {},
    onReview: () -> Unit = {},
    /** Opens Settings, optionally on a page (ACCOUNTS, SECURITY, BACKUP…). */
    onOpenSettings: (String?) -> Unit = {},
    onOpenGold: () -> Unit = {},
    vm: DashboardViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val gold by vm.gold.collectAsStateWithLifecycle()
    val health by vm.health.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.messageShown() } }

    val changes by vm.lastChanges.collectAsStateWithLifecycle()
    var showChanges by remember { mutableStateOf(false) }
    var customising by remember { mutableStateOf(false) }
    var reviewingFamily by remember { mutableStateOf(false) }
    val familyReviews by vm.familyReviews.collectAsStateWithLifecycle()

    val greeting = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = true,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                AppTopBar(title = listOfNotNull(greeting, ui.firstName).joinToString(", ")) {
                    IconButton(onClick = vm::refreshPrices, enabled = !refreshing) {
                        if (refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                        else Icon(Icons.Filled.Refresh, "Refresh mutual fund NAVs")
                    }
                    IconButton(onClick = vm::toggleHide) {
                        Icon(if (ui.hideAmounts) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (ui.hideAmounts) "Show amounts" else "Hide amounts")
                    }
                    IconButton(onClick = { customising = true }) { Icon(Icons.Filled.Tune, "Customise Home") }
                }
            },
        ) { padding ->
            val s = ui.summary
            when {
                ui.loading || s == null -> Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                s.assets.isEmpty() && s.liabilities.isEmpty() -> Box(Modifier.fillMaxSize().padding(padding)) {
                    EmptyState(
                        Icons.Filled.Add, "Let's build your net worth",
                        "Add your bank balance, EPF, mutual funds, stocks, gold and loans to see your complete financial picture.",
                    ) { Button(onClick = onAddAsset) { Text("Add your first asset") } }
                }
                else -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = 24.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // net worth first, then what needs you, then the cards in your order
                    item(key = "hero") { HeroCard(ui, s, onOpenLoans) }
                    item(key = "attention") {
                        val items = com.wealthvault.app.domain.calc.Attention.build(
                            LocalDate.now(), ui.bills, ui.upcoming, ui.toReview, ui.balanceGaps, ui.staleHoldings, health.alerts, ui.hideAmounts,
                            familyFrom = ui.familyFrom,
                        )
                        NeedsAttention(items, changes?.takeIf { !it.undone }, onShowChanges = { showChanges = true }) { kind ->
                            when (kind) {
                                AttentionKind.OVERDUE, AttentionKind.DUE_SOON -> onOpenExpenses()
                                AttentionKind.REVIEW -> onReview()
                                AttentionKind.FAMILY -> { vm.loadFamilyReviews(); reviewingFamily = true }
                                AttentionKind.BALANCE -> onOpenSettings("ACCOUNTS")
                                AttentionKind.STALE -> vm.refreshPrices()
                                AttentionKind.HEALTH -> onOpenHealth()
                            }
                        }
                    }
                    if (!ui.setupDismissed) item(key = "setup") { SetupChecklist(ui, vm, onOpenSettings) }
                    ui.cards.forEach { c ->
                        if (c == HomeCard.LOANS && s.liabilities.isEmpty()) return@forEach
                        item(key = c.name) {
                            if (c in ui.collapsed) {
                                CollapsedCard(c, if (c == HomeCard.GOLD) com.wealthvault.app.ui.gold.goldSummary(gold) else collapsedSummary(c, ui, s)) { vm.toggleCollapsed(c) }
                            } else when (c) {
                                HomeCard.MONEY -> MoneyCard(ui, onOpenMoney)
                                HomeCard.UPCOMING -> UpcomingCard(ui, onOpenExpenses, onOpenInsurance)
                                HomeCard.ALLOCATION -> AllocationCard(s, onOpenClass)
                                HomeCard.HOLDINGS -> TopHoldings(s, onOpenAsset)
                                HomeCard.BILLS -> BillsCard(ui, onOpenExpenses)
                                HomeCard.LOANS -> LoansCard(s, ui.hideAmounts, onOpenLoans)
                                HomeCard.GOLD -> com.wealthvault.app.ui.gold.GoldHomeCard(gold, onOpenGold)
                            }
                        }
                    }
                    item(key = "customise") {
                        TextButton(onClick = { customising = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Tune, null, Modifier.size(16.dp)); Spacer(Modifier.width(6.dp)); Text("Customise Home")
                        }
                    }
                }
            }
        }
        if (showChanges) changes?.let { c -> com.wealthvault.app.ui.sync.SyncChangesDialog(c, ui.hideAmounts, onUndo = vm::undoSync, onDismiss = { showChanges = false }) }
        if (reviewingFamily) familyReviews.firstOrNull()?.let { r ->
            com.wealthvault.app.ui.family.FamilyReviewDialog(
                r, ui.hideAmounts,
                onAccept = { rr, chosen -> vm.acceptShare(rr, chosen) },
                onIgnore = { rr -> vm.ignoreShare(rr) },
                onClose = { reviewingFamily = false },
            )
        }
        if (customising) CustomiseDialog(ui, onDismiss = { customising = false }) { order, hidden, collapsed ->
            vm.saveLayout(order, hidden, collapsed)
            customising = false
        }
    }
}

// ====================================================================== needs attention & setup

@Composable
private fun NeedsAttention(
    items: List<AttentionItem>,
    changes: com.wealthvault.app.data.sms.SyncChangeSet?,
    onShowChanges: () -> Unit,
    onOpen: (AttentionKind) -> Unit,
) {
    if (items.isEmpty() && changes == null) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.CheckCircle, null, tint = Brand.Gain, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Nothing needs your attention", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    SectionCard(title = "Needs attention") {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items.forEach { a ->
                val (icon, tint) = when (a.kind) {
                    AttentionKind.OVERDUE -> Icons.Filled.Warning to Brand.Loss
                    AttentionKind.DUE_SOON -> Icons.Filled.Event to MaterialTheme.colorScheme.primary
                    AttentionKind.REVIEW -> Icons.Filled.Category to Brand.Gold
                    AttentionKind.FAMILY -> Icons.Filled.Groups to MaterialTheme.colorScheme.primary
                    AttentionKind.BALANCE -> Icons.Filled.AccountBalance to Brand.Gold
                    AttentionKind.STALE -> Icons.Filled.Refresh to MaterialTheme.colorScheme.onSurfaceVariant
                    AttentionKind.HEALTH -> Icons.Filled.Shield to MaterialTheme.colorScheme.tertiary
                }
                AttentionRow(icon, tint, a.title, a.detail, a.urgent) { onOpen(a.kind) }
            }
            changes?.let { c ->
                AttentionRow(Icons.Filled.Sms, MaterialTheme.colorScheme.primary, "Last ${c.title.replaceFirstChar { it.lowercase() }}: ${c.count} change" + (if (c.count == 1) "" else "s"),
                    "See what changed · undo if something's wrong", false, onShowChanges)
            }
        }
    }
}

@Composable
private fun AttentionRow(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, title: String, detail: String, urgent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = if (urgent) Brand.Loss else Color.Unspecified, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SetupChecklist(ui: DashboardUi, vm: DashboardViewModel, onOpenSettings: (String?) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { tick++ }
    val sms = remember(tick) { vm.hasSmsPermission() }
    val notif = remember(tick) { androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled() }
    val smsLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { tick++ }
    val notifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { tick++ }
    val steps = com.wealthvault.app.domain.calc.Setup.steps(sms, ui.ownAccountsSet, notif, ui.appLock, ui.backedUp)
    if (steps.all { it.done }) return
    SectionCard(title = "Finish setting up", trailing = {
        TextButton(onClick = vm::dismissSetup) { Text("Hide") }
    }) {
        Text("${steps.count { it.done }} of ${steps.size} done", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        com.wealthvault.app.ui.components.ProgressBar(steps.count { it.done }.toFloat() / steps.size, Brand.Gain)
        Spacer(Modifier.height(6.dp))
        steps.forEach { st ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(enabled = !st.done) {
                    when (st.id) {
                        "sms" -> smsLauncher.launch(android.Manifest.permission.READ_SMS)
                        "notifications" -> if (android.os.Build.VERSION.SDK_INT >= 33) notifLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                            else context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        "accounts" -> onOpenSettings("ACCOUNTS")
                        "lock" -> onOpenSettings("SECURITY")
                        "backup" -> onOpenSettings("BACKUP")
                    }
                }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (st.done) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    if (st.done) "Done" else "Not done",
                    tint = if (st.done) Brand.Gain else MaterialTheme.colorScheme.outline, modifier = Modifier.size(22.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                        color = if (st.done) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified)
                    if (!st.done) Text(st.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (!st.done) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ====================================================================== customisable cards

@Composable
private fun CollapsedCard(c: HomeCard, summary: String, onExpand: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth().clickable(onClick = onExpand)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(c.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            Icon(Icons.Filled.ExpandMore, "Expand ${c.label}", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun collapsedSummary(c: HomeCard, ui: DashboardUi, s: PortfolioSummary): String {
    fun m(v: Double) = if (ui.hideAmounts) "•••" else Money.compact(v)
    return when (c) {
        HomeCard.MONEY -> ui.thisMonth?.let { "Spent ${m(it.spend)} of ${m(it.income)}" } ?: ""
        HomeCard.UPCOMING -> if (ui.upcoming.isEmpty()) "Nothing due" else "${ui.upcoming.size} due · ${m(ui.upcoming.sumOf { it.amount ?: 0.0 })}"
        HomeCard.ALLOCATION -> "${s.byClass.size} classes"
        HomeCard.HOLDINGS -> s.assets.firstOrNull()?.asset?.name.orEmpty()
        HomeCard.BILLS -> ui.bills?.let { "${m(it.paidThisMonth)} of ${m(it.dueThisMonth)} paid" } ?: ""
        HomeCard.LOANS -> m(s.totalLiabilities) + " owed"
        HomeCard.GOLD -> ""
    }
}

/** Show / hide, collapse and reorder Home's cards. */
@Composable
private fun CustomiseDialog(ui: DashboardUi, onDismiss: () -> Unit, onSave: (List<HomeCard>, Set<HomeCard>, Set<HomeCard>) -> Unit) {
    var order by remember { mutableStateOf(ui.cards + ui.hiddenCards.filter { it !in ui.cards }) }
    var hidden by remember { mutableStateOf(ui.hiddenCards) }
    var collapsed by remember { mutableStateOf(ui.collapsed) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Customise Home") },
        text = {
            Column {
                Text("Net worth and Needs attention always come first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                order.forEachIndexed { i, c ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.Checkbox(checked = c !in hidden, onCheckedChange = { on -> hidden = if (on) hidden - c else hidden + c })
                        Column(Modifier.weight(1f)) {
                            Text(c.label, style = MaterialTheme.typography.bodyMedium)
                            if (c !in hidden) Text(
                                if (c in collapsed) "Collapsed · tap to expand" else "Expanded",
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { collapsed = if (c in collapsed) collapsed - c else collapsed + c },
                            )
                        }
                        IconButton(onClick = { order = order.toMutableList().apply { add(i - 1, removeAt(i)) } }, enabled = i > 0) {
                            Icon(Icons.Filled.KeyboardArrowUp, "Move ${c.label} up")
                        }
                        IconButton(onClick = { order = order.toMutableList().apply { add(i + 1, removeAt(i)) } }, enabled = i < order.lastIndex) {
                            Icon(Icons.Filled.KeyboardArrowDown, "Move ${c.label} down")
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(order, hidden, collapsed) }) { Text("Save") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onSave(HomeCard.DEFAULT, emptySet(), emptySet()) }) { Text("Reset") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun HeroCard(ui: DashboardUi, s: PortfolioSummary, onOpenLoans: () -> Unit) {
    Box(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Brush.linearGradient(Brand.heroGradient)).padding(20.dp),
    ) {
        Column {
            Text("Net worth", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.labelLarge)
            MoneyText(s.netWorth, style = MaterialTheme.typography.displaySmall, color = Color.White, fontWeight = FontWeight.Bold)
            ui.monthChange?.let { (diff, pct) ->
                Text(
                    masked(Money.signedCompact(diff)) + (pct?.let { "  ${Money.pct(it, signed = true)}" } ?: "") + "  · 30 days",
                    color = if (diff >= 0) Color(0xFFB9F6CA) else Color(0xFFFFCDD2),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (ui.history.size >= 2) {
                Spacer(Modifier.height(12.dp))
                AreaLineChart(ui.history.map { it.netWorth.toFloat() } + s.netWorth.toFloat(), Color.White, Modifier.fillMaxWidth().height(64.dp))
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Text("Assets", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                    MoneyText(s.totalAssets, compact = true, color = Color.White, style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.weight(1f).clickable(onClick = onOpenLoans)) {
                    Text("Liabilities", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                    MoneyText(s.totalLiabilities, compact = true, color = Color.White, style = MaterialTheme.typography.titleLarge)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                    Text("Total gain", color = Color.White.copy(alpha = 0.75f), style = MaterialTheme.typography.labelMedium)
                    MoneyText(s.gain, compact = true, color = Color.White, style = MaterialTheme.typography.titleLarge)
                }
            }
        }
    }
}

@Composable
private fun AllocationCard(s: PortfolioSummary, onOpenClass: (AssetClass) -> Unit) {
    SectionCard(title = "Asset allocation") {
        val slices = s.byClass.map { (c, v) -> Slice(v.toFloat(), Brand.classColor(c)) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            DonutChart(slices, size = 140.dp, thickness = 18.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${s.byClass.size} classes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(s.totalAssets, compact = true, style = MaterialTheme.typography.titleMedium)
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                s.byClass.entries.take(6).forEach { (c, v) ->
                    Row(Modifier.fillMaxWidth().clickable { onOpenClass(c) }, verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(Brand.classColor(c))
                        Spacer(Modifier.width(8.dp))
                        Text(c.label.substringBefore(" ("), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f), maxLines = 1)
                        Text(Money.pct(v / s.totalAssets * 100, 0), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (s.byClass.size > 6) {
            Text("+${s.byClass.size - 6} more in Portfolio", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
        }
    }
}


@Composable
private fun MoneyCard(ui: DashboardUi, onOpen: () -> Unit) {
    val m = ui.thisMonth
    SectionCard(title = "This month's spending", onClick = onOpen, trailing = {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
        if (m == null) {
            Text(
                "See income, spending and savings rate. Bank and card SMS are read automatically each time you open the app.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Row(Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text("Income", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(m.income, compact = true, color = Brand.Gain, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f)) {
                Text("Spent", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(m.spend, compact = true, color = if (m.spend > m.income && m.income > 0) Brand.Loss else MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("Saved", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(m.saved, compact = true, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        if (m.income > 0) {
            Spacer(Modifier.height(10.dp))
            com.wealthvault.app.ui.components.ProgressBar((m.spend / m.income).toFloat().coerceIn(0f, 1f), if (m.spend > m.income) Brand.Loss else Brand.Gold)
            Text(
                "Savings rate ${Money.pct(m.savingsRate, 0)}" + (m.byCategory.firstOrNull()?.let { " · most on ${it.first.label.lowercase()}" } ?: ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
        }
        if (ui.trend.count { it.income > 0 || it.spend > 0 } > 1) {
            Spacer(Modifier.height(12.dp))
            Text("Income vs expenses · 6 months", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            com.wealthvault.app.ui.money.IncomeExpenseChart(ui.trend, Modifier.fillMaxWidth().height(120.dp))
        }
    }
}

@Composable
private fun BillsCard(ui: DashboardUi, onOpen: () -> Unit) {
    val b = ui.bills
    SectionCard(title = "Regular expenses", onClick = onOpen, trailing = {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
        if (b == null) {
            Text(
                "Track EMIs, maintenance, milk card, car cleaning and insurance — payments are ticked off automatically from bank SMS.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        val hide = ui.hideAmounts
        Text(
            "${if (hide) "•••" else Money.compact(b.paidThisMonth)} paid of ${if (hide) "•••" else Money.compact(b.dueThisMonth)} this month",
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(8.dp))
        com.wealthvault.app.ui.components.ProgressBar(if (b.dueThisMonth > 0) (b.paidThisMonth / b.dueThisMonth).toFloat() else 1f, Brand.Gain)
        if (b.overdueCount > 0) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = Brand.Loss, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("${b.overdueCount} overdue · ${if (hide) "•••" else Money.compact(b.overdueAmount)}", color = Brand.Loss, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun UpcomingCard(ui: DashboardUi, onOpenBills: () -> Unit, onOpenInsurance: () -> Unit) {
    var all by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val items = ui.upcoming
    SectionCard(title = "Upcoming payments · next 45 days", trailing = {
        if (items.isNotEmpty()) Text(
            (if (ui.hideAmounts) "•••" else Money.compact(items.sumOf { it.amount ?: 0.0 })),
            style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }) {
        if (items.isEmpty()) {
            Text(
                "Nothing due. Add DTH, internet, mobile and other bills in Money › Bills, and premiums with end dates in Insurance.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            (if (all) items else items.take(6)).forEach { e ->
                val (icon, tint) = upcomingStyle(e.kind)
                val days = ChronoUnit.DAYS.between(today, e.date)
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable {
                        when (e.kind) {
                            UpcomingKind.INSURANCE, UpcomingKind.POLICY_END -> onOpenInsurance()
                            else -> onOpenBills()
                        }
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(icon, tint)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(e.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${Dates.dayMonth(e.date)} · ${e.subtitle}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        // same colours as the widget: spending red, investing green, gold, money coming in
                        val tone = com.wealthvault.app.domain.calc.UpcomingLines.toneOf(e)
                        e.amount?.let {
                            MoneyText(
                                it, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                                color = when (tone) {
                                    com.wealthvault.app.domain.calc.PayTone.SPEND -> Brand.Loss
                                    com.wealthvault.app.domain.calc.PayTone.INVEST, com.wealthvault.app.domain.calc.PayTone.INCOMING -> Brand.Gain
                                    com.wealthvault.app.domain.calc.PayTone.GOLD -> Color(0xFFC59A2C)
                                    com.wealthvault.app.domain.calc.PayTone.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Text(
                            Upcoming.whenLabel(e.date, today), style = MaterialTheme.typography.labelSmall,
                            color = if (days <= 3) Brand.Loss else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            if (items.size > 6) {
                TextButton(onClick = { all = !all }) { Text(if (all) "Show less" else "Show all ${items.size}") }
            }
        }
    }
}

@Composable
private fun upcomingStyle(k: UpcomingKind): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color> = when (k) {
    UpcomingKind.SUBSCRIPTION -> Icons.Filled.Subscriptions to Color(0xFF8E5CD9)
    UpcomingKind.INTERNET -> Icons.Filled.Wifi to Color(0xFF1FA2C4)
    UpcomingKind.INSURANCE -> Icons.Filled.Shield to Color(0xFF12A27A)
    UpcomingKind.POLICY_END -> Icons.Filled.EventBusy to Brand.Loss
    UpcomingKind.EMI -> Icons.Filled.AccountBalance to Color(0xFFE8833A)
    UpcomingKind.MATURITY -> Icons.Filled.Savings to Color(0xFF2F6FDE)
    UpcomingKind.VEST -> Icons.Filled.TrendingUp to Color(0xFF2F6FDE)
    UpcomingKind.SIP -> Icons.Filled.Savings to Color(0xFFC59A2C)
    UpcomingKind.BILL, UpcomingKind.OTHER -> Icons.Filled.Receipt to MaterialTheme.colorScheme.primary
}

/** Each loan: outstanding, how much is repaid, EMI, rate, time left and the next EMI. */
@Composable
private fun LoansCard(s: PortfolioSummary, hide: Boolean, onOpen: () -> Unit) {
    val today = LocalDate.now()
    SectionCard(title = "Loans", onClick = onOpen, trailing = {
        Text(if (hide) "•••" else Money.compact(s.totalLiabilities), style = MaterialTheme.typography.labelLarge, color = Brand.Loss)
    }) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            s.liabilities.take(4).forEach { vl ->
                val l = vl.liability
                val st = vl.status
                val nextEmi = l.emiDay?.takeIf { st.emi > 0 }?.let { PortfolioSummary.nextDayOfMonth(today, it) }
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Filled.AccountBalance, Color(0xFFE8833A))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(l.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    l.lender.takeIf { it.isNotBlank() },
                                    st.currentRate.takeIf { it > 0 }?.let { "${Money.pct(it, 2)} p.a." },
                                    st.remainingMonths?.let { m -> if (m >= 12) "${m / 12}y ${m % 12}m left" else "$m months left" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            MoneyText(st.outstanding, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Brand.Loss)
                            Text("outstanding", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (st.principalRepaidPct > 0 || !l.type.isRevolving) {
                        Spacer(Modifier.height(8.dp))
                        com.wealthvault.app.ui.components.ProgressBar((st.principalRepaidPct / 100).toFloat().coerceIn(0f, 1f), Brand.Gain)
                        Spacer(Modifier.height(4.dp))
                        Row {
                            Text("${Money.pct(st.principalRepaidPct, 0)} repaid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                            Text(
                                listOfNotNull(
                                    st.emi.takeIf { it > 0 }?.let { "EMI ${if (hide) "•••" else Money.compact(it)}" },
                                    nextEmi?.let { "next ${Dates.dayMonth(it)}" },
                                    st.payoffDate?.let { "ends ${it.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH)} ${it.year}" },
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopHoldings(s: PortfolioSummary, onOpenAsset: (Long) -> Unit) {
    if (s.assets.isEmpty()) return
    SectionCard(title = "Top holdings") {
        s.assets.take(5).forEach { va ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpenAsset(va.asset.id) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBadge(va.asset.assetClass.icon(), Brand.classColor(va.asset.assetClass))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(va.asset.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
                    Text(va.asset.type.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Column(horizontalAlignment = Alignment.End) {
                    MoneyText(va.valuation.current, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (va.valuation.invested > 0) GainText(va.valuation.gain, va.valuation.gainPct)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
