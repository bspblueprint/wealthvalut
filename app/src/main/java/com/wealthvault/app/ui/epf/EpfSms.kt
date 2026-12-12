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
import com.wealthvault.app.data.sms.EpfoSmsReader
import com.wealthvault.app.data.sms.FoundEpfoSms
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import com.wealthvault.app.domain.sms.EpfoSmsParser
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

data class EpfSmsUi(
    val scanning: Boolean = false,
    val found: FoundEpfoSms? = null,
    /** Asset to update; null = create a new EPF entry. */
    val targetId: Long? = null,
    val message: String? = null,
)

@HiltViewModel
class EpfSmsViewModel @Inject constructor(
    private val reader: EpfoSmsReader,
    private val repo: FinanceRepository,
) : ViewModel() {

    val ui = MutableStateFlow(EpfSmsUi())
    val epfAccounts: StateFlow<List<Asset>> = repo.assetsFlow.map { list -> list.filter { it.type == AssetType.EPF } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun hasPermission() = reader.hasPermission()

    /** Scans the inbox. [preferredTarget] is the EPF entry the user started from, if any. */
    fun scan(preferredTarget: Long?) = viewModelScope.launch {
        ui.update { it.copy(scanning = true, message = null) }
        val found = runCatching { reader.latest() }.getOrNull()
        ui.update {
            if (found == null) {
                it.copy(scanning = false, message = "No EPFO balance SMS found. Give a missed call to 9966044425 from your UAN-registered mobile, then try again.")
            } else {
                it.copy(scanning = false, found = found, targetId = pickTarget(preferredTarget, found.sms.uanLast4))
            }
        }
    }

    /** Text shared from the Messages app ("Share" → WealthVault). Needs no SMS permission. */
    fun fromSharedText(text: String) {
        val sms = EpfoSmsParser.parse(text)
        ui.update {
            if (sms == null) it.copy(message = "That message doesn't look like an EPFO balance SMS.")
            else it.copy(found = FoundEpfoSms(sms, null), targetId = pickTarget(null, sms.uanLast4))
        }
    }

    private fun pickTarget(preferred: Long?, uanLast4: String?): Long? {
        val accounts = epfAccounts.value
        return preferred
            ?: accounts.firstOrNull { uanLast4 != null && it.extra(X.UAN)?.endsWith(uanLast4) == true }?.id
            ?: accounts.firstOrNull()?.id
    }

    fun selectTarget(id: Long?) = ui.update { it.copy(targetId = id) }
    fun dismiss() = ui.update { it.copy(found = null) }
    fun permissionDenied() = ui.update {
        it.copy(message = "SMS permission not granted. Instead, open the EPFO message in your Messages app, tap Share and choose WealthVault.")
    }
    fun messageShown() = ui.update { it.copy(message = null) }

    fun apply() = viewModelScope.launch {
        val state = ui.value
        val sms = state.found?.sms ?: return@launch
        val now = System.currentTimeMillis()
        val existing = state.targetId?.let { repo.asset(it) }
        val uanExtra = sms.uanLast4?.let { mapOf(X.UAN to "XXXXXXXX$it") } ?: emptyMap()
        if (existing != null) {
            // keep a full UAN the user typed; only fill it in when empty
            val extras = if (existing.extra(X.UAN) == null) existing.extras + uanExtra else existing.extras
            repo.save(existing.copy(currentValue = sms.balance, extras = extras, updatedAt = now))
        } else {
            repo.save(Asset(type = AssetType.EPF, name = "EPF", currentValue = sms.balance, interestRate = 8.25, extras = uanExtra, updatedAt = now))
        }
        ui.update { it.copy(found = null, message = "EPF balance updated to ${Money.inr(sms.balance)}") }
    }
}

/** Button that scans the inbox, asking for SMS permission the first time. */
@Composable
fun EpfSmsScanButton(targetId: Long?, modifier: Modifier = Modifier, vm: EpfSmsViewModel = hiltViewModel()) {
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
        Text("Update balance from EPFO SMS")
    }
    EpfSmsHost(vm)
}

/** Shows the confirmation dialog and status messages for [vm]. */
@Composable
fun EpfSmsHost(vm: EpfSmsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val accounts by vm.epfAccounts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(ui.message) {
        ui.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.messageShown() }
    }
    val found = ui.found ?: return
    AlertDialog(
        onDismissRequest = vm::dismiss,
        icon = { Icon(Icons.Filled.Sms, null) },
        title = { Text("EPFO balance found") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(Money.inr(found.sms.balance), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        found.sms.uanLast4?.let { "UAN ending $it" },
                        found.receivedAt?.let { "received ${Dates.short(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate())}" },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text("Update which entry?", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 6.dp))
                accounts.forEach { a ->
                    TargetRow(
                        "${a.name} · now ${a.currentValue?.let(Money::inr) ?: "—"}",
                        selected = ui.targetId == a.id,
                    ) { vm.selectTarget(a.id) }
                }
                TargetRow("Create a new EPF entry", selected = ui.targetId == null) { vm.selectTarget(null) }
                Text(
                    "Only the balance and last 4 UAN digits are used. The rest of the message is not saved.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = { TextButton(onClick = vm::apply) { Text("Update") } },
        dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } },
    )
}

@Composable
private fun TargetRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

// ---------------------------------------------------------------------------- request a fresh balance

const val EPFO_SMS_NUMBER = "7738299899"
const val EPFO_SMS_TEXT = "EPFOHO UAN ENG"
const val EPFO_MISSED_CALL = "9966044425"

/**
 * Opens the Messages app with "EPFOHO UAN ENG" addressed to 7738299899 (user taps Send), or the
 * dialer with EPFO's missed-call number. No SMS/phone permission is needed for either.
 * Must be sent from the mobile number registered with your UAN.
 */
@Composable
fun EpfRequestButtons(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
            onClick = {
                val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$EPFO_SMS_NUMBER")).putExtra("sms_body", EPFO_SMS_TEXT)
                try { context.startActivity(intent) } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "No SMS app found. Send \"$EPFO_SMS_TEXT\" to $EPFO_SMS_NUMBER.", Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.weight(1f),
        ) { Text("Request by SMS", maxLines = 1) }
        OutlinedButton(
            onClick = {
                try { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$EPFO_MISSED_CALL"))) } catch (e: ActivityNotFoundException) {
                    Toast.makeText(context, "Give a missed call to $EPFO_MISSED_CALL", Toast.LENGTH_LONG).show()
                }
            },
            modifier = Modifier.weight(1f),
        ) { Text("Missed call", maxLines = 1) }
    }
    Text(
        "Use your UAN-registered mobile. EPFO replies in a few minutes; then tap “Update balance from EPFO SMS”.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}
