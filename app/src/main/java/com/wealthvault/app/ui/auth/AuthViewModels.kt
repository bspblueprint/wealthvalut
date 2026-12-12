package com.wealthvault.app.ui.auth

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.backup.LocalBackupManager
import com.wealthvault.app.core.crypto.NotABackupException
import com.wealthvault.app.core.crypto.WrongPasswordException
import com.wealthvault.app.data.prefs.SettingsStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface Session {
    data object Loading : Session
    data object Onboarding : Session
    data class Locked(val name: String?) : Session
    data object Ready : Session
}

/** Top-level gate: first run → onboarding; app lock on → fingerprint/PIN; otherwise the app. */
@HiltViewModel
class SessionViewModel @Inject constructor(settings: SettingsStore) : ViewModel() {

    /** null until the first settings read; true when no lock is needed or the user authenticated. */
    private val unlocked = MutableStateFlow<Boolean?>(null)
    private var backgroundAt = 0L

    init {
        // A lock switched on mid-session (or during onboarding) applies from the next launch/resume.
        viewModelScope.launch { unlocked.value = !settings.settings.first().biometricLock }
    }

    val session: StateFlow<Session> = combine(settings.settings, unlocked) { s, isUnlocked ->
        when {
            isUnlocked == null -> Session.Loading
            !s.onboardingComplete -> Session.Onboarding
            s.biometricLock && isUnlocked == false -> Session.Locked(s.userName)
            else -> Session.Ready
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, Session.Loading)

    val hideAmounts: StateFlow<Boolean> = settings.settings.map { it.hideAmounts }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** SYSTEM, LIGHT, DARK or BLACK. */
    val themeMode: StateFlow<String> = settings.settings.map { it.themeMode }
        .stateIn(viewModelScope, SharingStarted.Eagerly, "SYSTEM")

    /** Text shared into the app (e.g. an EPFO SMS); handled once the app is unlocked. */
    val sharedText = MutableStateFlow<String?>(null)
    fun onShared(text: String?) { if (!text.isNullOrBlank()) sharedText.value = text }
    fun sharedConsumed() { sharedText.value = null }

    fun unlock() { unlocked.value = true }

    fun onBackground() { backgroundAt = System.currentTimeMillis() }

    /** Re-lock if the app spent more than [RELOCK_MS] in the background. */
    fun onForeground() {
        if (backgroundAt > 0 && System.currentTimeMillis() - backgroundAt > RELOCK_MS && unlocked.value != null) unlocked.value = false
        backgroundAt = 0
    }

    private companion object { const val RELOCK_MS = 60_000L }
}

enum class OnboardingStep { WELCOME, SECURE }

data class OnboardingUi(
    val step: OnboardingStep = OnboardingStep.WELCOME,
    val name: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    val info: String? = null,
    /** File chosen for restore, waiting for its password. */
    val pendingRestore: Uri? = null,
)

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settings: SettingsStore,
    private val backup: LocalBackupManager,
) : ViewModel() {

    private val _ui = MutableStateFlow(OnboardingUi())
    val ui: StateFlow<OnboardingUi> = _ui.asStateFlow()

    init {
        // Activity-scoped: start over after "Erase all data".
        settings.settings.map { it.onboardingComplete }.distinctUntilChanged().onEach { done ->
            if (!done) _ui.value = OnboardingUi()
        }.launchIn(viewModelScope)
    }

    fun setName(v: String) = _ui.update { it.copy(name = v.take(40), error = null) }

    fun continueToSecurity() = viewModelScope.launch {
        settings.setUserName(_ui.value.name)
        _ui.update { it.copy(step = OnboardingStep.SECURE, error = null) }
    }

    fun restoreChosen(uri: Uri) = _ui.update { it.copy(pendingRestore = uri, error = null) }
    fun cancelRestore() = _ui.update { it.copy(pendingRestore = null) }

    fun restore(password: String) = viewModelScope.launch {
        val uri = _ui.value.pendingRestore ?: return@launch
        _ui.update { it.copy(busy = true, error = null) }
        backup.import(uri, password.toCharArray())
            .onSuccess { p ->
                _ui.update {
                    it.copy(
                        busy = false, pendingRestore = null, step = OnboardingStep.SECURE,
                        name = p.userName.orEmpty(),
                        info = "Restored ${p.assets.size} assets, ${p.liabilities.size} liabilities, ${p.goals.size} goals and ${p.insurance.size} policies.",
                    )
                }
            }
            .onFailure { e ->
                val msg = when (e) {
                    is WrongPasswordException -> "Wrong password, or the file is damaged."
                    is NotABackupException -> "That file isn't a WealthVault backup (.wvb)."
                    else -> "Restore failed: ${e.message}"
                }
                _ui.update { it.copy(busy = false, error = msg) }
            }
    }

    /** Called after the user successfully authenticated with fingerprint/PIN. */
    fun lockEnabled() = viewModelScope.launch {
        settings.setBiometricLock(true)
        settings.setOnboardingComplete(true)
    }

    fun skipLock() = viewModelScope.launch {
        settings.setBiometricLock(false)
        settings.setOnboardingComplete(true)
    }

    fun showError(msg: String) = _ui.update { it.copy(error = msg) }
}
