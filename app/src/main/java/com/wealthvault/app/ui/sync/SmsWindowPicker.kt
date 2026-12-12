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

/** "SMS: last 3 months" button; opens a choice of how many months of SMS are read and shown. */
@Composable
fun SmsWindowButton(months: Int, enabled: Boolean = true, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }, enabled = enabled, modifier = modifier) {
        Text("SMS: last ${SmsWindow.label(months)} ▾")
    }
    if (open) SmsWindowDialog(months, onDismiss = { open = false }, onPick = { open = false; if (it != months) onPick(it) })
}

@Composable
fun SmsWindowDialog(months: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Show SMS from the last") },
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
                    "Only SMS from this period are read. Entries the app added from older SMS are removed. " +
                        "Entries you added yourself and loans from friends are kept, and your phone's messages are never touched.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
