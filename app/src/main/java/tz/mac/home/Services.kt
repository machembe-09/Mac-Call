package tz.mac.home

import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.accessibility.AccessibilityEvent

/** Idadi ya arifa kwa kila app. Husoma idadi tu; haihifadhi wala kutuma ujumbe wowote. */
object Badges {
    var counts: Map<String, Int> = emptyMap()
    var listener: (() -> Unit)? = null
    fun of(pkg: String): Int = if (Prefs.badges == 0) 0 else counts[pkg] ?: 0
}

class BadgeService : NotificationListenerService() {
    private val ui = Handler(Looper.getMainLooper())
    private val job = Runnable { count() }

    override fun onListenerConnected() { later() }
    override fun onNotificationPosted(sbn: StatusBarNotification?) { later() }
    override fun onNotificationRemoved(sbn: StatusBarNotification?) { later() }
    override fun onListenerDisconnected() {
        ui.post { Badges.counts = emptyMap(); Badges.listener?.invoke() }
    }

    private fun later() {
        ui.removeCallbacks(job)
        ui.postDelayed(job, 250)
    }

    private fun count() {
        val m = HashMap<String, Int>()
        try {
            for (n in activeNotifications) {
                if (!n.isClearable) continue
                if (n.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) continue
                m[n.packageName] = (m[n.packageName] ?: 0) + 1
            }
        } catch (_: Exception) { return }
        Badges.counts = m
        Badges.listener?.invoke()
    }
}

/** Kufunga skrini kwa ishara. Haisomi kilicho kwenye skrini. */
class LockService : AccessibilityService() {
    override fun onServiceConnected() { me = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}
    override fun onDestroy() { me = null; super.onDestroy() }

    companion object {
        private var me: LockService? = null
        val on get() = me != null
        fun lock(): Boolean = Build.VERSION.SDK_INT >= 28 && me?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        fun recents(): Boolean = me?.performGlobalAction(GLOBAL_ACTION_RECENTS) == true
        fun quick(c: Context): Boolean {
            if (me?.performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) == true) return true
            return try {
                Class.forName("android.app.StatusBarManager").getMethod("expandSettingsPanel").invoke(c.getSystemService("statusbar"))
                true
            } catch (_: Exception) { false }
        }

        fun notifications(c: Context): Boolean {
            if (me?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true) return true
            return try {
                val s = c.getSystemService("statusbar")
                Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(s)
                true
            } catch (_: Exception) { false }
        }
    }
}
