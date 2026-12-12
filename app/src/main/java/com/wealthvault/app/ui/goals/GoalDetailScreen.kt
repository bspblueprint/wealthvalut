package com.wealthvault.app.ui.goals

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Link
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.wealthvault.app.domain.calc.GoalCalc
import com.wealthvault.app.domain.calc.GoalFunding
import com.wealthvault.app.domain.calc.GoalSource
import com.wealthvault.app.domain.calc.GoalStatus
import com.wealthvault.app.domain.calc.ValuedAsset
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.domain.model.GoalLink
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.Pill
import com.wealthvault.app.ui.components.ProgressBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.components.icon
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

data class GoalDetailUi(
    val goal: Goal? = null,
    val status: GoalStatus? = null,
    /** Investments that can be linked (not your home or vehicles). */
    val assets: List<ValuedAsset> = emptyList(),
    /** % of each investment already set aside by other goals. */
    val usedElsewhere: Map<Long, Double> = emptyMap(),
    val hideAmounts: Boolean = false,
    val loaded: Boolean = false,
)

@HiltViewModel
class GoalDetailViewModel @Inject constructor(
    savedState: SavedStateHandle,
    private val repo: FinanceRepository,
    summary: SummaryProvider,
    settings: SettingsStore,
) : ViewModel() {
    private val id: Long = savedState.get<Long>("id") ?: 0L

    val ui: StateFlow<GoalDetailUi> = combine(repo.goalsFlow, summary.summary, settings.settings) { goals, s, st ->
        val g = goals.firstOrNull { it.id == id }
        val today = LocalDate.now()
        GoalDetailUi(
            goal = g,
            status = g?.let { GoalCalc.status(it, today, s.assets) },
            assets = s.assets.filter { it.asset.assetClass != AssetClass.REAL_ESTATE && it.valuation.current >= 0 }
                .sortedWith(compareBy({ it.asset.type.ordinal }, { -it.valuation.current })),
            usedElsewhere = GoalFunding.usedElsewhere(goals, id),
            hideAmounts = st.hideAmounts,
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalDetailUi())

    fun setLinks(links: List<GoalLink>) = viewModelScope.launch {
        val g = ui.value.goal ?: return@launch
        repo.save(g.copy(links = links, updatedAt = System.currentTimeMillis()))
    }

    fun unlink(assetId: Long) = setLinks(ui.value.goal?.links.orEmpty().filterNot { it.assetId == assetId })
}

@Composable
fun GoalDetailScreen(onBack: () -> Unit, onEdit: (Long) -> Unit, vm: GoalDetailViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var linking by remember { mutableStateOf(false) }
    LaunchedEffect(ui.loaded, ui.goal) { if (ui.loaded && ui.goal == null) onBack() }
    val g = ui.goal
    val st = ui.status
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(topBar = {
            AppTopBar(g?.name ?: "Goal", onBack = onBack) {
                if (g != null) IconButton(onClick = { onEdit(g.id) }) { Icon(Icons.Filled.Edit, "Edit goal") }
            }
        }) { padding ->
            if (g == null || st == null) return@ScreenScaffold
            val hide = ui.hideAmounts
            fun m(v: Double) = if (hide) "• • • •" else Money.compact(v)
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // ---- where it stands
                SectionCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(g.category.icon(), MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(g.name, style = MaterialTheme.typography.titleMedium)
                            Text("${g.category.label} · by ${Dates.month(g.targetDate)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill(if (st.onTrack) "On track" else "Needs attention", if (st.onTrack) Brand.Gain else MaterialTheme.colorScheme.tertiary)
                    }
                    Spacer(Modifier.height(12.dp))
                    ProgressBar(st.progress.toFloat(), if (st.onTrack) Brand.Gain else MaterialTheme.colorScheme.tertiary)
                    Text(
                        "Projected ${m(st.projected)} of ${m(st.inflatedTarget)} (${Money.pct(st.progress * 100, 0)})",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                    )
                    KeyValueRow("Target today → at ${Money.pct(g.inflation, 0)} inflation", "${m(g.targetAmount)} → ${m(st.inflatedTarget)}")
                    KeyValueRow("Time left", Dates.duration(st.monthsLeft))
                    KeyValueRow("Working for it today", m(st.linkedNow + g.currentSaved))
                    KeyValueRow("Going in every month", m(st.linkedMonthly + g.monthlyContribution))
                }

                // ---- what it takes
                SectionCard(title = "What it takes") {
                    val reach = st.reachDate
                    if (st.onTrack) {
                        val surplus = st.projected - st.inflatedTarget
                        Text(
                            "You're on track" + (if (surplus > 1) ", with about ${m(surplus)} to spare" else "") + ".",
                            style = MaterialTheme.typography.bodyMedium, color = Brand.Gain,
                        )
                        if (reach != null && reach.isBefore(g.targetDate.minusMonths(2))) {
                            Text(
                                "At this pace you'd get there by ${Dates.month(reach)}, ${Dates.duration(com.wealthvault.app.domain.calc.FinanceMath.monthsBetween(reach, g.targetDate))} early.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    } else {
                        Text("Short by ${m(st.shortfall)} at the goal date. Any one of these closes the gap:", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(6.dp))
                        KeyValueRow("Add a monthly SIP of", m(st.extraSip), Brand.Gain)
                        KeyValueRow("Or invest once, today", m(st.lumpSumToday), Brand.Gain)
                        KeyValueRow(
                            "Or move the date to",
                            reach?.let { "${Dates.month(it)} (+${Dates.duration(com.wealthvault.app.domain.calc.FinanceMath.monthsBetween(g.targetDate, it))})" } ?: "more than 50 years",
                        )
                        Text(
                            "SIP and one-time amounts grow at the goal's ${Money.pct(g.expectedReturn, 0)}; link an existing SIP or FD below if it's meant for this goal.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                // ---- funded by
                SectionCard(title = "Funded by", trailing = {
                    TextButton(onClick = { linking = true }) {
                        Icon(Icons.Filled.Link, null)
                        Spacer(Modifier.width(4.dp))
                        Text("Link")
                    }
                }) {
                    if (st.sources.isEmpty() && g.currentSaved <= 0 && g.monthlyContribution <= 0) {
                        Text(
                            "Link the SIPs, FDs, RDs, PPF or funds you've set aside for this goal: one or many, or part of one (say half an FD). " +
                                "Each is projected at its own rate: the deposit's interest rate for FDs, RDs and PPF, the goal's expected return for funds and shares.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    st.sources.forEachIndexed { i, s ->
                        if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        SourceRow(s, hide) { vm.unlink(s.assetId) }
                    }
                    if (g.currentSaved > 0 || g.monthlyContribution > 0) {
                        if (st.sources.isNotEmpty()) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        Column(Modifier.fillMaxWidth().clickable { onEdit(g.id) }.padding(vertical = 10.dp)) {
                            Text("Other savings (entered on the goal)", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                listOfNotNull(
                                    m(g.currentSaved).takeIf { g.currentSaved > 0 }?.let { "$it now" },
                                    m(g.monthlyContribution).takeIf { g.monthlyContribution > 0 }?.let { "$it a month" },
                                    "at ${Money.pct(g.expectedReturn, 0)}",
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(onClick = { linking = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Add, null)
                        Spacer(Modifier.width(6.dp))
                        Text(if (st.sources.isEmpty()) "Link SIPs, FDs or other investments" else "Change linked investments")
                    }
                }
            }
        }
    }
    if (linking && g != null) {
        LinkDialog(ui.assets, g.links, ui.usedElsewhere, ui.hideAmounts, onDismiss = { linking = false }) { vm.setLinks(it); linking = false }
    }
}

@Composable
private fun SourceRow(s: GoalSource, hide: Boolean, onUnlink: () -> Unit) {
    fun m(v: Double) = if (hide) "• • • •" else Money.compact(v)
    var ask by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().clickable { ask = true }.padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(m(s.projected), style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
        }
        Text(
            listOfNotNull(
                s.kind,
                if (s.share < 100) "${Money.pct(s.share, 0)} of it" else null,
                "${m(s.now)} now",
                if (s.monthly > 0) "${m(s.monthly)}/mo" else null,
                "at ${Money.pct(s.rate, 1)}",
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        s.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text("Unlink ${s.name}?") },
            text = { Text("It stays in your wealth; it just won't count towards this goal.") },
            confirmButton = { TextButton(onClick = { ask = false; onUnlink() }) { Text("Unlink") } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancel") } },
        )
    }
}

/** Pick investments and how much of each (25–100 %) goes to this goal. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LinkDialog(
    assets: List<ValuedAsset>,
    current: List<GoalLink>,
    usedElsewhere: Map<Long, Double>,
    hide: Boolean,
    onDismiss: () -> Unit,
    onSave: (List<GoalLink>) -> Unit,
) {
    val picked = remember { mutableStateMapOf<Long, Double>().apply { current.forEach { put(it.assetId, it.share) } } }
    fun m(v: Double) = if (hide) "• • • •" else Money.compact(v)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Investments for this goal") },
        text = {
            if (assets.isEmpty()) {
                Text("Add your SIPs, FDs, RDs or funds under Wealth first, then link them here.")
            } else {
                Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState())) {
                    assets.forEach { v ->
                        val a = v.asset
                        val share = picked[a.id]
                        val elsewhere = usedElsewhere[a.id] ?: 0.0
                        val sip = GoalFunding.monthlyIn(v, LocalDate.now())
                        Row(
                            Modifier.fillMaxWidth().clickable { if (share == null) picked[a.id] = (100.0 - elsewhere).coerceIn(25.0, 100.0) else picked.remove(a.id) },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = share != null, onCheckedChange = null)
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
                                Text(a.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(
                                        a.type.shortLabel, m(v.valuation.current),
                                        if (sip > 0) "${m(sip)}/mo" else null,
                                        if (elsewhere > 0) "${Money.pct(elsewhere, 0)} used by other goals" else null,
                                    ).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (elsewhere >= 100) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        if (share != null) {
                            FlowRow(Modifier.padding(start = 40.dp, bottom = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(25.0, 50.0, 75.0, 100.0).forEach { p ->
                                    FilterChip(selected = share == p, onClick = { picked[a.id] = p }, label = { Text("${p.toInt()}%", maxLines = 1, softWrap = false) })
                                }
                            }
                            if (elsewhere + share > 100.5) {
                                Text(
                                    "Together with other goals that's ${Money.pct(elsewhere + share, 0)} of it.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(start = 40.dp, bottom = 6.dp),
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(picked.map { (id, s) -> GoalLink(id, s) }) }, enabled = assets.isNotEmpty()) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
