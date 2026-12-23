package tz.mac.call

import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Recording(val uri: Uri, val name: String, val date: Long, val durationMs: Long)

/**
 * Kurekodi simu kwa maikrofoni ya simu.
 * Android 10+ hairuhusu app za kawaida kuchukua sauti ya simu moja kwa moja,
 * kwa hiyo sauti ya upande wa pili inanaswa vizuri zaidi spika ikiwa imewashwa.
 */
object Recorder {
    val active = MutableStateFlow(false)
    val startedAt = MutableStateFlow(0L)
    private var mr: MediaRecorder? = null
    private var pfd: ParcelFileDescriptor? = null
    private var uri: Uri? = null
    private var am: AudioManager? = null
    private var prevVol = -1

    private fun folder() = if (Build.VERSION.SDK_INT >= 31) "Recordings/Mac-Call" else "Music/Mac-Call"
    private fun collection(): Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private val h = Handler(Looper.getMainLooper())
    // Vyanzo vya sauti kwa mpangilio: sauti ya simu yenyewe kwanza, kisha maikrofoni
    // Vyanzo vya sauti: sauti ya simu yenyewe kwanza; UNPROCESSED (mbichi) hunasa sauti ya mteja vizuri zaidi bila kuchakatwa.
    private val sources: List<Int> = buildList {
        add(MediaRecorder.AudioSource.VOICE_CALL)
        if (Build.VERSION.SDK_INT >= 24) add(MediaRecorder.AudioSource.UNPROCESSED)
        add(MediaRecorder.AudioSource.VOICE_RECOGNITION)
        add(MediaRecorder.AudioSource.MIC)
        add(MediaRecorder.AudioSource.VOICE_COMMUNICATION)
    }
    private var idx = 0
    private var who = ""

    /** Je, ruhusa ya Ufikivu ya Mac-Call imewashwa? (inahitajika Android 10+ ili maikrofoni isinyamazishwe wakati wa simu) */
    fun a11yOn(ctx: Context): Boolean = try {
        val v = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        v.contains(ctx.packageName + "/", ignoreCase = true)
    } catch (_: Exception) { false }

    fun start(ctx: Context, who: String): Boolean {
        if (active.value) return true
        this.who = who
        idx = 0
        val ok = tryNext(ctx.applicationContext)
        if (ok) { startedAt.value = System.currentTimeMillis(); boostVoice(ctx.applicationContext) }
        return ok
    }

    /** Pandisha sauti ya mazungumzo (earpiece) hadi juu wakati wa kurekodi ili sauti ya mteja inaswe vizuri hata bila spika; hurudishwa mwisho. */
    private fun boostVoice(ctx: Context) {
        if (!Prefs.bool("rec_boost", true)) return
        try {
            val a = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            prevVol = a.getStreamVolume(AudioManager.STREAM_VOICE_CALL)
            a.setStreamVolume(AudioManager.STREAM_VOICE_CALL, a.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL), 0)
            am = a
        } catch (_: Exception) { }
    }

    private fun restoreVoice() {
        try { if (prevVol >= 0) am?.setStreamVolume(AudioManager.STREAM_VOICE_CALL, prevVol, 0) } catch (_: Exception) { }
        am = null; prevVol = -1
    }

    private fun tryNext(ctx: Context): Boolean {
        while (idx < sources.size) {
            if (open(ctx, sources[idx])) { watch(ctx); return true }
            idx++
        }
        return false
    }

    /** Baada ya sekunde chache, kama sauti ni ukimya mtupu, jaribu chanzo kingine. */
    private fun watch(ctx: Context) {
        h.postDelayed({ try { mr?.maxAmplitude } catch (_: Exception) { } }, 800)
        h.postDelayed({
            if (!active.value) return@postDelayed
            val amp = try { mr?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }
            if (amp > 0) return@postDelayed
            if (idx < sources.size - 1) {
                discard(ctx); idx++
                if (!tryNext(ctx)) { silentWarn(ctx); stop(ctx) }
            } else silentWarn(ctx)
        }, 3500)
    }

    private fun silentWarn(ctx: Context) {
        if (Prefs.bool("rec_silent")) return
        if (!a11yOn(ctx)) Toast.makeText(ctx, t("Simu hii inanyamazisha maikrofoni wakati wa simu. Washa Mac-Call kwenye Ufikivu: Mipangilio > Rekodi za simu.",
            "This phone mutes the mic during calls. Enable Mac-Call in Accessibility: Settings > Call recordings."), Toast.LENGTH_LONG).show()
        else Toast.makeText(ctx, t("Hakuna sauti inayonaswa. Washa spika.", "No audio captured. Turn on speaker."), Toast.LENGTH_LONG).show()
    }

    private fun discard(ctx: Context) {
        try { mr?.stop() } catch (_: Exception) { }
        try { mr?.release() } catch (_: Exception) { }
        try { pfd?.close() } catch (_: Exception) { }
        uri?.let { try { ctx.contentResolver.delete(it, null, null) } catch (_: Exception) { } }
        mr = null; pfd = null; uri = null
    }

    private fun open(ctx: Context, source: Int): Boolean {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val clean = who.filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(' ', '_').take(30).ifBlank { "simu" }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "MacCall_${clean}_$stamp.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder())
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val u = try { ctx.contentResolver.insert(collection(), values) } catch (_: Exception) { null } ?: return false
        var fd: ParcelFileDescriptor? = null
        var r: MediaRecorder? = null
        return try {
            fd = ctx.contentResolver.openFileDescriptor(u, "w") ?: throw IllegalStateException("fd")
            r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(source)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(fd.fileDescriptor)
            r.prepare()
            r.start()
            mr = r; pfd = fd; uri = u
            active.value = true
            true
        } catch (_: Exception) {
            try { r?.release() } catch (_: Exception) { }
            try { fd?.close() } catch (_: Exception) { }
            try { ctx.contentResolver.delete(u, null, null) } catch (_: Exception) { }
            false
        }
    }

    fun stop(ctx: Context) {
        h.removeCallbacksAndMessages(null)
        if (!active.value) return
        var ok = mr != null
        try { mr?.stop() } catch (_: Exception) { ok = false }
        try { mr?.release() } catch (_: Exception) { }
        try { pfd?.close() } catch (_: Exception) { }
        val u = uri
        if (u != null) {
            try {
                if (ok) ctx.contentResolver.update(u, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                else ctx.contentResolver.delete(u, null, null)
            } catch (_: Exception) { }
        }
        mr = null; pfd = null; uri = null
        active.value = false
        restoreVoice()
        try { ctx.stopService(Intent(ctx, RecordService::class.java)) } catch (_: Exception) { }
        if (ok && !Prefs.bool("rec_silent")) Toast.makeText(ctx, t("Rekodi imehifadhiwa: ${folder()}", "Recording saved: ${folder()}"), Toast.LENGTH_LONG).show()
    }

    fun list(ctx: Context): List<Recording> {
        val out = ArrayList<Recording>()
        try {
            ctx.contentResolver.query(
                collection(),
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DURATION),
                "${MediaStore.Audio.Media.RELATIVE_PATH} LIKE ?", arrayOf("%Mac-Call%"), "${MediaStore.Audio.Media.DATE_ADDED} DESC"
            )?.use { c ->
                while (c.moveToNext()) {
                    out += Recording(ContentUris.withAppendedId(collection(), c.getLong(0)), c.getString(1) ?: "", c.getLong(2) * 1000, c.getLong(3))
                }
            }
        } catch (_: Exception) { }
        return out
    }

    fun delete(ctx: Context, r: Recording): Boolean = try { ctx.contentResolver.delete(r.uri, null, null) > 0 } catch (_: Exception) { false }
}

/** Huduma ya mbele (foreground) ili kurekodi kuendelee hata skrini ikizimika. */
class RecordService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Prefs.init(this)
        val who = intent?.getStringExtra("who") ?: ""
        val silent = Prefs.bool("rec_silent")
        // Rekodi ya kimya: arifa inajificha nyuma ya arifa ya kawaida ya simu (bila neno "Inarekodi" wala rangi nyekundu)
        val n = if (silent) (Notifier.ongoingBuild(this) ?: NotificationCompat.Builder(this, Notifier.CH_ON)
                .setSmallIcon(R.drawable.ic_stat_call).setContentTitle(t("Simu inaendelea", "Ongoing call"))
                .setColor(0xFF123B70.toInt()).setOngoing(true).setOnlyAlertOnce(true).build())
            else NotificationCompat.Builder(this, Notifier.CH_ON)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(t("Inarekodi simu", "Recording call"))
                .setContentText(who)
                .setColor(0xFFD71920.toInt())
                .setOngoing(true)
                .build()
        val nid = if (silent) Notifier.ID_CALL else Notifier.ID_REC
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(nid, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(nid, n)
        } catch (_: Exception) {
            stopSelf(); return START_NOT_STICKY
        }
        if (!Recorder.start(this, who)) {
            if (!silent) Toast.makeText(this, t("Imeshindikana kurekodi kwenye simu hii", "Recording failed on this phone"), Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (Recorder.active.value) Recorder.stop(this)
        super.onDestroy()
    }
}

/**
 * Huduma ya Ufikivu (haifanyi kitu chochote kwenye skrini).
 * Ikiwashwa, Android 10+ inaruhusu Mac-Call kunasa sauti ya maikrofoni wakati wa simu.
 */
class RecAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }
}
