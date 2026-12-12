package com.wealthvault.app.ui.expenses

import android.Manifest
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Apartment
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LocalCarWash
import androidx.compose.material.icons.filled.LocalDrink
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.sms.BankSmsReader
import com.wealthvault.app.domain.calc.BillsSummary
import com.wealthvault.app.domain.calc.ExpenseSchedule
import com.wealthvault.app.domain.calc.ExpenseState
import com.wealthvault.app.domain.calc.ExpenseStatus
import com.wealthvault.app.domain.calc.LiabilityCalc
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.model.ExpenseCategory
import com.wealthvault.app.domain.model.ExpenseFrequency
import com.wealthvault.app.domain.model.ExpensePayment
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.model.parseKeywords
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.DateField
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.LabeledValue
import com.wealthvault.app.ui.components.Pill
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

// ---------------------------------------------------------------------------- view model

data class ExpenseRow(val expense: RecurringExpense, val status: ExpenseStatus)

data class ExpensesUi(
    val loaded: Boolean = false,
    val rows: List<ExpenseRow> = emptyList(),
    val summary: BillsSummary? = null,
    val hideAmounts: Boolean = false,
    val loanCount: Int = 0,
    /** People that have at least one bill (for the filter chips). */
    val people: List<String> = emptyList(),
    val personFilter: String? = null,
    val totalCount: Int = 0,
)

@HiltViewModel
class ExpensesViewModel @Inject constructor(
    private val repo: FinanceRepository,
    private val reader: BankSmsReader,
    settings: SettingsStore,
) : ViewModel() {

    val scanning = MutableStateFlow(false)
    val message = MutableStateFlow<String?>(null)
    private var autoScanned = false

    private val personFilter = MutableStateFlow<String?>(null)

    val ui: StateFlow<ExpensesUi> = combine(
        repo.expensesFlow, repo.expensePaymentsFlow, settings.settings, repo.liabilitiesFlow, personFilter,
    ) { all, pays, s, loans, person ->
        val today = LocalDate.now()
        val people = com.wealthvault.app.domain.model.EXPENSE_PEOPLE.filter { p -> all.any { it.person == p } } +
            all.map { it.person }.filter { it !in com.wealthvault.app.domain.model.EXPENSE_PEOPLE }.distinct()
        val filter = person?.takeIf { it in people }
        val exps = if (filter == null) all else all.filter { it.person == filter }
        val order = listOf(ExpenseState.OVERDUE, ExpenseState.DUE_TODAY, ExpenseState.DUE_SOON, ExpenseState.UPCOMING, ExpenseState.PAID)
        val rows = exps.map { ExpenseRow(it, ExpenseSchedule.status(it, pays, today)) }
            .sortedWith(compareBy({ !it.expense.active }, { order.indexOf(it.status.state) }, { it.status.dueDate }))
        ExpensesUi(
            loaded = true, rows = rows, summary = ExpenseSchedule.summary(exps, pays, today), hideAmounts = s.hideAmounts,
            loanCount = loans.count { !it.type.isRevolving && it.tenureMonths > 0 },
            people = people, personFilter = filter, totalCount = all.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ExpensesUi())

    fun setPerson(p: String?) { personFilter.value = p }

    fun hasSmsPermission() = reader.hasPermission()
    fun smsDenied() { message.value = "SMS permission not granted — you can still mark payments manually" }

    /** Matches bank debit SMS to expenses and records the payments. [silent] = automatic scan on open. */
    fun scan(silent: Boolean) = viewModelScope.launch {
        if (silent && autoScanned) return@launch
        autoScanned = true
        if (!reader.hasPermission()) {
            if (!silent) message.value = "Allow SMS access to detect payments automatically"
            return@launch
        }
        val expenses = repo.expensesFlow.first()
        if (expenses.isEmpty()) { if (!silent) message.value = "Add an expense first"; return@launch }
        scanning.value = true
        val recorded = runCatching {
            var n = 0
            reader.debitsSince().sortedBy { it.date }.forEach { d ->
                // try candidates best-first; if that bill's cycle is already paid, the next bill with
                // the same operator (e.g. a second Airtel number) gets it
                for (m in ExpenseSchedule.matches(d, expenses)) {
                    val ok = repo.addPayment(
                        ExpensePayment(expenseId = m.expense.id, dueDate = m.dueDate, paidOn = d.date, amount = d.amount, source = "SMS", note = d.payee.orEmpty().take(40)),
                    )
                    if (ok) { n++; break }
                }
            }
            n
        }
        scanning.value = false
        recorded.onSuccess { n ->
            if (n > 0 || !silent) message.value = if (n == 0) "No new payments found in bank SMS" else "Found $n new payment(s) in bank SMS"
        }.onFailure { if (!silent) message.value = "Couldn't read SMS: ${it.message}" }
    }

    fun markPaid(e: RecurringExpense, due: LocalDate, amount: Double, paidOn: LocalDate) = viewModelScope.launch {
        val ok = repo.addPayment(ExpensePayment(expenseId = e.id, dueDate = due, paidOn = paidOn, amount = amount, source = "Manual"))
        message.value = if (ok) "Marked ${e.name} as paid" else "That due date was already marked paid"
    }

    /** Amount and due date read on the biller's page: the next cycle is that due date. */
    fun applyBillCheck(e: RecurringExpense, amount: Double?, due: LocalDate?) = viewModelScope.launch {
        if (amount == null && due == null) return@launch
        val today = LocalDate.now()
        repo.save(
            e.copy(
                amount = amount ?: e.amount,
                anchorDate = due ?: e.anchorDate,
                // earlier cycles of the old schedule shouldn't show as overdue; an unpaid past due date still does
                createdOn = if (due != null) minOf(today, due) else e.createdOn,
                updatedAt = System.currentTimeMillis(),
            ),
        )
        message.value = "Updated ${e.name}" + (amount?.let { " · ${Money.inr(it)}" } ?: "") + (due?.let { " · due ${Dates.short(it)}" } ?: "")
    }

    fun undoLastPayment(row: ExpenseRow) = viewModelScope.launch {
        row.status.lastPayment?.let { repo.deletePayment(it.id); message.value = "Removed payment of ${Money.inr(it.amount)}" }
    }

    /** Creates EMI expenses from loans you already track. */
    fun importLoans() = viewModelScope.launch {
        val existing = repo.expensesFlow.first().map { it.name.lowercase() }.toSet()
        val today = LocalDate.now()
        var added = 0
        repo.liabilitiesFlow.first().filter { !it.type.isRevolving && it.tenureMonths > 0 }.forEach { l ->
            val name = "${l.name} EMI"
            if (name.lowercase() in existing) return@forEach
            val st = LiabilityCalc.status(l, today)
            if (st.emi <= 0) return@forEach
            val day = l.emiDay ?: l.startDate?.dayOfMonth ?: today.dayOfMonth
            repo.save(
                RecurringExpense(
                    name = name,
                    category = if (l.type == LiabilityType.HOME_LOAN) ExpenseCategory.HOME_LOAN else ExpenseCategory.LOAN_EMI,
                    amount = Math.round(st.emi).toDouble(),
                    frequency = ExpenseFrequency.MONTHLY,
                    anchorDate = PortfolioSummary.nextDayOfMonth(today, day),
                    keywords = parseKeywords("NACH, ECS, EMI, ${l.lender}"),
                    createdOn = today,
                    updatedAt = System.currentTimeMillis(),
                ),
            )
            added++
        }
        message.value = if (added == 0) "No new EMIs to import" else "Added $added EMI(s) from your loans"
    }
}

// ---------------------------------------------------------------------------- screen

fun ExpenseCategory.icon(): ImageVector = when (this) {
    ExpenseCategory.HOME_LOAN, ExpenseCategory.RENT -> Icons.Filled.Home
    ExpenseCategory.LOAN_EMI, ExpenseCategory.PROPERTY_TAX -> Icons.Filled.AccountBalance
    ExpenseCategory.MAINTENANCE -> Icons.Filled.Apartment
    ExpenseCategory.MILK -> Icons.Filled.LocalDrink
    ExpenseCategory.CAN_WATER -> Icons.Filled.WaterDrop
    ExpenseCategory.CAR_CLEANING -> Icons.Filled.LocalCarWash
    ExpenseCategory.DOMESTIC_HELP -> Icons.Filled.Person
    ExpenseCategory.ELECTRICITY -> Icons.Filled.FlashOn
    ExpenseCategory.INTERNET_MOBILE -> Icons.Filled.Wifi
    ExpenseCategory.MOBILE, ExpenseCategory.MOBILE_PREPAID -> Icons.Filled.PhoneAndroid
    ExpenseCategory.DTH -> Icons.Filled.Tv
    ExpenseCategory.AI_SUBSCRIPTION -> Icons.Filled.Memory
    ExpenseCategory.GAS -> Icons.Filled.Whatshot
    ExpenseCategory.INSURANCE -> Icons.Filled.Shield
    ExpenseCategory.SCHOOL_FEES -> Icons.Filled.School
    ExpenseCategory.SUBSCRIPTION -> Icons.Filled.Movie
    ExpenseCategory.OTHER -> Icons.Filled.Category
}

@Composable
private fun stateColor(s: ExpenseState): Color = when (s) {
    ExpenseState.OVERDUE -> Brand.Loss
    ExpenseState.DUE_TODAY, ExpenseState.DUE_SOON -> MaterialTheme.colorScheme.tertiary
    ExpenseState.UPCOMING -> MaterialTheme.colorScheme.primary
    ExpenseState.PAID -> Brand.Gain
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpensesScreen(
    /** null when shown as the Bills tab (no back arrow). */
    onBack: (() -> Unit)?,
    onAdd: (ExpenseCategory) -> Unit,
    onEdit: (Long) -> Unit,
    /** Shown inside Money: its Transactions · Bills · Insights tabs. */
    tabs: (@Composable () -> Unit)? = null,
    vm: ExpensesViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val scanning by vm.scanning.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var picker by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf<ExpenseRow?>(null) }
    var checking by remember { mutableStateOf<ExpenseRow?>(null) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.scan(silent = false) else vm.smsDenied()
    }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    LaunchedEffect(ui.loaded) { if (ui.loaded && ui.rows.isNotEmpty()) vm.scan(silent = true) }

    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        val hide = ui.hideAmounts
        fun m(v: Double) = if (hide) "•••" else Money.inr(v)
        ScreenScaffold(
            tab = onBack == null,
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                AppTopBar(if (tabs != null) "Money" else if (onBack == null) "Regular bills" else "Regular expenses", onBack = onBack) {
                    IconButton(onClick = { if (vm.hasSmsPermission()) vm.scan(silent = false) else permission.launch(Manifest.permission.READ_SMS) }, enabled = !scanning) {
                        if (scanning) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Filled.Sms, "Scan bank SMS for payments")
                    }
                }
            },
            floatingActionButton = { ExtendedFloatingActionButton(onClick = { picker = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") }) },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (tabs != null) item(key = "money-tabs") { tabs() }
                ui.summary?.takeIf { ui.rows.isNotEmpty() }?.let { s ->
                    item {
                        SectionCard {
                            Text("This month" + (ui.personFilter?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${m(s.paidThisMonth)} paid of ${m(s.dueThisMonth)}", style = MaterialTheme.typography.titleLarge)
                            Spacer(Modifier.height(8.dp))
                            ProgressBar(if (s.dueThisMonth > 0) (s.paidThisMonth / s.dueThisMonth).toFloat() else 1f, Brand.Gain)
                            Spacer(Modifier.height(12.dp))
                            Row {
                                LabeledValue("Pending", if (hide) "•••" else Money.compact(s.pendingThisMonth), Modifier.weight(1f))
                                LabeledValue("Avg / month", if (hide) "•••" else Money.compact(s.monthlyCommitment), Modifier.weight(1f))
                                LabeledValue("Overdue", "${s.overdueCount}", Modifier.weight(1f), valueColor = if (s.overdueCount > 0) Brand.Loss else Color.Unspecified, alignEnd = true)
                            }
                            Text(
                                "Payments are picked up from your bank SMS (UPI, NACH/ECS, card, net-banking). Tap ✉ to scan again.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }
                if (ui.people.size > 1) {
                    item {
                        androidx.compose.foundation.lazy.LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item { FilterChip(selected = ui.personFilter == null, onClick = { vm.setPerson(null) }, label = { Text("All") }) }
                            items(ui.people) { p -> FilterChip(selected = ui.personFilter == p, onClick = { vm.setPerson(p) }, label = { Text(p) }) }
                        }
                    }
                }
                if (ui.loaded && ui.totalCount == 0) {
                    item {
                        EmptyState(
                            Icons.Filled.ReceiptLong, "Track your regular expenses",
                            "Add home loan EMI, maintenance, milk card, car cleaning, insurance and more. WealthVault ticks them off automatically from your bank SMS.",
                        ) { FilledTonalButton(onClick = { picker = true }) { Text("Add your first expense") } }
                    }
                }
                items(ui.rows, key = { it.expense.id }) { row -> ExpenseCard(row, hide, onClick = { onEdit(row.expense.id) }, onPay = { paying = row }, onUndo = { vm.undoLastPayment(row) }, onCheck = { checking = row }) }
            }
        }
    }

    if (picker) {
        ModalBottomSheet(onDismissRequest = { picker = false }) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
                Text("Add a regular expense", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                if (ui.loanCount > 0) {
                    SheetRow(Icons.Filled.AccountBalance, "Import EMIs from my ${ui.loanCount} loan(s)", "Uses the EMI and debit day from Loans") { picker = false; vm.importLoans() }
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                }
                val ordered = ExpenseCategory.featured + ExpenseCategory.entries.filter { it !in ExpenseCategory.featured }
                ordered.forEach { c ->
                    SheetRow(c.icon(), c.label, c.defaultFrequency.label) { picker = false; onAdd(c) }
                }
            }
        }
    }

    checking?.let { row ->
        BillCheckDialog(row.expense, onDismiss = { checking = null }) { amount, due -> vm.applyBillCheck(row.expense, amount, due); checking = null }
    }
    paying?.let { row -> MarkPaidDialog(row, onDismiss = { paying = null }) { amount, date -> vm.markPaid(row.expense, row.status.dueDate, amount, date); paying = null } }
}

@Composable
private fun SheetRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun ExpenseCard(row: ExpenseRow, hide: Boolean, onClick: () -> Unit, onPay: () -> Unit, onUndo: () -> Unit, onCheck: () -> Unit) {
    val e = row.expense
    val st = row.status
    val color = stateColor(st.state)
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(e.category.icon(), if (e.active) color else MaterialTheme.colorScheme.outline)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(e.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(
                    "${if (hide) "•••" else Money.inr(e.amount)} · ${e.cycleLabel}" + (if (e.person != "Self") " · ${e.person}" else "") +
                        (e.referenceDigits?.let { " · ••$it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!e.active) Pill("Paused", MaterialTheme.colorScheme.outline)
            else Pill(
                when (st.state) {
                    ExpenseState.OVERDUE -> "Overdue ${-st.days}d"
                    ExpenseState.DUE_SOON -> if (st.days == 1L) "Due tomorrow" else "Due in ${st.days}d"
                    else -> st.state.label
                },
                color,
            )
        }
        if (e.active) {
            Text(
                when (st.state) {
                    ExpenseState.OVERDUE -> "Was due ${Dates.short(st.dueDate)}"
                    ExpenseState.PAID -> if (st.paidEarly) "Next cycle paid early · then due ${Dates.short(st.dueDate)}" else "Next due ${Dates.short(st.dueDate)}"
                    else -> "Due ${Dates.short(st.dueDate)}"
                },
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
            )
        }
        st.lastPayment?.let { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Last paid ${if (hide) "•••" else Money.inr(p.amount)} on ${Dates.short(p.paidOn)} · ${p.source}" + (p.note.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onUndo) { Text("Undo") }
            }
        }
        if (e.active && st.state in setOf(ExpenseState.OVERDUE, ExpenseState.DUE_TODAY, ExpenseState.DUE_SOON)) {
            FilledTonalButton(onClick = onPay, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Mark ${Dates.short(st.dueDate)} as paid") }
        }
        if (e.active && com.wealthvault.app.domain.sms.BillPage.isTnpdcl(e.name, e.keywords)) {
            TextButton(onClick = onCheck, modifier = Modifier.padding(top = 2.dp)) { Text("Check amount & due date on TNPDCL ›") }
        }
    }
}

@Composable
private fun MarkPaidDialog(row: ExpenseRow, onDismiss: () -> Unit, onConfirm: (Double, LocalDate) -> Unit) {
    var amount by remember { mutableStateOf(FormCodec.plain(row.expense.amount)) }
    var date by remember { mutableStateOf(LocalDate.now().toString()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mark as paid") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${row.expense.name} · due ${Dates.short(row.status.dueDate)}", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    value = amount, onValueChange = { t -> amount = t.filter { it.isDigit() || it == '.' } }, singleLine = true,
                    label = { Text("Amount paid") }, prefix = { Text("₹ ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                DateField("Paid on", date, null, null) { date = it.ifBlank { LocalDate.now().toString() } }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val a = FormCodec.num(amount) ?: return@TextButton
                onConfirm(a, runCatching { LocalDate.parse(date) }.getOrDefault(LocalDate.now()))
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
