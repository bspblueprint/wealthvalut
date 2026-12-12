package com.wealthvault.app.ui.sync

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.wealthvault.app.domain.sms.SmsWindow

/** "SMS: last 3 months" button; opens how many months of SMS are read, and lets you delete older SMS entries. */
@Composable
fun SmsWindowButton(
    months: Int,
    olderCount: Int,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    onPick: (Int) -> Unit,
    onDeleteOlder: () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, enabled = enabled, modifier = modifier) {
        Text("SMS: last ${SmsWindow.label(months)} ▾")
    }
    if (open) {
        SmsWindowDialog(
            months, olderCount, onDismiss = { open = false },
            onPick = { open = false; if (it != months) onPick(it) },
            onDeleteOlder = { open = false; onDeleteOlder() },
        )
    }
}

@Composable
fun SmsWindowDialog(months: Int, olderCount: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit, onDeleteOlder: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete $olderCount older SMS " + if (olderCount == 1) "entry?" else "entries?") },
            text = {
                Text(
                    "These are the entries the app added from SMS older than ${SmsWindow.label(months)}. " +
                        "Entries you added yourself, bank statement rows and loans from friends stay. Your phone's messages aren't touched.",
                )
            },
            confirmButton = { TextButton(onClick = { confirm = false; onDeleteOlder() }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Read SMS from the last") },
        text = {
            Column {
                SmsWindow.CHOICES.forEach { m ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onPick(m) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = m == months, onClick = { onPick(m) })
                        Text(SmsWindow.label(m) + if (m == SmsWindow.DEFAULT_MONTHS) " (default)" else "")
                    }
                }
                Text(
                    "Only SMS from this period are read; after that, only new messages. Nothing is deleted unless you choose to below.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                if (olderCount > 0) {
                    Text(
                        "$olderCount SMS " + (if (olderCount == 1) "entry is" else "entries are") + " older than ${SmsWindow.label(months)}.",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp),
                    )
                    TextButton(onClick = { confirm = true }) { Text("Delete older SMS entries…", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}
