package com.wealthvault.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.calc.HealthArea
import com.wealthvault.app.domain.calc.HealthReport
import com.wealthvault.app.ui.theme.LocalHideAmounts
import java.util.Locale

/** Home: one line, shown only when something needs attention. Tapping opens Wealth → Insights. */
@Composable
fun HealthAlertLine(r: HealthReport, onOpen: () -> Unit) {
    val alerts = r.alerts
    if (alerts.isEmpty()) return
    val tint = MaterialTheme.colorScheme.tertiary
    val shape = RoundedCornerShape(14.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(tint.copy(alpha = 0.10f)).border(1.dp, tint.copy(alpha = 0.35f), shape)
            .clickable(onClick = onOpen).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Warning, null, tint = tint, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(alerts.first().message, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (alerts.size > 1) Text("+${alerts.size - 1} more in Financial health", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Wealth → Insights: the full set of tiles, with anything off-track flagged. */
@Composable
fun FinancialHealthCard(r: HealthReport, onOpenLoans: () -> Unit, onOpenInsurance: () -> Unit, onOpenGoals: () -> Unit, onOpenSettings: () -> Unit) {
    val hide = LocalHideAmounts.current
    fun m(v: Double) = if (hide) "• • • •" else Money.compact(v)
    val flagged = r.alerts.map { it.area }.toSet()
    val tiles = listOf(
        HealthTile(
            "Emergency fund",
            r.emergencyMonths?.let { String.format(Locale.US, "%.1f months", it) } ?: "Set expenses",
            when {
                r.emergencyMonths == null -> "Settings → Rates & budget"
                r.expenseFromSms -> "vs your avg monthly spend"
                else -> "Cash + FDs + liquid funds"
            },
            HealthArea.EMERGENCY in flagged, if (r.emergencyMonths == null) onOpenSettings else null,
        ),
        HealthTile(
            "Life cover", m(r.lifeCover),
            r.lifeCoverMultiple?.let { String.format(Locale.US, "%.1f× yearly income", it) } ?: "Aim for 10× yearly income",
            HealthArea.LIFE_COVER in flagged, onOpenInsurance,
        ),
        HealthTile("Health cover", m(r.healthCover), "Aim for ₹5L+ per family", HealthArea.HEALTH_COVER in flagged, onOpenInsurance),
        HealthTile(
            "Monthly EMI", m(r.monthlyEmi),
            r.emiToIncomePct?.let { "${it.toInt()}% of income" } ?: "Debt / assets ${Money.pct(r.debtToAssetPct, 0)}",
            HealthArea.LOANS in flagged, onOpenLoans,
        ),
        HealthTile("Retirement corpus", m(r.retirementCorpus), "EPF · PPF · NPS"),
        HealthTile("Monthly SIP", m(r.monthlySip), "Mutual funds + digital gold"),
        HealthTile("Goals on track", "${r.goalsOnTrack} / ${r.goalsTotal}",
            if (r.unvestedEsop > 0) "Unvested ESOP ${m(r.unvestedEsop)}" else if (r.goalsTotal == 0) "Tap to plan" else "Tap to review",
            HealthArea.GOALS in flagged, onOpenGoals),
        HealthTile("Returns", if (hide) "• • • •" else Money.signedCompact(r.gain), r.invested.takeIf { it > 0 }?.let { Money.pct(r.gain / it * 100, signed = true) + " on ${m(it)}" }),
    )
    SectionCard(title = "Financial health", trailing = {
        val n = flagged.size
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (n == 0) Icons.Filled.CheckCircle else Icons.Filled.Warning, null,
                tint = if (n == 0) com.wealthvault.app.ui.theme.Brand.Gain else MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(if (n == 0) "All good" else "$n to look at", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }) {
        if (r.alerts.isNotEmpty()) {
            Column(Modifier.padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                r.alerts.forEach { a ->
                    Row(verticalAlignment = Alignment.Top) {
                        Text("•", color = MaterialTheme.colorScheme.tertiary, modifier = Modifier.width(14.dp))
                        Text(a.message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            tiles.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    row.forEach { t -> MetricTile(t.label, t.value, t.sub, Modifier.weight(1f), t.warn, t.onClick) }
                }
            }
        }
    }
}

private data class HealthTile(val label: String, val value: String, val sub: String?, val warn: Boolean = false, val onClick: (() -> Unit)? = null)

@Composable
fun MetricTile(label: String, value: String, sub: String?, modifier: Modifier, warn: Boolean = false, onClick: (() -> Unit)? = null) {
    Surface(
        modifier = modifier.clip(MaterialTheme.shapes.medium).let { if (onClick != null) it.clickable(onClick = onClick) else it },
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 1)
                if (warn) Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(16.dp))
            }
            Spacer(Modifier.height(4.dp))
            Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}
