package com.wealthvault.app.ui.money

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.AllInclusive
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingDown
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.CatAverage
import com.wealthvault.app.domain.calc.Period
import com.wealthvault.app.domain.calc.Totals
import com.wealthvault.app.domain.model.Cat
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.masked
import com.wealthvault.app.ui.theme.Brand
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

/** One option in a multi-select filter. */
data class FilterOption(val key: String, val label: String)

// ---------------------------------------------------------------------------- filter buttons

@Composable
fun FilterPill(icon: ImageVector, text: String, active: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick, modifier = modifier, shape = RoundedCornerShape(50),
        color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent,
        border = BorderStroke(1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(18.dp), tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Icon(Icons.Filled.KeyboardArrowDown, null, Modifier.size(18.dp))
        }
    }
}

@Composable
fun PeriodMenu(current: Period, presets: List<Period>, onPick: (Period) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        FilterPill(Icons.Filled.CalendarMonth, current.label, active = false, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            presets.forEach { p ->
                DropdownMenuItem(
                    text = { Text(p.label, fontWeight = if (p.from == current.from && p.to == current.to) FontWeight.Bold else FontWeight.Normal) },
                    onClick = { onPick(p); open = false },
                )
            }
        }
    }
}

/** Checkbox list with "Select all"; null = everything selected. */
@Composable
fun MultiSelectMenu(
    icon: ImageVector,
    title: String,
    options: List<FilterOption>,
    selected: Set<String>?,
    onChange: (Set<String>?) -> Unit,
    modifier: Modifier = Modifier,
    searchable: Boolean = false,
) {
    var open by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val label = when {
        selected == null -> title
        selected.size == 1 -> options.firstOrNull { it.key in selected }?.label ?: title
        else -> "$title (${selected.size})"
    }
    Box(modifier) {
        FilterPill(if (searchable) Icons.Filled.FilterList else Icons.Filled.AccountBalanceWallet, label, active = selected != null, onClick = { open = true })
        DropdownMenu(expanded = open, onDismissRequest = { open = false; query = "" }) {
            Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            if (searchable) {
                OutlinedTextField(
                    query, { query = it }, singleLine = true, placeholder = { Text("Search ${title.lowercase()}") },
                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                    modifier = Modifier.padding(horizontal = 12.dp).width(260.dp),
                )
            }
            DropdownMenuItem(
                leadingIcon = { Checkbox(checked = selected == null, onCheckedChange = null) },
                text = { Text("Select all") },
                onClick = { onChange(null) },
            )
            HorizontalDivider()
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                options.filter { query.isBlank() || it.label.contains(query.trim(), ignoreCase = true) }.forEach { o ->
                    DropdownMenuItem(
                        leadingIcon = { Checkbox(checked = selected != null && o.key in selected, onCheckedChange = null) },
                        text = { Text(o.label) },
                        onClick = {
                            val base = selected ?: emptySet()
                            val next = if (selected != null && o.key in selected) base - o.key else base + o.key
                            onChange(next.takeIf { it.isNotEmpty() && it.size < options.size })
                        },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- transactions tab

@Composable
fun TotalsRow(total: Double, perMonth: Double, totalColor: Color, sign: String, periodLabel: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionCard(modifier = Modifier.weight(1f)) {
            Text("TOTAL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(masked(sign + Money.compact(total).removePrefix("-")), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = totalColor)
        }
        SectionCard(modifier = Modifier.weight(1f)) {
            Text("MONTHLY AVG", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(masked(sign + Money.compact(perMonth).removePrefix("-")), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = totalColor)
            Text(periodLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
fun CategoryChips(cats: List<Pair<Cat, Double>>, selected: Set<String>?, onPick: (Cat) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        cats.forEach { (c, v) ->
            val on = selected != null && c.key in selected
            Surface(
                onClick = { onPick(c) }, shape = RoundedCornerShape(50),
                color = if (on) c.color().copy(alpha = 0.16f) else Color.Transparent,
                border = BorderStroke(1.dp, if (on) c.color() else MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(Modifier.padding(start = 6.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(26.dp).clip(CircleShape).background(c.color()), contentAlignment = Alignment.Center) {
                        Icon(c.icon(), null, tint = Color.White, modifier = Modifier.size(15.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(c.label, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(6.dp))
                    Text(masked(Money.compact(v)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
fun MonthHeader(ym: YearMonth, total: Double, sign: String, expanded: Boolean, onToggle: () -> Unit) {
    Surface(onClick = onToggle, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            Spacer(Modifier.width(10.dp))
            Text(
                ym.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + ym.year,
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
            )
            Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                Text(
                    masked(sign + Money.inr(total).removePrefix("-")), style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------- insights tab

@Composable
fun InsightTotals(t: Totals) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        BigStat(Icons.Filled.TrendingUp, "Total Income", t.income, "${masked(Money.compact(t.incomePerMonth))}/mo", Brand.Gain, Modifier.weight(1f))
        // spending is neutral; red only when it runs above income
        BigStat(Icons.Filled.TrendingDown, "Total Expenses", t.spend, "${masked(Money.compact(t.spendPerMonth))}/mo", if (t.spend > t.income && t.income > 0) Brand.Loss else Brand.Spend, Modifier.weight(1f))
    }
    Spacer(Modifier.height(12.dp))
    val pct = t.investedPctOfIncome?.let { " · ${Money.pct(it, 0)} of income" } ?: ""
    BigStat(Icons.Filled.Work, "Total Invested", t.invested, "${masked(Money.compact(t.investedPerMonth))}/mo$pct", MaterialTheme.colorScheme.primary, Modifier.fillMaxWidth())
    if (t.income > 0) {
        Spacer(Modifier.height(12.dp))
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Saved", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(t.saved, compact = true, color = if (t.saved >= 0) Brand.Gain else Brand.Loss, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Savings rate", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Money.pct(t.savingsRate, 0), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            if (t.transferred > 0.5) {
                Text(
                    "${masked(Money.compact(t.transferred))} moved between your own accounts / card bills — not counted as income or spending.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun BigStat(icon: ImageVector, label: String, value: Double, sub: String, color: Color, modifier: Modifier) {
    SectionCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = color)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                MoneyText(value, compact = true, color = color, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}

@Composable
fun ExpensesByCategory(t: Totals, periodLabel: String, onOpen: (Cat) -> Unit) =
    CategoryBreakdown("Expenses by category · $periodLabel", t.byCategory, t.spend, "% of expenses", "No spending in this period.", onOpen)

@Composable
fun IncomeByCategory(t: Totals, periodLabel: String, onOpen: (Cat) -> Unit) =
    CategoryBreakdown("Income by category · $periodLabel", t.incomeByCategory, t.income, "% of income", "No income in this period.", onOpen)

/** Category rows with a share of [total] and a bar scaled to the biggest; first 6, then "Show more". */
@Composable
fun CategoryBreakdown(
    title: String,
    rows: List<Pair<Cat, Double>>,
    total: Double,
    pctLabel: String,
    empty: String,
    onOpen: ((Cat) -> Unit)?,
    card: Boolean = true,
) {
    var all by remember { mutableStateOf(false) }
    val body: @Composable () -> Unit = {
        if (rows.isEmpty()) {
            Text(empty, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            val max = rows.first().second
            (if (all) rows else rows.take(6)).forEach { (c, v) ->
                val m = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                Column((if (onOpen != null) m.clickable { onOpen(c) } else m).padding(vertical = 8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(c.color()))
                        Spacer(Modifier.width(10.dp))
                        Text(c.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(if (total > 0) Money.pct(v / total * 100, 0) else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(12.dp))
                        MoneyText(v, compact = true, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                        if (onOpen != null) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.height(6.dp))
                    ProgressBar((v / max).toFloat().coerceIn(0f, 1f), c.color())
                }
            }
            if (rows.size > 6) {
                TextButton(onClick = { all = !all }, modifier = Modifier.fillMaxWidth()) {
                    Icon(if (all) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
                    Text(if (all) "Show less" else "Show ${rows.size - 6} more")
                }
            }
        }
    }
    if (card) {
        SectionCard(title = title, trailing = {
            Text(pctLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }) { body() }
    } else {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
        body()
    }
}

/** Each spending category's average per month over the period, next to its total. */
@Composable
fun MonthlyAverages(rows: List<CatAverage>, months: Int, periodLabel: String, onOpen: (Cat) -> Unit) {
    if (rows.isEmpty()) return
    var all by remember { mutableStateOf(false) }
    SectionCard(title = "Monthly averages by category · $periodLabel", trailing = {
        Text("over $months mo", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Spacer(Modifier.weight(1f))
            Text("Per month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(92.dp))
            Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(76.dp))
        }
        (if (all) rows else rows.take(8)).forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpen(a.cat) }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(a.cat.color()))
                Spacer(Modifier.width(10.dp))
                Text(a.cat.label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text(
                    masked(Money.compact(a.perMonth)) + "/mo", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(92.dp),
                )
                Text(
                    masked(Money.compact(a.total)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.width(76.dp),
                )
            }
        }
        if (rows.size > 8) {
            TextButton(onClick = { all = !all }, modifier = Modifier.fillMaxWidth()) {
                Icon(if (all) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
                Text(if (all) "Show less" else "Show ${rows.size - 8} more")
            }
        }
    }
}

/** The biggest single spends of the period, numbered; tap one to see or recategorise it. */
@Composable
fun BiggestExpenses(rows: List<com.wealthvault.app.domain.model.Transaction>, periodLabel: String, onOpen: (com.wealthvault.app.domain.model.Transaction) -> Unit) {
    SectionCard(title = "Biggest single expenses · $periodLabel") {
        rows.forEachIndexed { i, t ->
            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpen(t) }.padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${i + 1}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(t.merchant.ifBlank { t.cat.label }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        com.wealthvault.app.core.format.Dates.short(t.date) + " · " + t.cat.label,
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(masked(Money.inr(t.amount)), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = Brand.Loss, maxLines = 1)
            }
        }
    }
}

/** Everything since the first transaction: income, spending, invested, saved, and spending by category. Collapsible. */
@Composable
fun LifetimeCard(since: java.time.LocalDate, t: Totals, filtered: Boolean, onOpen: (Cat) -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    SectionCard {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { open = !open }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.AllInclusive, null) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Lifetime totals", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "Everything since ${com.wealthvault.app.core.format.Dates.short(since)}, by category" + if (filtered) " · filters on" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, if (open) "Collapse" else "Expand")
        }
        if (!open) return@SectionCard
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Income", t.income, Brand.Gain, null, Modifier.weight(1f))
            StatTile("Expenses", t.spend, if (t.spend > t.income && t.income > 0) Brand.Loss else Brand.Spend, null, Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Invested", t.invested, MaterialTheme.colorScheme.primary, t.investedPctOfIncome?.let { "${Money.pct(it, 0)} of income" }, Modifier.weight(1f))
            val saved = t.income - t.spend
            StatTile(
                "Saved", saved, if (saved >= 0) Brand.Gain else Brand.Loss,
                t.savingsRate?.let { "${Money.pct(it, 0)} savings rate" }, Modifier.weight(1f),
            )
        }
        Text(
            "${t.months} months · ${masked(Money.compact(t.spendPerMonth))}/mo spent · ${masked(Money.compact(t.incomePerMonth))}/mo income",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 10.dp),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Spacer(Modifier.height(8.dp))
        CategoryBreakdown("Expenses by category · lifetime", t.byCategory, t.spend, "", "No spending yet.", onOpen, card = false)
    }
}

@Composable
private fun StatTile(label: String, value: Double, color: Color, sub: String?, modifier: Modifier) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
            .padding(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        MoneyText(value, compact = true, color = color, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** Calendar / financial-year switch. */
@Composable
fun YearModeSwitch(fy: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(50)).background(MaterialTheme.colorScheme.surfaceContainerHighest).padding(2.dp)) {
        listOf(false to "Jan–Dec", true to "FY Apr–Mar").forEach { (v, l) ->
            Text(
                l, style = MaterialTheme.typography.labelMedium,
                color = if (fy == v) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(50))
                    .background(if (fy == v) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { onChange(v) }.padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

/** Income, spending and invested per period as paired bars (years or quarters). Tap a row to analyse it. */
@Composable
fun PeriodBars(
    title: String,
    rows: List<Pair<Period, Totals>>,
    selected: Period,
    onPick: (Period) -> Unit,
    shortLabel: (Period) -> String = { it.label },
    header: @Composable () -> Unit = {},
) {
    SectionCard(title = title, trailing = header) {
        val max = rows.maxOfOrNull { maxOf(it.second.income, it.second.spend, it.second.invested) }?.takeIf { it > 0 } ?: 1.0
        Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            ChartKey(Brand.Gain, true); Spacer(Modifier.width(4.dp)); Text("Income", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            ChartKey(Brand.Spend, false); Spacer(Modifier.width(4.dp)); Text("Spent", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(10.dp))
            Dot(MaterialTheme.colorScheme.primary, "Invested")
        }
        rows.forEach { (p, t) ->
            val on = p.from == selected.from && p.to == selected.to
            Column(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .background(if (on) MaterialTheme.colorScheme.primary.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { onPick(p) }.padding(horizontal = 6.dp, vertical = 8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(shortLabel(p), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Text(
                        if (t.count == 0) "—" else "Spent ${masked(Money.compact(t.spend))}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Bar(t.income / max, Brand.Gain, Money.compact(t.income), "Income")
                Bar(t.spend / max, Brand.Spend, Money.compact(t.spend), "Spent", outlined = true)
                if (t.invested > 0.5) Bar(t.invested / max, MaterialTheme.colorScheme.primary, Money.compact(t.invested), "Invested")
            }
        }
    }
}

@Composable
private fun Bar(fraction: Double, color: Color, label: String, what: String, outlined: Boolean = false) {
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    val hide = com.wealthvault.app.ui.theme.LocalHideAmounts.current
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).semantics(mergeDescendants = true) { contentDescription = "$what ${if (hide) "hidden" else label}" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Canvas(Modifier.weight(1f).height(10.dp)) {
            val r = CornerRadius(size.height / 2, size.height / 2)
            drawRoundRect(track, Offset.Zero, size, r)
            val w = (size.width * fraction.toFloat().coerceIn(0f, 1f))
            if (w > 0) {
                val sz = Size(maxOf(w, size.height), size.height)
                if (outlined) {
                    val st = 1.5.dp.toPx()
                    drawRoundRect(color.copy(alpha = 0.18f), Offset.Zero, sz, r)
                    drawRoundRect(color, Offset(st / 2, st / 2), Size(sz.width - st, sz.height - st), r, style = androidx.compose.ui.graphics.drawscope.Stroke(st))
                } else drawRoundRect(color, Offset.Zero, sz, r)
            }
        }
        Text(masked(label), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.width(64.dp))
    }
}

@Composable
private fun Dot(color: Color, label: String) {
    Box(Modifier.size(8.dp).clip(CircleShape).background(color))
    Spacer(Modifier.width(4.dp))
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

/** ◀ 2026 ▶ for the quarter card. */
@Composable
fun YearStepper(label: String, onPrev: () -> Unit, onNext: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrev, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous year") }
        Text(label, style = MaterialTheme.typography.labelLarge)
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null, modifier = Modifier.size(32.dp)) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next year")
        }
    }
}

/**
 * Income (solid green) vs spending (outlined slate) bars, month by month. Tap a month to read its values; the
 * whole chart is also described for screen readers. Used on Home and in Insights.
 */
@Composable
fun IncomeExpenseChart(trend: List<com.wealthvault.app.domain.calc.MonthFlow>, modifier: Modifier = Modifier, showValues: Boolean = true) {
    val income = Brand.Gain
    val spend = Brand.Spend
    val track = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    val highlight = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
    var picked by remember(trend.size) { mutableStateOf(trend.lastIndex) }
    val hide = com.wealthvault.app.ui.theme.LocalHideAmounts.current
    fun v(x: Double) = if (hide) "hidden" else Money.compact(x)
    val described = trend.joinToString("; ") { m ->
        "${m.month.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)}: income ${v(m.income)}, spent ${v(m.spend)}"
    }
    Column(modifier.semantics(mergeDescendants = true) { contentDescription = "Income and spending by month. $described" }) {
        val max = trend.maxOfOrNull { maxOf(it.income, it.spend) }?.takeIf { it > 0 } ?: 1.0
        Canvas(
            Modifier.fillMaxWidth().weight(1f).pointerInput(trend) {
                detectTapGestures { o -> if (trend.isNotEmpty()) picked = (o.x / (size.width.toFloat() / trend.size)).toInt().coerceIn(0, trend.lastIndex) }
            },
        ) {
            if (trend.isEmpty()) return@Canvas
            val slot = size.width / trend.size
            val barW = minOf(slot * 0.28f, 16.dp.toPx())
            val r = CornerRadius(barW / 2, barW / 2)
            val stroke = 1.5.dp.toPx()
            if (picked in trend.indices) drawRect(highlight, Offset(slot * picked, 0f), Size(slot, size.height))
            drawLine(track, Offset(0f, size.height), Offset(size.width, size.height), strokeWidth = 1.dp.toPx())
            trend.forEachIndexed { i, m ->
                val cx = slot * i + slot / 2
                val hi = (m.income / max * size.height).toFloat()
                val hs = (m.spend / max * size.height).toFloat()
                if (hi > 0) drawRoundRect(income, Offset(cx - barW - 2.dp.toPx(), size.height - hi), Size(barW, hi), r)
                if (hs > 0) {
                    // outlined, so the two bars differ by shape as well as colour
                    val top = Offset(cx + 2.dp.toPx() + stroke / 2, size.height - hs + stroke / 2)
                    val sz = Size(barW - stroke, maxOf(hs - stroke, 0.5f))
                    drawRoundRect(spend.copy(alpha = 0.18f), top, sz, r)
                    drawRoundRect(spend, top, sz, r, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            trend.forEachIndexed { i, m ->
                Text(
                    m.month.month.getDisplayName(if (trend.size > 8) TextStyle.NARROW else TextStyle.SHORT, Locale.ENGLISH),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (i == picked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (i == picked) FontWeight.SemiBold else null,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f),
                )
            }
        }
        if (showValues) trend.getOrNull(picked)?.let { m ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(m.month.month.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + m.month.year, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                ChartKey(income, filled = true); Spacer(Modifier.width(4.dp))
                Text(masked(Money.compact(m.income)), style = MaterialTheme.typography.labelMedium); Spacer(Modifier.width(10.dp))
                ChartKey(spend, filled = false); Spacer(Modifier.width(4.dp))
                Text(masked(Money.compact(m.spend)), style = MaterialTheme.typography.labelMedium,
                    color = if (m.spend > m.income && m.income > 0) Brand.Loss else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Legend swatch: filled square for income, outlined for spending. */
@Composable
fun ChartKey(color: Color, filled: Boolean) {
    Box(
        Modifier.size(10.dp).clip(RoundedCornerShape(3.dp))
            .background(if (filled) color else color.copy(alpha = 0.18f))
            .then(if (filled) Modifier else Modifier.border(1.5.dp, color, RoundedCornerShape(3.dp))),
    )
}

/** This period vs the previous one and vs the same dates last year. */
@Composable
fun CompareCard(c: com.wealthvault.app.domain.calc.PeriodCompare, onOpen: (Cat) -> Unit) {
    SectionCard(title = "Compared with before") {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Text("", modifier = Modifier.weight(1.2f))
            Text("vs ${c.previousLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            if (c.yearAgo != null) Text("vs last year", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        }
        CompareRow("Income", c.current.income, c.previous.income, c.yearAgo?.income, higherIsGood = true)
        CompareRow("Spent", c.current.spend, c.previous.spend, c.yearAgo?.spend, higherIsGood = false)
        CompareRow("Invested", c.current.invested, c.previous.invested, c.yearAgo?.invested, higherIsGood = true)
        val moves = c.categoryMoves()
        if (moves.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Text("Biggest changes in spending", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            moves.forEach { (cat, now, before) ->
                Row(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpen(cat) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(cat.color()))
                    Spacer(Modifier.width(8.dp))
                    Text(cat.label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(masked(Money.compact(before)) + " → " + masked(Money.compact(now)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    ChangeText(com.wealthvault.app.domain.calc.PeriodCompare.change(now, before), higherIsGood = false, newIfNull = before <= 0.5 && now > 0)
                }
            }
        }
    }
}

@Composable
private fun CompareRow(label: String, now: Double, prev: Double, ago: Double?, higherIsGood: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1.2f)) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            MoneyText(now, compact = true, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { ChangeText(com.wealthvault.app.domain.calc.PeriodCompare.change(now, prev), higherIsGood) }
        if (ago != null) Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { ChangeText(com.wealthvault.app.domain.calc.PeriodCompare.change(now, ago), higherIsGood) }
    }
}

/** "▲ 12%" / "▼ 8%": arrow and sign carry the direction, colour only adds to it. */
@Composable
private fun ChangeText(pct: Double?, higherIsGood: Boolean, newIfNull: Boolean = false) {
    if (pct == null) {
        Text(if (newIfNull) "new" else "—", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        return
    }
    val up = pct >= 0
    val good = up == higherIsGood
    Text(
        (if (up) "▲ " else "▼ ") + Money.pct(kotlin.math.abs(pct), 0),
        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
        color = if (kotlin.math.abs(pct) < 1) MaterialTheme.colorScheme.onSurfaceVariant else if (good) Brand.Gain else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.semantics { contentDescription = (if (up) "up " else "down ") + Money.pct(kotlin.math.abs(pct), 0) },
    )
}
