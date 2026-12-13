package com.wealthvault.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.update.UpdateStatus
import com.wealthvault.app.data.update.UpdateUi
import com.wealthvault.app.data.update.Updater
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject

/** Settings › App updates: finds the newest build on GitHub and hands it to Android's installer. */
@HiltViewModel
class UpdateViewModel @Inject constructor(private val updater: Updater) : ViewModel() {
    val ui: StateFlow<UpdateUi> get() = updater.ui
    private val state = updater.ui

    init {
        viewModelScope.launch { reload() }
    }

    private suspend fun reload() {
        val us = withContext(Dispatchers.IO) { runCatching { updater.status() }.getOrDefault(UpdateStatus()) }
        state.update { it.copy(status = us, installedVersion = updater.installedVersion()) }
    }

    /** When the app opens: a quiet check, only if a token is saved and the switch is on. */
    fun checkOnOpen() = viewModelScope.launch {
        reload()
        val s = state.value
        if (s.status.configured && s.status.autoCheck && !s.busy && s.latest == null) check()
    }

    fun saveToken(token: String) = viewModelScope.launch {
        if (token.isBlank()) { state.update { it.copy(note = "Paste the GitHub token first") }; return@launch }
        withContext(Dispatchers.IO) { updater.saveToken(token) }
        reload()
        check()
    }

    fun removeToken() = viewModelScope.launch {
        withContext(Dispatchers.IO) { updater.clearToken() }
        state.update { it.copy(latest = null, note = null, file = null) }
        reload()
    }

    fun setAutoCheck(on: Boolean) = viewModelScope.launch {
        withContext(Dispatchers.IO) { updater.setAutoCheck(on) }
        reload()
    }

    fun checkNow() = viewModelScope.launch { check() }

    /** Asks GitHub for the newest build. */
    private suspend fun check() {
        state.update { it.copy(busy = true, note = null) }
        val r = runCatching { updater.latest() }
        reload()
        r.onSuccess { info ->
            val have = state.value.installedVersion
            state.update {
                it.copy(
                    busy = false, latest = info, noRelease = false,
                    note = if (info.versionCode > have) "Version ${info.versionName} is ready to download." else "You have the newest version.",
                )
            }
        }.onFailure { e ->
            state.update { it.copy(busy = false, latest = null, noRelease = e is com.wealthvault.app.data.update.NoReleaseYet, note = e.message ?: "Couldn't reach GitHub") }
        }
    }

    /** Downloads the newest build, checks its signing key, then opens Android's installer. */
    fun downloadAndInstall() = viewModelScope.launch {
        val info = state.value.latest ?: return@launch
        state.update { it.copy(busy = true, progress = 0f, note = "Downloading ${info.versionName}…", keyMismatch = false) }
        val r = runCatching { updater.download(info) { p -> state.update { it.copy(progress = p) } } }
        r.onSuccess { f ->
            val same = withContext(Dispatchers.IO) { updater.sameKey(f) }
            state.update { it.copy(busy = false, progress = null, file = f.path, keyMismatch = same == false) }
            if (same == false) {
                state.update {
                    it.copy(note = "This build is signed with a different key, so Android will refuse to put it over the app you have. Nothing was changed.")
                }
            } else install()
        }.onFailure { e -> state.update { it.copy(busy = false, progress = null, note = e.message ?: "The download stopped") } }
    }

    /** Opens Android's installer for the downloaded file (first asking Android to allow this app to install updates). */
    fun install() {
        val path = state.value.file ?: return
        runCatching {
            if (!updater.canInstall()) {
                state.update { it.copy(note = "Allow \"Install unknown apps\" for WealthVault, come back, and tap Install.") }
                updater.startActivity(updater.allowInstallsIntent())
            } else {
                state.update { it.copy(note = "Android will ask you to confirm the update. Your data stays.") }
                updater.startActivity(updater.installIntent(File(path)))
            }
        }.onFailure { e -> state.update { it.copy(note = "Couldn't open the installer: ${e.message}") } }
    }
}
