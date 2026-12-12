package com.wealthvault.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.wealthvault.app.core.crypto.BackupCrypto

/**
 * Asks for the backup password. With [confirm] = true (export) the password must be typed twice
 * and be at least [BackupCrypto.MIN_PASSWORD] characters.
 */
@Composable
fun PasswordDialog(
    title: String,
    message: String,
    confirm: Boolean,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onPassword: (String) -> Unit,
) {
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    val tooShort = confirm && pw.length < BackupCrypto.MIN_PASSWORD
    val mismatch = confirm && pw2.isNotEmpty() && pw != pw2
    val valid = pw.isNotEmpty() && !tooShort && (!confirm || pw == pw2)
    val transformation = if (show) VisualTransformation.None else PasswordVisualTransformation()
    val lengthHint: (@Composable () -> Unit)? = if (confirm) { { Text("At least ${BackupCrypto.MIN_PASSWORD} characters") } } else null
    val mismatchHint: (@Composable () -> Unit)? = if (mismatch) { { Text("Passwords don't match") } } else null

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    value = pw, onValueChange = { pw = it }, singleLine = true,
                    label = { Text("Backup password") },
                    visualTransformation = transformation,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { show = !show }) {
                            Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide" else "Show")
                        }
                    },
                    isError = pw.isNotEmpty() && tooShort,
                    supportingText = lengthHint,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (confirm) {
                    OutlinedTextField(
                        value = pw2, onValueChange = { pw2 = it }, singleLine = true,
                        label = { Text("Repeat password") },
                        visualTransformation = transformation,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        isError = mismatch,
                        supportingText = mismatchHint,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        "There is no way to recover a forgotten password — store it in your password manager.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onPassword(pw) }, enabled = valid) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
