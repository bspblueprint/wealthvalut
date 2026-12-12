package com.wealthvault.app.ui.auth

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.auth.BiometricGate
import com.wealthvault.app.ui.components.PasswordDialog
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.theme.Brand

@Composable
private fun BrandBackdrop(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(Brand.heroGradient))) { content() }
}

@Composable
fun OnboardingScreen(vm: OnboardingViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val pickBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.restoreChosen(uri)
    }

    BrandBackdrop {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()
                .verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(24.dp))
            Text("WealthVault", style = MaterialTheme.typography.displaySmall, color = Color.White, fontWeight = FontWeight.Bold)
            Text(
                "Your complete Indian net-worth tracker — EPF, NPS, mutual funds, stocks, ESOPs, gold, loans and goals in one private vault.",
                style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(4.dp))
            when (ui.step) {
                OnboardingStep.WELCOME -> WelcomeCard(
                    name = ui.name,
                    busy = ui.busy,
                    onName = vm::setName,
                    onContinue = vm::continueToSecurity,
                    onRestore = { pickBackup.launch(arrayOf("*/*")) },
                )
                OnboardingStep.SECURE -> SecureCard(ui.info, onEnabled = vm::lockEnabled, onSkip = vm::skipLock, onError = vm::showError)
            }
            ui.error?.let {
                Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.medium) {
                    Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onErrorContainer, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (ui.pendingRestore != null) {
        if (ui.busy) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Color.White) }
        } else {
            PasswordDialog(
                title = "Restore backup",
                message = "Enter the password you used when exporting this backup.",
                confirm = false,
                confirmLabel = "Restore",
                onDismiss = vm::cancelRestore,
                onPassword = { vm.restore(it) },
            )
        }
    }
}

@Composable
private fun Feature(icon: ImageVector, title: String, body: String) {
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(22.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun WelcomeCard(name: String, busy: Boolean, onName: (String) -> Unit, onContinue: () -> Unit, onRestore: () -> Unit) {
    SectionCard {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Feature(Icons.AutoMirrored.Filled.TrendingUp, "Every asset, one number", "Live net worth across 19 Indian & US instrument types")
            Feature(Icons.Filled.PhoneAndroid, "Stays on this phone", "No account, no servers, no ads, no tracking")
            Feature(Icons.Filled.Shield, "Locked with your fingerprint", "Plus encrypted backup files that only your password opens")
            OutlinedTextField(
                value = name, onValueChange = onName, singleLine = true,
                label = { Text("Your name (optional)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(onClick = onContinue, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Get started") }
            OutlinedButton(onClick = onRestore, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Restore from a backup file") }
        }
    }
}

@Composable
private fun SecureCard(info: String?, onEnabled: () -> Unit, onSkip: () -> Unit, onError: (String) -> Unit) {
    val context = LocalContext.current
    val activity = context as FragmentActivity
    var available by remember { mutableStateOf(BiometricGate.isAvailable(context)) }
    // Re-check whenever the user returns from phone Settings.
    LifecycleResumeEffect(Unit) {
        available = BiometricGate.isAvailable(context)
        onPauseOrDispose { }
    }

    SectionCard(title = "Secure WealthVault") {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            info?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Brand.Gain) }
            Text(
                "Use your fingerprint, face or phone PIN to open the app. It locks again after a minute in the background.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (available) {
                Button(
                    onClick = { BiometricGate.prompt(activity, "Turn on app lock", onSuccess = onEnabled, onError = onError) },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.size(8.dp)); Text("Turn on fingerprint lock")
                }
            } else {
                Text(
                    "Your phone has no screen lock yet. Add a fingerprint or PIN in phone Settings, then come back.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                )
                Button(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                        available = BiometricGate.isAvailable(context)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Open phone security settings") }
                OutlinedButton(onClick = { available = BiometricGate.isAvailable(context) }, modifier = Modifier.fillMaxWidth()) { Text("I've set it up — check again") }
            }
            TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) { Text("Continue without app lock") }
        }
    }
}

@Composable
fun LockScreen(name: String?, onUnlocked: () -> Unit) {
    val activity = LocalContext.current as FragmentActivity
    var message by remember { mutableStateOf<String?>(null) }
    val prompt = {
        if (BiometricGate.isAvailable(activity)) {
            BiometricGate.prompt(activity, "Unlock WealthVault", onSuccess = onUnlocked, onError = { message = it })
        } else {
            onUnlocked() // device lock was removed after enabling app lock; don't trap the user
        }
    }
    LaunchedEffect(Unit) { prompt() }
    BrandBackdrop {
        Column(
            Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Icon(Icons.Filled.Lock, null, tint = Color.White, modifier = Modifier.size(56.dp))
            Spacer(Modifier.height(16.dp))
            Text("WealthVault is locked", style = MaterialTheme.typography.headlineSmall, color = Color.White)
            name?.let { Text("Welcome back, ${it.substringBefore(' ')}", style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f)) }
            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }
            Spacer(Modifier.height(28.dp))
            Button(onClick = prompt, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Brand.Sapphire)) {
                Icon(Icons.Filled.Fingerprint, null); Spacer(Modifier.size(8.dp)); Text("Unlock")
            }
        }
    }
}
