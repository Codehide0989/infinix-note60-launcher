package com.linuxkernel44.openliquidlauncher.service

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Counts active notifications per package so the launcher can draw badges. */
class BadgeListenerService : NotificationListenerService() {

    override fun onListenerConnected() = publish()
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val isUpdate = _items.value.any { it.key == sbn.key }
        publish()
        val quiet = isUpdate && sbn.notification.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE != 0
        if (!quiet && sbn.isClearable && sbn.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0) {
            _popup.value = sbn to System.currentTimeMillis()
        }
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification) = publish()

    override fun onListenerDisconnected() {
        _counts.value = emptyMap()
        _items.value = emptyList()
        _popup.value = null
        instance = null
    }

    private fun publish() {
        instance = this
        val list = runCatching { activeNotifications }.getOrNull() ?: return
        _items.value = list
            .filter { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }
            .sortedByDescending { it.postTime }
        _counts.value = list
            .filter { it.isClearable || !it.isOngoing }
            .filter { it.notification.flags and android.app.Notification.FLAG_GROUP_SUMMARY == 0 }
            .groupingBy { it.packageName }.eachCount()
    }

    companion object {
        private var instance: BadgeListenerService? = null
        private val _items = MutableStateFlow<List<StatusBarNotification>>(emptyList())
        val items: StateFlow<List<StatusBarNotification>> = _items.asStateFlow()
        private val _popup = MutableStateFlow<Pair<StatusBarNotification, Long>?>(null)
        val popup = _popup.asStateFlow()

        fun clearPopup() { _popup.value = null }
        fun dismiss(key: String) { runCatching { instance?.cancelNotification(key) } }
        fun dismissAll() { runCatching { instance?.cancelAllNotifications() } }

        private val _counts = MutableStateFlow<Map<String, Int>>(emptyMap())
        val counts: StateFlow<Map<String, Int>> = _counts.asStateFlow()

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val me = ComponentName(context, BadgeListenerService::class.java)
            return flat.split(":").any { ComponentName.unflattenFromString(it) == me }
        }
    }
}
