package com.wealthvault.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CurrencyRupee
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wealthvault.app.BuildConfig
import com.wealthvault.app.auth.BiometricGate
import com.wealthvault.app.core.format.Money
import com.wealthvault.app.core.format.Dates
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import com.wealthvault.app.data.update.UpdateUi
import com.wealthvault.app.data.prefs.AppSettings
import com.wealthvault.app.domain.model.FormCodec
import com.wealthvault.app.domain.statement.StatementImport
import com.wealthvault.app.ui.components.AppTopBar
import com.wealthvault.app.ui.components.KeyValueRow
import com.wealthvault.app.ui.components.LabeledValue
import com.wealthvault.app.ui.components.Pill
import com.wealthvault.app.ui.components.PasswordDialog
import com.wealthvault.app.ui.components.ScreenScaffold
import com.wealthvault.app.ui.components.SectionCard
import com.wealthvault.app.ui.kite.KiteCredentialsCard
import com.wealthvault.app.ui.kite.KiteViewModel
import com.wealthvault.app.ui.kite.maskKey
import com.wealthvault.app.ui.theme.Brand
import java.text.DateFormat
import java.util.Date

/** Settings sub-pages. The main page is a grouped list that opens one of these. */
private enum class Page(val title: String) {
    SECURITY("Security & privacy"),
    APPEARANCE("Appearance"),
    SMS("SMS auto-tracking"),
    ACCOUNTS("Accounts & cards"),
    FAMILY("Family group"),
    REMINDERS("Payment reminders"),
    CATEGORIES("Categories"),
    RATES("Rates & budget"),
    KITE("Zerodha Kite"),
    BACKUP("Backup & restore"),
    UPDATES("App updates"),
    ABOUT("About"),
}

/** Icon-tile colours: saturated enough for the icon, used at low alpha for the tile. */
private object Tint {
    val Green = Color(0xFF1FA971)
    val Violet = Color(0xFF7C5CFF)
    val Blue = Color(0xFF2F80ED)
    val Teal = Color(0xFF0EA5B7)
    val Amber = Color(0xFFE8A23A)
    val Orange = Color(0xFFFF6B35)
    val Indigo = Color(0xFF4F63E7)
    val Slate = Color(0xFF7B8798)
    val Red = Color(0xFFE5484D)
}

private val THEMES = listOf(
    "SYSTEM" to "Follow phone setting",
    "LIGHT" to "Light",
    "DARK" to "Dark",
    "BLACK" to "True black (like Kite)",
)

@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    /** Open straight on a page (from Home's checklist / Needs attention); back then returns to where you came from. */
    initialPage: String? = null,
    /** Zerodha Kite sync and holdings import (moved here from the More tab). */
    onOpenKite: () -> Unit = {},
    /** Shown as the bottom bar's Settings tab: no back arrow on the main list. */
    asTab: Boolean = false,
    vm: SettingsViewModel = hiltViewModel(),
) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val t by vm.transient.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as FragmentActivity
    val snackbar = remember { SnackbarHostState() }
    var confirmErase by remember { mutableStateOf(false) }
    var pageName by rememberSaveable { mutableStateOf(initialPage?.takeIf { n -> Page.entries.any { it.name == n } }) }
    val direct = initialPage != null
    val page = pageName?.let { n -> Page.entries.firstOrNull { it.name == n } }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.exportTo(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importFrom(uri)
    }
    LaunchedEffect(t.message) { t.message?.let { snackbar.showSnackbar(it); vm.messageShown() } }

    val smsSyncing by vm.smsSyncing.collectAsStateWithLifecycle()
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.syncSmsNow() else vm.smsDenied()
    }

    BackHandler(enabled = page != null) { if (direct) onBack() else pageName = null }

    ScreenScaffold(
        tab = asTab,
        topBar = {
            AppTopBar(page?.title ?: "Settings", onBack = if (asTab && page == null) null else ({
                if (page == null || direct) onBack() else pageName = null
            }))
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val st = s ?: return@ScreenScaffold
        Column(Modifier.fillMaxSize().padding(padding)) {
            t.busy?.let { label ->
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
            AnimatedContent(
                targetState = page,
                transitionSpec = {
                    val forward = targetState != null
                    (slideInHorizontally { w -> if (forward) w / 5 else -w / 5 } + fadeIn()) togetherWith
                        (slideOutHorizontally { w -> if (forward) -w / 5 else w / 5 } + fadeOut())
                },
                label = "settings-page",
            ) { p ->
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (p == null) 6.dp else 14.dp),
                ) {
                    when (p) {
                        null -> MainPage(st, vm, open = { pageName = it.name }, onErase = { confirmErase = true }, onOpenKite = onOpenKite)
                        Page.SECURITY -> SecurityPage(st, vm, activity)
                        Page.APPEARANCE -> AppearancePage(st, vm)
                        Page.SMS -> SmsPage(st, vm, smsSyncing) {
                            if (vm.hasSmsPermission()) vm.syncSmsNow() else smsPermission.launch(android.Manifest.permission.READ_SMS)
                        }
                        Page.ACCOUNTS -> AccountsPage(st, vm)
                        Page.FAMILY -> FamilyPage(st, vm)
                        Page.REMINDERS -> RemindersPage(st, vm)
                        Page.CATEGORIES -> CategoriesPage(st, vm)
                        Page.RATES -> RatesPage(st, vm)
                        Page.KITE -> KiteCredentialsCard()
                        Page.BACKUP -> BackupPage(
                            st, busy = t.busy != null,
                            onExport = { exportLauncher.launch(vm.suggestedFileName()) },
                            onImport = { importLauncher.launch(arrayOf("*/*")) },
                        )
                        Page.UPDATES -> UpdatesPage()
                        Page.ABOUT -> AboutPage()
                    }
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    when (t.pending) {
        is PendingBackup.Export -> PasswordDialog(
            title = "Protect your backup",
            message = "The file is encrypted with this password. You'll need it to restore.",
            confirm = true, confirmLabel = "Export",
            onDismiss = vm::cancelPending, onPassword = { vm.runPending(it) },
        )
        is PendingBackup.Import -> PasswordDialog(
            title = "Restore backup",
            message = "Restoring replaces everything currently in the app. Enter the backup's password.",
            confirm = false, confirmLabel = "Restore",
            onDismiss = vm::cancelPending, onPassword = { vm.runPending(it) },
        )
        null -> Unit
    }

    if (confirmErase) {
        AlertDialog(
            onDismissRequest = { confirmErase = false },
            icon = { Icon(Icons.Filled.Warning, null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Erase all data?") },
            text = {
                Text(
                    "Every asset, loan, goal and setting on this phone will be permanently deleted. " +
                        if ((s?.lastBackupAt ?: 0L) > 0L) "You can restore from your exported backup file." else "You have never exported a backup.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmErase = false
                    if (BiometricGate.isAvailable(context)) {
                        BiometricGate.prompt(activity, "Confirm erase", onSuccess = { vm.eraseAll() }, onError = vm::lockError)
                    } else {
                        vm.eraseAll()
                    }
                }) { Text("Erase", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmErase = false }) { Text("Cancel") } },
        )
    }
}

// ====================================================================== main page

@Composable
private fun MainPage(st: AppSettings, vm: SettingsViewModel, open: (Page) -> Unit, onErase: () -> Unit, onOpenKite: () -> Unit) {
    val kite = hiltViewModel<KiteViewModel>()
    val k by kite.state.collectAsStateWithLifecycle()
    val dateFmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }

    ProfileHeader(st) { name, year -> vm.setName(name); if (year != st.birthYear) vm.setBirthYear(year) }

    if (st.lastBackupAt == 0L) {
        Banner(
            Icons.Filled.Warning, Tint.Amber, "No backup yet",
            "Your data lives only on this phone. Export an encrypted backup.",
        ) { open(Page.BACKUP) }
    }

    GroupLabel("Privacy")
    Group {
        NavRow(
            Icons.Filled.Shield, Tint.Green, "Security & privacy",
            if (st.biometricLock) "App lock on · screenshots blocked" else "App lock off",
            subtitleColor = if (st.biometricLock) null else MaterialTheme.colorScheme.error,
        ) { open(Page.SECURITY) }
        Divider()
        SwitchRow(Icons.Filled.VisibilityOff, Tint.Slate, "Hide amounts", "Mask values in public", st.hideAmounts, onChange = vm::setHideAmounts)
        Divider()
        NavRow(Icons.Filled.Palette, Tint.Violet, "Appearance", THEMES.firstOrNull { it.first == st.themeMode }?.second ?: "Follow phone setting") {
            open(Page.APPEARANCE)
        }
    }

    GroupLabel("Tracking & markets")
    Group {
        NavRow(
            Icons.Filled.Sms, Tint.Blue, "SMS auto-tracking",
            if (!st.smsAutoSync) "Off" else if (st.lastSmsSyncAt > 0) "On · checked ${relative(st.lastSmsSyncAt)}" else "On",
        ) { open(Page.SMS) }
        Divider()
        NavRow(
            Icons.Filled.AccountBalance, Tint.Teal, "Accounts & cards",
            if (st.ownAccounts.isEmpty()) "Mark your own accounts · balance check" else "${(st.ownAccounts - st.transitCards).size} own account(s)" +
                (if (st.transitCards.isNotEmpty()) " · ${st.transitCards.size} metro card(s)" else "") + " · balance check",
        ) { open(Page.ACCOUNTS) }
        Divider()
        NavRow(
            Icons.Filled.Groups, Tint.Indigo, "Family group",
            if (st.familyMembers.isEmpty()) "Share upcoming bills with your wife by SMS"
            else st.familyMembers.joinToString { it.label } + (if (st.familyPending.isNotEmpty()) " · ${st.familyPending.size} to review" else ""),
        ) { open(Page.FAMILY) }
        Divider()
        NavRow(
            Icons.Filled.Notifications, Tint.Amber, "Payment reminders",
            if (!st.remindersOn) "Off" else "On · " + reminderDaysText(st.remindDays),
        ) { open(Page.REMINDERS) }
        Divider()
        NavRow(
            Icons.Filled.Category, Tint.Violet, "Categories",
            if (st.customCategories.isEmpty()) "Built-in spend & income · add your own" else "${st.customCategories.size} of your own + built-in",
        ) { open(Page.CATEGORIES) }
        Divider()
        NavRow(
            Icons.Filled.CurrencyRupee, Tint.Amber, "Rates & budget",
            "Gold ₹${Money.units(Math.round(st.gold24kPerGram).toDouble(), 0)}/g · USD ₹${FormCodec.plain(st.usdInr)}",
        ) { open(Page.RATES) }
        Divider()
        NavRow(
            Icons.Filled.Key, Tint.Orange, "Zerodha Kite",
            if (k.configured) "Connected · key ${maskKey(k.apiKey.orEmpty())}" else "Not connected",
        ) { open(Page.KITE) }
    }

    GroupLabel("Connections")
    Group {
        NavRow(
            Icons.Filled.Sync, Tint.Green, "Zerodha Kite sync",
            "Stocks, ETFs, SGBs and mutual funds: API sync or holdings file (.xlsx / .csv)",
        ) { onOpenKite() }
    }

    GroupLabel("Data")
    Group {
        NavRow(
            Icons.Filled.Backup, Tint.Indigo, "Backup & restore",
            if (st.lastBackupAt > 0) "Last export ${dateFmt.format(Date(st.lastBackupAt))}" else "Never exported",
            subtitleColor = if (st.lastBackupAt == 0L) MaterialTheme.colorScheme.error else null,
        ) { open(Page.BACKUP) }
        Divider()
        UpdatesRow { open(Page.UPDATES) }
        Divider()
        NavRow(Icons.Filled.Info, Tint.Slate, "About", "Version ${BuildConfig.VERSION_NAME} · on this phone only") { open(Page.ABOUT) }
    }

    GroupLabel("Danger zone")
    Group {
        NavRow(Icons.Filled.DeleteForever, Tint.Red, "Erase all data", "Delete everything on this phone", titleColor = MaterialTheme.colorScheme.error, chevron = false, onClick = onErase)
    }
}

@Composable
private fun ProfileHeader(s: AppSettings, onSave: (String, Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
            .background(Brush.linearGradient(listOf(primary.copy(alpha = 0.18f), primary.copy(alpha = 0.06f))))
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(primary), contentAlignment = Alignment.Center) {
            Text((s.userName?.takeIf { it.isNotBlank() } ?: "W").take(1).uppercase(), color = Color.White, style = MaterialTheme.typography.headlineSmall)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(s.userName?.takeIf { it.isNotBlank() } ?: "Your WealthVault", style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            s.age()?.let { Text("Age $it", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Spacer(Modifier.height(4.dp))
            StatusPill(
                if (s.biometricLock) "Protected by app lock" else "App lock is off",
                if (s.biometricLock) Brand.Gain else MaterialTheme.colorScheme.error,
                if (s.biometricLock) Icons.Filled.Fingerprint else Icons.Filled.Warning,
            )
        }
        IconButton(onClick = { editing = true }) { Icon(Icons.Filled.Edit, contentDescription = "Edit profile") }
    }
    if (editing) {
        var name by remember { mutableStateOf(s.userName.orEmpty()) }
        var year by remember { mutableStateOf(s.birthYear.takeIf { it > 0 }?.toString().orEmpty()) }
        val thisYear = java.time.LocalDate.now().year
        val y = year.toIntOrNull()
        val yearOk = year.isBlank() || (y != null && y in (thisYear - 100)..(thisYear - 15))
        AlertDialog(
            onDismissRequest = { editing = false },
            title = { Text("Your profile") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name, onValueChange = { name = it.take(40) }, singleLine = true, label = { Text("Name") },
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = year, onValueChange = { year = it.filter(Char::isDigit).take(4) }, singleLine = true, label = { Text("Year of birth (optional)") },
                        isError = !yearOk,
                        supportingText = { Text("Sets a starting target allocation for your age. Only the year is kept, on this phone.") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = { TextButton(onClick = { onSave(name.trim(), y ?: 0); editing = false }, enabled = yearOk) { Text("Save") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun StatusPill(text: String, color: Color, icon: ImageVector) {
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun Banner(icon: ImageVector, tint: Color, title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(tint.copy(alpha = 0.12f))
            .border(1.dp, tint.copy(alpha = 0.35f), RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ====================================================================== list building blocks

@Composable
private fun GroupLabel(text: String) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 14.dp, bottom = 2.dp),
    )
}

@Composable
private fun Group(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainer),
        content = content,
    )
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(start = 64.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

@Composable
private fun IconTile(icon: ImageVector, tint: Color) {
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    subtitleColor: Color? = null,
    titleColor: Color = Color.Unspecified,
    chevron: Boolean = true,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, tint)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, color = titleColor)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = subtitleColor ?: MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (chevron) Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun SwitchRow(icon: ImageVector?, tint: Color, title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }.padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { IconTile(icon, tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun Note(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
}

private fun relative(at: Long): String {
    val mins = (System.currentTimeMillis() - at) / 60_000
    return when {
        mins < 1 -> "just now"
        mins < 60 -> "$mins min ago"
        mins < 24 * 60 -> "${mins / 60} h ago"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(at))
    }
}

// ====================================================================== sub-pages

@Composable
private fun SecurityPage(st: AppSettings, vm: SettingsViewModel, activity: FragmentActivity) {
    val bioAvailable = remember { BiometricGate.isAvailable(activity) }
    Group {
        SwitchRow(
            Icons.Filled.Fingerprint, Tint.Green, "App lock",
            if (bioAvailable) "Fingerprint / face / phone PIN when opening the app" else "Set up a screen lock on your phone first",
            st.biometricLock, enabled = bioAvailable,
        ) { on ->
            // confirm with the biometric itself, both to turn on and to turn off
            BiometricGate.prompt(activity, if (on) "Turn on app lock" else "Turn off app lock", onSuccess = { vm.setBiometric(on) }, onError = vm::lockError)
        }
        Divider()
        SwitchRow(Icons.Filled.VisibilityOff, Tint.Slate, "Hide amounts", "Mask all values — useful in public", st.hideAmounts, onChange = vm::setHideAmounts)
        Divider()
        SwitchRow(
            Icons.Filled.Shield, Tint.Indigo, "Amounts on home-screen widget",
            "Widgets show even when the app is locked. Off = rings and percentages only",
            st.widgetShowAmounts, onChange = vm::setWidgetShowAmounts,
        )
    }
    Note("Screenshots and the recent-apps preview are blocked. All data stays on this phone. No Google sign-in or cloud backup.")
}

@Composable
private fun AppearancePage(st: AppSettings, vm: SettingsViewModel) {
    val swatches = mapOf(
        "SYSTEM" to listOf(Color(0xFFF6F7FB), Color(0xFF15171C)),
        "LIGHT" to listOf(Color(0xFFF6F7FB), Color(0xFFFFFFFF)),
        "DARK" to listOf(Color(0xFF1B1E24), Color(0xFF2A2E36)),
        "BLACK" to listOf(Color(0xFF000000), Color(0xFF16181C)),
    )
    GroupLabel("Theme")
    Group {
        THEMES.forEachIndexed { i, (mode, label) ->
            if (i > 0) Divider()
            Row(
                Modifier.fillMaxWidth().clickable { vm.setThemeMode(mode) }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val c = swatches[mode].orEmpty()
                Box(
                    Modifier.size(36.dp).clip(RoundedCornerShape(10.dp))
                        .background(Brush.linearGradient(c.ifEmpty { listOf(Color.Gray, Color.Gray) }))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                )
                Spacer(Modifier.width(14.dp))
                Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                RadioButton(selected = st.themeMode == mode, onClick = { vm.setThemeMode(mode) })
            }
        }
    }
}

@Composable
private fun SmsPage(st: AppSettings, vm: SettingsViewModel, syncing: Boolean, onCheckNow: () -> Unit) {
    Group {
        SwitchRow(
            Icons.Filled.Sms, Tint.Blue, "Read new SMS when the app opens",
            "Updates bank, EPF and NPS balances, logs spends and income, ticks off bills",
            st.smsAutoSync, onChange = vm::setSmsAutoSync,
        )
    }
    NotificationAccessCard(st, vm)
    SmsCheckCard(vm)
    SectionCard {
        KeyValueRow(
            "Last checked",
            if (st.lastSmsSyncAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(st.lastSmsSyncAt)) else "Not yet",
        )
        if (st.lastSmsSyncSummary.isNotBlank()) {
            Text(st.lastSmsSyncSummary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        }
        Spacer(Modifier.size(10.dp))
        FilledTonalButton(onClick = onCheckNow, enabled = !syncing, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Sync, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (syncing) "Checking…" else if (vm.hasSmsPermission()) "Check SMS now" else "Allow SMS access")
        }
        if (vm.hasSmsPermission()) {
            var older by remember { mutableStateOf(false) }
            OutlinedButton(onClick = { older = true }, enabled = !syncing, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Read older SMS…") }
            Text(
                "The first sync reads the last 90 days, then only new messages. Use this for older ones; anything already saved or deleted by you is skipped.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
            if (older) {
                AlertDialog(
                    onDismissRequest = { older = false },
                    title = { Text("Read older SMS") },
                    text = {
                        Column {
                            listOf(6, 12, 24).forEach { m ->
                                TextButton(onClick = { older = false; vm.rescanSms(m) }, modifier = Modifier.fillMaxWidth()) { Text("Last $m months") }
                            }
                        }
                    },
                    confirmButton = {},
                    dismissButton = { TextButton(onClick = { older = false }) { Text("Cancel") } },
                )
            }
        }
    }
    Note("Your own accounts, metro and meal cards, and the balance check are in Settings › Accounts & cards.")
    Note("Only amounts, dates, payee names and the last 4 digits of account, UAN and PRAN numbers are saved. Message text is never stored.")
}

@Composable
private fun AccountsPage(st: AppSettings, vm: SettingsViewModel) {
    val rows by vm.accounts.collectAsStateWithLifecycle()
    val preview by vm.statement.collectAsStateWithLifecycle()
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::pickStatement)
    }
    SectionCard(title = "Bank statement") {
        Note("Download a statement from net banking as CSV, Excel (.xlsx) or the bank's .xls / text file, then import it here. " +
            "Rows the SMS already added aren't added twice: the statement's date, payee, reference and balance are used, and the SMS time is kept. " +
            "Payments that never sent an SMS are added, and the closing balance is set. " +
            "The file is read on this phone and not kept.")
        androidx.compose.material3.FilledTonalButton(
            onClick = { picker.launch(arrayOf("text/*", "application/vnd.ms-excel", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/octet-stream", "*/*")) },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) { Text("Import bank statement") }
    }
    preview?.let { StatementDialog(it, st.hideAmounts, vm) }
    if (rows.isEmpty()) {
        Note("No bank accounts yet. They're added from bank SMS, or add one in Wealth › +.")
    }
    rows.forEach { r -> AccountCard(st, r, vm) }
    OwnAccountsCard(st, vm)
    Note("Balance check compares the balances in your bank SMS with the transactions recorded in between. Banks may skip the SMS for small UPI payments (₹500 or less), so a gap is normal; it's an estimate, not a bank statement.")
}

@Composable
private fun AccountCard(st: AppSettings, r: AccountRow, vm: SettingsViewModel) {
    val a = r.asset
    val l4 = r.last4
    val hide = st.hideAmounts
    fun m(v: Double) = if (hide) "•••" else Money.inr(v)
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(a.institution.takeIf { it.isNotBlank() }, l4?.let { "••$it" }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(m(a.currentValue ?: 0.0), style = MaterialTheme.typography.titleSmall)
        }
        if (l4 != null) {
            val transit = l4 in st.transitCards
            CheckRow("My own account", "Money between your own accounts isn't income or spending", l4 in st.ownAccounts || transit, enabled = !transit) {
                vm.setOwn(l4, it, transit)
            }
            CheckRow("Metro / transit card", "Travel from it is Transport; loading it is a transfer", transit) { vm.setOwn(l4, l4 in st.ownAccounts, it) }
        }
        CheckRow("Meal or metro card balance", "Not counted in your emergency fund or investable assets", a.isRestricted) { vm.setRestricted(a, it) }
        val c = r.check
        if (c != null) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            val zone = java.time.ZoneId.systemDefault()
            Text("Balance check", style = MaterialTheme.typography.labelLarge)
            Text(
                "${Dates.dayMonth(com.wealthvault.app.domain.calc.Reconcile.date(c.from, zone))}: ${m(c.from.balance)} → " +
                    "${Dates.dayMonth(com.wealthvault.app.domain.calc.Reconcile.date(c.to, zone))}: ${m(c.to.balance)}",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "Change ${m(c.actualChange)} · recorded ${m(c.recordedNet)} from ${c.txnCount} transaction" + if (c.txnCount == 1) "" else "s",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (c.matches) {
                Text("✓ Matches", style = MaterialTheme.typography.bodyMedium, color = Brand.Gain, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
            } else {
                Text(
                    (if (c.unexplained < 0) "${m(-c.unexplained)} went out without an SMS we read" else "${m(c.unexplained)} came in without an SMS we read"),
                    style = MaterialTheme.typography.bodyMedium, color = Brand.Gold, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp),
                )
                TextButton(onClick = { vm.addAdjustment(c) }) { Text("Add it as one entry") }
            }
        } else if (l4 != null) {
            Text(
                "Balance check starts after two balance SMS for this account.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Paste one SMS and see what the app reads from it and which bill or account it would change. Nothing is saved. */
@Composable
private fun SmsCheckCard(vm: SettingsViewModel) {
    var open by remember { mutableStateOf(false) }
    var body by remember { mutableStateOf("") }
    var sender by remember { mutableStateOf("") }
    val result by vm.smsCheck.collectAsStateWithLifecycle()
    SectionCard(title = "Check an SMS") {
        Note("Paste a message to see what the app reads from it and which bill or account it would update. Nothing is saved.")
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Check an SMS…") }
    }
    if (open) AlertDialog(
        onDismissRequest = { open = false; vm.clearSmsCheck() },
        title = { Text("Check an SMS") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(body, { body = it; vm.clearSmsCheck() }, label = { Text("SMS text") }, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(sender, { sender = it }, label = { Text("Sender (optional, e.g. AX-AIRTEL)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                result?.forEach { line -> Text("• $line", style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = { TextButton(onClick = { vm.checkSms(body, sender) }, enabled = body.isNotBlank()) { Text("Check") } },
        dismissButton = { TextButton(onClick = { open = false; vm.clearSmsCheck() }) { Text("Close") } },
    )
}

/** Opt-in: payments from Google Pay, PhonePe, Paytm, BHIM, CRED and bank apps' notifications. */
@Composable
private fun NotificationAccessCard(st: AppSettings, vm: SettingsViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tick by remember { mutableStateOf(0) }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) { tick++ }
    val access = remember(tick) { vm.hasNotificationAccess() }
    fun openAccess() = context.startActivity(
        android.content.Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
    )
    SectionCard(title = "Bank & UPI app notifications") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Read payment notifications", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    "Google Pay, PhonePe, Paytm, BHIM, CRED and bank apps. Catches payments your bank sends no SMS for.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = st.readNotifications, onCheckedChange = { on ->
                vm.setReadNotifications(on)
                if (on && !access) openAccess()
            })
        }
        if (st.readNotifications && !access) {
            Text("Android hasn't given WealthVault notification access yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
            TextButton(onClick = ::openAccess) { Text("Allow notification access") }
        }
        if (!st.readNotifications && access) {
            TextButton(onClick = ::openAccess) { Text("Remove notification access in Android settings") }
        }
        Note(
            "Read on this phone only. Only the amount, direction, payee and account's last digits are kept, never the text. " +
                "Chats, SMS apps and Truecaller are never read. When the bank's SMS for the same payment arrives, the SMS entry replaces it.",
        )
    }
}

@Composable
private fun FamilyPage(st: AppSettings, vm: SettingsViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val reviews by vm.familyReviews.collectAsStateWithLifecycle()
    val draft by vm.shareDraft.collectAsStateWithLifecycle()
    val out by vm.shareOut.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var pasting by remember { mutableStateOf(false) }
    var codeText by remember(st.familyCode) { mutableStateOf(st.familyCode) }
    var reviewing by remember { mutableStateOf<com.wealthvault.app.data.family.ShareReview?>(null) }
    LaunchedEffect(st.familyPending.size) { vm.loadFamilyReviews() }
    LaunchedEffect(out) {
        out?.let { (number, text) -> com.wealthvault.app.ui.family.openSms(context, number, text); vm.shareSent() }
    }

    Note(
        "Share your upcoming bills with your wife (and she with you). Both phones need WealthVault with the same group code and " +
            "each other's number here. You send by SMS; her app reads only messages from your number that carry your group's check, " +
            "and nothing is added until she reviews it.",
    )
    SectionCard(title = "Group code") {
        OutlinedTextField(
            codeText, { codeText = it.uppercase().filter(Char::isLetterOrDigit).take(12) }, label = { Text("Same code on both phones") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.padding(top = 6.dp)) {
            FilledTonalButton(onClick = { vm.setFamilyCode(codeText) }, enabled = codeText.length >= 6 && codeText != st.familyCode) { Text("Save code") }
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = vm::newFamilyCode) { Text(if (st.familyCode.isBlank()) "Create a code" else "New code") }
        }
        Note("Create it on one phone, then type it on the other. Keep it between you two: it's what proves a message came from your group.")
    }
    SectionCard(title = "Members") {
        if (st.familyMembers.isEmpty()) Note("No one yet. Add your wife with her mobile number.")
        st.familyMembers.forEach { m ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(m.label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text("Mobile ••${m.last4}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { vm.startShare(m.label) }, enabled = st.familyCode.isNotBlank()) { Text("Send my bills") }
                IconButton(onClick = { vm.removeFamilyMember(m.label) }) { Icon(Icons.Filled.Delete, "Remove ${m.label}") }
            }
        }
        OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text("Add member") }
        Note("Only a one-way check of the number (to recognise her messages) and, encrypted on this phone, the number itself (to send to her) are kept.")
    }
    SectionCard(title = "Received") {
        if (reviews.isEmpty()) Note("Nothing waiting. Shared bills arrive by SMS and show here and on Home.")
        reviews.forEach { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${r.pending.member}: ${r.rows.size} bill(s)", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { reviewing = r }) { Text("Review") }
            }
        }
        OutlinedButton(onClick = { pasting = true }, enabled = st.familyCode.isNotBlank() && st.familyMembers.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
            Text("Paste a shared message")
        }
        Note("For bills sent through WhatsApp or another app instead of SMS.")
    }

    if (adding) AddMemberDialog(onAdd = { l, n -> vm.addFamilyMember(l, n); adding = false }, onClose = { adding = false })
    if (pasting) PasteShareDialog(st.familyMembers.map { it.label }, onPaste = { t, m -> vm.pasteShare(t, m); pasting = false }, onClose = { pasting = false })
    draft?.let { (member, bills) ->
        com.wealthvault.app.ui.family.ChooseBillsDialog(member, bills, st.hideAmounts, onSend = vm::sendShare, onClose = vm::cancelShare)
    }
    reviewing?.let { r ->
        com.wealthvault.app.ui.family.FamilyReviewDialog(
            r, st.hideAmounts,
            onAccept = { rr, chosen -> vm.acceptShare(rr, chosen); reviewing = null },
            onIgnore = { rr -> vm.ignoreShare(rr); reviewing = null },
            onClose = { reviewing = null },
        )
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun AddMemberDialog(onAdd: (String, String) -> Unit, onClose: () -> Unit) {
    var label by remember { mutableStateOf("Wife") }
    var number by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Add member") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // wraps onto a second line instead of squeezing the last chips
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Wife", "Husband", "Son", "Daughter", "Mother", "Father").forEach { l ->
                        FilterChip(selected = label == l, onClick = { label = l }, label = { Text(l, maxLines = 1, softWrap = false) })
                    }
                }
                OutlinedTextField(label, { label = it.take(20) }, label = { Text("Shown as") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    number, { number = it.filter { c -> c.isDigit() || c == '+' || c == ' ' }.take(16) }, label = { Text("Mobile number") },
                    singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = { TextButton(onClick = { onAdd(label, number) }, enabled = label.isNotBlank() && number.count(Char::isDigit) >= 10) { Text("Add") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun PasteShareDialog(members: List<String>, onPaste: (String, String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    var member by remember { mutableStateOf(members.firstOrNull().orEmpty()) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Paste a shared message") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("From", style = MaterialTheme.typography.labelMedium)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    members.forEach { m -> FilterChip(selected = member == m, onClick = { member = m }, label = { Text(m, maxLines = 1, softWrap = false) }) }
                }
                OutlinedTextField(text, { text = it }, label = { Text("Message starting “WealthVault bills from…”") }, minLines = 4, maxLines = 10, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { onPaste(text, member) }, enabled = text.isNotBlank() && member.isNotBlank()) { Text("Check") } },
        dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
    )
}

@Composable
private fun StatementDialog(p: StatementPreview, hide: Boolean, vm: SettingsViewModel) {
    fun m(v: Double) = if (hide) "•••" else Money.inr(v)
    val s = p.statement
    var open by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = vm::cancelStatement,
        title = { Text("Import statement") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${s.rows.size} rows · ${s.from?.let(Dates::dayMonth)} – ${s.to?.let(Dates::dayMonth)}" + (s.accountLast4?.let { " · account ••$it" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text("Into account", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Box {
                    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(p.account?.name ?: "Choose account", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                        p.accounts.forEach { a ->
                            DropdownMenuItem(text = { Text(a.name) }, onClick = { open = false; vm.chooseStatementAccount(a) })
                        }
                    }
                }
                p.plan?.let { pl ->
                    Text("${pl.newTxns.size} new transaction(s) to add", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    if (pl.alreadyThere > 0) {
                        Text(
                            "${pl.alreadyThere} already in the app (from SMS or an earlier import): not added again" +
                                if (pl.enriched.isNotEmpty()) "; ${pl.enriched.size} get the statement's reference, mode and balance" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    val out = pl.newTxns.filter { it.direction == com.wealthvault.app.domain.model.TxnDirection.OUT }.sumOf { it.amount }
                    val inn = pl.newTxns.filter { it.direction == com.wealthvault.app.domain.model.TxnDirection.IN }.sumOf { it.amount }
                    if (pl.newTxns.isNotEmpty()) Text("Out ${m(out)} · In ${m(inn)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val closing = s.closing
                    Text(
                        when {
                            closing == null -> "The file has no balance column: the balance stays as it is."
                            pl.balanceUpdate != null -> "Balance will be set to ${m(closing.second)} (as of ${Dates.dayMonth(closing.first)})."
                            else -> "Balance stays as it is: the app has a newer one than ${Dates.dayMonth(closing.first)}."
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    if (s.accountLast4 != null && p.account?.extra(com.wealthvault.app.domain.model.X.ACCOUNT_LAST4)?.let { !com.wealthvault.app.domain.calc.OwnAccounts.same(it, s.accountLast4) } == true) {
                        Text("This statement is for ••${s.accountLast4}, not this account. Check before importing.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    StatementRows(pl, hide)
                }
            }
        },
        confirmButton = { TextButton(onClick = vm::confirmStatement, enabled = p.account != null) { Text("Import") } },
        dismissButton = { TextButton(onClick = vm::cancelStatement) { Text("Cancel") } },
    )
}

/** The statement, row by row: what's new, and what's already here (with the entry it matched). */
@Composable
private fun StatementRows(pl: com.wealthvault.app.domain.statement.StatementPlan, hide: Boolean) {
    var show by remember { mutableStateOf(0) } // 0 new, 1 already here
    fun amt(out: Boolean, v: Double) = if (hide) "•••" else (if (out) "−" else "+") + Money.inr(v)
    val outDir = com.wealthvault.app.domain.model.TxnDirection.OUT
    androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.material3.FilterChip(selected = show == 0, onClick = { show = 0 }, label = { Text("New ${pl.newTxns.size}", maxLines = 1, softWrap = false) })
        androidx.compose.material3.FilterChip(selected = show == 1, onClick = { show = 1 }, label = { Text("Already here ${pl.matched.size}", maxLines = 1, softWrap = false) })
    }
    if (show == 0) {
        if (pl.newTxns.isEmpty()) Text("Nothing new: every row is already in the app.", style = MaterialTheme.typography.bodySmall)
        pl.newTxns.take(80).forEach { t ->
            StatementLine(
                Dates.dayMonth(t.date), t.merchant.ifBlank { t.cat.label },
                listOfNotNull(t.cat.label, t.info[com.wealthvault.app.domain.model.TxnDetails.MODE], t.info[com.wealthvault.app.domain.model.TxnDetails.REF]?.let { "Ref $it" }).joinToString(" · "),
                amt(t.direction == outDir, t.amount), t.direction == outDir,
            )
        }
        if (pl.newTxns.size > 80) Text("…and ${pl.newTxns.size - 80} more", style = MaterialTheme.typography.bodySmall)
    } else {
        if (pl.matched.isEmpty()) Text("None of these rows were in the app yet.", style = MaterialTheme.typography.bodySmall)
        pl.matched.take(80).forEach { mt ->
            val t = mt.txn
            StatementLine(
                Dates.dayMonth(mt.row.date), StatementImport.payee(mt.row.narration),
                (if (mt.byReference) "Same reference as " else "Matches ") +
                    "${t.merchant.ifBlank { t.cat.label }} on ${Dates.dayMonth(t.date)} (" + sourceLabel(t.source) + ")",
                amt(mt.row.direction == outDir, mt.row.amount), mt.row.direction == outDir,
            )
        }
        if (pl.matched.size > 80) Text("…and ${pl.matched.size - 80} more", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun StatementLine(date: String, title: String, sub: String, amount: String, out: Boolean) {
    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(date, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(44.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(amount, style = MaterialTheme.typography.bodySmall, color = if (out) MaterialTheme.colorScheme.onSurface else Brand.Gain, maxLines = 1)
    }
}

/** "SMS", "bank statement", "app notification", "added by hand". */
internal fun sourceLabel(source: String): String = when (source) {
    com.wealthvault.app.domain.model.Transaction.SOURCE_SMS -> "SMS"
    StatementImport.SOURCE_STATEMENT -> "bank statement"
    com.wealthvault.app.domain.sms.NotificationTwins.SOURCE -> "app notification"
    com.wealthvault.app.domain.model.Transaction.SOURCE_MANUAL -> "added by hand"
    else -> source.lowercase()
}

@Composable
private fun CheckRow(title: String, subtitle: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable(enabled = enabled) { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        androidx.compose.material3.Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun OwnAccountsCard(st: AppSettings, vm: SettingsViewModel) {
    val ownOnly = st.ownAccounts - st.transitCards
    var own by remember(st.ownAccounts) { mutableStateOf(ownOnly.sorted().joinToString(", ")) }
    var transit by remember(st.transitCards) { mutableStateOf(st.transitCards.sorted().joinToString(", ")) }
    SectionCard(title = "Other accounts of yours") {
        Note("Accounts the app doesn't track (no balance SMS), by last 4 digits. Money moved between your own accounts is a transfer: neither income nor spending.")
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            own, { own = it.filter { c -> c.isDigit() || c == ',' || c == ' ' } },
            label = { Text("Accounts (last 4 digits)") }, placeholder = { Text("e.g. 1234, 5678") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        OutlinedTextField(
            transit, { transit = it.filter { c -> c.isDigit() || c == ',' || c == ' ' } },
            label = { Text("Metro / transit cards (last 4 digits)") }, placeholder = { Text("e.g. 9012") },
            supportingText = { Text("Travel paid from the card is Transport; money loaded onto it is a transfer") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(8.dp))
        FilledTonalButton(onClick = { vm.setOwnAccounts(own, transit) }, modifier = Modifier.fillMaxWidth()) { Text("Save and correct past transactions") }
    }
}

/** Gold import duty, used when NSE's gold receipt price isn't available (moved here from the old Market data page). */
@Composable
private fun GoldDutyCard(st: AppSettings, vm: SettingsViewModel) {
    var duty by remember(st.goldImportDutyPct) { mutableStateOf(FormCodec.plain(st.goldImportDutyPct)) }
    SectionCard(title = "Gold 24K (India, excl. GST)") {
        Note(
            "Uses NSE's 1 g gold receipt (EGR 999) when available. Otherwise: international spot × (1 + import duty). " +
                "India's duty is 15% since 13 May 2026 (10% basic + 5% AIDC). 3% GST is added only when you buy.",
        )
        Spacer(Modifier.size(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                duty, { v -> duty = v.filter { it.isDigit() || it == '.' }.take(5) }, label = { Text("Import duty") }, suffix = { Text("%") },
                singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(10.dp))
            FilledTonalButton(onClick = { vm.setGoldImportDuty(FormCodec.num(duty)) }) { Text("Save") }
        }
    }
}

@Composable
private fun CategoriesPage(st: AppSettings, vm: SettingsViewModel) {
    var name by remember { mutableStateOf("") }
    var income by remember { mutableStateOf(false) }
    SectionCard(title = "Add your own") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(false to "Spend", true to "Income").forEach { (inc, label) ->
                androidx.compose.material3.FilterChip(selected = income == inc, onClick = { income = inc }, label = { Text(label) })
            }
        }
        Spacer(Modifier.size(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                name, { name = it.take(com.wealthvault.app.domain.model.Cat.MAX_NAME) }, singleLine = true, label = { Text("Category name") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words), modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            FilledTonalButton(onClick = { vm.addCustomCategory(name, income); name = "" }, enabled = name.isNotBlank()) { Text("Add") }
        }
        Note("You can also add one straight from the category list when you edit a transaction.")
    }
    listOf(false to "Your spend categories", true to "Your income categories").forEach { (inc, title) ->
        val mine = st.customCategories.filter { it.isIncome == inc }
        if (mine.isNotEmpty()) {
            GroupLabel(title)
            Group {
                mine.forEachIndexed { i, c ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconTile(Icons.AutoMirrored.Filled.Label, if (inc) Tint.Green else Tint.Violet)
                        Spacer(Modifier.width(14.dp))
                        Text(c.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.removeCustomCategory(c) }) { Icon(Icons.Filled.DeleteForever, "Remove ${c.label}", tint = MaterialTheme.colorScheme.error) }
                    }
                }
            }
        }
    }
    GroupLabel("Built-in spend")
    Note(com.wealthvault.app.domain.model.TxnCategory.spendChoices.joinToString(" · ") { it.label })
    GroupLabel("Built-in income")
    Note(com.wealthvault.app.domain.model.TxnCategory.incomeChoices.joinToString(" · ") { it.label })
}

@Composable
private fun RatesPage(s: AppSettings, vm: SettingsViewModel) {
    GoldDutyCard(s, vm)
    var usd by remember(s.usdInr) { mutableStateOf(FormCodec.plain(s.usdInr)) }
    var gold by remember(s.gold24kPerGram) { mutableStateOf(FormCodec.plain(Math.round(s.gold24kPerGram).toDouble())) }
    var expense by remember(s.monthlyExpense) { mutableStateOf(if (s.monthlyExpense > 0) FormCodec.plain(s.monthlyExpense) else "") }
    SectionCard(title = "Valuation rates") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Update automatically", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("USD → INR (ECB reference rate) and gold 24K (NSE) from the internet, every few hours when the app opens",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = s.autoRates, onCheckedChange = vm::setAutoRates)
        }
        if (s.ratesSource.isNotBlank()) Text(s.ratesSource, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
        OutlinedButton(onClick = vm::updateRatesNow, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp)) { Text("Update now") }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                usd, { v -> usd = v.filter { it.isDigit() || it == '.' } }, label = { Text("USD → INR") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                gold, { v -> gold = v.filter { it.isDigit() || it == '.' } }, label = { Text("Gold 24K per gram (excl. GST)") }, prefix = { Text("₹ ") },
                supportingText = { Text("Kept in step with the live Indian rate on Home") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth(),
            )
            FilledTonalButton(onClick = { vm.saveRates(FormCodec.num(usd), FormCodec.num(gold)) }, modifier = Modifier.fillMaxWidth()) {
                Text(if (s.autoRates) "Use my own rates (turns automatic off)" else "Save my rates")
            }
            if (s.ratesUpdatedAt > 0) {
                Text("Last updated ${DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.ratesUpdatedAt))}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    SectionCard(title = "Monthly budget") {
        OutlinedTextField(
            expense, { v -> expense = v.filter { it.isDigit() } }, label = { Text("Monthly household expenses") }, prefix = { Text("₹ ") },
            supportingText = { Text("For the emergency-fund metric. Blank = your average monthly spend from SMS") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.size(6.dp))
        FilledTonalButton(onClick = { vm.saveExpense(FormCodec.num(expense)) }, modifier = Modifier.fillMaxWidth()) {
            Text("Save" + (FormCodec.num(expense)?.let { " (${Money.compact(it)}/mo)" } ?: ""))
        }
    }
}

@Composable
private fun BackupPage(st: AppSettings, busy: Boolean, onExport: () -> Unit, onImport: () -> Unit) {
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Filled.Backup, Tint.Indigo)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Last exported", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (st.lastBackupAt > 0) DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(st.lastBackupAt)) else "Never",
                    style = MaterialTheme.typography.titleMedium,
                    color = if (st.lastBackupAt == 0L) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
        }
        Spacer(Modifier.size(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = onExport, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.FileUpload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Export")
            }
            OutlinedButton(onClick = onImport, enabled = !busy, modifier = Modifier.weight(1f)) {
                Icon(Icons.Filled.FileDownload, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Import")
            }
        }
    }
    Note(
        "Your data lives only on this phone. Export a password-encrypted backup regularly and keep a copy off the phone " +
            "(e.g. email it to yourself or save it to a pen drive). Without it, a lost or reset phone means lost data.",
    )
}

@Composable
private fun AboutPage() {
    SectionCard {
        Text("WealthVault", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("Created by Karunakaran Radhakrishnan", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.size(10.dp))
        KeyValueRow("Version", BuildConfig.VERSION_NAME)
        KeyValueRow("Storage", "On this phone only")
        KeyValueRow("Orders", "None: the app never places orders")
    }
    Note(
        "WealthVault is a tracking tool, not investment, tax or legal advice. Projections use the assumptions you enter; " +
            "verify balances with EPFO, NSDL/CRA, your AMC and lenders.",
    )
}

private fun reminderDaysText(days: Set<Int>): String =
    if (days.isEmpty()) "no days chosen"
    else days.sortedDescending().joinToString(" & ") { when (it) { 0 -> "on the day"; 1 -> "1 day before"; else -> "$it days before" } }

@Composable
private fun RemindersPage(st: AppSettings, vm: SettingsViewModel) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(vm.canNotify()) }
    val ask = rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { ok ->
        allowed = vm.canNotify()
        if (ok) vm.checkRemindersNow()
    }
    Group {
        SwitchRow(
            Icons.Filled.Notifications, Tint.Amber, "Remind me before payments",
            "Bills, EMIs, recharges, premiums and SIPs, in the notification bar each morning",
            st.remindersOn, onChange = vm::setRemindersOn,
        )
    }
    if (st.remindersOn) {
        GroupLabel("When")
        Group {
            listOf(2 to "2 days before", 1 to "1 day before", 0 to "On the due day").forEachIndexed { i, (d, label) ->
                if (i > 0) Divider()
                SwitchRow(null, Tint.Amber, label, if (d == 0) "Morning of the due date" else "Around 9 am", d in st.remindDays) { vm.toggleRemindDay(d) }
            }
        }
    }
    if (!allowed) {
        SectionCard {
            Text("Notifications are off for WealthVault, so reminders can't show.", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(8.dp))
            Button(onClick = {
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else context.startActivity(
                    android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName),
                )
            }, modifier = Modifier.fillMaxWidth()) { Text("Allow notifications") }
            Text(
                "If nothing happens: phone Settings → Apps → WealthVault → Notifications.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
    OutlinedButton(onClick = { allowed = vm.canNotify(); vm.checkRemindersNow() }, modifier = Modifier.fillMaxWidth()) { Text("Check now") }
    Note("Each payment is reminded once per chosen day. On the lock screen the notification hides names and amounts. Mark it paid in Money › Bills (or let the bank SMS tick it off) and it drops out of the list.")
}

// ====================================================================== app updates from GitHub

/** The row on the main list: says when a newer build is waiting. */
@Composable
private fun UpdatesRow(onClick: () -> Unit) {
    val vm = hiltViewModel<UpdateViewModel>()
    val u by vm.ui.collectAsStateWithLifecycle()
    NavRow(
        Icons.Filled.SystemUpdate, Tint.Teal, "App updates",
        when {
            !u.status.configured -> "Update from GitHub: not set up"
            u.noRelease -> "Version ${BuildConfig.VERSION_NAME} · nothing published on GitHub yet"
            u.available -> "Version ${u.latest?.versionName} is ready to install"
            u.latest != null -> "You have the newest version"
            else -> "Update from GitHub"
        },
        subtitleColor = if (u.available) Tint.Green else null,
        onClick = onClick,
    )
}

/** Finds the newest build on GitHub and hands it to Android's installer. */
@Composable
private fun UpdatesPage() {
    val vm = hiltViewModel<UpdateViewModel>()
    val u: UpdateUi by vm.ui.collectAsStateWithLifecycle()
    val s = u.status
    var token by remember { mutableStateOf("") }
    var show by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(Icons.Filled.SystemUpdate, Tint.Teal)
            Spacer(Modifier.width(12.dp))
            Text("Update from GitHub", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            when {
                u.busy && u.progress == null -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                !s.configured -> Pill("Not set up", MaterialTheme.colorScheme.onSurfaceVariant)
                u.available -> Pill("Update ready", Tint.Green)
                u.latest != null -> Pill("Up to date", MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!s.configured) {
            KeyValueRow("On this phone", BuildConfig.VERSION_NAME)
            Text(
                "Each new build is published privately on GitHub. With a read-only GitHub token the app finds it, downloads it and opens Android's installer for you. Your data stays.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "Make the token on github.com: Settings › Developer settings › Fine-grained tokens › Generate new token. " +
                    "Resource owner bspblueprint, Only select repositories › wealthvalut, Permissions › Contents › Read-only. Copy it and paste it here. " +
                    "A token you already made for another app works too once wealthvalut is added to its repositories.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp),
            )
            OutlinedTextField(
                value = token, onValueChange = { token = it.trim() }, singleLine = true, label = { Text("GitHub token") },
                visualTransformation = if (show) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { show = !show }) {
                        Icon(if (show) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, if (show) "Hide" else "Show")
                    }
                },
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Button(onClick = { vm.saveToken(token); token = "" }, enabled = token.isNotBlank(), modifier = Modifier.padding(top = 8.dp)) { Text("Save and check") }
            u.note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp)) }
        } else {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                LabeledValue("On this phone", BuildConfig.VERSION_NAME, Modifier.weight(1f))
                LabeledValue(
                    "Newest on GitHub",
                    u.latest?.versionName ?: when { u.busy -> "Checking…"; u.noRelease -> "None yet"; else -> "–" },
                    Modifier.weight(1f), alignEnd = true,
                )
            }
            u.latest?.notes?.takeIf { u.available && it.isNotBlank() }?.let {
                Text(it.take(400), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
            }
            u.progress?.let { p -> LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) }
            u.note?.let {
                Text(
                    it, style = MaterialTheme.typography.bodySmall,
                    color = if (u.keyMismatch) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    u.file != null && !u.keyMismatch && u.available -> Button(onClick = vm::install, enabled = !u.busy) { Text("Install") }
                    u.available && !u.keyMismatch -> Button(onClick = { vm.downloadAndInstall() }, enabled = !u.busy) { Text("Download and install") }
                    else -> {}
                }
                OutlinedButton(onClick = { vm.checkNow() }, enabled = !u.busy) { Text("Check now") }
            }
        }
    }
    if (s.configured) {
        Group {
            SwitchRow(null, Tint.Teal, "Check when the app opens", "Shows a dot on the Settings tab when a newer build is on GitHub", s.autoCheck) { vm.setAutoCheck(it) }
            Divider()
            NavRow(Icons.Filled.Key, Tint.Slate, "Remove token", "Token ${s.maskedToken}", chevron = false) { confirmRemove = true }
        }
    }
    Note(
        "The token is kept encrypted on this phone and sent only to GitHub. It can read this app's builds and code, nothing else, and can't change anything. " +
            "Android asks you to confirm every install, and an update goes over the app you have only when it's signed with the same key, so your data stays.",
    )

    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Remove the GitHub token?") },
        text = { Text("The app stops checking GitHub for updates. You can paste a token again any time.") },
        confirmButton = { TextButton(onClick = { confirmRemove = false; vm.removeToken() }) { Text("Remove") } },
        dismissButton = { TextButton(onClick = { confirmRemove = false }) { Text("Cancel") } },
    )
}
