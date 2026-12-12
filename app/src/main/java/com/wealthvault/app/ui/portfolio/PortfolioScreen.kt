package com.wealthvault.app.ui.portfolio

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.RadioButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.ValuationMethod
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.epf.BankSmsScanButton
import com.wealthvault.app.ui.epf.EpfRequestButtons
import com.wealthvault.app.ui.epf.EpfSmsScanButton
import com.wealthvault.app.ui.epf.NpsRequestButton
import com.wealthvault.app.ui.epf.NpsSmsScanButton
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.GainText
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.icon
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts

@Composable
fun PortfolioScreen(
    initialClass: String?,
    onOpenAsset: (Long) -> Unit,
    onAdd: () -> Unit,
    onOpenKite: () -> Unit,
    vm: PortfolioViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val s = ui.summary
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = true,
            topBar = {
                AppTopBar("Portfolio") {
                    TextButton(onClick = onOpenKite) {
                        Icon(Icons.Filled.Sync, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Kite")
                    }
                }
            },
            floatingActionButton = {
                ExtendedFloatingActionButton(onClick = onAdd, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add asset") })
            },
        ) { padding ->
            if (s == null) return@ScreenScaffold
            val filtered = s.assets.filter { va ->
                (ui.filter == null || va.asset.assetClass == ui.filter) &&
                    (ui.query.isBlank() || va.asset.name.contains(ui.query, true) || va.asset.institution.contains(ui.query, true) ||
                        va.asset.extras.values.any { it.contains(ui.query, true) })
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val total = filtered.sumOf { it.valuation.current }
                        val invested = filtered.sumOf { it.valuation.invested }
                        SectionCard {
                            Text(ui.filter?.label ?: "All assets", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            MoneyText(total, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
                            if (invested > 0) GainText(total - invested, (total - invested) / invested * 100, style = MaterialTheme.typography.bodyMedium)
                            Text("${filtered.size} holdings", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedTextField(
                            value = ui.query, onValueChange = vm::setQuery, singleLine = true,
                            placeholder = { Text("Search name, symbol, folio, bank…") },
                            leadingIcon = { Icon(Icons.Filled.Search, null) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.medium,
                        )
                    }
                }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item { FilterChip(selected = ui.filter == null, onClick = { vm.setFilter(null) }, label = { Text("All") }) }
                        items(s.byClass.keys.toList()) { c ->
                            FilterChip(
                                selected = ui.filter == c, onClick = { vm.setFilter(c) },
                                label = { Text(c.label.substringBefore(" (")) },
                                leadingIcon = { Icon(c.icon(), null, tint = Brand.classColor(c)) },
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item { EmptyState(Icons.Filled.PieChart, "No holdings here", "Tap “Add asset” to track mutual funds, stocks, EPF, NPS, gold, property and more.") }
                } else {
                    items(filtered, key = { it.asset.id }) { va -> HoldingRow(va, s.totalAssets, Modifier.padding(horizontal = 16.dp)) { onOpenAsset(va.asset.id) } }
                }
            }
        }
    }
}

@Composable
fun HoldingRow(va: ValuedAsset, total: Double, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val a = va.asset
    val v = va.valuation
    Surface(
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface, shape = MaterialTheme.shapes.medium, shadowElevation = 1.dp,
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBadge(a.assetClass.icon(), Brand.classColor(a.assetClass))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1)
                Text(subtitle(va), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                MoneyText(v.current, compact = true, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                when {
                    a.type == AssetType.ESOP_RSU && v.potential > 0 ->
                        Text("+${if (LocalHideAmounts.current) "•••" else Money.compact(v.potential)} unvested", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    v.invested > 0 && v.invested != v.current -> GainText(v.gain, v.gainPct)
                    total > 0 -> Text(Money.pct(v.current / total * 100) + " of assets", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

private fun subtitle(va: ValuedAsset): String {
    val a = va.asset
    val parts = mutableListOf(a.type.shortLabel)
    if (a.type.method == ValuationMethod.MARKET && a.quantity != null) {
        parts += "${Money.units(a.quantity)} ${if (a.type == AssetType.GOLD_PHYSICAL || a.type == AssetType.SGB) "g" else "units"}"
    }
    if (a.institution.isNotBlank()) parts += a.institution
    return parts.joinToString(" · ")
}

@Composable
fun AddAssetScreen(onBack: () -> Unit, onPick: (AssetType) -> Unit) {
    ScreenScaffold(topBar = { AppTopBar("Add asset", onBack = onBack) }) { padding ->
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "sms-quick") {
                SectionCard(title = "Quick add from SMS") {
                    Text("Bank accounts", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(bottom = 6.dp))
                    BankSmsScanButton(onlyAssetId = null)
                    Text("EPF", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                    EpfRequestButtons()
                    EpfSmsScanButton(targetId = null, modifier = Modifier.padding(top = 8.dp))
                    Text("NPS", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                    NpsRequestButton()
                    NpsSmsScanButton(targetId = null, modifier = Modifier.padding(top = 8.dp))
                }
            }
            AssetType.pickerGroups.forEach { (group, types) ->
                item(key = group) {
                    SectionCard(title = group) {
                        types.forEach { t ->
                            val cls = t.assetClassFor(emptyMap())
                            Row(
                                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onPick(t) }.padding(vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconBadge(cls.icon(), Brand.classColor(cls))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(t.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                    Text(typeHint(t), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun typeHint(t: AssetType): String = when (t) {
    AssetType.MUTUAL_FUND -> "Units, NAV, SIP, folio · auto NAV from AMFI"
    AssetType.INDIAN_STOCK -> "NSE/BSE shares & ETFs"
    AssetType.US_STOCK -> "USD holdings with live INR conversion"
    AssetType.ESOP_RSU -> "Grants, cliff & vesting schedule, perquisite tax"
    AssetType.BOND -> "NCDs, G-Secs, SDLs, corporate bonds"
    AssetType.EPF -> "UAN, employee/employer share, retirement projection"
    AssetType.PPF -> "Balance, yearly deposit, maturity projection"
    AssetType.NPS -> "PRAN, E/C/G/A allocation, corpus at 60"
    AssetType.BANK_ACCOUNT -> "Savings, salary and current accounts"
    AssetType.FIXED_DEPOSIT -> "Auto-accrued interest & maturity value"
    AssetType.RECURRING_DEPOSIT -> "Monthly instalments, accrued value"
    AssetType.CASH -> "Cash at home"
    AssetType.GOLD_PHYSICAL -> "Jewellery, coins, bars by weight & purity"
    AssetType.SGB -> "Sovereign Gold Bonds with 2.5% coupon"
    AssetType.GOLD_ETF -> "Gold ETFs, gold funds, digital gold"
    AssetType.REAL_ESTATE -> "Flats, houses, plots with ownership share"
    AssetType.VEHICLE -> "Cars & bikes with depreciation"
    AssetType.CRYPTO -> "Bitcoin, Ethereum and others"
    AssetType.OTHER -> "Anything else you own"
}
