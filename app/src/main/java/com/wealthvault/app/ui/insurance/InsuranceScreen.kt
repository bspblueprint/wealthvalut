package com.wealthvault.app.ui.insurance

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.domain.model.InsurancePolicy
import com.wealthvault.app.domain.model.InsuranceType
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.EmptyState
import com.wealthvault.app.ui.components.IconBadge
import com.wealthvault.app.ui.components.LabeledValue
import com.wealthvault.app.ui.components.Pill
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
import java.time.temporal.ChronoUnit
import javax.inject.Inject

data class InsuranceUi(val policies: List<InsurancePolicy> = emptyList(), val hideAmounts: Boolean = false, val loaded: Boolean = false)

@HiltViewModel
class InsuranceViewModel @Inject constructor(repo: FinanceRepository, settings: SettingsStore) : ViewModel() {
    val ui: StateFlow<InsuranceUi> = combine(repo.insuranceFlow, settings.settings) { p, s -> InsuranceUi(p, s.hideAmounts, true) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsuranceUi())
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsuranceScreen(onBack: () -> Unit, onEdit: (String, Long) -> Unit, vm: InsuranceViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf(false) }
    val hide = ui.hideAmounts
    fun m(v: Double) = if (hide) "•••" else Money.compact(v)

    CompositionLocalProvider(LocalHideAmounts provides hide) {
        ScreenScaffold(
            topBar = { AppTopBar("Insurance & protection", onBack = onBack) },
            floatingActionButton = { ExtendedFloatingActionButton(onClick = { picker = true }, icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Add policy") }) },
        ) { padding ->
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding(), bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    SectionCard {
                        Row {
                            LabeledValue("Life cover", m(ui.policies.filter { it.type.isLifeCover }.sumOf { it.sumAssured }), Modifier.weight(1f))
                            LabeledValue("Health cover", m(ui.policies.filter { it.type.isHealthCover }.sumOf { it.sumAssured }), Modifier.weight(1f))
                            LabeledValue("Premium / yr", m(ui.policies.sumOf { it.annualPremium }), Modifier.weight(1f), alignEnd = true)
                        }
                        Text(
                            "Rule of thumb: term cover ≈ 10–15× annual income; health cover ≥ ₹10 lakh per family in metros.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 10.dp),
                        )
                    }
                }
                if (ui.loaded && ui.policies.isEmpty()) {
                    item { EmptyState(Icons.Filled.Shield, "No policies yet", "Track term, health, motor and investment-linked policies with renewal reminders on your dashboard.") }
                }
                items(ui.policies, key = { it.id }) { p -> PolicyRow(p, hide) { onEdit(p.type.name, p.id) } }
            }
        }
    }

    if (picker) {
        ModalBottomSheet(onDismissRequest = { picker = false }) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 32.dp)) {
                Text("Policy type", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(bottom = 8.dp))
                InsuranceType.entries.forEach { t ->
                    Row(
                        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { picker = false; onEdit(t.name, 0) }.padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconBadge(t.icon(), Brand.classColor(com.wealthvault.app.domain.model.AssetClass.INSURANCE))
                        Spacer(Modifier.width(12.dp))
                        Text(t.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun PolicyRow(p: InsurancePolicy, hide: Boolean, onClick: () -> Unit) {
    val today = LocalDate.now()
    val next = com.wealthvault.app.domain.calc.InsuranceDates.nextDue(p, today)
    val due = next?.let { ChronoUnit.DAYS.between(today, it) }
    val left = com.wealthvault.app.domain.calc.InsuranceDates.premiumsLeft(p, today)
    val coverDays = p.coverEndDate?.let { ChronoUnit.DAYS.between(today, it) }
    SectionCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(p.type.icon(), Brand.classColor(com.wealthvault.app.domain.model.AssetClass.INSURANCE))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.policyName.ifBlank { p.type.label }, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text("${p.insurer} · ${p.type.label}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(if (hide) "•••" else Money.compact(p.sumAssured), style = MaterialTheme.typography.titleMedium)
                Text("cover", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // premium, next due, last premium, cover end
        Column(Modifier.fillMaxWidth().padding(top = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (p.premium > 0) DateLine("Premium", "${if (hide) "•••" else Money.inr(p.premium)} · ${p.frequency.label.lowercase()}")
            when {
                next != null -> DateLine("Next premium", Dates.short(next) + when {
                    due == 0L -> " · today"
                    due != null && due <= 45 -> " · in $due days"
                    else -> ""
                }, highlight = due != null && due <= 30)
                p.premiumEndDate != null && !p.premiumEndDate.isAfter(today) -> DateLine("Premiums", "all paid ✓")
            }
            p.premiumEndDate?.let { DateLine("Last premium", Dates.short(it) + (left?.takeIf { n -> n > 0 }?.let { n -> " · $n to go" } ?: "")) }
            p.coverEndDate?.let {
                DateLine(
                    "Cover till", Dates.short(it) + when {
                        coverDays == null -> ""
                        coverDays < 0 -> " · ended"
                        coverDays <= 45 -> " · ends in $coverDays days"
                        else -> ""
                    },
                    highlight = coverDays != null && coverDays <= 45,
                )
            }
        }
    }
}

@Composable
private fun DateLine(label: String, value: String, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(104.dp))
        Text(
            value, style = MaterialTheme.typography.bodySmall,
            color = if (highlight) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface,
            fontWeight = if (highlight) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
        )
    }
}
