package com.wealthvault.app.ui.liabilities

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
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
import com.wealthvault.app.domain.calc.EmiOption
import com.wealthvault.app.domain.calc.LoanOutcome
import com.wealthvault.app.domain.calc.PayRun
import com.wealthvault.app.domain.calc.PaymentImpact
import com.wealthvault.app.domain.calc.PlannedPrepayment
import com.wealthvault.app.domain.calc.PrepayPlan
import com.wealthvault.app.domain.calc.PrepayPlanner
import com.wealthvault.app.domain.calc.PrepayResult
import com.wealthvault.app.domain.calc.ScheduleLine
import com.wealthvault.app.domain.model.Liability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.domain.model.LoanAdjust
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import javax.inject.Inject

data class PrepayUi(
    val liability: Liability? = null,
    val plan: PrepayPlan = PrepayPlan(),
    val result: PrepayResult? = null,
    val ladder: List<EmiOption> = emptyList(),
    val perPayment: List<PaymentImpact> = emptyList(),
    val tenureVsEmi: Pair<PrepayResult, PrepayResult>? = null,
    val hideAmounts: Boolean = false,
    val loaded: Boolean = false,
)

@HiltViewModel
class LoanPrepayViewModel @Inject constructor(
    savedState: SavedStateHandle,
    repo: FinanceRepository,
    settings: SettingsStore,
) : ViewModel() {
    private val id: Long = savedState.get<Long>("id") ?: 0L
    private val plan = MutableStateFlow(PrepayPlan())

    val ui: StateFlow<PrepayUi> = combine(repo.observeLiability(id), repo.loanEventsFor(id), plan, settings.settings) { l, events, p, s ->
        val today = LocalDate.now()
        val ok = l != null && !l.type.isRevolving && l.tenureMonths > 0 && l.startDate != null
        PrepayUi(
            liability = l,
            plan = p,
            result = if (ok) PrepayPlanner.run(l!!, events, p, today) else null,
            ladder = if (ok) PrepayPlanner.emiLadder(l!!, events, today) else emptyList(),
            perPayment = if (ok && p.payments.size > 1) PrepayPlanner.perPayment(l!!, events, p, today) else emptyList(),
            tenureVsEmi = if (ok) PrepayPlanner.tenureVsEmi(l!!, events, p, today) else null,
            hideAmounts = s.hideAmounts,
            loaded = true,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PrepayUi())

    fun setEmi(emi: Double?) = plan.update { it.copy(newEmi = emi?.takeIf { e -> e > 0 }) }
    fun setEmiFrom(m: YearMonth) = plan.update { it.copy(emiFrom = m) }
    fun setStepUp(pct: Double) = plan.update { it.copy(stepUpPct = pct) }
    // two part payments in the same month show as one entry
    fun addPayment(p: PlannedPrepayment) = plan.update { it.copy(payments = PrepayPlanner.mergeSameMonth(it.payments + p)) }
    fun replacePayment(old: PlannedPrepayment, new: PlannedPrepayment) =
        plan.update { it.copy(payments = PrepayPlanner.mergeSameMonth(it.payments.map { x -> if (x === old) new else x })) }
    fun removePayment(p: PlannedPrepayment) = plan.update { it.copy(payments = it.payments.filterNot { x -> x === p }) }
    fun reset() { plan.value = PrepayPlan() }
}

private val MONTH = DateTimeFormatter.ofPattern("MMM yyyy")
private fun YearMonth.label() = format(MONTH)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoanPrepayScreen(onBack: () -> Unit, vm: LoanPrepayViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val l = ui.liability
    val r = ui.result
    val hide = ui.hideAmounts
    fun m(v: Double) = if (hide) "• • • •" else Money.compact(v)
    fun full(v: Double) = if (hide) "• • • •" else Money.inr(v)
    var editing by remember { mutableStateOf<PlannedPrepayment?>(null) }
    var adding by remember { mutableStateOf(false) }
    val thisMonth = YearMonth.now()

    CompositionLocalProvider(LocalHideAmounts provides hide) {
        ScreenScaffold(topBar = {
            AppTopBar("Part-payment simulator", onBack = onBack) {
                if (ui.plan != PrepayPlan()) TextButton(onClick = vm::reset) { Text("Reset") }
            }
        }) { padding ->
            if (l == null || r == null) {
                if (ui.loaded) Text(
                    "The simulator works for loans with a start date, tenure and EMI.",
                    modifier = Modifier.padding(padding).padding(16.dp),
                )
                return@ScreenScaffold
            }
            val base = r.baseline
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // ---- result, always at the top
                SectionCard(title = l.name) {
                    CompareRow("", "Now", "With your plan", bold = true)
                    CompareRow("Loan-free by", base.endDate?.let { Dates.month(it) } ?: "—", r.plan.endDate?.let { Dates.month(it) } ?: "—")
                    CompareRow("EMIs left", "${base.emisLeft}", "${r.plan.emisLeft}")
                    CompareRow("Interest still to pay", m(base.interestLeft), m(r.plan.interestLeft))
                    CompareRow("EMI", m(base.emiNow), emiText(r.plan, ::m))
                    if (!ui.plan.isEmpty) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        PaySchedule(r.plan.runs, ::m)
                        Spacer(Modifier.height(8.dp))
                        if (r.interestSaved > 1 || r.monthsSaved > 0) {
                            Text(
                                "You save ${m(r.interestSaved)} in interest" + if (r.monthsSaved > 0) " and finish ${Dates.duration(r.monthsSaved)} sooner." else ".",
                                style = MaterialTheme.typography.titleSmall, color = Brand.Gain,
                            )
                            r.savedPerRupee?.takeIf { r.extraPaid > 0 }?.let {
                                Text(
                                    "Part payments of ${m(r.extraPaid)} save ₹${"%.2f".format(it)} of interest per ₹1 paid.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            Text("This plan doesn't change the loan yet.", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Text(
                            "Raise the EMI or add part payments below; the numbers update as you go. Nothing is saved to the loan.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }

                // ---- higher EMI
                SectionCard(title = "Pay a higher EMI") {
                    var text by remember(ui.plan.newEmi) { mutableStateOf(ui.plan.newEmi?.let { Math.round(it).toString() } ?: "") }
                    Text("Current EMI ${full(base.emiNow)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.0, 5.0, 10.0, 20.0).forEach { pct ->
                            val target = if (pct == 0.0) null else Math.round(base.emiNow * (1 + pct / 100)).toDouble()
                            FilterChip(
                                selected = ui.plan.newEmi == target,
                                onClick = { vm.setEmi(target) },
                                label = { Text(if (pct == 0.0) "Same" else "+${pct.toInt()}%", maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    OutlinedTextField(
                        value = text,
                        onValueChange = { t -> text = t.filter { it.isDigit() }; vm.setEmi(FormCodec.num(text)) },
                        label = { Text("New EMI") }, prefix = { Text("₹ ") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Starting", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        MonthStepper(ui.plan.emiFrom ?: thisMonth.plusMonths(1), min = thisMonth, onChange = vm::setEmiFrom)
                    }
                    Text("Raise it every year by", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0.0, 5.0, 7.5, 10.0).forEach { pct ->
                            FilterChip(
                                selected = ui.plan.stepUpPct == pct, onClick = { vm.setStepUp(pct) },
                                label = { Text(if (pct == 0.0) "No step-up" else "${Money.pct(pct, 1).removeSuffix(".0%").removeSuffix("%")}%", maxLines = 1, softWrap = false) },
                            )
                        }
                    }
                    Text(
                        "A step-up suits salary hikes: the EMI goes up by this much each year from the month above.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                // ---- part payments
                SectionCard(title = "Part payments", trailing = {
                    TextButton(onClick = { adding = true }) { Icon(Icons.Filled.Add, null); Text("Add") }
                }) {
                    if (ui.plan.payments.isEmpty()) {
                        Text(
                            "Add one or more: a bonus in March, a yearly amount, any month. For each, choose to keep the EMI (finish sooner) or keep the end date (lower EMI).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    ui.plan.payments.forEachIndexed { i, p ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val impact = ui.perPayment.firstOrNull { it.payment === p }
                        Row(Modifier.fillMaxWidth().clickable { editing = p }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${full(p.amount)} · ${p.month.label()}" + if (p.yearly) " and every year" else "", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    (if (p.adjust == LoanAdjust.REDUCE_EMI) "Lower EMI, same end date" else "Same EMI, finish sooner") +
                                        (impact?.let { " · alone saves ${m(it.interestSaved)}" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { vm.removePayment(p) }) { Icon(Icons.Filled.Delete, "Remove") }
                        }
                    }
                    OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text("Add a part payment")
                    }
                }

                // ---- month-by-month table of the plan, after the part payments
                if (!ui.plan.isEmpty) {
                    val lines = remember(r) { PrepayPlanner.schedule(r.plan, base.emiNow) }
                    if (lines.isNotEmpty()) SectionCard(title = "Month by month") {
                        ScheduleTable(lines, ::full)
                    }
                }

                // ---- keep EMI or keep tenure
                ui.tenureVsEmi?.let { (t, e) ->
                    SectionCard(title = "Finish sooner or pay less each month?") {
                        CompareRow("", "Same EMI", "Lower EMI", bold = true)
                        CompareRow("Interest saved", m(t.interestSaved), m(e.interestSaved))
                        CompareRow("Loan-free by", t.plan.endDate?.let { Dates.month(it) } ?: "—", e.plan.endDate?.let { Dates.month(it) } ?: "—")
                        CompareRow("EMI after", emiText(t.plan, ::m), emiText(e.plan, ::m))
                        val diff = t.interestSaved - e.interestSaved
                        Text(
                            if (diff > 1) "Keeping the EMI saves ${m(diff)} more. Choose a lower EMI only if you need the monthly room."
                            else "Both save about the same here.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                // ---- quick ideas
                if (ui.ladder.isNotEmpty()) {
                    SectionCard(title = "Ideas, each on its own") {
                        ui.ladder.forEach { o ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(o.label, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        (if (o.label.startsWith("One extra")) "Pay ${m(o.emi)} more once a year" else if (o.label.contains("every year")) "From ${m(o.emi)}, up 5% yearly" else "EMI ${m(o.emi)}") +
                                            (o.endDate?.let { " · done by ${Dates.month(it)}" } ?: ""),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(m(o.interestSaved), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Brand.Gain)
                                    Text("${Dates.duration(o.monthsSaved)} sooner", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                        Text(
                            "Money put into the loan early earns your loan rate (${Money.pct(l.interestRate, 2)}), guaranteed and tax-free." +
                                if (l.type == LiabilityType.HOME_LOAN) " On a home loan, you may give up part of the Sec 24(b) interest deduction (old regime), so the real gain is a little lower." else "",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                        Text(
                            "Check your lender's prepayment charges (nil on floating-rate home loans for individuals).",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }
        }
    }

    val e = editing
    if (adding || e != null) {
        PaymentDialog(
            existing = e, minMonth = thisMonth,
            onDismiss = { adding = false; editing = null },
            onSave = { p -> if (e != null) vm.replacePayment(e, p) else vm.addPayment(p); adding = false; editing = null },
        )
    }
}

/** "How you'd pay": each run of equal EMIs on one line, so a big EMI that ends the loan early is easy to follow. */
@Composable
private fun PaySchedule(runs: List<PayRun>, m: (Double) -> String) {
    if (runs.isEmpty()) return
    Text("How you'd pay", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val shown: List<PayRun?> = if (runs.size > 6) runs.take(4) + listOf(null) + runs.takeLast(1) else runs
    shown.forEach { run ->
        if (run == null) {
            Text("…", style = MaterialTheme.typography.bodySmall)
            return@forEach
        }
        val isLast = run === runs.last() && runs.size > 1
        val months = if (run.count == 1) Dates.month(run.from) else "${Dates.month(run.from)} – ${Dates.month(run.to)}"
        val what = when {
            isLast && run.count == 1 -> "${m(run.amount)} (last EMI, clears the loan)"
            run.count == 1 -> "1 EMI of ${m(run.amount)}"
            else -> "${run.count} EMIs of ${m(run.amount)}"
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(months, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(what, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.End, modifier = Modifier.weight(1.6f))
        }
    }
}

/**
 * Month | EMI | Part pay | Principal | Monthly interest | Outstanding balance, in full rupees like a bank's
 * amortisation table. The table scrolls sideways on narrow screens; months where the EMI changes or a part
 * payment is made are bold.
 */
@Composable
private fun ScheduleTable(lines: List<ScheduleLine>, rs: (Double) -> String) {
    var showAll by remember(lines.size) { mutableStateOf(false) }
    val shown = if (showAll || lines.size <= 6) lines else lines.take(6)
    val dim = MaterialTheme.colorScheme.onSurfaceVariant
    val text = MaterialTheme.colorScheme.onSurface
    val hs = rememberScrollState()
    Column(Modifier.horizontalScroll(hs)) {
        ScheduleRow(
            listOf("Month", "EMI", "Part pay", "Principal", "Monthly interest", "Outstanding balance"),
            MaterialTheme.typography.labelSmall, List(6) { dim }, bold = false, maxLines = 2,
        )
        HorizontalDivider(Modifier.width(SCHEDULE_WIDTHS.sum().dp))
        shown.forEachIndexed { i, l ->
            val part = l.partPayment >= 1.0
            ScheduleRow(
                listOf(
                    "${i + 1} · ${Dates.month(l.date)}", rs(l.emi), if (part) rs(l.partPayment) else "—",
                    rs(l.principal), rs(l.interest), rs(maxOf(0.0, l.balance)),
                ),
                MaterialTheme.typography.bodySmall,
                listOf(dim, text, if (part) Brand.Gain else dim, text, dim, text),
                bold = kotlin.math.abs(l.change) >= 1.0 && !l.isLast || part,
            )
        }
    }
    HorizontalScrollbar(hs)
    if (lines.size > 6) {
        TextButton(onClick = { showAll = !showAll }) {
            Text(if (showAll) "Show less" else "Show all ${lines.size} months")
        }
    }
}

/**
 * A thin scroll bar under a sideways-scrolling table: shows how much is off screen and where you are,
 * and can be dragged. Hidden when everything fits.
 */
@Composable
private fun HorizontalScrollbar(state: ScrollState) {
    if (state.maxValue <= 0 || state.maxValue == Int.MAX_VALUE) return   // fits, or not measured yet
    val track = MaterialTheme.colorScheme.surfaceVariant
    val thumb = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .height(14.dp)
            .pointerInput(state) {
                detectHorizontalDragGestures { change, drag ->
                    change.consume()
                    val view = size.width.toFloat()
                    val content = view + state.maxValue
                    state.dispatchRawDelta(drag * content / view)
                }
            }
            .drawBehind {
                val barH = 6.dp.toPx()
                val y = (size.height - barH) / 2
                val view = size.width
                val content = view + state.maxValue
                val thumbW = (view * view / content).coerceAtLeast(24.dp.toPx())
                val x = (view - thumbW) * state.value / state.maxValue
                val r = CornerRadius(barH / 2, barH / 2)
                drawRoundRect(track, Offset(0f, y), Size(view, barH), r)
                drawRoundRect(thumb, Offset(x, y), Size(thumbW, barH), r)
            },
    )
}

/** Column widths (dp): Month, EMI, Part pay, Principal, Monthly interest, Outstanding balance. */
private val SCHEDULE_WIDTHS = listOf(76, 78, 78, 78, 70, 90)

/** One table row; amount cells stay on one line so they never wrap or get cut. */
@Composable
private fun ScheduleRow(cells: List<String>, style: TextStyle, colors: List<Color>, bold: Boolean, maxLines: Int = 1) {
    val w = if (bold) FontWeight.SemiBold else null
    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        cells.forEachIndexed { i, c ->
            Text(
                c, style = style, color = colors[i], fontWeight = if (i == 0) null else w,
                maxLines = maxLines, softWrap = maxLines > 1,
                textAlign = if (i == 0) TextAlign.Start else TextAlign.End,
                modifier = Modifier.width(SCHEDULE_WIDTHS[i].dp).padding(start = if (i == 0) 0.dp else 6.dp),
            )
        }
    }
}

private fun emiText(o: LoanOutcome, m: (Double) -> String): String =
    if (kotlin.math.abs(o.emiLast - o.emiNow) > 1 && o.emiLast > 0) "${m(o.emiNow)} → ${m(o.emiLast)}" else m(o.emiNow)

@Composable
private fun CompareRow(label: String, now: String, plan: String, bold: Boolean = false) {
    val style = if (bold) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium
    val color = if (bold) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = style, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1.2f))
        Text(now, style = style, color = color, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(plan, style = style, color = if (bold) color else Brand.Gain, fontWeight = if (bold) null else FontWeight.SemiBold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun MonthStepper(value: YearMonth, min: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(value.minusMonths(1)) }, enabled = value.isAfter(min)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Earlier")
        }
        Text(value.label(), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, modifier = Modifier.width(88.dp))
        IconButton(onClick = { onChange(value.plusMonths(1)) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Later") }
    }
}

@Composable
private fun PaymentDialog(existing: PlannedPrepayment?, minMonth: YearMonth, onDismiss: () -> Unit, onSave: (PlannedPrepayment) -> Unit) {
    var amount by remember { mutableStateOf(existing?.amount?.let { Math.round(it).toString() } ?: "") }
    var month by remember { mutableStateOf(existing?.month ?: minMonth.plusMonths(1)) }
    var adjust by remember { mutableStateOf(existing?.adjust ?: LoanAdjust.REDUCE_TENURE) }
    var yearly by remember { mutableStateOf(existing?.yearly ?: false) }
    val value = FormCodec.num(amount) ?: 0.0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add a part payment" else "Part payment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = amount, onValueChange = { t -> amount = t.filter { it.isDigit() } },
                    label = { Text("Amount") }, prefix = { Text("₹ ") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                )
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                    Text("Month", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    MonthStepper(month, minMonth) { month = it }
                }
                Row(Modifier.fillMaxWidth().clickable { yearly = !yearly }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = yearly, onCheckedChange = { yearly = it })
                    Text("Repeat every year in ${month.month.name.lowercase().replaceFirstChar { it.uppercase() }}", style = MaterialTheme.typography.bodyMedium)
                }
                Text("After it", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                listOf(
                    LoanAdjust.REDUCE_TENURE to "Keep the EMI, finish sooner (saves more)",
                    LoanAdjust.REDUCE_EMI to "Keep the end date, lower the EMI",
                ).forEach { (a, label) ->
                    Row(Modifier.fillMaxWidth().clickable { adjust = a }, verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = adjust == a, onClick = { adjust = a })
                        Text(label, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(PlannedPrepayment(month, value, adjust, yearly)) }, enabled = value > 0) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
