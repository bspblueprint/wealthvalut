package com.wealthvault.app.ui.epf

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import com.wealthvault.app.data.sms.BankSmsReader
import com.wealthvault.app.data.sms.FoundBankSms
import com.wealthvault.app.domain.model.Asset
import com.wealthvault.app.domain.model.AssetType
import com.wealthvault.app.domain.model.X
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import javax.inject.Inject

/** One account found in SMS, and what it will update. */
data class BankMatch(val found: FoundBankSms, val target: Asset?, val selected: Boolean)

data class BankSmsUi(
    val scanning: Boolean = false,
    val matches: List<BankMatch>? = null,
    val message: String? = null,
)

@HiltViewModel
class BankSmsViewModel @Inject constructor(
    private val reader: BankSmsReader,
    private val repo: FinanceRepository,
) : ViewModel() {

    val ui = MutableStateFlow(BankSmsUi())

    fun hasPermission() = reader.hasPermission()

    /** [onlyAssetId] limits the result to one account (when started from that account's page). */
    fun scan(onlyAssetId: Long?) = viewModelScope.launch {
        ui.update { it.copy(scanning = true, message = null) }
        val found = runCatching { reader.latestPerAccount() }.getOrDefault(emptyList())
        val banks = repo.assetsFlow.first().filter { it.type == AssetType.BANK_ACCOUNT }
        val used = mutableSetOf<Long>()
        val sixtyDaysAgo = System.currentTimeMillis() - 60L * 24 * 60 * 60 * 1000

        // 1st pass: exact account-number match. 2nd pass: same bank, account number not yet recorded.
        val targets = HashMap<FoundBankSms, Asset?>()
        found.forEach { f ->
            val t = banks.firstOrNull { it.id !in used && f.sms.accountLast4 != null && it.extra(X.ACCOUNT_LAST4) == f.sms.accountLast4 }
            if (t != null) { used += t.id; targets[f] = t }
        }
        found.filter { it !in targets }.forEach { f ->
            val bankWord = f.sms.bank?.substringBefore(' ')
            val t = banks.firstOrNull {
                it.id !in used && it.extra(X.ACCOUNT_LAST4) == null && bankWord != null && it.institution.contains(bankWord, ignoreCase = true)
            }
            if (t != null) used += t.id
            targets[f] = t
        }

        var matches = found.map { f -> BankMatch(f, targets[f], selected = f.receivedAt >= sixtyDaysAgo) }
        if (onlyAssetId != null) matches = matches.filter { it.target?.id == onlyAssetId }

        ui.update {
            if (matches.isEmpty()) {
                it.copy(
                    scanning = false,
                    message = if (onlyAssetId != null) "No balance SMS found for this account. Add its last 4 digits in Edit so the app can match it."
                    else "No bank balance SMS found in the last 6 months.",
                )
            } else it.copy(scanning = false, matches = matches)
        }
    }

    fun toggle(index: Int) = ui.update { s ->
        s.copy(matches = s.matches?.mapIndexed { i, m -> if (i == index) m.copy(selected = !m.selected) else m })
    }

    fun dismiss() = ui.update { it.copy(matches = null) }
    fun permissionDenied() = ui.update { it.copy(message = "SMS permission not granted, so bank balances can't be read.") }
    fun messageShown() = ui.update { it.copy(message = null) }

    fun apply() = viewModelScope.launch {
        val chosen = ui.value.matches.orEmpty().filter { it.selected }
        val now = System.currentTimeMillis()
        chosen.forEach { m ->
            val sms = m.found.sms
            val t = m.target
            if (t != null) {
                val extras = if (t.extra(X.ACCOUNT_LAST4) == null && sms.accountLast4 != null) t.extras + (X.ACCOUNT_LAST4 to sms.accountLast4) else t.extras
                repo.save(t.copy(currentValue = sms.balance, extras = extras, updatedAt = now))
            } else {
                repo.save(
                    Asset(
                        type = AssetType.BANK_ACCOUNT,
                        name = listOfNotNull(sms.bank ?: "Bank account", sms.accountLast4?.let { "••$it" }).joinToString(" "),
                        institution = sms.bank.orEmpty(),
                        currentValue = sms.balance,
                        interestRate = 3.0,
                        extras = buildMap<String, String> {
                            put(X.ACCOUNT_TYPE, "Savings")
                            sms.accountLast4?.let { put(X.ACCOUNT_LAST4, it) }
                        },
                        updatedAt = now,
                    ),
                )
            }
        }
        ui.update { it.copy(matches = null, message = if (chosen.isEmpty()) "Nothing selected" else "Updated ${chosen.size} bank account(s)") }
    }
}

@Composable
fun BankSmsScanButton(onlyAssetId: Long?, modifier: Modifier = Modifier, vm: BankSmsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.scan(onlyAssetId) else vm.permissionDenied()
    }
    OutlinedButton(
        onClick = { if (vm.hasPermission()) vm.scan(onlyAssetId) else permission.launch(Manifest.permission.READ_SMS) },
        enabled = !ui.scanning,
        modifier = modifier.fillMaxWidth(),
    ) {
        if (ui.scanning) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(Icons.Filled.AccountBalance, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (onlyAssetId != null) "Update balance from bank SMS" else "Update bank balances from SMS")
    }
    BankSmsHost(vm)
}

@Composable
private fun BankSmsHost(vm: BankSmsViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val context = LocalContext.current
    LaunchedEffect(ui.message) {
        ui.message?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show(); vm.messageShown() }
    }
    val matches = ui.matches ?: return
    AlertDialog(
        onDismissRequest = vm::dismiss,
        icon = { Icon(Icons.Filled.AccountBalance, null) },
        title = { Text("Balances found in SMS") },
        text = {
            Column {
                Text(
                    "Latest balance per account. Older than 60 days is unticked. Card and loan messages are ignored.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    itemsIndexed(matches) { i, m ->
                        val sms = m.found.sms
                        Row(Modifier.fillMaxWidth().clickable { vm.toggle(i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = m.selected, onCheckedChange = { vm.toggle(i) })
                            Column(Modifier.weight(1f)) {
                                Text(
                                    listOfNotNull(sms.bank ?: "Bank", sms.accountLast4?.let { "••$it" }).joinToString(" "),
                                    style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    "${Dates.short(Instant.ofEpochMilli(m.found.receivedAt).atZone(ZoneId.systemDefault()).toLocalDate())} · " +
                                        (m.target?.let { "updates “${it.name}”" } ?: "adds new account"),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(Money.inr(sms.balance), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::apply) { Text("Update selected") } },
        dismissButton = { TextButton(onClick = vm::dismiss) { Text("Cancel") } },
    )
}
