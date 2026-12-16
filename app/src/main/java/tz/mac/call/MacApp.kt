package tz.mac.call

import android.app.Application

class MacApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Notifier.channels(this)
        // Safisha mistari ya zamani iliyowahi kuandikwa "Private" kwenye call logs
        val app = applicationContext
        Thread { try { PrivateBridge.purgePrivateRows(app) } catch (_: Exception) { } }.start()
    }
}
