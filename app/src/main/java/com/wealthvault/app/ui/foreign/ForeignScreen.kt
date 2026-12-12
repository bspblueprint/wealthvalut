package com.wealthvault.app.ui.foreign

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.calc.ForeignSummary
import com.wealthvault.app.domain.calc.Lrs
import com.wealthvault.app.domain.calc.LrsYear
import com.wealthvault.app.domain.calc.RemitPurpose
import com.wealthvault.app.domain.calc.Remittance
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.ChoiceField
import com.wealthvault.app.ui.components.DateField
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.GainText
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.masked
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

data class ForeignUi(
    val loaded: Boolean = false,
    val foreign: ForeignSummary? = null,
    val thisYear: LrsYear? = null,
    val years: List<LrsYear> = emptyList(),
    val usdInr: Double = 0.0,
    val hideAmounts: Boolean = false,
)

@HiltViewModel
class ForeignViewModel @Inject constructor(
    summaryProvider: SummaryProvider,
    private val repo: FinanceRepository,
    settings: SettingsStore,
) : ViewModel() {
    val ui: StateFlow<ForeignUi> = combine(summaryProvider.summary, repo.remittancesFlow, settings.settings) { s, remits, st ->
        val fy = Lrs.fyStart(LocalDate.now())
        ForeignUi(
            loaded = true,
            foreign = Lrs.foreign(s.assets, remits, st.usdInr),
            thisYear = Lrs.year(remits, fy, st.usdInr),
            years = Lrs.years(remits, st.usdInr),
            usdInr = st.usdInr,
            hideAmounts = st.hideAmounts,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ForeignUi())

    fun save(r: Remittance) = viewModelScope.launch { repo.save(r) }
    fun delete(id: Long) = viewModelScope.launch { repo.deleteRemittance(id) }
}

@Composable
fun ForeignScreen(onBack: () -> Unit, onOpenAsset: (Long) -> Unit, vm: ForeignViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Remittance?>(null) }
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            topBar = { AppTopBar("Foreign investments & LRS", onBack = onBack) },
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { editing = Remittance(date = LocalDate.now(), amountInr = 0.0) },
                    icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add remittance") },
                )
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ui.foreign?.let { f -> item { HoldingsCard(f, onOpenAsset) } }
                ui.thisYear?.let { y -> item { LrsCard(y) } }
                if (ui.loaded && ui.years.isEmpty()) {
                    item {
                        EmptyState(
                            Icons.Filled.Public, "No remittances yet",
                            "Add each transfer abroad (Vested, INDmoney, bank wire, fees for a child's college). " +
                                "The app tracks your \$250,000 LRS limit and the TCS you can claim back in your tax return.",
                        )
                    }
                }
                ui.years.forEach { y ->
                    item(key = "fy${y.fyStart}") {
                        SectionCard(title = "${y.label} · ${masked(Money.compact(y.inr))} · ${masked(Money.usd(y.usd))}") {
                            y.remittances.forEachIndexed { i, r ->
                                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                RemitRow(r) { editing = r }
                            }
                        }
                    }
                }
                item { RulesCard() }
            }
        }
        editing?.let { r ->
            RemitDialog(
                initial = r, usdInr = ui.usdInr,
                usedBefore = { date -> ui.years.firstOrNull { it.fyStart == Lrs.fyStart(date) }?.remittances?.filter { it.id != r.id && it.purpose.countsToThreshold }?.sumOf { it.amountInr } ?: 0.0 },
                onDismiss = { editing = null },
                onSave = { vm.save(it); editing = null },
                onDelete = if (r.id != 0L) ({ vm.delete(r.id); editing = null }) else null,
            )
        }
    }
}

@Composable
private fun HoldingsCard(f: ForeignSummary, onOpenAsset: (Long) -> Unit) {
    SectionCard(title = "Foreign holdings") {
        if (f.holdings.isEmpty()) {
            Text(
                "No foreign holdings yet. Add US stocks/ETFs from Wealth → + → \"US stock / ETF\", or any asset held in another currency.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@SectionCard
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                MoneyText(f.valueInr, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(masked(Money.usd(f.valueUsd)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GainText(f.gain, if (f.investedInr > 0) f.gain / f.investedInr * 100 else null, style = MaterialTheme.typography.bodyMedium)
        }
        f.gainOnMoneySent?.let { g ->
            Spacer(Modifier.height(6.dp))
            KeyValueRow("Money sent for investing", masked(Money.inr(f.sentForInvesting)))
            KeyValueRow(
                "Gain on money sent (incl. ₹/$ move, fees)",
                masked(Money.signedCompact(g) + " · " + Money.pct(g / f.sentForInvesting * 100, signed = true)),
                if (g >= 0) Brand.Gain else Brand.Loss,
            )
        }
        Spacer(Modifier.height(8.dp))
        f.holdings.forEach { va ->
            Row(
                Modifier.fillMaxWidth().clickable { onOpenAsset(va.asset.id) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(va.asset.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                    Text(
                        va.asset.type.label + if (va.asset.currency != "INR") " · ${va.asset.currency}" else "",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                MoneyText(va.valuation.current, compact = true, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun LrsCard(y: LrsYear) {
    SectionCard(title = "LRS · ${y.label} (Apr–Mar)") {
        Row {
            Column(Modifier.weight(1f)) {
                Text("Sent abroad", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(masked(Money.usd(y.usd)), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("Left of \$250,000", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(masked(Money.usd(y.usdLeft)), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(6.dp))
        ProgressBar((y.usdPct / 100).toFloat().coerceIn(0f, 1f), if (y.usdPct > 90) Brand.Loss else Brand.classColor(AssetClass.INTL_EQUITY))
        Spacer(Modifier.height(14.dp))
        KeyValueRow("TCS-free ₹10 lakh used", masked(Money.compact(y.thresholdUsed)) + " / ₹10L")
        ProgressBar((y.thresholdUsed / Lrs.TCS_THRESHOLD).toFloat().coerceIn(0f, 1f), if (y.thresholdLeft <= 0) Brand.Loss else Brand.Gold)
        Spacer(Modifier.height(10.dp))
        KeyValueRow("TCS paid this year (claim in ITR)", masked(Money.inr(y.tcsPaid)), if (y.tcsPaid > 0) Brand.Gold else androidx.compose.ui.graphics.Color.Unspecified)
        if (y.fees > 0) KeyValueRow("Bank / platform fees", masked(Money.inr(y.fees)))
        Text(
            if (y.thresholdLeft > 0) "You can send ${masked(Money.compact(y.thresholdLeft))} more this year before TCS starts (except tour packages, 2% from the first rupee)."
            else "Above ₹10 lakh: banks collect 20% TCS on investment/gifts, 2% on education/medical, nil on loan-funded education.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun RemitRow(r: Remittance, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(r.purpose.label.substringBefore(" ("), style = MaterialTheme.typography.bodyLarge)
            val bits = listOfNotNull(
                Dates.short(r.date), r.via.ifBlank { null },
                r.fxRate?.let { "₹${"%.2f".format(it)}/${r.currency}" },
                r.tcs.takeIf { it > 0 }?.let { "TCS ${masked(Money.compact(it))}" },
            )
            Text(bits.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(horizontalAlignment = Alignment.End) {
            MoneyText(r.amountInr, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            r.foreignAmount?.let {
                Text(masked("%,.2f %s".format(it, r.currency)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun RulesCard() {
    SectionCard(title = "Rules at a glance") {
        listOf(
            "LRS: up to \$250,000 per person per financial year (April–March), across all banks and platforms.",
            "TCS from 1 Apr 2026: nil up to ₹10 lakh a year; above that 20% for investments and gifts, 2% for self-funded education or medical, nil for education paid from a bank loan. Tour packages: 2% from the first rupee.",
            "TCS is not a cost: it shows in Form 26AS / AIS against your PAN and is adjusted against your tax or refunded when you file the ITR.",
            "Foreign assets go in Schedule FA of the ITR (calendar-year basis) even if there was no income.",
        ).forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 3.dp)) }
        Text("Rules change with each Budget; check with your bank or CA before a large transfer.", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
    }
}

private fun num(s: String): Double? = s.replace(",", "").trim().toDoubleOrNull()
private fun fmt(d: Double?): String = d?.takeIf { it != 0.0 }?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""

@Composable
private fun RemitDialog(
    initial: Remittance,
    usdInr: Double,
    usedBefore: (LocalDate) -> Double,
    onDismiss: () -> Unit,
    onSave: (Remittance) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var date by remember { mutableStateOf(initial.date.toString()) }
    var inr by remember { mutableStateOf(fmt(initial.amountInr)) }
    var foreign by remember { mutableStateOf(fmt(initial.foreignAmount)) }
    var currency by remember { mutableStateOf(initial.currency) }
    var purpose by remember { mutableStateOf(initial.purpose) }
    var via by remember { mutableStateOf(initial.via) }
    var tcs by remember { mutableStateOf(fmt(initial.tcs)) }
    var fees by remember { mutableStateOf(fmt(initial.fees)) }
    var notes by remember { mutableStateOf(initial.notes) }

    val d = runCatching { LocalDate.parse(date) }.getOrNull()
    val amount = num(inr)
    val estimate = if (amount != null && d != null) Lrs.estimateTcs(amount, purpose, usedBefore(d)) else null
    val valid = d != null && amount != null && amount > 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Add remittance" else "Edit remittance") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateField("Date", date, if (d == null) "Pick a date" else null, null) { date = it }
                ChoiceField("Purpose", purpose.label, RemitPurpose.entries.map { it.label }) { l -> purpose = RemitPurpose.entries.first { it.label == l } }
                NumField("Amount sent (₹, excl. TCS & fees)", inr) { inr = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Received abroad", foreign, Modifier.weight(1f)) { foreign = it }
                    OutlinedTextField(
                        currency, { currency = it.filter(Char::isLetter).take(3).uppercase() },
                        label = { Text("Currency") }, singleLine = true, modifier = Modifier.width(96.dp),
                    )
                }
                val rate = num(foreign)?.takeIf { it > 0 }?.let { f -> amount?.let { it / f } }
                if (rate != null) {
                    val note = if (currency == "USD" && usdInr > 0) " (reference ₹${"%.2f".format(usdInr)})" else ""
                    Text("Rate you got: ₹${"%.2f".format(rate)} per $currency$note", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(via, { via = it }, label = { Text("Bank / platform") }, placeholder = { Text("e.g. HDFC Bank, Vested, INDmoney") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("TCS collected (₹)", tcs, Modifier.weight(1f)) { tcs = it }
                    NumField("Fees (₹)", fees, Modifier.weight(1f)) { fees = it }
                }
                if (estimate != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Expected TCS: ${Money.inr(estimate)}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { tcs = fmt(estimate.let { Math.round(it).toDouble() }).ifEmpty { "0" } }) { Text("Use") }
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(enabled = valid, onClick = {
                onSave(
                    initial.copy(
                        date = d!!, amountInr = amount!!, foreignAmount = num(foreign)?.takeIf { it > 0 },
                        currency = currency.ifBlank { "USD" }, purpose = purpose, via = via.trim(),
                        tcs = num(tcs) ?: 0.0, fees = num(fees) ?: 0.0, notes = notes.trim(),
                    ),
                )
            }) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) TextButton(onClick = onDelete) { Text("Delete", color = Brand.Loss) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun NumField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == '.' || it == ',' }) },
        label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}
