package com.wealthvault.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Receipt
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.domain.model.AssetClass
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand

/** The "More" tab: a plain menu. All configuration, including Kite keys, lives in Settings. */
@Composable
fun MoreScreen(
    onOpenLoans: () -> Unit,
    onOpenExpenses: () -> Unit,
    onOpenGoals: () -> Unit,
    onOpenInsurance: () -> Unit,
    onOpenKite: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenForeign: () -> Unit = {},
    onOpenTax: () -> Unit = {},
    onOpenGold: () -> Unit = {},
    vm: SettingsViewModel = hiltViewModel(),
) {
    val s by vm.settings.collectAsStateWithLifecycle()
    ScreenScaffold(tab = true, topBar = { AppTopBar("More") }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(top = padding.calculateTopPadding()).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val name = s?.userName
            SectionCard(onClick = onOpenSettings) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        Text((name ?: "W").take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.titleLarge)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name ?: "Your WealthVault", style = MaterialTheme.typography.titleMedium)
                        val locked = s?.biometricLock == true
                        Text(
                            if (locked) "Protected by app lock" else "App lock is off",
                            style = MaterialTheme.typography.labelSmall, color = if (locked) Brand.Gain else MaterialTheme.colorScheme.error,
                        )
                    }
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
                }
            }
            SectionCard(title = "Plan & protect") {
                MenuRow(Icons.Filled.Shield, Brand.classColor(AssetClass.INSURANCE), "Insurance & protection", "Term, health, motor · renewal reminders", onOpenInsurance)
                Divider()
                MenuRow(Icons.Filled.Public, Brand.classColor(AssetClass.INTL_EQUITY), "Foreign investments & LRS", "US stocks, money sent abroad, \$250k limit, TCS to claim", onOpenForeign)
            }
            SectionCard {
                MenuRow(
                    Icons.Filled.Settings, MaterialTheme.colorScheme.onSurfaceVariant, "Settings",
                    "App lock, SMS auto-tracking, backup, rates, Zerodha Kite", onOpenSettings,
                )
            }
        }
    }
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 40.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

@Composable
private fun MenuRow(icon: ImageVector, tint: Color, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
