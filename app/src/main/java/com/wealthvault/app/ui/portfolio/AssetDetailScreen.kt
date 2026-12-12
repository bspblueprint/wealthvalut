package com.wealthvault.app.ui.portfolio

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.AssetValuation
import com.wealthvault.app.domain.calc.FinanceMath
import com.wealthvault.app.domain.calc.Valuator
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.model.MarketContext
import com.wealthvault.app.domain.model.ValuationMethod
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.epf.BankSmsScanButton
import com.wealthvault.app.ui.epf.EpfRequestButtons
import com.wealthvault.app.ui.epf.EpfSmsScanButton
import com.wealthvault.app.ui.epf.NpsRequestButton
import com.wealthvault.app.ui.epf.NpsSmsScanButton
import com.wealthvault.app.ui.components.ColorDot
import com.wealthvault.app.ui.components.GainText
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.LabeledValue
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.Pill
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.Slice
import com.wealthvault.app.ui.components.StackedBar
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import java.time.temporal.ChronoUnit

@Composable
fun AssetDetailScreen(onBack: () -> Unit, onEdit: (String, Long) -> Unit, vm: AssetDetailViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    var confirmDelete by remember { mutableStateOf(false) }
    var quickEdit by remember { mutableStateOf(false) }

    LaunchedEffect(ui.loading, ui.asset) { if (!ui.loading && ui.asset == null) onBack() } // deleted from the editor
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }

    val a = ui.asset
    val v = ui.valuation
    val ctx = ui.market

    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                AppTopBar(a?.name ?: "", onBack = onBack) {
                    if (a?.type == AssetType.MUTUAL_FUND) IconButton(onClick = vm::refreshNav) { Icon(Icons.Filled.Refresh, "Refresh NAV") }
                    if (a != null) IconButton(onClick = { onEdit(a.type.name, a.id) }) { Icon(Icons.Filled.Edit, "Edit") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                }
            },
        ) { padding ->
            if (a == null || v == null || ctx == null) return@ScreenScaffold
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SummaryCard(a, v) { quickEdit = true }
                if (a.type == AssetType.EPF) {
                    SectionCard(title = "Refresh from EPFO") {
                        EpfRequestButtons()
                        Spacer(Modifier.height(8.dp))
                        EpfSmsScanButton(targetId = a.id)
                    }
                }
                if (a.type == AssetType.NPS) {
                    SectionCard(title = "Refresh from NPS") {
                        NpsRequestButton()
                        Spacer(Modifier.height(8.dp))
                        NpsSmsScanButton(targetId = a.id)
                    }
                }
                if (a.type == AssetType.BANK_ACCOUNT) BankSmsScanButton(onlyAssetId = a.id)
                TypeInsights(a, v, ctx)
                DetailsCard(a)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${a?.name ?: "asset"}?") },
            text = { Text("This removes it from your net worth. Backup files you exported earlier still contain it.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; vm.delete() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
    if (quickEdit && a != null) QuickUpdateDialog(a, onDismiss = { quickEdit = false }) { vm.quickUpdate(it); quickEdit = false }
}

private fun quickLabel(a: Asset): String = when {
    a.type == AssetType.MUTUAL_FUND -> "Current NAV"
    a.type == AssetType.US_STOCK -> "Current price (USD)"
    a.type == AssetType.ESOP_RSU -> "Current FMV per share"
    a.type == AssetType.GOLD_PHYSICAL -> "24K price per gram"
    a.type.method == ValuationMethod.MARKET -> "Current price"
    a.type.method == ValuationMethod.UNITS_OR_BALANCE && (a.quantity ?: 0.0) > 0 -> "Current NAV"
    else -> "Current balance / value"
}

private fun canQuickUpdate(a: Asset) = a.type.method != ValuationMethod.FIXED_DEPOSIT && a.type.method != ValuationMethod.RECURRING_DEPOSIT

@Composable
private fun QuickUpdateDialog(a: Asset, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val initial = when (a.type.method) {
        ValuationMethod.MARKET, ValuationMethod.ESOP -> a.currentPrice
        ValuationMethod.UNITS_OR_BALANCE -> if ((a.quantity ?: 0.0) > 0) a.currentPrice else a.currentValue
        else -> a.currentValue
    }
    var text by remember { mutableStateOf(FormCodec.plain(initial)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Update ${quickLabel(a).lowercase()}") },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { t -> text = t.filter { it.isDigit() || it == '.' } }, singleLine = true,
                label = { Text(quickLabel(a)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            )
        },
        confirmButton = { TextButton(onClick = { FormCodec.num(text)?.let(onSave) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SummaryCard(a: Asset, v: AssetValuation, onQuickUpdate: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(a.type.label, Brand.classColor(a.assetClass))
            Spacer(Modifier.width(8.dp))
            Pill(a.assetClass.label.substringBefore(" ("), MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Text("Current value", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(v.current, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
        if (v.invested > 0 && a.type != AssetType.ESOP_RSU) GainText(v.gain, v.gainPct, style = MaterialTheme.typography.bodyMedium)
        FreshBadge(a)
        if (a.type == AssetType.GOLD_ETF && a.extra(X.GOLD_KIND) == com.wealthvault.app.domain.calc.GoldSip.DIGITAL && a.currentPrice == null) {
            Text(
                "Valued at what selling would fetch: today's 24K rate less about 3% (the platform's buy-sell spread). GST paid on buying isn't refunded.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (a.isRestricted) {
            Text(
                "Meal / metro card balance: counted in net worth, but not in your emergency fund or investable assets.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth()) {
            LabeledValue("Invested", if (LocalHideAmounts.current) "•••" else Money.compact(v.invested), Modifier.weight(1f))
            LabeledValue("CAGR", v.cagr?.let { Money.pct(it) } ?: "—", Modifier.weight(1f))
            LabeledValue("Updated", a.updatedAt.takeIf { it > 0 }?.let {
                Dates.dayMonth(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).toLocalDate())
            } ?: "—", Modifier.weight(1f), alignEnd = true)
        }
        if (canQuickUpdate(a)) {
            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = onQuickUpdate, modifier = Modifier.fillMaxWidth()) { Text("Update ${quickLabel(a).lowercase()}") }
        }
    }
}

@Composable
private fun money(v: Double?): String = when {
    v == null -> "—"
    LocalHideAmounts.current -> "• • • •"
    else -> Money.inr(v)
}

@Composable
private fun TypeInsights(a: Asset, v: AssetValuation, ctx: MarketContext) {
    val today = ctx.today
    when (a.type) {
        AssetType.ESOP_RSU -> {
            val s = Valuator.esop(a, ctx)
            val total = a.quantity ?: 0.0
            SectionCard(title = if (s.isRsu) "RSU vesting" else "ESOP vesting") {
                ProgressBar((s.vested / total.coerceAtLeast(1.0)).toFloat(), Brand.classColor(a.assetClass))
                Spacer(Modifier.height(8.dp))
                KeyValueRow("Vested", "${Money.units(s.vested, 0)} of ${Money.units(total, 0)} units")
                KeyValueRow("Exercised / sold", Money.units(s.exercised, 0))
                KeyValueRow("Held & vested", Money.units(s.held, 0))
                KeyValueRow("Value per unit (INR)", money(s.perUnitValueInr))
                KeyValueRow("Unvested value (not in net worth)", money(v.potential))
                s.nextVest?.let { KeyValueRow("Next vest", "${Dates.short(it.date)} · ${Money.units(it.units, 0)} units") }
                val slab = (a.extraDouble(X.TAX_SLAB) ?: 30.0) / 100
                val perquisite = s.held * s.perUnitValueInr
                if (perquisite > 0) {
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    KeyValueRow(if (s.isRsu) "Perquisite already taxed at vest" else "Perquisite if exercised today", money(perquisite))
                    if (!s.isRsu) KeyValueRow("Est. tax @ ${Money.pct(slab * 100, 0)} + 4% cess", money(perquisite * slab * 1.04))
                }
            }
            SectionCard(title = "Vesting schedule") {
                s.schedule.forEach { e ->
                    val past = !e.date.isAfter(today)
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        ColorDot(if (past) Brand.Gain else MaterialTheme.colorScheme.outline)
                        Spacer(Modifier.width(10.dp))
                        Text(Dates.short(e.date), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text("+${Money.units(e.units, 0)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("  (${Money.units(e.cumulative, 0)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        AssetType.EPF -> {
            val basic = a.extraDouble(X.MONTHLY_BASIC)
            val age = a.extraInt(X.CURRENT_AGE)
            val retire = a.extraInt(X.RETIREMENT_AGE) ?: 58
            SectionCard(title = "EPF insights") {
                a.extra(X.UAN)?.let { KeyValueRow("UAN", it) }
                a.extraDouble(X.EMPLOYEE_SHARE)?.let { KeyValueRow("Employee share", money(it)) }
                a.extraDouble(X.EMPLOYER_SHARE)?.let { KeyValueRow("Employer share", money(it)) }
                a.extraDouble(X.EPS_BALANCE)?.let { KeyValueRow("Pension (EPS) — not in net worth", money(it)) }
                if (basic != null) {
                    val employeePct = a.extraDouble(X.EMPLOYEE_PCT) ?: 12.0
                    val vpf = a.extraDouble(X.VPF_PCT) ?: 0.0
                    KeyValueRow("Your monthly contribution", money(basic * (employeePct + vpf) / 100))
                    KeyValueRow("Employer → EPF (after EPS)", money(FinanceMath.employerEpfShare(basic)))
                    KeyValueRow("Interest this year (approx.)", money(v.current * (a.interestRate ?: 8.25) / 100))
                    if (age != null && retire > age) {
                        val p = FinanceMath.epfProjection(
                            v.current, basic, a.interestRate ?: 8.25, retire - age, employeePct, vpf, a.extraDouble(X.SALARY_GROWTH) ?: 0.0,
                        )
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        KeyValueRow("Projected corpus at $retire", money(p.corpus), Brand.Gain)
                        KeyValueRow("Future contributions", money(p.totalContribution))
                    } else Hint("Add your age to see the corpus at retirement.")
                } else Hint("Add monthly Basic + DA to see contribution split and projection.")
            }
        }
        AssetType.PPF -> {
            val maturity = a.maturityDate ?: a.startDate?.plusYears(15)
            SectionCard(title = "PPF insights") {
                KeyValueRow("Interest rate", Money.pct(a.interestRate ?: 7.1, 2))
                maturity?.let {
                    KeyValueRow("Matures on", Dates.short(it))
                    val yearsLeft = ChronoUnit.YEARS.between(today, it).toInt().coerceAtLeast(0)
                    val yearly = a.extraDouble(X.YEARLY_CONTRIBUTION) ?: 0.0
                    KeyValueRow("Projected maturity value", money(FinanceMath.ppfMaturity(v.current, yearly, a.interestRate ?: 7.1, yearsLeft)), Brand.Gain)
                    Hint("Assumes ${money(yearly)} deposited each year. Can be extended in blocks of 5 years after maturity.")
                } ?: Hint("Add the account opening date to see maturity.")
            }
        }
        AssetType.NPS -> {
            val alloc = listOf(
                Triple("Equity", a.extraDouble(X.EQUITY_PCT) ?: 0.0, Brand.classColor(com.wealthvault.app.domain.model.AssetClass.EQUITY)),
                Triple("Corp bonds", a.extraDouble(X.CORP_BOND_PCT) ?: 0.0, Brand.classColor(com.wealthvault.app.domain.model.AssetClass.DEBT)),
                Triple("Govt. sec", a.extraDouble(X.GSEC_PCT) ?: 0.0, Brand.Gold),
                Triple("Alternative", a.extraDouble(X.ALT_PCT) ?: 0.0, Brand.classColor(com.wealthvault.app.domain.model.AssetClass.ALTERNATIVE)),
            ).filter { it.second > 0 }
            SectionCard(title = "NPS insights") {
                a.extra(X.PRAN)?.let { KeyValueRow("PRAN", it) }
                a.extra(X.NPS_CHOICE)?.let { KeyValueRow("Choice", it) }
                a.extraDouble(X.EMPLOYER_CONTRIBUTION)?.let { KeyValueRow("Employer contribution", money(it)) }
                if (alloc.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    StackedBar(alloc.map { Slice(it.second.toFloat(), it.third) })
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        alloc.forEach { Text("${it.first} ${it.second.toInt()}%", style = MaterialTheme.typography.labelSmall, color = it.third) }
                    }
                }
                val age = a.extraInt(X.CURRENT_AGE)
                if (age != null && age < 60) {
                    val months = (60 - age) * 12
                    val r = a.extraDouble(X.EXPECTED_RETURN) ?: 10.0
                    val corpus = FinanceMath.futureValue(v.current, r, (60 - age).toDouble()) +
                        FinanceMath.sipFutureValue(a.extraDouble(X.MONTHLY_CONTRIBUTION) ?: 0.0, r, months)
                    val annuity = (a.extraDouble(X.ANNUITY_PCT) ?: 40.0).coerceIn(40.0, 100.0) / 100
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    KeyValueRow("Projected corpus at 60", money(corpus), Brand.Gain)
                    KeyValueRow("Lump sum (tax-free, ${Money.pct((1 - annuity) * 100, 0)})", money(corpus * (1 - annuity)))
                    KeyValueRow("Annuity purchase (${Money.pct(annuity * 100, 0)})", money(corpus * annuity))
                    KeyValueRow("Est. pension / month @ 6%", money(corpus * annuity * 0.06 / 12))
                } else if (age == null) Hint("Add your age and monthly contribution to project your corpus at 60.")
            }
        }
        AssetType.FIXED_DEPOSIT, AssetType.RECURRING_DEPOSIT -> {
            SectionCard(title = "Deposit") {
                KeyValueRow("Rate", Money.pct(a.interestRate, 2))
                a.extra(X.COMPOUNDING)?.let { KeyValueRow("Compounding", it) }
                KeyValueRow("Interest accrued so far", money(v.current - v.invested), Brand.Gain)
                a.maturityDate?.let { m ->
                    val days = ChronoUnit.DAYS.between(today, m)
                    KeyValueRow("Maturity", "${Dates.short(m)}${if (days >= 0) " · $days days" else " · matured"}")
                    if (a.type == AssetType.FIXED_DEPOSIT) KeyValueRow("Maturity value", money(Valuator.fdMaturityValue(a)))
                    val total = a.startDate?.let { ChronoUnit.DAYS.between(it, m).toFloat() } ?: 0f
                    if (total > 0) {
                        Spacer(Modifier.height(6.dp))
                        ProgressBar(1f - days.coerceAtLeast(0L).toFloat() / total, Brand.classColor(a.assetClass))
                    }
                }
                Hint("FD interest is taxed at your slab rate every year, even for cumulative deposits.")
            }
        }
        AssetType.SGB -> SectionCard(title = "Sovereign Gold Bond") {
            val issue = (a.avgCost ?: 0.0) * (a.quantity ?: 0.0)
            KeyValueRow("Price used (per gram)", money(a.currentPrice ?: ctx.gold24kPerGram))
            KeyValueRow("Coupon income / year", money(issue * (a.interestRate ?: 2.5) / 100), Brand.Gain)
            a.maturityDate?.let { KeyValueRow("Matures", Dates.short(it)) }
            Hint("Capital gains on redemption at maturity are tax-free. Coupon is taxable at slab rate.")
        }
        AssetType.GOLD_PHYSICAL -> SectionCard(title = "Gold") {
            KeyValueRow("Weight", "${Money.units(a.quantity)} g · ${a.extra(X.PURITY) ?: "22K"}")
            KeyValueRow("24K rate used", money(a.currentPrice ?: ctx.gold24kPerGram) + " / g")
            KeyValueRow("Purity factor", Money.units(Valuator.purityFactor(a.extra(X.PURITY))))
            Hint("Update the gold rate in More → Settings → Market rates to revalue all physical gold at once.")
        }
        AssetType.US_STOCK -> {
            val fx = a.fxRate ?: ctx.usdInr
            val buyFx = a.extraDouble(X.BUY_FX) ?: fx
            val qty = a.quantity ?: 0.0
            val usdNow = qty * (a.currentPrice ?: 0.0)
            val usdCost = qty * (a.avgCost ?: 0.0)
            SectionCard(title = "Currency breakdown") {
                KeyValueRow("Value in USD", if (LocalHideAmounts.current) "•••" else Money.usd(usdNow))
                KeyValueRow("USD-INR now / at buy", "${Money.units(fx, 2)} / ${Money.units(buyFx, 2)}")
                KeyValueRow("Gain from stock price", money((usdNow - usdCost) * buyFx))
                KeyValueRow("Gain from rupee depreciation", money(usdNow * (fx - buyFx)))
                Hint("Foreign assets must be reported in Schedule FA of your ITR.")
            }
            HoldingPeriod(a, today, longTermMonths = 24)
        }
        AssetType.MUTUAL_FUND -> {
            SectionCard(title = "Fund") {
                a.extra(X.SCHEME_CODE)?.let { KeyValueRow("AMFI code", it) }
                a.extra(X.FOLIO)?.let { KeyValueRow("Folio", it) }
                KeyValueRow("Units", Money.units(a.quantity))
                KeyValueRow("Avg / current NAV", "${Money.units(a.avgCost, 4)} / ${Money.units(a.currentPrice, 4)}")
                a.extra(X.NAV_DATE)?.let { KeyValueRow("NAV date", it) }
                a.extraDouble(X.SIP_AMOUNT)?.let { KeyValueRow("SIP", money(it) + (a.extra(X.SIP_DAY)?.let { d -> " on day $d" } ?: "")) }
                if (a.extra(X.MF_CATEGORY) == "ELSS") a.startDate?.let {
                    val unlock = it.plusYears(3)
                    KeyValueRow("ELSS lock-in", if (unlock.isAfter(today)) "Until ${Dates.short(unlock)}" else "Free to redeem")
                }
            }
            val equity = a.extra(X.MF_CATEGORY) in setOf(null, "Equity", "ELSS", "Index", "Hybrid")
            if (equity) HoldingPeriod(a, today, longTermMonths = 12)
        }
        AssetType.INDIAN_STOCK -> HoldingPeriod(a, today, longTermMonths = 12)
        AssetType.REAL_ESTATE -> SectionCard(title = "Property") {
            a.extra(X.LOCATION)?.let { KeyValueRow("Location", it) }
            KeyValueRow("Your share", Money.pct(a.extraDouble(X.OWNERSHIP_PCT) ?: 100.0, 0))
            a.extraDouble(X.RENTAL_INCOME)?.let { rent ->
                KeyValueRow("Rent / month", money(rent))
                if (v.current > 0) KeyValueRow("Gross rental yield", Money.pct(rent * 12 / v.current * 100, 2))
            }
        }
        else -> Unit
    }
}

@Composable
private fun HoldingPeriod(a: Asset, today: java.time.LocalDate, longTermMonths: Int) {
    val start = a.startDate ?: return
    val months = FinanceMath.monthsBetween(start, today)
    val lt = months >= longTermMonths
    SectionCard(title = "Holding period") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(Dates.duration(months), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Pill(if (lt) "Long term" else "Short term", if (lt) Brand.Gain else MaterialTheme.colorScheme.tertiary)
        }
        if (!lt) Hint("Turns long term on ${Dates.short(start.plusMonths(longTermMonths.toLong()))}.")
    }
}

@Composable
private fun DetailsCard(a: Asset) {
    val form = FormCodec.assetToForm(a)
    val rows = a.type.fields.filter { it.key != "notes" && form[it.key]?.isNotBlank() == true }
    if (rows.isEmpty() && a.notes.isBlank()) return
    SectionCard(title = "All details") {
        rows.forEach { spec ->
            val raw = form[spec.key].orEmpty()
            val shown = when (spec.kind) {
                com.wealthvault.app.domain.model.FieldKind.DATE -> Dates.short(runCatching { java.time.LocalDate.parse(raw) }.getOrNull())
                com.wealthvault.app.domain.model.FieldKind.MONEY -> money(raw.toDoubleOrNull())
                com.wealthvault.app.domain.model.FieldKind.PERCENT -> "$raw%"
                else -> raw
            }
            KeyValueRow(spec.label, shown)
        }
        if (a.notes.isNotBlank()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Text(a.notes, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
}
