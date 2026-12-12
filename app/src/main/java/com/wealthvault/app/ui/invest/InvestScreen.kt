package com.wealthvault.app.ui.invest

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.invest.Performance
import com.wealthvault.app.domain.invest.PriceAlert
import com.wealthvault.app.domain.invest.RiskQuiz
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.theme.LocalHideAmounts
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.StackedBar
import com.wealthvault.app.ui.components.Slice
import com.wealthvault.app.ui.components.masked
import com.wealthvault.app.ui.theme.Brand
import java.util.Locale

private fun pct(v: Double?): String = v?.let { (if (it >= 0) "+" else "") + String.format(Locale.ENGLISH, "%.2f%%", it) } ?: "—"
private fun num(v: Double?, d: Int = 2): String = v?.let { String.format(Locale.ENGLISH, "%,.${d}f", it) } ?: "—"
private fun rs(v: Double?): String = v?.let { "₹" + num(it) } ?: "—"
private fun tone(v: Double?) = if (v == null) Color.Unspecified else if (v >= 0) Brand.Gain else Brand.Loss

/** Trial Invest tab. Shows analysis only: no recommendations to buy or sell, and no orders. */
@Composable
fun InvestScreen(onOpenKite: () -> Unit, vm: InvestViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val results by vm.searchResults.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.messageShown() } }

    var alertFor by remember { mutableStateOf<String?>(null) }
    var quiz by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf<String?>(null) }

    val notifyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importHoldings(uri) }

    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = true,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = { AppTopBar("Invest") { IconButton(onClick = vm::refresh) { Icon(Icons.Filled.Refresh, "Refresh prices") } } },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 4.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "note") {
                    Text(
                        "Analysis to help you decide. Nothing here tells you what to buy or sell, and nothing places trades.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item(key = "surplus") { SurplusDetail(ui) }
                item(key = "kite") {
                    KiteCard(ui.kite, onOpenKite = onOpenKite, onRefresh = vm::refreshKite, onImport = {
                        fileLauncher.launch(arrayOf(
                            "text/csv", "text/comma-separated-values", "text/plain", "application/csv",
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/octet-stream",
                        ))
                    })
                }
                item(key = "watch-head") {
                    SectionCard(title = "Watchlist (NSE)") {
                        OutlinedTextField(
                            value = query, onValueChange = { query = it; vm.search(it) },
                            leadingIcon = { Icon(Icons.Filled.Search, null) },
                            placeholder = { Text("Add a stock: name or NSE symbol") },
                            singleLine = true, modifier = Modifier.fillMaxWidth(),
                        )
                        results.take(8).forEach { (sym, name) ->
                            Row(
                                Modifier.fillMaxWidth().clickable { vm.addToWatchlist(sym, name); query = "" }.padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(sym, style = MaterialTheme.typography.titleSmall)
                                    if (name.isNotBlank()) Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Icon(Icons.Filled.Add, "Add $sym")
                            }
                        }
                        if (ui.loaded && ui.watch.isEmpty() && results.isEmpty()) {
                            Spacer(Modifier.height(8.dp))
                            Text("Add stocks to see their price, past performance and basic numbers such as P/E and dividend yield.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                ui.watch.forEach { row ->
                    item(key = "w-" + row.item.symbol) {
                        WatchCard(row, expanded = open == row.item.symbol, onToggle = { open = if (open == row.item.symbol) null else row.item.symbol },
                            onAlert = {
                                if (Build.VERSION.SDK_INT >= 33) notifyPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                alertFor = row.item.symbol
                            },
                            onRemove = { vm.removeFromWatchlist(row.item.symbol) })
                    }
                }
                item(key = "alerts") { AlertsCard(ui.alerts, vm::rearmAlert, vm::deleteAlert) }
                item(key = "quiz") { QuizCard(ui, onStart = { quiz = true }, onClear = vm::clearQuiz) }
                item(key = "source") {
                    Text(
                        "Prices and numbers come from NSE's free public data service and are delayed by a few minutes. NSE sends some numbers only for some stocks; a dash means it didn't send that one.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        alertFor?.let { sym ->
            val current = ui.watch.firstOrNull { it.item.symbol == sym }?.view?.quote?.lastPrice
            AlertDialogFor(sym, current, onDismiss = { alertFor = null }, onSave = { vm.addAlert(sym, it); alertFor = null })
        }
        if (quiz) QuizDialog(ui.quizAnswers, onDismiss = { quiz = false }, onSave = { vm.saveQuiz(it); quiz = false })
    }
}

// ====================================================================== surplus

@Composable
private fun SurplusDetail(ui: InvestUi) {
    SectionCard(title = "Monthly surplus") {
        val s = ui.surplus
        if (s == null) {
            Text("Once the Money tab has a full month with income, this shows what's left each month after spending and the investing you already do.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        MoneyText(s.monthly, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = tone(s.monthly))
        Text(
            "A month, on average over " + (if (s.months.size == 1) "last month" else "the last ${s.months.size} months") +
                (s.pctOfIncome?.let { " · " + String.format(Locale.ENGLISH, "%.0f%% of income", it) } ?: ""),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        Line("Income", masked(Money.inr(s.avgIncome)))
        Line("Spending", masked("− " + Money.inr(s.avgSpend)))
        Line("Already investing (SIPs, Zerodha, NPS…)", masked("− " + Money.inr(s.avgInvested)))
        if (s.monthly < 0) {
            Spacer(Modifier.height(6.dp))
            Text("Spending and investing are above income in these months.", style = MaterialTheme.typography.bodySmall, color = Brand.Loss)
        }
        Spacer(Modifier.height(6.dp))
        Text("From your Money tab transactions. Keep your emergency fund topped up before counting this as free to invest.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun Line(label: String, value: String, valueColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

// ====================================================================== Zerodha

@Composable
private fun KiteCard(k: KiteUi, onOpenKite: () -> Unit, onRefresh: () -> Unit, onImport: () -> Unit) {
    SectionCard(title = "Zerodha") {
        val acct = k.account
        when {
            acct != null -> {
                Line("User ID", acct.userId)
                acct.userName?.let { Line("Name", it) }
                Line("Available balance", masked(acct.available?.let { Money.inr(it, 2) } ?: "—"))
                acct.used?.takeIf { it > 0 }?.let { Line("Margin used", masked(Money.inr(it, 2))) }
            }
            k.loggedIn -> {
                Text(k.accountError ?: "Reading your Kite account…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onRefresh) { Text("Try again") }
            }
            else -> {
                Text(
                    if (k.configured) "Not connected today. Kite logins end at 6 AM, so log in again on the Kite screen to see your user ID and balance."
                    else "Not connected. Your user ID and balance need a Kite Connect API key (Zerodha's free Personal plan). You can still upload your holdings file below without a key.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                TextButton(onClick = onOpenKite) { Text(if (k.configured) "Log in on the Kite screen ›" else "Set up Kite ›") }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        if (k.holdings.isEmpty()) {
            Text("No Zerodha holdings yet. Upload the holdings file from Kite or Console (.xlsx or .csv).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val pl = k.current - k.invested
            Line("Holdings", "${k.holdings.size}")
            Line("Invested", masked(Money.inr(k.invested)))
            Line("Current value", masked(Money.inr(k.current)))
            Line("Profit / loss", masked((if (pl >= 0) "+" else "") + Money.inr(pl)) + (if (k.invested > 0) "  " + pct(pl / k.invested * 100) else ""), tone(pl))
            Spacer(Modifier.height(6.dp))
            k.holdings.take(5).forEach { h ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                    Text(h.name, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(masked(Money.compact(h.current)), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.width(8.dp))
                    Text(if (h.invested > 0) pct((h.current - h.invested) / h.invested * 100) else "—", style = MaterialTheme.typography.bodySmall,
                        color = tone(h.current - h.invested), modifier = Modifier.width(64.dp))
                }
            }
            if (k.holdings.size > 5) Text("and ${k.holdings.size - 5} more on the Wealth tab", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (k.lastImport.isNotBlank()) Text("Last update: ${k.lastImport}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = onImport, enabled = !k.busy) { Text("Upload holdings file") }
            if (k.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        }
        Text("Read-only. The file stays on this phone and also updates your Wealth tab, like the Kite screen's import.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ====================================================================== watchlist

@Composable
private fun WatchCard(row: WatchRow, expanded: Boolean, onToggle: () -> Unit, onAlert: () -> Unit, onRemove: () -> Unit) {
    val q = row.view?.quote
    val f = row.view?.fundamentals
    SectionCard(onClick = onToggle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(row.item.symbol, style = MaterialTheme.typography.titleSmall)
                val name = q?.name ?: row.item.name
                if (name.isNotBlank()) Text(name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                when {
                    q != null -> {
                        Text(rs(q.lastPrice), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(pct(q.pChange) + " today", style = MaterialTheme.typography.labelMedium, color = tone(q.pChange))
                    }
                    row.loading -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else -> Text(row.error ?: "No price", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error, maxLines = 2)
                }
            }
        }
        if (!expanded) return@SectionCard
        Spacer(Modifier.height(10.dp))
        q?.let {
            Line("52-week range", if (it.yearLow != null && it.yearHigh != null) "${rs(it.yearLow)} – ${rs(it.yearHigh)}" else "—")
            if (it.yearLow != null && it.yearHigh != null && it.yearHigh > it.yearLow) {
                Line("Position in range", String.format(Locale.ENGLISH, "%.0f%% of the way up", (it.lastPrice - it.yearLow) / (it.yearHigh - it.yearLow) * 100))
            }
        }
        Text("Past performance", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
        PerformanceRows(row.performance, f?.change30d, f?.change365d)
        val since = row.item.addedPrice?.takeIf { it > 0 }?.let { a -> q?.lastPrice?.let { (it - a) / a * 100 } }
        if (since != null) Line("Since you added it", pct(since), tone(since))
        Text("Basic numbers", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp, bottom = 2.dp))
        Line("P/E", num(f?.pe))
        Line("Sector P/E", num(f?.sectorPe))
        Line("Dividend yield", f?.dividendYield?.let { String.format(Locale.ENGLISH, "%.2f%%", it) } ?: "—")
        Line("EPS", rs(f?.eps))
        Line("Book value", rs(f?.bookValue))
        Line("Market cap", f?.marketCapCr?.let { "₹" + num(it, 0) + " Cr" } ?: "—")
        Line("Face value", rs(f?.faceValue))
        f?.industry?.let { Line("Industry", it) }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onAlert) { Icon(Icons.Filled.NotificationsActive, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Price alert") }
            TextButton(onClick = onRemove) { Icon(Icons.Filled.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Remove") }
        }
    }
}

@Composable
private fun PerformanceRows(p: Performance?, ch30: Double?, ch365: Double?) {
    val m1 = p?.m1 ?: ch30
    val y1 = p?.y1 ?: ch365
    Line("1 month", pct(m1), tone(m1))
    Line("3 months", pct(p?.m3), tone(p?.m3))
    Line("6 months", pct(p?.m6), tone(p?.m6))
    Line("1 year", pct(y1), tone(y1))
    val src = when {
        p?.source == "NSE history" -> "From NSE's price history."
        listOf(p?.m3, p?.m6).all { it == null } -> "NSE didn't send price history, so longer periods fill in from the prices this app saves each day you open it."
        else -> "From prices this app saved on your phone."
    }
    Text(src, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

// ====================================================================== alerts

@Composable
private fun AlertsCard(alerts: List<PriceAlert>, onRearm: (Long) -> Unit, onDelete: (Long) -> Unit) {
    SectionCard(title = "Price alerts") {
        if (alerts.isEmpty()) {
            Text("Open a stock on your watchlist and tap Price alert. You'll get a notification when it reaches your price (checked every 15 minutes in market hours).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@SectionCard
        }
        alerts.forEach { a ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(a.describe(), style = MaterialTheme.typography.bodyMedium)
                    Text(
                        if (a.active) "Watching" else "Reached at ${rs(a.triggeredPrice)}",
                        style = MaterialTheme.typography.labelSmall, color = if (a.active) MaterialTheme.colorScheme.onSurfaceVariant else Brand.Gain,
                    )
                }
                if (!a.active) TextButton(onClick = { onRearm(a.id) }) { Text("Turn on again") }
                IconButton(onClick = { onDelete(a.id) }) { Icon(Icons.Filled.Delete, "Delete alert") }
            }
        }
    }
}

@Composable
private fun AlertDialogFor(symbol: String, current: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var text by remember { mutableStateOf("") }
    val target = text.replace(",", "").toDoubleOrNull()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Price alert for $symbol") },
        text = {
            Column {
                current?.let { Text("Now ${rs(it)}", style = MaterialTheme.typography.bodySmall) }
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text("Alert me at (₹)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                if (target != null && current != null) {
                    Text(if (target >= current) "You'll hear when it rises to this price." else "You'll hear when it falls to this price.",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = { TextButton(onClick = { target?.let(onSave) }, enabled = target != null && target > 0) { Text("Set alert") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ====================================================================== quiz

@Composable
private fun QuizCard(ui: InvestUi, onStart: () -> Unit, onClear: () -> Unit) {
    SectionCard(title = "Risk profile") {
        val p = ui.profile
        if (p == null) {
            Text("Six quick questions about time, income and how you'd feel about falls. It shows a common mix of stocks, mutual funds and fixed deposits for people with a similar profile.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onStart) { Text("Take the quiz") }
        } else {
            Text(p.label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(p.about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            val stocks = Color(0xFF2E6FD8); val funds = Brand.Gain; val fd = Brand.Gold
            StackedBar(listOf(Slice(p.stocksPct.toFloat(), stocks), Slice(p.fundsPct.toFloat(), funds), Slice(p.fdPct.toFloat(), fd)))
            Spacer(Modifier.height(8.dp))
            val split = ui.surplus?.monthly?.takeIf { it > 0 }?.let { RiskQuiz.split(p, it) }
            Line("Stocks (direct)", "${p.stocksPct}%" + (split?.let { "  ·  " + masked(Money.inr(it.first)) } ?: ""), stocks)
            Line("Mutual funds", "${p.fundsPct}%" + (split?.let { "  ·  " + masked(Money.inr(it.second)) } ?: ""), funds)
            Line("Fixed deposits", "${p.fdPct}%" + (split?.let { "  ·  " + masked(Money.inr(it.third)) } ?: ""), fd)
            if (split != null) Text("Amounts show how your monthly surplus would divide in this mix.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            Text(RiskQuiz.DISCLAIMER, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row {
                TextButton(onClick = onStart) { Text("Retake") }
                TextButton(onClick = onClear) { Text("Clear") }
            }
        }
    }
}

@Composable
private fun QuizDialog(previous: List<Int>?, onDismiss: () -> Unit, onSave: (List<Int>) -> Unit) {
    val answers = remember { mutableStateListOf<Int?>().apply { RiskQuiz.questions.indices.forEach { add(previous?.getOrNull(it)) } } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Risk profile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                RiskQuiz.questions.forEachIndexed { qi, q ->
                    Text("${qi + 1}. ${q.text}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = if (qi == 0) 0.dp else 12.dp, bottom = 4.dp))
                    q.options.forEachIndexed { oi, o ->
                        Row(
                            Modifier.fillMaxWidth().selectable(selected = answers[qi] == oi, onClick = { answers[qi] = oi }).padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = answers[qi] == oi, onClick = { answers[qi] = oi })
                            Text(o.text, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(answers.map { it!! }) }, enabled = answers.none { it == null }) { Text("See my profile") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
