package com.wealthvault.app.ui.goals

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.calc.GoalCalc
import com.wealthvault.app.domain.calc.GoalStatus
import com.wealthvault.app.domain.model.Goal
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.EmptyState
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
import java.time.LocalDate
import javax.inject.Inject

data class GoalsUi(val goals: List<Pair<Goal, GoalStatus>> = emptyList(), val hideAmounts: Boolean = false, val loaded: Boolean = false)

@HiltViewModel
class GoalsViewModel @Inject constructor(
    repo: FinanceRepository,
    summary: com.wealthvault.app.data.repo.SummaryProvider,
    settings: SettingsStore,
) : ViewModel() {
    val ui: StateFlow<GoalsUi> = combine(repo.goalsFlow, summary.summary, settings.settings) { goals, sum, s ->
        GoalsUi(goals.map { it to GoalCalc.status(it, LocalDate.now(), sum.assets) }, s.hideAmounts, true)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalsUi())
}

@Composable
fun GoalsScreen(onEdit: (Long) -> Unit, onOpen: (Long) -> Unit, onBack: (() -> Unit)? = null, vm: GoalsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(
            tab = onBack == null,
            topBar = { AppTopBar("Financial goals", onBack = onBack) },
            floatingActionButton = {
                ExtendedFloatingActionButton(onClick = { onEdit(0) }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("New goal") })
            },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (ui.loaded && ui.goals.isEmpty()) {
                    item {
                        EmptyState(Icons.Filled.Flag, "Plan what matters",
                            "Retirement, a home, your child's education — set a target and see the monthly SIP needed, inflation-adjusted.")
                    }
                }
                items(ui.goals, key = { it.first.id }) { (g, st) -> GoalCard(g, st) { onOpen(g.id) } }
            }
        }
    }
}

@Composable
private fun GoalCard(g: Goal, st: GoalStatus, onClick: () -> Unit) {
    val hide = LocalHideAmounts.current
    fun m(v: Double) = if (hide) "• • • •" else Money.compact(v)
    SectionCard(onClick = onClick) {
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
        KeyValueRow("Target today → inflation-adjusted", "${m(g.targetAmount)} → ${m(st.inflatedTarget)}")
        KeyValueRow("Time left", Dates.duration(st.monthsLeft))
        if (st.sources.isNotEmpty()) {
            val kinds = st.sources.groupingBy { it.kind }.eachCount().entries.joinToString(" · ") { (k, n) -> if (n > 1) "$n ${k}s" else k }
            KeyValueRow("Funded by", "$kinds · ${m(st.linkedMonthly)}/mo")
        }
        if (st.onTrack) {
            KeyValueRow("Monthly going in", m(st.linkedMonthly + g.monthlyContribution), Brand.Gain)
        } else {
            KeyValueRow("Extra SIP needed", "${m(st.extraSip)}/mo", Brand.Loss)
        }
    }
}
