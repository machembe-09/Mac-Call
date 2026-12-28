package tz.mac.contacts

import android.Manifest
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.*
import java.util.Calendar
import java.util.concurrent.TimeUnit

class MacApp : Application() {
    override fun onCreate() {
        super.onCreate(); Prefs.init(this); Pos.init(this)
        try { WorkManager.getInstance(this).enqueueUniquePeriodicWork("kila-siku", ExistingPeriodicWorkPolicy.KEEP, PeriodicWorkRequestBuilder<DailyWork>(6, TimeUnit.HOURS).build()) } catch (_: Exception) { }
    }
}

object Bday {
    /** Siku zilizobaki hadi tarehe (0 = leo) na umri atakaotimiza (null = mwaka haujulikani). */
    fun next(s: String?): Pair<Int, Int?>? {
        val m = Regex("(\\d{4}|-)-(\\d{1,2})-(\\d{1,2})").find(s ?: return null) ?: Regex("(\\d{4})(\\d{2})(\\d{2})").find(s) ?: return null
        val mo = m.groupValues[2].toInt() - 1; val d = m.groupValues[3].toInt(); if (mo !in 0..11 || d !in 1..31) return null
        fun mid(c: Calendar) = c.apply { set(Calendar.HOUR_OF_DAY, 12); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val now = mid(Calendar.getInstance()); val n = mid(Calendar.getInstance()).apply { set(Calendar.DAY_OF_MONTH, 1); set(Calendar.MONTH, mo); set(Calendar.DAY_OF_MONTH, d) }
        if (n.before(now)) n.add(Calendar.YEAR, 1)
        return Math.round((n.timeInMillis - now.timeInMillis) / 86_400_000.0).toInt() to m.groupValues[1].toIntOrNull()?.takeIf { it > 1900 }?.let { n.get(Calendar.YEAR) - it }
    }
}

/** Kila masaa 6: siku za kuzaliwa, na wateja wapya wa Mac POS kama umewasha. */
class DailyWork(c: Context, p: WorkerParameters) : Worker(c, p) {
    override fun doWork(): Result {
        val c = applicationContext
        if (ContextCompat.checkSelfPermission(c, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return Result.success()
        Store.reload(c)
        val day = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
        if (Prefs.bool("bday", true) && Prefs.str("bdayDone") != day && Calendar.getInstance().get(Calendar.HOUR_OF_DAY) >= 6) {
            val l = Store.contacts.value.filter { Bday.next(it.bday)?.first == 0 }
            if (l.isNotEmpty()) notify(c, 1, t("🎂 Leo ni siku ya kuzaliwa ya ", "🎂 Birthday today: ") + l.joinToString(", ") { it.name }, t("Bonyeza umtumie pongezi.", "Tap to send your wishes."))
            Prefs.put("bdayDone", day)
        }
        if (Pos.user.value.isNotEmpty()) try {
            Pos.sync(c)
            val acc = Prefs.account.value
            if (Prefs.bool("autoSave", false) && acc != null) {
                val n = Pos.save(c, Pos.missing(Pos.people.value.filter { it.kind == BK.CUSTOMER }), acc)
                if (n > 0) notify(c, 2, t("Wateja wapya $n wamehifadhiwa", "$n new customers saved"), acc.name ?: "")
            }
        } catch (_: Exception) { }
        return Result.success()
    }
    private fun notify(c: Context, id: Int, title: String, text: String) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel("taarifa", t("Taarifa", "Alerts"), NotificationManager.IMPORTANCE_DEFAULT))
        val pi = PendingIntent.getActivity(c, id, Intent(c, MainActivity::class.java).putExtra("open", if (id == 1) "bday" else "biz"), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        try { nm.notify(id, NotificationCompat.Builder(c, "taarifa").setSmallIcon(R.drawable.ic_stat).setColor(0xFF002F94.toInt()).setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(pi).setAutoCancel(true).build()) } catch (_: SecurityException) { }
    }
}
