package com.wealthvault.app.data.notify

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** Android hands this every new notification once you allow notification access; only payments are used. */
@AndroidEntryPoint
class PaymentNotificationService : NotificationListenerService() {
    @Inject lateinit var reader: NotificationReader
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification ?: return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        val ex = n.extras ?: return
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString() ?: return
        val pkg = sbn.packageName
        val at = sbn.postTime
        scope.launch { runCatching { reader.handle(pkg, title, text, at) } }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
