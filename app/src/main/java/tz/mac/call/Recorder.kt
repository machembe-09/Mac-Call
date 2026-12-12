package tz.mac.call

import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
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

    private fun folder() = if (Build.VERSION.SDK_INT >= 31) "Recordings/Mac-Call" else "Music/Mac-Call"
    private fun collection(): Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    fun start(ctx: Context, who: String): Boolean {
        if (active.value) return true
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val clean = who.filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(' ', '_').take(30).ifBlank { "simu" }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "MacCall_${clean}_$stamp.m4a")
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder())
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val u = try { ctx.contentResolver.insert(collection(), values) } catch (_: Exception) { null } ?: return false
        return try {
            val fd = ctx.contentResolver.openFileDescriptor(u, "w") ?: throw IllegalStateException("fd")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(fd.fileDescriptor)
            r.prepare()
            r.start()
            mr = r; pfd = fd; uri = u
            startedAt.value = System.currentTimeMillis()
            active.value = true
            true
        } catch (_: Exception) {
            try { pfd?.close() } catch (_: Exception) { }
            try { ctx.contentResolver.delete(u, null, null) } catch (_: Exception) { }
            mr = null; pfd = null; uri = null
            false
        }
    }

    fun stop(ctx: Context) {
        if (!active.value) return
        var ok = true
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
        try { ctx.stopService(Intent(ctx, RecordService::class.java)) } catch (_: Exception) { }
        if (ok) Toast.makeText(ctx, t("Rekodi imehifadhiwa: ${folder()}", "Recording saved: ${folder()}"), Toast.LENGTH_LONG).show()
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
        val n = NotificationCompat.Builder(this, Notifier.CH_ON)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(t("Inarekodi simu", "Recording call"))
            .setContentText(who)
            .setColor(0xFFD71920.toInt())
            .setOngoing(true)
            .build()
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(Notifier.ID_REC, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(Notifier.ID_REC, n)
        } catch (_: Exception) {
            stopSelf(); return START_NOT_STICKY
        }
        if (!Recorder.start(this, who)) {
            Toast.makeText(this, t("Imeshindikana kurekodi kwenye simu hii", "Recording failed on this phone"), Toast.LENGTH_LONG).show()
            stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (Recorder.active.value) Recorder.stop(this)
        super.onDestroy()
    }
}
