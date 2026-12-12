package com.wealthvault.app.ui.invest

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.ui.components.MoneyText
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts

/** Small card on the Money tab: the monthly surplus, tap to open the Invest tab. Shows nothing until there's a month with income. */
@Composable
fun InvestSurplusCard(onOpenInvest: () -> Unit, vm: SurplusCardViewModel = hiltViewModel()) {
    val state by vm.state.collectAsStateWithLifecycle()
    val (s, hide) = state ?: return
    if (s == null) return
    CompositionLocalProvider(LocalHideAmounts provides hide) {
        SectionCard(onClick = onOpenInvest) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Monthly surplus to invest", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    MoneyText(s.monthly, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = if (s.monthly >= 0) Brand.Gain else Brand.Loss)
                    Text("Average of the last ${s.months.size} month${if (s.months.size == 1) "" else "s"} · open Invest", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
            }
        }
    }
}
