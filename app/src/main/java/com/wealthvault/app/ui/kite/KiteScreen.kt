package com.wealthvault.app.ui.kite

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.kite.KiteAuthException
import com.wealthvault.app.data.kite.KiteState
import com.wealthvault.app.data.kite.KiteStore
import com.wealthvault.app.data.kite.KiteSyncManager
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import javax.inject.Inject

/** Must match the "Redirect URL" set on your Kite Connect app exactly. */
const val KITE_REDIRECT_URL = "https://127.0.0.1/wealthvault"

@HiltViewModel
class KiteViewModel @Inject constructor(
    private val store: KiteStore,
    private val sync: KiteSyncManager,
) : ViewModel() {
    val state: StateFlow<KiteState> = store.state.stateIn(viewModelScope, SharingStarted.Eagerly, KiteState())
    val busy = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val loginUrl = MutableStateFlow<String?>(null)

    fun saveCredentials(key: String, secret: String) = viewModelScope.launch {
        if (key.isBlank() || secret.isBlank()) { message.value = "Enter both API key and API secret"; return@launch }
        store.saveCredentials(key, secret)
        message.value = "Kite keys saved. Open Portfolio → Kite to sync holdings."
    }

    /** Uses today's session if still valid, otherwise opens the Zerodha login. */
    fun syncNow() = viewModelScope.launch {
        if (!state.value.tokenValid) { openLogin(); return@launch }
        runSync()
    }

    private suspend fun openLogin() {
        loginUrl.value = sync.loginUrl() ?: run { message.value = "Add your API key first"; null }
    }

    fun loginCancelled() { loginUrl.value = null }

    fun onRequestToken(requestToken: String) = viewModelScope.launch {
        loginUrl.value = null
        busy.value = "Signing in to Kite…"
        runCatching { sync.completeLogin(requestToken) }
            .onSuccess { runSync() }
            .onFailure { busy.value = null; message.value = "Kite login failed: ${it.message}" }
    }

    private suspend fun runSync() {
        busy.value = "Fetching holdings…"
        runCatching { sync.sync() }
            .onSuccess { message.value = "Synced: ${it.summary}" }
            .onFailure { e -> handleSyncError(e) }
        busy.value = null
    }

    private suspend fun handleSyncError(e: Throwable) {
        if (e is KiteAuthException) {
            openLogin()
        } else {
            message.value = "Sync failed: ${e.message}"
        }
    }

    fun importFile(uri: android.net.Uri) = viewModelScope.launch {
        busy.value = "Reading holdings file…"
        runCatching { sync.importFile(uri) }
            .onSuccess { message.value = "Imported: ${it.summary}" }
            .onFailure { e -> message.value = e.message ?: "Couldn't read this file" }
        busy.value = null
    }

    fun disconnect() = viewModelScope.launch {
        sync.disconnect()
        CookieManager.getInstance().removeAllCookies(null)
        message.value = "Kite keys removed. Imported holdings stay in your portfolio."
    }
}

@Composable
fun KiteScreen(onBack: () -> Unit, onOpenSettings: () -> Unit, vm: KiteViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    val loginUrl by vm.loginUrl.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) { message?.let { snackbar.showSnackbar(it); vm.message.value = null } }

    ScreenScaffold(topBar = { AppTopBar("Zerodha Kite", onBack = onBack) }, snackbarHost = { SnackbarHost(snackbar) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (st.configured) {
                SectionCard(title = "Holdings sync") {
                    Text(
                        "Imports your Zerodha stocks, ETFs, SGBs and Coin mutual funds with quantity, average price and latest price. " +
                            "Existing entries are updated in place; holdings you've sold are removed. Read-only: the app cannot place orders.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    st.userId?.let { KeyValueRow("Zerodha client", it) }
                    KeyValueRow("Session", if (st.tokenValid) "Active until 6 AM" else "Login needed", if (st.tokenValid) Brand.Gain else MaterialTheme.colorScheme.tertiary)
                    KeyValueRow("Last sync", if (st.lastSyncAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(st.lastSyncAt)) else "Never")
                    if (st.lastSyncSummary.isNotBlank()) Text(st.lastSyncSummary, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { vm.syncNow() }, enabled = busy == null, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                        if (busy != null) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(10.dp)); Text(busy!!)
                        } else {
                            Icon(Icons.Filled.Sync, null); Spacer(Modifier.width(8.dp))
                            Text(if (st.tokenValid) "Sync holdings" else "Log in & sync holdings")
                        }
                    }
                    Text(
                        "Zerodha requires a fresh login once a day (sessions end at 6 AM).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                uri?.let(vm::importFile)
            }
            SectionCard(title = "Import holdings file") {
                Text(
                    "No API key needed. In Kite Console: Portfolio › Holdings › Download (Excel or CSV). Or in Kite: Holdings › Download. " +
                        "Stocks, ETFs, SGBs and mutual funds are added or updated; ones no longer in the file are removed. " +
                        "Only symbols, ISINs, quantities and prices are read; the file isn't kept.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        picker.launch(arrayOf("text/*", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.ms-excel", "application/octet-stream", "*/*"))
                    },
                    enabled = busy == null, modifier = Modifier.fillMaxWidth(),
                ) { Text("Import holdings (.xlsx / .csv)") }
                if (!st.configured && st.lastSyncSummary.isNotBlank()) Text(st.lastSyncSummary, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
            }
            if (!st.configured) {
                SectionCard(title = "Connect Zerodha") {
                    Text(
                        "Add your Kite Connect API key and secret in Settings → Zerodha Kite. They are kept encrypted on this phone and never shown here.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) { Text("Open Settings") }
                }
            } else {
                TextButton(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) { Text("Manage API key in Settings") }
            }
        }
    }

    loginUrl?.let { url -> KiteLoginDialog(url, onToken = vm::onRequestToken, onCancel = vm::loginCancelled) }

}

/** "ab12••••••xy9z" — enough to recognise the key without exposing it. */
fun maskKey(key: String): String = if (key.length <= 6) "••••••" else key.take(3) + "••••••" + key.takeLast(3)

/**
 * Kite Connect API key / secret, shown in Settings. The key is masked and the secret is never
 * displayed; both are stored encrypted with the Android Keystore.
 */
@Composable
fun KiteCredentialsCard(vm: KiteViewModel = hiltViewModel()) {
    val st by vm.state.collectAsStateWithLifecycle()
    val message by vm.message.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(message) {
        message?.let { android.widget.Toast.makeText(context, it, android.widget.Toast.LENGTH_SHORT).show(); vm.message.value = null }
    }

    SectionCard(title = "Zerodha Kite") {
        if (st.configured && !editing) {
            KeyValueRow("API key", maskKey(st.apiKey.orEmpty()))
            KeyValueRow("API secret", "Saved (hidden)")
            st.userId?.let { KeyValueRow("Zerodha client", it) }
            Text(
                "Encrypted with the Android Keystore. Never shown in full.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { editing = true }, modifier = Modifier.weight(1f)) { Text("Change keys") }
                OutlinedButton(onClick = { confirmRemove = true }, modifier = Modifier.weight(1f)) { Text("Remove", color = MaterialTheme.colorScheme.error) }
            }
            return@SectionCard
        }

        var key by remember { mutableStateOf("") }
        var secret by remember { mutableStateOf("") }
        var showKey by remember { mutableStateOf(false) }
        if (!st.configured) {
            listOf(
                "Open developers.kite.trade and sign up with your Zerodha email.",
                "Choose the Personal (free) plan and tap Create new app.",
                "Enter any app name, your Zerodha client ID and the Redirect URL below. Leave Postback URL empty.",
                "Copy the app's API key and API secret into the fields below and tap Save.",
            ).forEachIndexed { i, step ->
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text("${i + 1}.", fontWeight = FontWeight.SemiBold, modifier = Modifier.width(22.dp))
                    Text(step, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Spacer(Modifier.height(10.dp))
        }
        Text("Redirect URL", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(KITE_REDIRECT_URL, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = { clipboard.setText(AnnotatedString(KITE_REDIRECT_URL)) }) { Icon(Icons.Filled.ContentCopy, "Copy redirect URL") }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        OutlinedTextField(
            key, { key = it.trim() }, label = { Text("API key") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (showKey) "Hide key" else "Show key")
                }
            },
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            secret, { secret = it.trim() }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text("API secret") },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (st.configured) OutlinedButton(onClick = { editing = false }, modifier = Modifier.weight(1f)) { Text("Cancel") }
            Button(
                onClick = { vm.saveCredentials(key, secret); key = ""; secret = ""; editing = false },
                enabled = key.isNotBlank() && secret.isNotBlank(), modifier = Modifier.weight(1f),
            ) { Text("Save") }
        }
    }

    if (confirmRemove) {
        AlertDialog(
            onDismissRequest = { confirmRemove = false },
            title = { Text("Remove Kite keys?") },
            text = { Text("Removes your API key, secret and session from this phone. Holdings already imported stay in your portfolio.") },
            confirmButton = { TextButton(onClick = { confirmRemove = false; vm.disconnect() }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
        )
    }
}

/** Zerodha's own login page in a WebView; we only read the request_token from the redirect. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun KiteLoginDialog(url: String, onToken: (String) -> Unit, onCancel: () -> Unit) {
    var loading by remember { mutableStateOf(true) }
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancel") }
                    Text("Log in to Zerodha", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    if (loading) CircularProgressIndicator(Modifier.size(20.dp).padding(end = 4.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                }
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            webViewClient = object : WebViewClient() {
                                private var handled = false

                                private fun intercept(target: String): Boolean {
                                    if (!target.startsWith(KITE_REDIRECT_URL)) return false
                                    if (handled) return true
                                    handled = true
                                    val uri = android.net.Uri.parse(target)
                                    val token = uri.getQueryParameter("request_token")
                                    if (uri.getQueryParameter("status") == "success" && token != null) onToken(token) else onCancel()
                                    return true
                                }

                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                    intercept(request.url.toString())

                                override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                    if (intercept(url)) view.stopLoading() else loading = true
                                }

                                override fun onPageFinished(view: WebView, url: String) { loading = false }
                            }
                            loadUrl(url)
                        }
                    },
                )
            }
        }
    }
}
