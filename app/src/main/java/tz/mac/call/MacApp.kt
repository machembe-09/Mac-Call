package tz.mac.call

import android.app.Application

class MacApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        Notifier.channels(this)
    }
}
