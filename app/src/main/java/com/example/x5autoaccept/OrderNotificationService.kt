package com.example.x5autoaccept

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.PowerManager
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class OrderNotificationService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn ?: return
        val context = applicationContext
        if (!AppPrefs.isAutoAcceptEnabled(context)) {
            return
        }
        if (!shouldHandleNotification(notification)) {
            return
        }

        AppPrefs.appendLog(context, "Получен пуш от X5, открываю...")
        wakeScreen()
        launchWakeActivity(notification)
    }

    private fun shouldHandleNotification(sbn: StatusBarNotification): Boolean {
        val context = applicationContext
        val targetPackage = AppPrefs.getTargetPackage(context).trim().ifBlank { "com.x5.courierapp" }
        val packageName = sbn.packageName.orEmpty()
        if (packageName == targetPackage) {
            return true
        }

        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val combined = "$title $text $bigText".lowercase()
        return combined.contains("новый заказ")
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        val powerManager = getSystemService(POWER_SERVICE) as PowerManager
        val wakeLock = powerManager.newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or
                PowerManager.ACQUIRE_CAUSES_WAKEUP or
                PowerManager.ON_AFTER_RELEASE,
            "X5AutoAccept:OrderWakeLock"
        )
        wakeLock.acquire(5000L)
    }

    private fun launchWakeActivity(sbn: StatusBarNotification) {
        val intent = Intent(this, WakeActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra(WakeActivity.EXTRA_TARGET_PACKAGE, sbn.packageName)
            putExtra(WakeActivity.EXTRA_PENDING_INTENT, sbn.notification.contentIntent as PendingIntent?)
        }
        runCatching { startActivity(intent) }
    }
}
