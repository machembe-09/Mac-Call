package tz.mac.call

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.telecom.Call
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.content.ContextCompat

object Notifier {
    const val CH_IN = "incoming"
    const val CH_ON = "ongoing"
    const val CH_MISS = "missed"
    const val ID_CALL = 1001
    const val ID_MISSED = 1002
    const val ID_REC = 1003
    private const val BLUE = 0xFF002F94.toInt()

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_IN, "Simu zinazoingia", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(null, null); enableVibration(false)
        })
        nm.createNotificationChannel(NotificationChannel(CH_ON, "Simu inayoendelea", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(NotificationChannel(CH_MISS, "Simu ulizokosa", NotificationManager.IMPORTANCE_DEFAULT))
    }

    fun canShow(ctx: Context): Boolean =
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    @SuppressLint("MissingPermission")
    private fun post(ctx: Context, id: Int, n: Notification) {
        try { if (canShow(ctx)) NotificationManagerCompat.from(ctx).notify(id, n) } catch (_: Exception) { }
    }

    private fun act(ctx: Context, req: Int, i: Intent) =
        PendingIntent.getActivity(ctx, req, i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun bc(ctx: Context, req: Int, action: String, number: String? = null) =
        PendingIntent.getBroadcast(ctx, req, Intent(ctx, CallActionReceiver::class.java).setAction(action).putExtra("n", number),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun nameOf(ctx: Context, number: String?): String =
        if (PrivateBridge.isPrivate(ctx, number)) PrivateBridge.LABEL
        else PosBridge.nameOf(ctx, number) ?: number ?: t("Namba iliyofichwa", "Private number")

    fun incoming(ctx: Context, call: Call) {
        val number = call.number()
        val name = nameOf(ctx, number)
        val spam = Prefs.isSpam(number)
        val info = if (spam) t("⚠ Inashukiwa kuwa SPAM", "⚠ Suspected SPAM") else
            (Prefs.location(number)?.text()?.takeIf { it.isNotBlank() } ?: NumberInfo.lookup(number).line())
        val pos = if (spam || !Prefs.bool("pos_debt", true)) null else PosBridge.find(ctx, number)
        val full = act(ctx, 1, Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION))
        val answer = act(ctx, 2, Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra("action", "answer"))
        val decline = bc(ctx, 3, CallActionReceiver.DECLINE)
        // Namba ya Private: "Private" tu, bila namba/mahali, na bila kitufe cha kupokea kwa mguso mmoja
        // (kupokea ni kwa kubonyeza mara mbili kwenye skrini ya simu)
        if (PrivateBridge.isPrivate(ctx, number)) {
            post(ctx, ID_CALL, NotificationCompat.Builder(ctx, CH_IN)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(PrivateBridge.LABEL)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setOngoing(true)
                .setColor(BLUE)
                .setFullScreenIntent(full, true)
                .setContentIntent(full)
                .addAction(0, t("Kataa", "Decline"), decline)
                .build())
            return
        }
        fun base() = NotificationCompat.Builder(ctx, CH_IN)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(name)
            .setContentText((pos?.let { PosBridge.debtText(it) } ?: info).ifBlank { t("Simu inaingia", "Incoming call") })
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setColor(BLUE)
            .setFullScreenIntent(full, true)
            .setContentIntent(full)
        val n = try {
            val person = Person.Builder().setName(name).setImportant(true).build()
            base().setStyle(NotificationCompat.CallStyle.forIncomingCall(person, decline, answer)).build()
        } catch (_: Exception) {
            base().addAction(0, t("Kataa", "Decline"), decline).addAction(0, t("Pokea", "Answer"), answer).build()
        }
        post(ctx, ID_CALL, n)
    }

    fun ongoing(ctx: Context) {
        val n = ongoingBuild(ctx) ?: return
        post(ctx, ID_CALL, n)
    }

    /** Hujenga arifa ya simu inayoendelea bila kuituma (hutumika pia na RecordService kwa rekodi ya kimya). */
    fun ongoingBuild(ctx: Context): Notification? {
        val call = CallManager.primary() ?: return null
        if (call.st() == Call.STATE_RINGING) return null
        val number = call.number()
        val name = if (call.isConf()) t("Simu ya kikundi", "Conference call") else nameOf(ctx, number)
        val open = act(ctx, 4, Intent(ctx, InCallActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val hang = bc(ctx, 5, CallActionReceiver.HANGUP)
        val muteA = bc(ctx, 10, CallActionReceiver.MUTE)
        val holdA = bc(ctx, 11, CallActionReceiver.HOLD)
        val st = call.st()
        val onHold = st == Call.STATE_HOLDING
        val muted = CallManager.audio.value?.isMuted == true
        val canHold = onHold || call.details.can(Call.Details.CAPABILITY_HOLD) || call.details.can(Call.Details.CAPABILITY_SUPPORT_HOLD)
        val state = when (st) {
            Call.STATE_HOLDING -> t("Imesitishwa", "On hold")
            Call.STATE_DIALING, Call.STATE_CONNECTING -> t("Inapiga…", "Calling…")
            else -> t("Simu inaendelea", "Ongoing call")
        }
        val b = NotificationCompat.Builder(ctx, CH_ON)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(name)
            .setContentText(state)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setColor(BLUE)
            .setContentIntent(open)
        val ct = call.details.connectTimeMillis
        if (st == Call.STATE_ACTIVE && ct > 0) b.setWhen(ct).setUsesChronometer(true).setShowWhen(true)
        if (st == Call.STATE_ACTIVE || onHold) {
            b.addAction(0, if (muted) t("Ondoa", "Unmute") else t("Nyamazisha", "Mute"), muteA)
            if (canHold) b.addAction(0, if (onHold) t("Endelea", "Resume") else t("Shikilia", "Hold"), holdA)
        }
        b.addAction(0, t("Kata simu", "End"), hang)
        return b.build()
    }

    fun missed(ctx: Context, number: String?, systemCount: Int = -1) {
        val count = if (systemCount > 0) systemCount else Prefs.int("missed_count") + 1
        Prefs.put("missed_count", count)
        val name = nameOf(ctx, number)
        val open = act(ctx, 6, Intent(ctx, MainActivity::class.java).putExtra("recents", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val b = NotificationCompat.Builder(ctx, CH_MISS)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setColor(0xFFD92D20.toInt())
            .setContentTitle(if (count > 1) t("Simu $count ulizokosa", "$count missed calls") else t("Simu uliyokosa", "Missed call"))
            .setContentText(name)
            .setNumber(count)
            .setCategory(NotificationCompat.CATEGORY_MISSED_CALL)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setDeleteIntent(bc(ctx, 9, CallActionReceiver.CLEAR_MISSED))
        if (!number.isNullOrBlank() && !PrivateBridge.isPrivate(ctx, number)) {
            b.addAction(0, t("Mpigie", "Call back"), bc(ctx, 7, CallActionReceiver.CALLBACK, number))
            b.addAction(0, t("Tuma SMS", "Message"), act(ctx, 8, Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:" + android.net.Uri.encode(number)))))
        }
        post(ctx, ID_MISSED, b.build())
    }

    fun cancelCall(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID_CALL)
    fun cancelMissed(ctx: Context) {
        Prefs.put("missed_count", 0)
        NotificationManagerCompat.from(ctx).cancel(ID_MISSED)
        // Futa pia hesabu ya mfumo ili arifa ijayo ianze upya
        try { ctx.getSystemService(android.telecom.TelecomManager::class.java)?.cancelMissedCallsNotification() } catch (_: Exception) { }
    }
}
