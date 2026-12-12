package tz.mac.call

import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Kurekodi mazungumzo. Inajaribu kwanza sauti ya simu yenyewe (VOICE_CALL);
 * simu nyingi za Android 10+ haziruhusu hilo, kwa hiyo inatumia maikrofoni.
 * Rekodi zinahifadhiwa kwenye Music/Mac-Call.
 */
class RecorderService : Service() {
    companion object {
        val active = MutableStateFlow(false)
        val micOnly = MutableStateFlow(false)
        var since = 0L

        fun start(ctx: Context, number: String?) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, RecorderService::class.java).putExtra("n", number))
            } catch (_: Exception) {
                Toast.makeText(ctx, t("Imeshindikana kuanza kurekodi", "Couldn't start recording"), Toast.LENGTH_SHORT).show()
            }
        }

        fun stop(ctx: Context) {
            if (active.value) ctx.stopService(Intent(ctx, RecorderService::class.java))
        }
    }

    private var rec: MediaRecorder? = null
    private var uri: Uri? = null
    private var pfd: ParcelFileDescriptor? = null
    private var number: String? = null
    private val h = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Prefs.init(this)
        number = intent?.getStringExtra("n")
        val n = NotificationCompat.Builder(this, Notifier.CH_ON)
            .setSmallIcon(R.drawable.ic_stat_call)
            .setContentTitle(t("Inarekodi simu", "Recording call"))
            .setContentText(Repo.lookup(this, number)?.name ?: number ?: "")
            .setColor(0xFFD71920.toInt())
            .setOngoing(true)
            .build()
        try {
            ServiceCompat.startForeground(this, 1003, n,
                if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        } catch (_: Exception) {
            stopSelf(); return START_NOT_STICKY
        }
        if (rec == null) {
            if (begin(MediaRecorder.AudioSource.VOICE_CALL)) {
                micOnly.value = false
                // Simu nyingi hurekodi ukimya kwa VOICE_CALL; ikiwa hivyo, tumia maikrofoni
                h.postDelayed({
                    val amp = try { rec?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }
                    if (amp == 0 && rec != null) {
                        abort()
                        if (begin(MediaRecorder.AudioSource.MIC)) useMic() else failed()
                    }
                }, 2500)
            } else if (begin(MediaRecorder.AudioSource.MIC)) useMic() else failed()
        }
        return START_NOT_STICKY
    }

    private fun useMic() {
        micOnly.value = true
        Toast.makeText(this, t("Inarekodi kwa maikrofoni. Washa spika ili sauti ya upande wa pili isikike vizuri.",
            "Recording via microphone. Turn on speaker to capture the other side clearly."), Toast.LENGTH_LONG).show()
    }

    private fun failed() {
        Toast.makeText(this, t("Simu hii haikuruhusu kurekodi", "This phone doesn't allow recording"), Toast.LENGTH_LONG).show()
        stopSelf()
    }

    private fun label(): String {
        val raw = Repo.lookup(this, number)?.name ?: number ?: "simu"
        return raw.replace(Regex("[^A-Za-z0-9+]+"), "_").trim('_').take(30).ifBlank { "simu" }
    }

    private fun begin(source: Int): Boolean {
        return try {
            val name = "Mac-Call_${label()}_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.m4a"
            val v = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, name)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Mac-Call")
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
            val u = contentResolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v) ?: return false
            uri = u
            val fd = contentResolver.openFileDescriptor(u, "w") ?: run { cleanup(true); return false }
            pfd = fd
            @Suppress("DEPRECATION")
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()
            rec = r
            r.setAudioSource(source)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(64000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(fd.fileDescriptor)
            r.prepare()
            r.start()
            since = System.currentTimeMillis()
            active.value = true
            true
        } catch (_: Exception) {
            cleanup(true)
            false
        }
    }

    private fun abort() = cleanup(true)

    /** Inasimamisha kurekodi. delete=true inafuta faili (kurekodi kumeshindikana). */
    private fun cleanup(delete: Boolean) {
        var ok = !delete
        try { rec?.stop() } catch (_: Exception) { ok = false }
        try { rec?.release() } catch (_: Exception) { }
        rec = null
        try { pfd?.close() } catch (_: Exception) { }
        pfd = null
        val u = uri
        uri = null
        if (u != null) {
            try {
                if (ok) {
                    contentResolver.update(u, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
                    Toast.makeText(this, t("Rekodi imehifadhiwa: Music/Mac-Call", "Recording saved: Music/Mac-Call"), Toast.LENGTH_LONG).show()
                } else contentResolver.delete(u, null, null)
            } catch (_: Exception) { }
        }
        active.value = false
    }

    override fun onDestroy() {
        h.removeCallbacksAndMessages(null)
        if (rec != null) cleanup(false)
        active.value = false
        super.onDestroy()
    }
}
