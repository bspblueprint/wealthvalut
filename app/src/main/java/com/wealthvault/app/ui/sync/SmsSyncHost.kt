package com.wealthvault.app.ui.sync

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewModelScope
import com.wealthvault.app.data.sms.SmsAutoSync
import com.wealthvault.app.data.sms.SmsSyncReport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SmsSyncViewModel @Inject constructor(private val sync: SmsAutoSync) : ViewModel() {
    val reports: SharedFlow<SmsSyncReport> = sync.reports
    fun onResume() = viewModelScope.launch { runCatching { sync.run() } }
}

/** Runs SMS auto-sync every time the (unlocked) app comes to the foreground. */
@Composable
fun SmsSyncHost(vm: SmsSyncViewModel = hiltViewModel()) {
    val context = LocalContext.current
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.onResume() }
    LaunchedEffect(Unit) {
        vm.reports.collect { r -> Toast.makeText(context, r.summary + " · details on Home", Toast.LENGTH_LONG).show() }
    }
}
