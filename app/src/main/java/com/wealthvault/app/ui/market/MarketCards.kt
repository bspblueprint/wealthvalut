package com.wealthvault.app.ui.market

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.domain.market.NseQuote
import com.wealthvault.app.ui.theme.Brand
import java.util.Locale

/** One market tile: NIFTY 50, Gold … */
data class MarketTile(
    val title: String,
    val badge: String,
    val quote: NseQuote?,
    /** e.g. "/g" for gold. */
    val unit: String = "",
    val currency: Boolean = false,
    /** Shown instead of a price, e.g. "Add a BSE source in Settings". */
    val hint: String? = null,
    val source: String? = null,
    /** Small grey line under the change, e.g. "NSE" or "India · excl. GST". */
    val footnote: String? = null,
)

private fun fmt(v: Double): String {
    val s = Money.units(v, 2)
    return if (s.contains('.')) s.padEnd(s.indexOf('.') + 3, '0') else "$s.00"
}

/** Compact tiles side by side (NIFTY 50 · Gold), sized to fit the screen width. */
@Composable
fun MarketCardsRow(tiles: List<MarketTile>, modifier: Modifier = Modifier, onClick: (MarketTile) -> Unit = {}) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.forEach { t -> MarketCard(t, Modifier.weight(1f)) { onClick(t) } }
    }
}

@Composable
private fun MarketCard(t: MarketTile, modifier: Modifier, onClick: () -> Unit) {
    val q = t.quote
    val pct = q?.pChange
    val up = (pct ?: q?.change ?: 0.0) >= 0
    val color = if (pct == null && q?.change == null) MaterialTheme.colorScheme.onSurfaceVariant else if (up) Brand.Gain else Brand.Loss
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(4.dp))
            Text(t.badge, style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(2.dp))
        if (q != null) {
            // gold: whole rupees so "₹13,019/g" fits a third of the screen
            val value = if (t.currency) "₹" + Money.units(Math.round(q.lastPrice).toDouble(), 0) + t.unit else fmt(q.lastPrice) + t.unit
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (pct != null) (if (up) "▲ " else "▼ ") + String.format(Locale.ENGLISH, "%.2f%%", kotlin.math.abs(pct))
                else q.change?.let { (if (up) "▲ " else "▼ ") + fmt(kotlin.math.abs(it)) } ?: "—",
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color, maxLines = 1,
            )
            t.footnote?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            Text(
                t.hint ?: "Loading…", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
