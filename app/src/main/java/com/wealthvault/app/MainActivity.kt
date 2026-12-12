package com.wealthvault.app

import android.content.Intent
import android.os.Bundle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.ui.auth.LockScreen
import com.wealthvault.app.ui.auth.OnboardingScreen
import com.wealthvault.app.ui.auth.Session
import com.wealthvault.app.ui.auth.SessionViewModel
import com.wealthvault.app.ui.epf.EpfSmsHost
import com.wealthvault.app.ui.epf.NpsSmsHost
import com.wealthvault.app.ui.sync.SmsSyncHost
import com.wealthvault.app.ui.epf.NpsSmsViewModel
import com.wealthvault.app.domain.sms.NpsSmsParser
import com.wealthvault.app.ui.epf.EpfSmsViewModel
import com.wealthvault.app.ui.navigation.AppNavigation
import com.wealthvault.app.ui.theme.LocalHideAmounts
import com.wealthvault.app.ui.theme.WealthVaultTheme
import dagger.hilt.android.AndroidEntryPoint

private val LIGHT_SCRIM = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DARK_SCRIM = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

/** FragmentActivity (not ComponentActivity) because BiometricPrompt needs a fragment host. */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val sessionVm: SessionViewModel by viewModels()

    @javax.inject.Inject lateinit var settingsStore: com.wealthvault.app.data.prefs.SettingsStore
    @javax.inject.Inject lateinit var goldTicker: com.wealthvault.app.data.market.GoldTicker

    /** Android 13+: payment reminders need notification permission. Asked once; changeable later in Settings. */
    private val notificationPermission = registerForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) com.wealthvault.app.data.reminder.ReminderScheduler.runNow(this)
    }

    private fun askForNotificationsOnce() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return
        lifecycleScope.launch {
            val st = settingsStore.current()
            val granted = androidx.core.content.ContextCompat.checkSelfPermission(this@MainActivity, android.Manifest.permission.POST_NOTIFICATIONS) ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
            if (st.remindersOn && !granted && !st.notificationsAsked) {
                settingsStore.markNotificationsAsked()
                notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Financial data: block screenshots, screen recording and the recent-apps thumbnail.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        handleShare(intent)
        askForNotificationsOnce()
        // live gold rates every 5 minutes, only while the app is on screen
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                try { goldTicker.run() } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { }
            }
        }
        setContent {
            val mode by sessionVm.themeMode.collectAsStateWithLifecycle()
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val dark = when (mode) {
                "LIGHT" -> false
                "DARK", "BLACK" -> true
                else -> systemDark
            }
            // status / navigation bar icons follow the app's theme, not just the system's
            androidx.compose.runtime.DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = androidx.activity.SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = androidx.activity.SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { dark },
                )
                onDispose {}
            }
            WealthVaultTheme(dark = dark, black = mode == "BLACK") {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    // edge-to-edge turns off adjustResize, so lift every screen above the on-screen keyboard here;
                    // scrolling screens then keep the focused text box in view
                    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().imePadding()) {
                        Root(sessionVm)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    /** "Share → WealthVault" from the Messages app. */
    private fun handleShare(intent: Intent?) {
        // a bill tapped on the upcoming-payments widget: open Money › Bills (after unlocking, if the lock is on)
        intent?.getStringExtra(com.wealthvault.app.ui.money.MoneyNav.EXTRA_OPEN)?.let { t ->
            runCatching { com.wealthvault.app.ui.money.MoneyNav.Target.valueOf(t) }.getOrNull()?.let { com.wealthvault.app.ui.money.MoneyNav.fromWidget.value = it }
            intent.removeExtra(com.wealthvault.app.ui.money.MoneyNav.EXTRA_OPEN)
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            sessionVm.onShared(intent.getStringExtra(Intent.EXTRA_TEXT))
        }
    }

    override fun onStop() {
        super.onStop()
        sessionVm.onBackground()
    }

    override fun onStart() {
        super.onStart()
        sessionVm.onForeground()
    }
}

@Composable
private fun Root(vm: SessionViewModel) {
    val session by vm.session.collectAsStateWithLifecycle()
    val hide by vm.hideAmounts.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalHideAmounts provides hide) {
        when (val s = session) {
            Session.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            Session.Onboarding -> OnboardingScreen()
            is Session.Locked -> LockScreen(s.name, onUnlocked = vm::unlock)
            Session.Ready -> {
                AppNavigation()
                SharedTextHandler(vm)
                SmsSyncHost()
            }
        }
    }
}

/** Routes shared text: an NPS balance SMS updates NPS, anything else is tried as an EPFO SMS. */
@Composable
private fun SharedTextHandler(session: SessionViewModel) {
    val shared by session.sharedText.collectAsStateWithLifecycle()
    val epf: EpfSmsViewModel = hiltViewModel()
    val nps: NpsSmsViewModel = hiltViewModel()
    LaunchedEffect(shared) {
        shared?.let {
            if (NpsSmsParser.parse(it) != null) nps.fromSharedText(it) else epf.fromSharedText(it)
            session.sharedConsumed()
        }
    }
    EpfSmsHost(epf)
    NpsSmsHost(nps)
}
