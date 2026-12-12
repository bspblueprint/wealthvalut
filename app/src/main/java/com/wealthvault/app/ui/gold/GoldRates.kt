package com.wealthvault.app.ui.gold

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.market.GoldLive
import com.wealthvault.app.data.market.GoldQuote
import com.wealthvault.app.data.market.GoldSource
import com.wealthvault.app.data.market.GoldTicker
import com.wealthvault.app.data.prefs.SettingsStore
import com.wealthvault.app.data.repo.SummaryProvider
import com.wealthvault.app.domain.market.GoldPrices
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import com.wealthvault.app.ui.theme.LocalHideAmounts
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class GoldRatesUi(
    val live: GoldLive = GoldLive(),
    /** Value of your gold holdings (jewellery, coins, SGBs, gold ETFs/funds). */
    val yourGold: Double = 0.0,
    val importDutyPct: Double = 15.0,
    val hideAmounts: Boolean = false,
    /** Your jeweller's rate vs the market, % (0 = not set). */
    val premiumPct: Double = 0.0,
)

@HiltViewModel
class GoldRatesViewModel @Inject constructor(
    private val ticker: GoldTicker,
    summary: SummaryProvider,
    private val settingsStore: SettingsStore,
) : ViewModel() {
    private val settings = settingsStore
    val ui: StateFlow<GoldRatesUi> = combine(ticker.state, summary.summary, settings.settings) { live, s, st ->
        GoldRatesUi(live, s.byClass[AssetClass.GOLD] ?: 0.0, st.goldImportDutyPct, st.hideAmounts, st.goldPremiumPct)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoldRatesUi())

    fun refresh() = viewModelScope.launch { ticker.refresh() }
    fun setPremium(pct: Double) = viewModelScope.launch { settingsStore.setGoldPremium(pct) }
}

/** "just now", "3 min ago", "2 h ago". */
fun agoText(at: Long, now: Long): String {
    if (at <= 0) return "not yet"
    val min = (now - at) / 60_000
    return when {
        min < 1 -> "just now"
        min < 60 -> "$min min ago"
        else -> "${min / 60} h ago"
    }
}

private fun sourceLabel(g: GoldQuote) = when (g.source) {
    GoldSource.NSE_EGR -> "NSE EGR 999"
    GoldSource.INDIA_FROM_SPOT -> "Global spot + import duty"
}

@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    return now
}

@Composable
private fun ChangeText(q: GoldQuote, modifier: Modifier = Modifier) {
    val pct = GoldPrices.changePct(q.quote.lastPrice, q.quote.prevClose) ?: q.quote.pChange ?: return
    val up = pct >= 0
    Text(
        (if (up) "▲ " else "▼ ") + Money.pct(kotlin.math.abs(pct), 2) + " today",
        style = MaterialTheme.typography.bodySmall, color = if (up) Brand.Gain else Brand.Loss, modifier = modifier,
    )
}

/** Home card: 24K and 22K per gram, today's move, source and age. Tap for the full page. */
@Composable
fun GoldHomeCard(live: GoldLive, onOpen: () -> Unit) {
    val now = rememberNow()
    val g = live.primary
    SectionCard(title = "Gold rate · live", onClick = onOpen, trailing = {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Open gold rates", tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }) {
        if (g == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (live.loading || live.fetchedAt == 0L) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(live.error ?: "Fetching gold rates…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@SectionCard
        }
        val rows = GoldPrices.rows(g.quote.lastPrice, withGst = false)
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Text("24K · per gram", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Money.inr(rows[0].perGram), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = Color(0xFFC59A2C))
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text("22K · per gram", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(Money.inr(rows[1].perGram), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            ChangeText(g, Modifier.weight(1f))
            Text(
                "${sourceLabel(g)} · ${agoText(live.fetchedAt, now)} · excl. GST",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
        }
    }
}

/** One-line summary for the collapsed Home card. */
fun goldSummary(live: GoldLive): String =
    live.primary?.let { "24K ${Money.inr(it.quote.lastPrice)}/g" } ?: "Fetching…"

@Composable
fun GoldRatesScreen(onBack: () -> Unit, vm: GoldRatesViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val live = ui.live
    val now = rememberNow()
    var gst by rememberSaveable { mutableStateOf(false) }
    CompositionLocalProvider(LocalHideAmounts provides ui.hideAmounts) {
        ScreenScaffold(topBar = {
            AppTopBar("Gold rates", onBack = onBack) {
                if (live.loading) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                else IconButton(onClick = { vm.refresh() }) { Icon(Icons.Filled.Refresh, "Refresh now") }
            }
        }) { padding ->
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val g = live.primary
                SectionCard {
                    if (g == null) {
                        Text(live.error ?: "Fetching gold rates…", style = MaterialTheme.typography.bodyMedium)
                        return@SectionCard
                    }
                    val k = if (gst) 1 + GoldPrices.GST_PCT / 100 else 1.0
                    Text("24K gold (999) · per gram" + if (gst) " incl. 3% GST" else "", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(Money.inr(g.quote.lastPrice * k), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.SemiBold, color = Color(0xFFC59A2C))
                    ChangeText(g)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${sourceLabel(g)}" + (g.quote.asOf?.let { " · last trade $it" } ?: "") + " · fetched ${agoText(live.fetchedAt, now)}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Refreshes every 5 minutes while WealthVault is open; nothing runs in the background.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    live.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
                    Row(Modifier.fillMaxWidth().clickable { gst = !gst }.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Include 3% GST", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Switch(checked = gst, onCheckedChange = { gst = it })
                    }
                }

                if (g != null) {
                    SectionCard(title = "By purity") {
                        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            Text("", Modifier.weight(1.1f))
                            listOf("1 g", "8 g (pavan)", "10 g").forEach {
                                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                            }
                        }
                        GoldPrices.rows(g.quote.lastPrice, gst).forEachIndexed { i, r ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(r.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1.1f))
                                listOf(r.perGram, r.perSovereign, r.per10g).forEach { v ->
                                    Text(Money.inr(v), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End, maxLines = 1, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        Text(
                            "Bullion-equivalent prices, the same anywhere in India. A jeweller's board rate adds their margin, and making charges come on top.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                if (g != null) {
                    SectionCard(title = "Your jeweller's rate") {
                        Text(
                            "Shops in your town may quote a little more than the market rate. Set the difference once to see their rate here. " +
                                "Your gold is still valued at the market rate.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        var text by remember(ui.premiumPct) { mutableStateOf(if (ui.premiumPct == 0.0) "" else Money.pct(ui.premiumPct, 1).removeSuffix("%")) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                            androidx.compose.material3.OutlinedTextField(
                                value = text, onValueChange = { v: String -> text = v.filter { c: Char -> c.isDigit() || c == '.' || c == '-' }.take(5) },
                                label = { Text("Difference %") }, singleLine = true, modifier = Modifier.width(140.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                            )
                            Spacer(Modifier.width(8.dp))
                            androidx.compose.material3.TextButton(onClick = { vm.setPremium(text.toDoubleOrNull() ?: 0.0) }) { Text("Save") }
                        }
                        var quoted by remember { mutableStateOf("") }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.OutlinedTextField(
                                value = quoted, onValueChange = { v: String -> quoted = v.filter { c: Char -> c.isDigit() }.take(6) },
                                label = { Text("Or their 24K ₹/g") }, singleLine = true, modifier = Modifier.width(140.dp),
                                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                            )
                            Spacer(Modifier.width(8.dp))
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    val q = quoted.toDoubleOrNull() ?: return@TextButton
                                    val base = g.quote.lastPrice * (if (gst) 1 + GoldPrices.GST_PCT / 100 else 1.0)
                                    if (base > 0) vm.setPremium(Math.round((q / base - 1) * 1000) / 10.0)
                                    quoted = ""
                                },
                            ) { Text("Work it out") }
                        }
                        if (ui.premiumPct != 0.0) {
                            val k = 1 + ui.premiumPct / 100
                            Text(
                                "At your jeweller (${if (ui.premiumPct > 0) "+" else ""}${Money.pct(ui.premiumPct, 1)}" + (if (gst) ", incl. GST" else "") + ")",
                                style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp),
                            )
                            GoldPrices.rows(g.quote.lastPrice * k, gst).forEach { r ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                                    Text(r.label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(Money.inr(r.perGram) + "/g", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }

                SectionCard(title = "Sources") {
                    SourceLine("NSE EGR 999 (Indian exchange)", live.egr, "Electronic Gold Receipts on NSE; trades in market hours, so it holds still evenings and weekends.")
                    HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    SourceLine(
                        "Global spot + ${Money.pct(ui.importDutyPct, 0)} import duty", live.spot,
                        "International gold price in rupees, moving round the clock on weekdays. Import duty is set in Settings › Rates & budget.",
                    )
                    val e = live.egr?.quote?.lastPrice
                    val s = live.spot?.quote?.lastPrice
                    if (e != null && s != null && s > 0) {
                        Text(
                            "NSE is ${Money.pct(kotlin.math.abs(e - s) / s * 100, 1)} ${if (e >= s) "above" else "below"} spot + duty right now.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }

                if (ui.yourGold > 0) {
                    SectionCard(title = "Your gold") {
                        KeyValueRow("Value at today's rate", if (ui.hideAmounts) "• • • •" else Money.inr(ui.yourGold))
                        Text(
                            "Jewellery, coins and digital gold are valued with this rate (automatic rates on); SGBs and gold ETFs use their own prices.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceLine(title: String, q: GoldQuote?, about: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(q?.let { Money.inr(it.quote.lastPrice) + "/g" } ?: "unavailable", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
    q?.quote?.asOf?.let { Text("As of $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    Text(about, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
