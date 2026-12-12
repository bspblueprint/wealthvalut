package com.wealthvault.app.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wealthvault.app.data.sms.SyncChangeSet
import java.text.DateFormat
import java.util.Date

/** "What changed" after an SMS sync, grouped, with Undo (asks once before putting everything back). */
@Composable
fun SyncChangesDialog(c: SyncChangeSet, hideAmounts: Boolean, onUndo: () -> Unit, onDismiss: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val money = Regex("""[−+]?₹[\d,.]+( [LK]| Cr)?""")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (c.undone) "Undone" else "What changed") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    c.title + " at " + DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(c.at)) + " · ${c.count} change" + if (c.count == 1) "" else "s",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                c.grouped().forEach { (kind, lines) ->
                    Column {
                        Text(kind.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                        lines.take(40).forEach { l ->
                            Text("• " + if (hideAmounts) l.replace(money, "•••") else l, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 2.dp))
                        }
                        if (lines.size > 40) Text("+${lines.size - 40} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (confirm) {
                    Text(
                        "Undo removes the new transactions and bill payments, puts balances and bills back as they were, " +
                            "and won't add those entries again. Changes you've made since then to the same entries are lost.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
        dismissButton = {
            if (c.canUndo) TextButton(onClick = { if (confirm) { onUndo(); onDismiss() } else confirm = true }) {
                Text(if (confirm) "Yes, undo" else "Undo", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}
