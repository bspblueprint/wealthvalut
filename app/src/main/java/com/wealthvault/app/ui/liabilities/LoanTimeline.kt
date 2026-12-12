package com.wealthvault.app.ui.liabilities

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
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
import com.wealthvault.app.domain.calc.LoanProjection
import com.wealthvault.app.domain.calc.LoanRow
import com.wealthvault.app.domain.calc.LoanRowKind
import com.wealthvault.app.domain.calc.LoanSimulator
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.LoanEvent
import com.wealthvault.app.domain.model.LoanEventType
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.DateField
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.Pill
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

private val MONTH_YEAR = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

@Composable
private fun LoanEventType.color() = when (this) {
    LoanEventType.DISBURSEMENT -> MaterialTheme.colorScheme.primary
    LoanEventType.PART_PAYMENT -> Brand.Gain
    LoanEventType.RATE_CHANGE -> MaterialTheme.colorScheme.tertiary
    LoanEventType.EMI_CHANGE -> Brand.Loss
    LoanEventType.INTEREST_PAID -> Brand.Gold
    LoanEventType.BALANCE -> MaterialTheme.colorScheme.secondary
}

private fun LoanEvent.describe(hide: Boolean): String {
    fun m(v: Double) = if (hide) "•••" else Money.inr(v)
    return when (type) {
        LoanEventType.DISBURSEMENT -> "Disbursed ${m(value)}" + if (adjust == LoanAdjust.REDUCE_EMI) " · EMI recalculated" else ""
        LoanEventType.PART_PAYMENT -> "Part payment ${m(value)} · ${if (adjust == LoanAdjust.REDUCE_EMI) "EMI reduced" else "tenure reduced"}"
        LoanEventType.RATE_CHANGE -> "Rate → ${Money.pct(value, 2)} · ${if (adjust == LoanAdjust.REDUCE_EMI) "EMI changed" else "tenure changed"}"
        LoanEventType.EMI_CHANGE -> "EMI changed to ${m(value)}"
        LoanEventType.INTEREST_PAID -> "Interest paid separately ${m(value)}"
        LoanEventType.BALANCE -> "Outstanding per bank ${m(value)}"
    }
}

// ---------------------------------------------------------------------------- timeline card

@Composable
fun LoanTimelineCard(events: List<LoanEvent>, hide: Boolean, onAdd: () -> Unit, onEdit: (LoanEvent) -> Unit) {
    SectionCard(title = "Loan timeline", trailing = {
        TextButton(onClick = onAdd) { androidx.compose.material3.Icon(Icons.Filled.Add, null); Text("Add") }
    }) {
        if (events.isEmpty()) {
            Text(
                "Record staged disbursements, interest-rate changes and part payments with their dates. " +
                    "The schedule, outstanding and payoff date are recalculated month by month.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        events.sortedBy { it.date }.forEach { e ->
            Row(Modifier.fillMaxWidth().clickable { onEdit(e) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(Dates.short(e.date), style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(92.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.describe(hide), style = MaterialTheme.typography.bodyMedium)
                    if (e.note.isNotBlank()) Text(e.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Pill(
                    when (e.type) {
                        LoanEventType.INTEREST_PAID -> "Interest"
                        LoanEventType.BALANCE -> "Bank"
                        else -> e.type.label.substringBefore(" ")
                    },
                    e.type.color(),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------- add / edit dialog

@Composable
fun LoanEventDialog(
    liability: Liability,
    existing: LoanEvent?,
    onDismiss: () -> Unit,
    onSave: (LoanEvent) -> Unit,
    onDelete: (LoanEvent) -> Unit,
) {
    var type by remember { mutableStateOf(existing?.type ?: LoanEventType.PART_PAYMENT) }
    var date by remember { mutableStateOf((existing?.date ?: LocalDate.now()).toString()) }
    var value by remember { mutableStateOf(existing?.let { FormCodec.plain(it.value) } ?: "") }
    var adjust by remember { mutableStateOf(existing?.adjust ?: LoanAdjust.REDUCE_TENURE) }
    var note by remember { mutableStateOf(existing?.note.orEmpty()) }
    val isRate = type == LoanEventType.RATE_CHANGE
    val parsed = FormCodec.num(value)
    val valid = parsed != null && parsed > 0 && runCatching { LocalDate.parse(date) }.isSuccess

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add to loan timeline" else "Edit ${existing.type.label.lowercase()}") },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val chips = listOf(
                    LoanEventType.DISBURSEMENT to "Disbursement", LoanEventType.PART_PAYMENT to "Part payment",
                    LoanEventType.RATE_CHANGE to "Rate change", LoanEventType.EMI_CHANGE to "EMI change",
                    LoanEventType.INTEREST_PAID to "Pre-EMI / interest", LoanEventType.BALANCE to "Bank balance",
                )
                chips.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        pair.forEach { (t, label) ->
                            FilterChip(selected = type == t, onClick = {
                                if (t == LoanEventType.DISBURSEMENT && type != t && existing == null) adjust = LoanAdjust.REDUCE_EMI
                                type = t
                            }, label = { Text(label) })
                        }
                    }
                }
                DateField(
                    when (type) {
                        LoanEventType.DISBURSEMENT -> "Disbursed on"
                        LoanEventType.PART_PAYMENT, LoanEventType.INTEREST_PAID -> "Paid on"
                        LoanEventType.BALANCE -> "Outstanding as on"
                        else -> "Effective from"
                    },
                    date, null, null,
                ) { date = it.ifBlank { LocalDate.now().toString() } }
                val prefix: (@Composable () -> Unit)? = if (isRate) null else { { Text("₹ ") } }
                val suffix: (@Composable () -> Unit)? = if (isRate) { { Text("% p.a.") } } else null
                OutlinedTextField(
                    value = value, onValueChange = { t -> value = t.filter { it.isDigit() || it == '.' } }, singleLine = true,
                    label = {
                        Text(
                            when (type) {
                                LoanEventType.DISBURSEMENT -> "Amount disbursed"
                                LoanEventType.PART_PAYMENT -> "Amount prepaid"
                                LoanEventType.RATE_CHANGE -> "New interest rate"
                                LoanEventType.EMI_CHANGE -> "New EMI"
                                LoanEventType.INTEREST_PAID -> "Interest amount"
                                LoanEventType.BALANCE -> "Principal outstanding"
                            },
                        )
                    },
                    prefix = prefix, suffix = suffix,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
                )
                if (type == LoanEventType.DISBURSEMENT) {
                    Text("After this tranche", style = MaterialTheme.typography.labelMedium)
                    listOf(
                        LoanAdjust.REDUCE_EMI to "Recalculate EMI over the full tenure (EMI on disbursed amount: HDFC, SBI, ICICI)",
                        LoanAdjust.REDUCE_TENURE to "Keep the same EMI",
                    ).forEach { (a, label) ->
                        Row(Modifier.fillMaxWidth().clickable { adjust = a }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = adjust == a, onClick = { adjust = a })
                            Text(label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (type == LoanEventType.PART_PAYMENT || type == LoanEventType.RATE_CHANGE) {
                    Text("Bank adjusts by", style = MaterialTheme.typography.labelMedium)
                    LoanAdjust.entries.forEach { a ->
                        Row(Modifier.fillMaxWidth().clickable { adjust = a }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = adjust == a, onClick = { adjust = a })
                            Text(a.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                OutlinedTextField(note, { note = it }, label = { Text("Note (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                val hint = when (type) {
                    LoanEventType.DISBURSEMENT -> "Add every tranche, including the first. The new EMI starts the month after the tranche. Record the pre-EMI the bank collected as “Pre-EMI / interest”."
                    LoanEventType.INTEREST_PAID -> "Interest the bank collected outside the EMI: PRE EMI lines on the statement, or “simple interest on prepayment”."
                    LoanEventType.BALANCE -> "Principal outstanding from the bank's app or interest certificate. The schedule continues from this figure, which keeps it exact even if a rate-change date is missing."
                    LoanEventType.EMI_CHANGE -> "Use this when your EMI amount changed: the bank recalculated it, or you chose to pay more."
                    else -> null
                }
                if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(
                    LoanEvent(
                        id = existing?.id ?: 0, liabilityId = liability.id, type = type, date = LocalDate.parse(date), value = parsed ?: 0.0,
                        adjust = if (type == LoanEventType.PART_PAYMENT || type == LoanEventType.RATE_CHANGE || type == LoanEventType.DISBURSEMENT) adjust else LoanAdjust.REDUCE_TENURE,
                        note = note.trim(),
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (existing != null) TextButton(onClick = { onDelete(existing) }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

// ---------------------------------------------------------------------------- schedule preview

@Composable
fun SchedulePreviewCard(projection: LoanProjection, hide: Boolean, onOpen: () -> Unit) {
    val today = LocalDate.now()
    val upcoming = projection.rows.filter { it.date.isAfter(today) }.take(3)
    SectionCard(title = "Upcoming instalments") {
        if (upcoming.isEmpty()) Text("No instalments left 🎉", style = MaterialTheme.typography.bodyMedium)
        upcoming.forEach { ScheduleRowView(it, hide, highlight = false) }
        OutlinedButton(onClick = onOpen, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("View month-wise EMI schedule") }
    }
}

@Composable
private fun ScheduleRowView(r: LoanRow, hide: Boolean, highlight: Boolean) {
    fun m(v: Double) = if (hide) "•••" else Money.inr(v)
    Column(
        Modifier.fillMaxWidth()
            .background(if (highlight) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else androidx.compose.ui.graphics.Color.Transparent, MaterialTheme.shapes.small)
            .padding(horizontal = 8.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(r.date.format(MONTH_YEAR), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.width(84.dp))
            Text(
                if (r.kind == LoanRowKind.PRE_EMI) "Pre-EMI ${m(r.payment)}" else "EMI ${m(r.payment)}",
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f),
            )
            Text(Money.pct(r.rate, 2), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            "Interest ${m(r.interest)} · Principal ${m(r.principal)} · Balance ${if (hide) "•••" else Money.compact(r.balance)}" +
                (if (r.separateInterest > 0.5) " · ${m(r.separateInterest)} interest paid separately" else ""),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 84.dp),
        )
        if (r.prepayment > 0 || r.disbursed > 0 || r.events.any { it == LoanEventType.RATE_CHANGE || it == LoanEventType.EMI_CHANGE || it == LoanEventType.BALANCE }) {
            val parts = buildList {
                if (r.disbursed > 0) add("Disbursed ${if (hide) "•••" else Money.compact(r.disbursed)}")
                if (r.prepayment > 0) add("Part paid ${if (hide) "•••" else Money.compact(r.prepayment)}")
                if (LoanEventType.RATE_CHANGE in r.events) add("Rate changed")
                if (LoanEventType.EMI_CHANGE in r.events) add("EMI changed")
                if (LoanEventType.BALANCE in r.events) add("Matched to bank balance")
            }
            Text(parts.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = Brand.Gain, modifier = Modifier.padding(start = 84.dp, top = 2.dp))
        }
    }
}

// ---------------------------------------------------------------------------- full schedule screen

data class LoanScheduleUi(val liability: Liability? = null, val projection: LoanProjection? = null, val hideAmounts: Boolean = false)

@HiltViewModel
class LoanScheduleViewModel @Inject constructor(savedState: SavedStateHandle, repo: FinanceRepository, settings: SettingsStore) : ViewModel() {
    private val id: Long = savedState.get<Long>("id") ?: 0L
    val ui: StateFlow<LoanScheduleUi> = combine(repo.observeLiability(id), repo.loanEventsFor(id), settings.settings) { l, events, s ->
        LoanScheduleUi(l, l?.let { LoanSimulator.simulate(it, events) }, s.hideAmounts)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LoanScheduleUi())
}

private data class FyRow(val label: String, val paid: Double, val interest: Double, val principal: Double, val prepaid: Double, val closing: Double)

/** Indian financial year (Apr–Mar) — handy for Sec 24(b) interest and 80C principal. */
private fun fyOf(d: LocalDate): Int = if (d.monthValue >= 4) d.year else d.year - 1

@Composable
fun LoanScheduleScreen(onBack: () -> Unit, vm: LoanScheduleViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var byYear by remember { mutableStateOf(false) }
    val hide = ui.hideAmounts
    fun m(v: Double) = if (hide) "•••" else Money.inr(v)
    val p = ui.projection
    val today = LocalDate.now()
    val listState = rememberLazyListState()
    val firstFuture = p?.rows?.indexOfFirst { it.date.isAfter(today) } ?: -1
    LaunchedEffect(firstFuture, byYear) { if (!byYear && firstFuture > 2) listState.scrollToItem(firstFuture - 1 + 1) }

    CompositionLocalProvider(LocalHideAmounts provides hide) {
        ScreenScaffold(topBar = { AppTopBar("EMI schedule · ${ui.liability?.name.orEmpty()}", onBack = onBack) }) { padding ->
            if (p == null) return@ScreenScaffold
            LazyColumn(
                Modifier.fillMaxSize(), state = listState,
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 24.dp),
            ) {
                item {
                    SectionCard {
                        KeyValueRow("Instalments", "${p.emiRows().size} EMIs" + p.rows.count { it.kind == LoanRowKind.PRE_EMI }.let { if (it > 0) " + $it pre-EMI" else "" })
                        KeyValueRow("Total interest", m(p.totalInterest), Brand.Loss)
                        KeyValueRow("Total paid", m(p.rows.sumOf { it.payment + it.prepayment }))
                        p.rows.lastOrNull()?.let { KeyValueRow("Last EMI", Dates.short(it.date), Brand.Gain) }
                        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(selected = !byYear, onClick = { byYear = false }, label = { Text("Month-wise") })
                            FilterChip(selected = byYear, onClick = { byYear = true }, label = { Text("Financial year") })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (!byYear) {
                    items(p.rows, key = { it.date.toEpochDay() }) { r ->
                        ScheduleRowView(r, hide, highlight = p.rows.indexOf(r) == firstFuture)
                    }
                } else {
                    val years = p.rows.groupBy { fyOf(it.date) }.map { (fy, rows) ->
                        FyRow(
                            "FY $fy-${(fy + 1) % 100}", rows.sumOf { it.payment }, rows.sumOf { it.interest }, rows.sumOf { it.principal },
                            rows.sumOf { it.prepayment }, rows.last().balance,
                        )
                    }
                    items(years, key = { it.label }) { y ->
                        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)) {
                            Text(y.label + if (fyOf(today).let { "FY $it-${(it + 1) % 100}" } == y.label) "  (current)" else "", style = MaterialTheme.typography.titleSmall)
                            KeyValueRow("Paid in instalments", m(y.paid))
                            KeyValueRow("Interest (Sec 24(b), old regime)", m(y.interest))
                            KeyValueRow("Principal (Sec 80C)", m(y.principal))
                            if (y.prepaid > 0) KeyValueRow("Part payments", m(y.prepaid), Brand.Gain)
                            KeyValueRow("Closing balance", m(y.closing))
                        }
                        androidx.compose.material3.HorizontalDivider()
                    }
                }
            }
        }
    }
}
