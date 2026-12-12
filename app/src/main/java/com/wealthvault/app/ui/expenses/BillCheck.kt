package com.wealthvault.app.ui.expenses

import android.annotation.SuppressLint
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wealthvault.app.domain.model.RecurringExpense
import com.wealthvault.app.domain.sms.BillPage
import com.wealthvault.app.ui.components.DateField
import org.json.JSONArray
import java.time.LocalDate

/**
 * TNPDCL's own bill status page inside the app. You type the service number, mobile and captcha
 * there; the app only reads the amount and due date shown afterwards (nothing else is kept).
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun BillCheckDialog(expense: RecurringExpense, onDismiss: () -> Unit, onSave: (amount: Double?, due: LocalDate?) -> Unit) {
    var loading by remember { mutableStateOf(true) }
    var amount by remember { mutableStateOf("") }
    var due by remember { mutableStateOf("") }
    var touched by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf("Enter your service number, registered mobile and the captcha on the page.") }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "Close") }
                    Text("TNPDCL bill status", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                }
                AndroidView(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val scheme = request.url.scheme?.lowercase()
                                    return scheme != "http" && scheme != "https"
                                }

                                override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) { loading = true }

                                override fun onPageFinished(view: WebView, url: String) {
                                    loading = false
                                    view.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()") { raw ->
                                        val text = runCatching { JSONArray("[$raw]").getString(0) }.getOrNull().orEmpty()
                                        val found = BillPage.parse(text)
                                        if (found.amount != null || found.dueDate != null) {
                                            if (!touched) {
                                                found.amount?.let { amount = if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }
                                                found.dueDate?.let { due = it.toString() }
                                            }
                                            hint = "Read from the page — check and save."
                                        }
                                    }
                                }
                            }
                            loadUrl(BillPage.TNPDCL_BILL_STATUS)
                        }
                    },
                )
                HorizontalDivider()
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            amount, { v -> touched = true; amount = v.filter { it.isDigit() || it == '.' } },
                            label = { Text("Amount (₹)") }, singleLine = true, modifier = Modifier.weight(1f),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        Column(Modifier.weight(1.3f)) {
                            DateField("Due date", due, null, null) { touched = true; due = it }
                        }
                    }
                    val a = amount.toDoubleOrNull()?.takeIf { it > 0 }
                    val d = runCatching { LocalDate.parse(due) }.getOrNull()
                    Button(onClick = { onSave(a, d) }, enabled = a != null || d != null, modifier = Modifier.fillMaxWidth()) {
                        Text("Update ${expense.name}")
                    }
                }
            }
        }
    }
}
