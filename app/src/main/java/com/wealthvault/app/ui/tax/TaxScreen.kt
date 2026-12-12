package com.wealthvault.app.ui.tax

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.LoanSimulator
import com.wealthvault.app.domain.calc.Period
import com.wealthvault.app.domain.calc.PrepayVsInvest
import com.wealthvault.app.domain.calc.Tax
import com.wealthvault.app.domain.calc.ValuedLiability
import com.wealthvault.app.domain.model.LiabilityType
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

data class HomeLoanFacts(val loan: ValuedLiability, val fyInterest: Double, val fyPrincipal: Double, val nextFyInterest: Double)

data class TaxUi(
    val loaded: Boolean = false,
    val fy: Period = Tax.fy(LocalDate.now()),
    val oldRegime: Boolean = false,
    val gains: Tax.GainsSummary? = null,
    val deductions: Tax.Deductions? = null,
    val homeLoans: List<HomeLoanFacts> = emptyList(),
    val hideAmounts: Boolean = false,
)

@HiltViewModel
class TaxViewModel @Inject constructor(
    summary: SummaryProvider,
    repo: FinanceRepository,
    private val settings: SettingsStore,
) : ViewModel() {
    val ui: StateFlow<TaxUi> = combine(summary.summary, repo.loanEventsFlow, settings.settings, repo.insuranceFlow) { s, events, st, policies ->
        val today = LocalDate.now()
        val fy = Tax.fy(today)
        val nextFy = Tax.fy(fy.to.plusDays(1))
        val homes = s.liabilities.filter { it.liability.type == LiabilityType.HOME_LOAN && it.status.outstanding > 0 }.map { vl ->
            val rows = runCatching { LoanSimulator.simulate(vl.liability, events.filter { it.liabilityId == vl.liability.id }).rows }.getOrDefault(emptyList())
            val (i, p) = Tax.loanSplit(rows, fy)
            HomeLoanFacts(vl, i, p, Tax.loanSplit(rows, nextFy).first)
        }
        val split = homes.takeIf { it.isNotEmpty() }?.let { h -> h.sumOf { it.fyInterest } to h.sumOf { it.fyPrincipal } }
        TaxUi(
            loaded = true, fy = fy, oldRegime = st.taxRegime == "OLD",
            gains = Tax.unrealisedGains(s.assets, today),
            deductions = Tax.deductions(s.assets, policies, split),
            homeLoans = homes, hideAmounts = st.hideAmounts,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TaxUi())

    fun setRegime(old: Boolean) = viewModelScope.launch { settings.setTaxRegime(if (old) "OLD" else "NEW") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaxScreen(onBack: () -> Unit, onOpenLoans: () -> Unit, vm: TaxViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(topBar = { AppTopBar("Tax planner", onBack = onBack) }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "${ui.fy.label} · Income-tax Act, 2025 (in force from 1 April 2026). Section numbers changed; the limits below didn't. " +
                        "Estimates from what's in the app — check with your CA before filing.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(false to "New regime", true to "Old regime").forEachIndexed { i, (old, label) ->
                        SegmentedButton(selected = ui.oldRegime == old, onClick = { vm.setRegime(old) }, shape = SegmentedButtonDefaults.itemShape(i, 2)) { Text(label) }
                    }
                }
                ui.gains?.let { GainsCard(it) }
                ui.deductions?.let { DeductionsCard(it, ui.oldRegime) }
                val home = ui.homeLoans.firstOrNull()
                if (home != null) PrepayCard(home, ui.oldRegime)
                else TextButton(onClick = onOpenLoans) { Text("Add your home loan for interest, principal and prepay-or-invest ›") }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun Line(label: String, value: Double, bold: Boolean = false, color: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
        MoneyText(value, compact = true, style = MaterialTheme.typography.bodyMedium, fontWeight = if (bold) FontWeight.SemiBold else null, color = color)
    }
}

@Composable
private fun Hint(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))

@Composable
private fun GainsCard(g: Tax.GainsSummary) {
    SectionCard(title = "Equity capital gains (not yet sold)") {
        if (g.rows.isEmpty()) {
            Hint("No equity shares or equity funds with a cost yet.")
            return@SectionCard
        }
        Line("Long-term (held over 12 months)", g.longTerm)
        Line("Short-term", g.shortTerm)
        if (g.unknown != 0.0) Line("Purchase date not set", g.unknown, color = Brand.Gold)
        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Line("Long-term gain you can book tax-free this year", g.taxFreeRoom, bold = true, color = Brand.Gain)
        Line("Tax if you sold everything today", g.taxIfSoldNow, bold = true)
        Hint(
            "Long-term gains: 12.5% above ₹1.25 lakh a year. Short-term: 20%. Booking up to ₹1.25 lakh of long-term gain each year " +
                "and buying back resets your cost tax-free. Gains already booked this year aren't tracked here — subtract them. " +
                "Set the purchase date on a holding to tell long from short term.",
        )
    }
}

@Composable
private fun DeductionsCard(d: Tax.Deductions, oldRegime: Boolean) {
    SectionCard(title = "Deductions · old regime") {
        if (!oldRegime) Hint("You're on the new regime, where these don't reduce your tax. They're shown so you can compare.")
        Text("Sec 123 (was 80C) · limit ₹1.5 lakh", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
        if (d.sec123.isEmpty()) Hint("Nothing found: add life premiums, PPF yearly deposit, ELSS SIPs or EPF basic pay.")
        d.sec123.forEach { Line(it.label, it.amount) }
        Spacer(Modifier.height(6.dp))
        ProgressBar((d.sec123Total / Tax.SEC123_LIMIT).toFloat().coerceIn(0f, 1f), if (d.sec123Total >= Tax.SEC123_LIMIT) Brand.Gain else Brand.Gold)
        Text(
            if (d.sec123Room > 0) "${if (LocalHideAmounts.current) "•••" else Money.compact(d.sec123Room)} of room left" else "Limit used ✓",
            style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(top = 4.dp),
        )

        Text("Sec 126 (was 80D) · health insurance", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
        if (d.sec126.isEmpty()) Hint("No health policy you pay for yourself.")
        d.sec126.forEach { Line(it.label, it.amount) }
        Hint("Up to ₹25,000 for you and family (₹50,000 if a senior citizen), plus the same again for parents. Employer group cover doesn't count.")

        if (d.homeInterest > 0) {
            Text("Home-loan interest · self-occupied", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
            Line("Interest this year", d.homeInterest)
            Line("Deductible (up to ₹2 lakh)", d.homeInterestAllowed, bold = true)
        }
    }
}

/** Prepay the home loan or invest the lump sum, after tax. */
@Composable
private fun PrepayCard(h: HomeLoanFacts, oldRegime: Boolean) {
    val st = h.loan.status
    var lump by rememberSaveable { mutableStateOf("100000") }
    var ret by rememberSaveable { mutableStateOf("11") }
    var slab by rememberSaveable { mutableStateOf("30") }
    val r = remember(lump, ret, slab, oldRegime, st) {
        PrepayVsInvest.compare(
            st.outstanding, st.currentRate.takeIf { it > 0 } ?: h.loan.liability.interestRate, st.emi,
            lump.toDoubleOrNull() ?: 0.0, ret.toDoubleOrNull() ?: 0.0, oldRegime, slab.toDoubleOrNull() ?: 0.0,
            h.nextFyInterest.takeIf { it > 0 } ?: h.fyInterest,
        )
    }
    val hide = LocalHideAmounts.current
    fun m(v: Double) = if (hide) "•••" else Money.compact(v)
    SectionCard(title = "Prepay home loan or invest?") {
        Text(h.loan.liability.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Num("Lump sum ₹", lump, Modifier.weight(1.3f)) { lump = it }
            Num("Return %", ret, Modifier.weight(1f)) { ret = it }
            if (oldRegime) Num("Slab %", slab, Modifier.weight(1f)) { slab = it }
        }
        if (r == null) {
            Hint("Enter a lump sum. Needs the loan's EMI and outstanding.")
            return@SectionCard
        }
        Spacer(Modifier.height(8.dp))
        Text("Loan rate after tax benefit: ${Money.pct(r.effectiveLoanRate, 2)} p.a.", style = MaterialTheme.typography.bodyMedium)
        Text("Prepaying saves ${m(r.interestSaved)} interest and ends the loan ${r.monthsSaved / 12}y ${r.monthsSaved % 12}m sooner.", style = MaterialTheme.typography.bodyMedium)
        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text("By the loan's original end (${r.months / 12}y ${r.months % 12}m), after tax:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Line("Prepay, then invest the freed EMIs", r.prepayValue, bold = r.prepayWins)
        Line("Invest the lump sum", r.investValue, bold = !r.prepayWins)
        Text(
            (if (r.prepayWins) "Prepaying comes out ahead by " else "Investing comes out ahead by ") + m(r.difference),
            style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Brand.Gain, modifier = Modifier.padding(top = 6.dp),
        )
        r.breakEvenReturn?.let { Hint("Break-even: investing wins only if it earns more than ${Money.pct(it, 1)} a year, every year.") }
        Hint(
            "Returns aren't guaranteed; prepaying is a sure saving. Gains taxed as equity (12.5%). " +
                (if (oldRegime) "In the old regime the extra interest you'd pay is partly deductible (up to ₹2 lakh a year), credited to investing. " else "") +
                "Many people keep an emergency fund first and split the rest.",
        )
    }
}

@Composable
private fun Num(label: String, value: String, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == '.' }.take(10)) }, label = { Text(label, maxLines = 1) },
        singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = modifier,
    )
}
