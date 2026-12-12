package com.wealthvault.app.ui.liabilities

import com.wealthvault.app.domain.calc.LoanHistory
import com.wealthvault.app.domain.calc.LoanHistoryCsv
import com.wealthvault.app.domain.calc.LoanRowKind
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.FinanceMath
import com.wealthvault.app.domain.calc.LiabilityCalc
import com.wealthvault.app.domain.calc.LiabilityStatus
import com.wealthvault.app.domain.calc.LoanProjection
import com.wealthvault.app.domain.calc.LoanSimulator
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.calc.PortfolioSummary
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.LabeledValue
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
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
import javax.inject.Inject

// ---------------------------------------------------------------------------- view models

data class LiabilitiesUi(val summary: PortfolioSummary? = null, val hideAmounts: Boolean = false)

@HiltViewModel
class LiabilitiesViewModel @Inject constructor(
    summaryProvider: SummaryProvider,
    settings: SettingsStore,
    private val repo: FinanceRepository,
) : ViewModel() {
    val ui: StateFlow<LiabilitiesUi> = combine(summaryProvider.summary, settings.settings) { s, st -> LiabilitiesUi(s, st.hideAmounts) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiabilitiesUi())

    /** A loan file waiting to become a new loan (the user confirms name and type first). */
    val pendingNew = MutableStateFlow<com.wealthvault.app.domain.calc.LoanHistory?>(null)
    val message = MutableStateFlow<String?>(null)
    /** The loan just created, to open it. */
    val created = MutableStateFlow<Long?>(null)

    fun previewNew(text: String) {
        val h = LoanHistoryCsv.parse(text, 0)
        if (h.events.isEmpty() && h.settings.isEmpty) {
            message.value = "No loan found in that file. " + h.errors.take(2).joinToString(" ")
        } else pendingNew.value = h
    }

    fun createNew(name: String, type: LiabilityType, lender: String) = viewModelScope.launch {
        val h = pendingNew.value ?: return@launch
        val id = repo.createLoanWithHistory(LoanHistoryCsv.newLoan(h, name, type, lender, System.currentTimeMillis()), h.events)
        pendingNew.value = null
        message.value = "Loan added with ${h.events.size} timeline entries"
        created.value = id
    }
}

data class LiabilityDetailUi(
    val liability: Liability? = null,
    val status: LiabilityStatus? = null,
    val hideAmounts: Boolean = false,
    val loaded: Boolean = false,
    val events: List<LoanEvent> = emptyList(),
    val projection: LoanProjection? = null,
    /** Interest and months saved by part payments. */
    val savings: Pair<Double, Int>? = null,
)

@HiltViewModel
class LiabilityDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: FinanceRepository,
    settings: SettingsStore,
) : ViewModel() {
    private val id: Long = savedState.get<Long>("id") ?: 0L
    val deleted = MutableStateFlow(false)
    val ui: StateFlow<LiabilityDetailUi> = combine(repo.observeLiability(id), repo.loanEventsFor(id), settings.settings) { l, events, s ->
        val amortizing = l != null && !l.type.isRevolving && l.tenureMonths > 0 && l.startDate != null
        LiabilityDetailUi(
            liability = l,
            status = l?.let { LiabilityCalc.status(it, LocalDate.now(), events) },
            hideAmounts = s.hideAmounts,
            loaded = true,
            events = events,
            projection = if (amortizing) LoanSimulator.simulate(l!!, events) else null,
            savings = if (amortizing) LiabilityCalc.partPaymentSavings(l!!, events) else null,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiabilityDetailUi())

    fun delete() = viewModelScope.launch { repo.deleteLiability(id); deleted.value = true }
    fun saveEvent(e: LoanEvent) = viewModelScope.launch { repo.save(e) }

    /** Parsed history waiting for the user to confirm. */
    val pendingImport = MutableStateFlow<LoanHistory?>(null)
    val importMessage = MutableStateFlow<String?>(null)

    fun previewImport(text: String) {
        val h = LoanHistoryCsv.parse(text, id)
        if (h.events.isEmpty() && h.settings.isEmpty) {
            importMessage.value = "No loan history found in that file. " + h.errors.take(2).joinToString(" ")
        } else pendingImport.value = h
    }

    fun confirmImport() = viewModelScope.launch {
        val h = pendingImport.value ?: return@launch
        val l = ui.value.liability ?: return@launch
        repo.replaceLoanHistory(h.settings.applyTo(l).copy(updatedAt = System.currentTimeMillis()), h.events)
        pendingImport.value = null
        importMessage.value = "Imported ${h.events.size} timeline entries"
    }

    fun exportText(): String? = ui.value.liability?.let { LoanHistoryCsv.export(it, ui.value.events) }
    fun deleteEvent(e: LoanEvent) = viewModelScope.launch { repo.deleteLoanEvent(e.id) }
}

// ---------------------------------------------------------------------------- list

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiabilitiesScreen(onOpen: (Long) -> Unit, onAdd: (LiabilityType) -> Unit, onBack: (() -> Unit)? = null, vm: LiabilitiesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf(false) }
    val pendingNew by vm.pendingNew.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val created by vm.created.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(message) {
        message?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show(); vm.message.value = null }
    }
    LaunchedEffect(created) { created?.let { vm.created.value = null; onOpen(it) } }
    // Import a loan from a CSV file (a WealthVault download, or the sample filled in)
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching {
                context.contentResolver.openInputStream(uri)?.use { it.readBytes().takeIf { b -> b.size <= 1_000_000 }?.decodeToString() }
            }.getOrNull()
            if (text == null) vm.message.value = "Couldn't read that file (CSV up to 1 MB)" else vm.previewNew(text)
        }
    }
    val saveSample = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(LoanHistoryCsv.TEMPLATE.toByteArray()) } != null }.getOrDefault(false)
            vm.message.value = if (ok) "Sample saved: fill it in, then Import loan from CSV" else "Couldn't save the file"
        }
    }
    val openPicker = { pickFile.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel", "application/octet-stream")) }
    val s = ui.summary
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = onBack == null,
            topBar = {
                AppTopBar("Loans & liabilities", onBack = onBack) {
                    IconButton(onClick = openPicker) { Icon(Icons.Filled.UploadFile, "Import loan from CSV") }
                }
            },
            floatingActionButton = { ExtendedFloatingActionButton(onClick = { picker = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add") }) },
        ) { padding ->
            if (s == null) return@ScreenScaffold
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    SectionCard {
                        Text("Total outstanding", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MoneyText(s.totalLiabilities, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(12.dp))
                        Row {
                            LabeledValue("Monthly EMIs", if (ui.hideAmounts) "•••" else Money.compact(s.monthlyEmi), Modifier.weight(1f))
                            LabeledValue("Debt / assets", Money.pct(s.debtToAssetPct, 1), Modifier.weight(1f),
                                valueColor = if (s.debtToAssetPct > 40) Brand.Loss else Color.Unspecified)
                            LabeledValue("Interest left", if (ui.hideAmounts) "•••" else Money.compact(s.liabilities.sumOf { it.status.interestRemaining }), Modifier.weight(1f), alignEnd = true)
                        }
                    }
                }
                if (s.liabilities.isEmpty()) {
                    item { EmptyState(Icons.Filled.CheckCircle, "Debt-free!", "Add home, car, personal or education loans and credit-card dues to track EMIs and payoff dates.") }
                }
                // always here: bring a loan in from a file, no need to add one by hand first
                item {
                    SectionCard {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(Icons.Filled.UploadFile, MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Import a loan from CSV", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    "A file downloaded from WealthVault, or the sample filled in: amount, rate, tenure, tranches, rate changes, part payments.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = openPicker, modifier = Modifier.weight(1f)) { Text("Import CSV") }
                            OutlinedButton(onClick = { saveSample.launch("wealthvault-loan-sample.csv") }, modifier = Modifier.weight(1f)) { Text("Get sample") }
                        }
                    }
                }
                items(s.liabilities, key = { it.liability.id }) { vl ->
                    val l = vl.liability
                    val st = vl.status
                    Surface(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onOpen(l.id) },
                        color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp,
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconBadge(l.type.icon(), Brand.Loss)
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(l.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
                                    Text(listOf(l.type.label, l.lender).filter { it.isNotBlank() }.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    MoneyText(st.outstanding, compact = true, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                    if (st.emi > 0) Text("EMI ${if (ui.hideAmounts) "•••" else Money.compact(st.emi)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            if (!l.type.isRevolving && l.tenureMonths > 0) {
                                Spacer(Modifier.height(10.dp))
                                ProgressBar((st.principalRepaidPct / 100).toFloat(), Brand.Gain)
                                Text(
                                    "${Money.pct(st.principalRepaidPct, 0)} repaid · ${Dates.duration(st.remainingMonths)} left" +
                                        (st.payoffDate?.let { " · free by ${Dates.month(it)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
    if (picker) {
        ModalBottomSheet(onDismissRequest = { picker = false }) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
                Text("What do you owe?", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                Row(
                    Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { picker = false; openPicker() }.padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBadge(Icons.Filled.UploadFile, MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("Import a loan from CSV", style = MaterialTheme.typography.bodyLarge)
                        Text("Loan details and its full history in one go", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                LiabilityType.entries.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { picker = false; onAdd(t) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBadge(t.icon(), Brand.Loss)
                        Spacer(Modifier.width(12.dp))
                        Text(t.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
    pendingNew?.let { h ->
        NewLoanFromFileDialog(h, ui.hideAmounts, onDismiss = { vm.pendingNew.value = null }) { n, t, l -> vm.createNew(n, t, l) }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun NewLoanFromFileDialog(h: com.wealthvault.app.domain.calc.LoanHistory, hide: Boolean, onDismiss: () -> Unit, onCreate: (String, LiabilityType, String) -> Unit) {
    val st = h.settings
    var name by remember { mutableStateOf(st.name ?: "") }
    var type by remember { mutableStateOf(st.loanType ?: LiabilityType.HOME_LOAN) }
    var lender by remember { mutableStateOf(st.lender ?: "") }
    val missing = LoanHistoryCsv.missingForNewLoan(h)
    val preview = LoanHistoryCsv.newLoan(h, name, type, lender, 0)
    fun m(v: Double) = if (hide) "•••" else Money.inr(v)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New loan from file") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(name, { name = it }, label = { Text("Name") }, placeholder = { Text(type.label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("Type", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(
                        LiabilityType.HOME_LOAN, LiabilityType.CAR_LOAN, LiabilityType.PERSONAL_LOAN, LiabilityType.EDUCATION_LOAN,
                        LiabilityType.TWO_WHEELER_LOAN, LiabilityType.GOLD_LOAN, LiabilityType.LOAN_AGAINST_SECURITIES, LiabilityType.OTHER,
                    ).forEach { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t.label, maxLines = 1, softWrap = false) })
                    }
                }
                OutlinedTextField(lender, { lender = it }, label = { Text("Lender (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(10.dp))
                KeyValueRow("Loan amount", m(preview.principal))
                KeyValueRow("Interest rate", if (preview.interestRate > 0) Money.pct(preview.interestRate, 2) else "—")
                KeyValueRow("Tenure", if (preview.tenureMonths > 0) Dates.duration(preview.tenureMonths) else "—")
                KeyValueRow("Starts", preview.startDate?.let { Dates.short(it) } ?: "—")
                preview.emi?.let { KeyValueRow("EMI at start", m(it)) }
                KeyValueRow("Timeline entries", "${h.events.size}")
                if (missing.isNotEmpty()) {
                    Text(
                        "The file doesn't have " + missing.joinToString(", ") + ". Add it to the file, or add the loan by hand and import the history there.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (h.errors.isNotEmpty()) {
                    Text(
                        "${h.errors.size} line(s) skipped: " + h.errors.take(3).joinToString("; "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name, type, lender) }, enabled = missing.isEmpty()) { Text("Create loan") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

// ---------------------------------------------------------------------------- detail

@Composable
fun LiabilityDetailScreen(
    onBack: () -> Unit,
    onEdit: (String, Long) -> Unit,
    onOpenSchedule: (Long) -> Unit,
    onOpenPrepay: (Long) -> Unit = {},
    vm: LiabilityDetailViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val pendingImport by vm.pendingImport.collectAsStateWithLifecycle()
    val importMessage by vm.importMessage.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(importMessage) {
        importMessage?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_LONG).show(); vm.importMessage.value = null }
    }
    val pickFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } }.getOrNull()
            if (text == null) vm.importMessage.value = "Couldn't read that file" else vm.previewImport(text)
        }
    }
    // Download: the system "Save to" screen (Downloads, Drive, any folder); the file is written once, nothing kept
    val saveFile = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        val csv = vm.exportText()
        if (uri != null && csv != null) {
            val ok = runCatching { context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(csv.toByteArray()) } != null }.getOrDefault(false)
            vm.importMessage.value = if (ok) "Loan history saved" else "Couldn't save the file"
        }
    }
    var confirm by remember { mutableStateOf(false) }
    var editingEvent by remember { mutableStateOf<LoanEvent?>(null) }
    var addingEvent by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loaded, ui.liability) { if (ui.loaded && ui.liability == null) onBack() }
    val l = ui.liability
    val st = ui.status

    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(topBar = {
            AppTopBar(l?.name ?: "", onBack = onBack) {
                if (l != null) IconButton(onClick = { onEdit(l.type.name, l.id) }) { Icon(Icons.Filled.Edit, "Edit") }
                IconButton(onClick = { confirm = true }) { Icon(Icons.Filled.Delete, "Delete") }
            }
        }) { padding ->
            if (l == null || st == null) return@ScreenScaffold
            val hide = ui.hideAmounts
            fun m(v: Double) = if (hide) "• • • •" else Money.inr(v)
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SectionCard {
                    Text("Outstanding", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(st.outstanding, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = Brand.Loss)
                    Spacer(Modifier.height(10.dp))
                    if (!l.type.isRevolving && l.tenureMonths > 0) {
                        if (st.usingStatement && kotlin.math.abs(st.calculatedOutstanding - st.outstanding) > 1) {
                            Text(
                                "As per lender statement · schedule says ${m(st.calculatedOutstanding)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        ProgressBar((st.principalRepaidPct / 100).toFloat(), Brand.Gain)
                        Spacer(Modifier.height(12.dp))
                        KeyValueRow("Sanctioned", m(l.principal))
                        if (kotlin.math.abs(st.disbursed - l.principal) > 1) KeyValueRow("Disbursed so far", m(st.disbursed))
                        val next = ui.projection?.rows?.firstOrNull { it.date.isAfter(LocalDate.now()) }
                        if (next != null) KeyValueRow(if (next.kind == LoanRowKind.PRE_EMI) "Next pre-EMI" else "Next EMI", "${m(next.payment)} on ${Dates.short(next.date)}")
                        else KeyValueRow("EMI", m(st.emi))
                        KeyValueRow("Interest rate now", Money.pct(st.currentRate, 2))
                        KeyValueRow("EMIs paid", "${st.paidMonths} of ${st.paidMonths + (st.remainingMonths ?: 0)}")
                        KeyValueRow("Remaining tenure", Dates.duration(st.remainingMonths))
                        st.payoffDate?.let { KeyValueRow("Loan-free by", Dates.short(it), Brand.Gain) }
                        KeyValueRow("Interest still payable", m(st.interestRemaining), Brand.Loss)
                        ui.projection?.let { KeyValueRow("Total interest over loan", m(it.totalInterest)) }
                        ui.savings?.let { (saved, months) ->
                            KeyValueRow("Saved by part payments", "${m(saved)} · ${Dates.duration(months)} sooner", Brand.Gain)
                        }
                    } else {
                        l.creditLimit?.let { lim ->
                            KeyValueRow("Credit limit", m(lim))
                            if (lim > 0) KeyValueRow("Utilisation", Money.pct(st.outstanding / lim * 100, 0), if (st.outstanding / lim > 0.3) Brand.Loss else Brand.Gain)
                        }
                        KeyValueRow("Interest rate", Money.pct(l.interestRate, 1))
                        l.emiDay?.let { KeyValueRow("Due on", "Day $it of every month") }
                    }
                    l.type.taxNote?.let {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text("Tax: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!l.type.isRevolving && l.tenureMonths > 0) {
                    LoanTimelineCard(ui.events, hide, onAdd = { addingEvent = true }, onEdit = { editingEvent = it })
                    ui.projection?.let { SchedulePreviewCard(it, hide) { onOpenSchedule(l.id) } }
                    SectionCard(title = "Loan history file") {
                        Text(
                            "Enter years of statements at once: import a CSV with every tranche, pre-EMI, rate change, EMI change and part payment. " +
                                "Download saves the current timeline as a CSV file in the same format, so you can edit it and import it back.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = { pickFile.launch(arrayOf("text/*", "application/csv", "application/octet-stream", "*/*")) }, modifier = Modifier.weight(1f)) {
                                Text("Import CSV")
                            }
                            OutlinedButton(
                                onClick = {
                                    val safe = l.name.replace(Regex("[^A-Za-z0-9]+"), "-").trim('-').ifBlank { "loan" }
                                    saveFile.launch("$safe-history-${LocalDate.now()}.csv")
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Filled.Download, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Download CSV")
                            }
                        }
                    }
                    if (st.outstanding > 0) {
                        SectionCard(title = "Part-payment simulator", onClick = { onOpenPrepay(l.id) }) {
                            Text(
                                "Plan several part payments in different months, raise the EMI or step it up yearly, and see the new EMI, end date and interest saved.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { onOpenPrepay(l.id) }, modifier = Modifier.fillMaxWidth()) { Text("Open simulator") }
                        }
                    }
                }
            }
        }
    }
    val loan = ui.liability
    if (loan != null && (addingEvent || editingEvent != null)) {
        LoanEventDialog(
            liability = loan,
            existing = editingEvent,
            onDismiss = { addingEvent = false; editingEvent = null },
            onSave = { vm.saveEvent(it); addingEvent = false; editingEvent = null },
            onDelete = { vm.deleteEvent(it); addingEvent = false; editingEvent = null },
        )
    }

    pendingImport?.let { h ->
        val counts = h.events.groupingBy { it.type }.eachCount()
        AlertDialog(
            onDismissRequest = { vm.pendingImport.value = null },
            title = { Text("Replace loan history?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "This replaces all ${ui.events.size} timeline entries on this loan with ${h.events.size} from the file" +
                            (if (h.settings.isEmpty) "." else ", and updates the loan's start date, first EMI, rate at start and tenure."),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    counts.forEach { (t, n) -> Text("• ${t.label}: $n", style = MaterialTheme.typography.bodySmall) }
                    if (h.errors.isNotEmpty()) {
                        Text("${h.errors.size} line(s) skipped:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                        h.errors.take(5).forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = vm::confirmImport) { Text("Replace") } },
            dismissButton = { TextButton(onClick = { vm.pendingImport.value = null }) { Text("Cancel") } },
        )
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete this liability?") },
            confirmButton = { TextButton(onClick = { confirm = false; vm.delete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}
