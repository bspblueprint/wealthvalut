package com.wealthvault.app.ui.family

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthvault.app.core.format.Dates
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.data.family.ShareReview
import com.wealthvault.app.domain.family.SharedBill

/** Bills a family member sent: tick the ones to add (or update) in your list. */
@Composable
fun FamilyReviewDialog(
    r: ShareReview,
    hide: Boolean,
    onAccept: (ShareReview, Set<Int>) -> Unit,
    onIgnore: (ShareReview) -> Unit,
    onClose: () -> Unit,
) {
    var chosen by remember(r.pending) { mutableStateOf(r.rows.indices.toSet()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Bills from ${r.pending.member}") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    "${r.packet.from.ifBlank { r.pending.member }} sent ${r.rows.size} upcoming bill(s) from WealthVault. " +
                        "They're added as ${r.pending.member}'s bills: shown in Upcoming, never matched to your bank SMS or marked overdue.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                r.rows.forEachIndexed { i, (b, _) ->
                    Row(
                        Modifier.fillMaxWidth().clickable { chosen = if (i in chosen) chosen - i else chosen + i }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = i in chosen, onCheckedChange = { on -> chosen = if (on) chosen + i else chosen - i })
                        Column(Modifier.weight(1f)) {
                            Text(b.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                listOf(
                                    if (hide) "•••" else Money.inr(b.amount),
                                    "due ${Dates.dayMonth(b.nextDue)}",
                                    if (r.isUpdate(i)) "updates your copy" else "new",
                                ).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAccept(r, chosen) }, enabled = chosen.isNotEmpty()) { Text("Add ${chosen.size}") } },
        dismissButton = {
            Row {
                TextButton(onClick = { onIgnore(r) }) { Text("Ignore") }
                TextButton(onClick = onClose) { Text("Later") }
            }
        },
    )
}

/** Choose which of your bills to send. */
@Composable
fun ChooseBillsDialog(member: String, bills: List<SharedBill>, hide: Boolean, onSend: (List<SharedBill>) -> Unit, onClose: () -> Unit) {
    var chosen by remember(bills) { mutableStateOf(bills.indices.toSet()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Send bills to $member") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                if (bills.isEmpty()) Text("You have no regular bills yet.", style = MaterialTheme.typography.bodyMedium)
                bills.forEachIndexed { i, b ->
                    Row(
                        Modifier.fillMaxWidth().clickable { chosen = if (i in chosen) chosen - i else chosen + i },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = i in chosen, onCheckedChange = { on -> chosen = if (on) chosen + i else chosen - i })
                        Column(Modifier.weight(1f)) {
                            Text(b.name, style = MaterialTheme.typography.bodyMedium)
                            Text((if (hide) "•••" else Money.inr(b.amount)) + " · due ${Dates.dayMonth(b.nextDue)}",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                Text("Opens your SMS app with the message ready; you tap send. Up to 15 bills per message.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSend(bills.filterIndexed { i, _ -> i in chosen }.take(15)) }, enabled = chosen.isNotEmpty()) { Text("Send") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

/** Opens the SMS app with [text] for [number] (no SMS permission needed: you send it yourself). */
fun openSms(context: Context, number: String?, text: String) {
    val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + number.orEmpty())).putExtra("sms_body", text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(i) }.onFailure { shareText(context, text) }
}

/** Any other app (WhatsApp, email…): the other phone pastes it in Settings › Family group. */
fun shareText(context: Context, text: String) {
    val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(i, "Send bills").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
}
