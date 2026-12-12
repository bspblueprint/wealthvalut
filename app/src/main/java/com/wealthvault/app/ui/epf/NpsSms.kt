package com.wealthvault.app.ui.epf

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.repo.FinanceRepository
import com.wealthvault.app.data.sms.FoundNpsSms
import com.wealthvault.app.data.sms.NpsSmsReader
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.sms.NpsSmsParser
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

private const val TIER_1 = "Tier I"
private const val TIER_2 = "Tier II"

private fun Asset.isTier2() = extra(X.TIER) == TIER_2

data class NpsSmsUi(
    val scanning: Boolean = false,
    val found: FoundNpsSms? = null,
    /** NPS entry that receives the Tier I value; null = create a new one. */
    val targetId: Long? = null,
    val message: String? = null,
)

@HiltViewModel
class NpsSmsViewModel @Inject constructor(
    private val reader: NpsSmsReader,
    private val repo: FinanceRepository,
) : ViewModel() {

    val ui = MutableStateFlow(NpsSmsUi())
    val npsAccounts: StateFlow<List<Asset>> = repo.assetsFlow.map { list -> list.filter { it.type == AssetType.NPS } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun hasPermission() = reader.hasPermission()

    fun scan(preferredTarget: Long?) = viewModelScope.launch {
        ui.update { it.copy(scanning = true, message = null) }
        val found = runCatching { reader.latest() }.getOrNull()
        ui.update {
            if (found == null) {
                it.copy(scanning = false, message = "No NPS balance SMS found. Give a missed call to $NPS_MISSED_CALL from your NPS-registered mobile, then try again.")
            } else {
                it.copy(scanning = false, found = found, targetId = pickTier1(preferredTarget, found.sms.pranLast4))
            }
        }
    }

    /** Text shared from the Messages app. Needs no SMS permission. */
    fun fromSharedText(text: String) {
        val sms = NpsSmsParser.parse(text)
        ui.update {
            if (sms == null) it.copy(message = "That message doesn't look like an NPS balance SMS.")
            else it.copy(found = FoundNpsSms(sms, null), targetId = pickTier1(null, sms.pranLast4))
        }
    }

    private fun matchesPran(a: Asset, last4: String?) = last4 != null && a.extra(X.PRAN)?.endsWith(last4) == true

    private fun pickTier1(preferred: Long?, pranLast4: String?): Long? {
        val tier1 = npsAccounts.value.filterNot { it.isTier2() }
        val pref = preferred?.let { id -> npsAccounts.value.firstOrNull { it.id == id } }
        if (pref != null && !pref.isTier2()) return pref.id
        return tier1.firstOrNull { matchesPran(it, pranLast4) }?.id ?: tier1.firstOrNull()?.id
    }

    fun selectTarget(id: Long?) = ui.update { it.copy(targetId = id) }
    fun dismiss() = ui.update { it.copy(found = null) }
    fun permissionDenied() = ui.update {
        it.copy(message = "SMS permission not granted. Instead, open the NPS message in your Messages app, tap Share and choose WealthVault.")
    }
    fun messageShown() = ui.update { it.copy(message = null) }

    /** Keeps units when the entry tracks them (NAV is back-calculated), else sets the value. */
    private fun Asset.withValue(value: Double, pranLast4: String?, now: Long): Asset {
        val q = quantity
        val pranExtra = if (extra(X.PRAN) == null && pranLast4 != null) mapOf(X.PRAN to "XXXXXXXX$pranLast4") else emptyMap()
        val base = copy(extras = extras + pranExtra, updatedAt = now)
        return if (q != null && q > 0) base.copy(currentPrice = value / q, currentValue = value) else base.copy(currentValue = value)
    }

    fun apply() = viewModelScope.launch {
        val state = ui.value
        val sms = state.found?.sms ?: return@launch
        val now = System.currentTimeMillis()
        val pranExtra = sms.pranLast4?.let { mapOf(X.PRAN to "XXXXXXXX$it") } ?: emptyMap()
        val updated = mutableListOf<String>()

        sms.tier1?.let { v ->
            val existing = state.targetId?.let { repo.asset(it) }
            if (existing != null) repo.save(existing.withValue(v, sms.pranLast4, now))
            else repo.save(Asset(type = AssetType.NPS, name = "NPS Tier I", currentValue = v, extras = pranExtra + (X.TIER to TIER_1), updatedAt = now))
            updated += "Tier I ${Money.inr(v)}"
        }
        sms.tier2?.let { v ->
            val tier2 = npsAccounts.value.filter { it.isTier2() }
            val existing = tier2.firstOrNull { matchesPran(it, sms.pranLast4) } ?: tier2.firstOrNull()
            if (existing != null) {
                repo.save(existing.withValue(v, sms.pranLast4, now)); updated += "Tier II ${Money.inr(v)}"
            } else if (v > 0) {
                repo.save(Asset(type = AssetType.NPS, name = "NPS Tier II", currentValue = v, extras = pranExtra + (X.TIER to TIER_2), updatedAt = now))
                updated += "Tier II ${Money.inr(v)}"
            }
        }
        ui.update { it.copy(found = null, message = "NPS updated: " + updated.joinToString(", ")) }
    }
}

@Composable
fun NpsSmsScanButton(targetId: Long?, modifier: Modifier = Modifier, vm: NpsSmsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.scan(targetId) else vm.permissionDenied()
    }
    OutlinedButton(
        onClick = { if (vm.hasPermission()) vm.scan(targetId) else permission.launch(Manifest.permission.READ_SMS) },
        enabled = !ui.scanning,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (ui.scanning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(Icons.Filled.Sms, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Update from NPS SMS")
    }
    NpsSmsHost(vm)
}

@Composable
fun NpsSmsHost(vm: NpsSmsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val accounts by vm.npsAccounts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(ui.message) {
        ui.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.messageShown() }
    }
    val found = ui.found ?: return
    val sms = found.sms
    val tier1Accounts = accounts.filterNot { it.isTier2() }
    AlertDialog(
        onDismissRequest = vm::dismiss,
        icon = { Icon(Icons.Filled.Sms, null) },
        title = { Text("NPS balance found") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                sms.tier1?.let { Text("Tier I  ${Money.inr(it)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold) }
                sms.tier2?.let { Text("Tier II  ${Money.inr(it)}", style = MaterialTheme.typography.titleMedium) }
                Text(
                    listOfNotNull(
                        sms.pranLast4?.let { "PRAN ending $it" },
                        found.receivedAt?.let { "received ${Dates.short(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate())}" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (sms.tier1 != null) {
                    Text("Put Tier I into", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                    tier1Accounts.forEach { a ->
                        NpsTargetRow("${a.name} · now ${a.currentValue?.let(Money::inr) ?: "—"}", ui.targetId == a.id) { vm.selectTarget(a.id) }
                    }
                    NpsTargetRow("Create a new NPS Tier I entry", ui.targetId == null) { vm.selectTarget(null) }
                }
                if (sms.tier2 != null) {
                    Text(
                        if (accounts.any { it.isTier2() }) "Tier II goes to your Tier II entry."
                        else if (sms.tier2 > 0) "A Tier II entry will be created." else "Tier II is zero, so no entry is created.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    "Only the tier values and last 4 PRAN digits are used. Your mobile number and the rest of the message are not saved.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = vm::apply) { Text("Update") } },
        dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NpsTargetRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

const val NPS_MISSED_CALL = "9212993399"

/** Opens the dialer with the NPS balance missed-call number (works for all CRAs, incl. KFintech). */
@Composable
fun NpsRequestButton(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    OutlinedButton(
        onClick = {
            try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$NPS_MISSED_CALL"))) } catch (e: ActivityNotFoundException) {
                Toast.makeText(context, "Give a missed call to $NPS_MISSED_CALL", Toast.LENGTH_LONG).show()
            }
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        Icon(Icons.Filled.Call, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Missed call $NPS_MISSED_CALL")
    }
    Text(
        "Call from your NPS-registered mobile; it disconnects by itself. The SMS arrives in a minute or two — then tap “Update from NPS SMS”.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}
