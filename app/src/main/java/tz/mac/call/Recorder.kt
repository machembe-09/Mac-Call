package tz.mac.call

import android.app.Service
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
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
    private var out: Out? = null

    /** Mahali rekodi inapoandikwa: folda ya simu (uri), au sehemu ya siri ya kusubiri kutumwa Mac Ofisi (file). */
    private class Out(val uri: Uri?, val file: java.io.File?, val mine: Boolean = false) {
        fun open(ctx: Context): ParcelFileDescriptor? = if (file != null) ParcelFileDescriptor.open(file,
            ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE)
            else ctx.contentResolver.openFileDescriptor(uri!!, "w")
        fun drop(ctx: Context) { try { if (file != null) file.delete() else ctx.contentResolver.delete(uri!!, null, null) } catch (_: Exception) { } }
        fun keep(ctx: Context) { try {
            if (mine) return
            if (file != null) Outbox.commit(file)
            else if (Build.VERSION.SDK_INT >= 29) ctx.contentResolver.update(uri!!, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)
        } catch (_: Exception) { } }
    }
    private var am: AudioManager? = null
    private var prevVol = -1
    private var pcm: PcmRec? = null   // njia ya kurekodi yenye gain (kuongeza nguvu ya sauti)

    private fun folder() = if (Build.VERSION.SDK_INT >= 31) "Recordings/Mac-Call" else "Music/Mac-Call"
    @androidx.annotation.RequiresApi(29)
    private fun collection(): Uri = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    /** Android 9 kushuka: rekodi zinakaa kwenye folda ya Mac-Call yenyewe, bila kuomba ruhusa ya mafaili. */
    private fun oldDir(ctx: Context): java.io.File? = ctx.getExternalFilesDir("rekodi")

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

    private fun amp(): Int = try { pcm?.peak ?: mr?.maxAmplitude ?: 0 } catch (_: Exception) { 0 }

    /** Baada ya sekunde chache, kama sauti ni ukimya mtupu, jaribu chanzo kingine. */
    private fun watch(ctx: Context) {
        h.postDelayed({ try { mr?.maxAmplitude } catch (_: Exception) { } }, 800)
        h.postDelayed({
            if (!active.value) return@postDelayed
            val amp = amp()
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
        try { pcm?.stop() } catch (_: Exception) { }
        try { mr?.stop() } catch (_: Exception) { }
        try { mr?.release() } catch (_: Exception) { }
        try { pfd?.close() } catch (_: Exception) { }
        out?.drop(ctx)
        pcm = null; mr = null; pfd = null; out = null
    }

    /** Gain (nguvu ya sauti) inayowekwa wakati wa kurekodi; 1 = kawaida. */
    private fun gainFactor(): Float = Prefs.int("rec_gain", 5).coerceIn(1, 12).toFloat()

    private fun newEntry(ctx: Context): Out? {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val clean = who.filter { it.isLetterOrDigit() || it == ' ' }.trim().replace(' ', '_').take(30).ifBlank { "simu" }
        val name = "MacCall_${clean}_$stamp.m4a"
        if (Outbox.on(ctx)) return Out(null, Outbox.part(ctx, name))
        if (Build.VERSION.SDK_INT < 29) return oldDir(ctx)?.let { Out(null, java.io.File(it, name), true) }
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mp4")
            put(MediaStore.Audio.Media.RELATIVE_PATH, folder())
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        return try { ctx.contentResolver.insert(collection(), values)?.let { Out(it, null) } } catch (_: Exception) { null }
    }

    // Njia kuu: AudioRecord + AAC yenye gain (hukuza sauti ya mteja). Ikishindikana, hurudi MediaRecorder ya kawaida.
    private fun open(ctx: Context, source: Int): Boolean {
        if (Prefs.bool("rec_boost", true) && openGain(ctx, source)) return true
        return openMr(ctx, source)
    }

    private fun openGain(ctx: Context, source: Int): Boolean {
        val u = newEntry(ctx) ?: return false
        var fd: ParcelFileDescriptor? = null
        return try {
            fd = u.open(ctx) ?: throw IllegalStateException("fd")
            val p = PcmRec(fd.fileDescriptor, source, gainFactor())
            if (!p.start()) throw IllegalStateException("pcm")
            pcm = p; pfd = fd; out = u
            active.value = true
            true
        } catch (_: Exception) {
            try { pcm?.stop() } catch (_: Exception) { }; pcm = null
            try { fd?.close() } catch (_: Exception) { }
            u.drop(ctx)
            false
        }
    }

    private fun openMr(ctx: Context, source: Int): Boolean {
        val u = newEntry(ctx) ?: return false
        var fd: ParcelFileDescriptor? = null
        var r: MediaRecorder? = null
        return try {
            fd = u.open(ctx) ?: throw IllegalStateException("fd")
            r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(source)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(96_000)
            r.setAudioSamplingRate(44_100)
            r.setOutputFile(fd.fileDescriptor)
            r.prepare()
            r.start()
            mr = r; pfd = fd; out = u
            active.value = true
            true
        } catch (_: Exception) {
            try { r?.release() } catch (_: Exception) { }
            try { fd?.close() } catch (_: Exception) { }
            u.drop(ctx)
            false
        }
    }

    fun stop(ctx: Context) {
        h.removeCallbacksAndMessages(null)
        if (!active.value) return
        val p = pcm
        try { p?.stop() } catch (_: Exception) { }
        var ok = if (p != null) p.wrote else (mr != null)
        try { mr?.stop() } catch (_: Exception) { ok = false }
        try { mr?.release() } catch (_: Exception) { }
        try { pfd?.close() } catch (_: Exception) { }
        pcm = null
        val office = out?.let { it.file != null && !it.mine } == true
        val where = if (out?.mine == true) "Mac-Call" else folder()
        out?.let { if (ok) it.keep(ctx) else it.drop(ctx) }
        mr = null; pfd = null; out = null
        active.value = false
        restoreVoice()
        try { ctx.stopService(Intent(ctx, RecordService::class.java)) } catch (_: Exception) { }
        if (ok && !Prefs.bool("rec_silent")) Toast.makeText(ctx, if (office) t("Rekodi itatumwa Mac Ofisi", "Recording will be sent to Mac Ofisi")
            else t("Rekodi imehifadhiwa: $where", "Recording saved: $where"), Toast.LENGTH_LONG).show()
    }

    fun list(ctx: Context): List<Recording> {
        val out = ArrayList<Recording>()
        if (Build.VERSION.SDK_INT < 29) {
            oldDir(ctx)?.listFiles()?.filter { it.length() > 0 }?.sortedByDescending { it.lastModified() }?.forEach { f ->
                val ms = try { android.media.MediaMetadataRetriever().run { setDataSource(f.path); extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull().also { release() } } } catch (_: Exception) { null } ?: 0L
                try { out += Recording(androidx.core.content.FileProvider.getUriForFile(ctx, "tz.mac.call.files", f), f.name, f.lastModified(), ms) } catch (_: Exception) { }
            }
            return out
        }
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

/**
 * Hurekodi kwa AudioRecord, huongeza nguvu ya sauti (gain) kwa kila sampuli, kisha huandika AAC/.m4a (sawa na kabla).
 * Hii hukuza sauti ya mteja inayopita kwenye earpiece hata bila spika.
 */
class PcmRec(private val fd: java.io.FileDescriptor, private val source: Int, private val gain: Float) {
    @Volatile var peak = 0
    @Volatile var wrote = false
    @Volatile private var run = false
    private var th: Thread? = null
    private val sr = 44100

    fun start(): Boolean {
        val minBuf = AudioRecord.getMinBufferSize(sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        if (minBuf <= 0) return false
        val ar = try {
            @Suppress("MissingPermission")
            AudioRecord(source, sr, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(minBuf, sr))
        } catch (_: Exception) { return false }
        if (ar.state != AudioRecord.STATE_INITIALIZED) { try { ar.release() } catch (_: Exception) { }; return false }

        val fmt = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, sr, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 96_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }
        val codec = try {
            MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply { configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); start() }
        } catch (_: Exception) { try { ar.release() } catch (_: Exception) { }; return false }

        val muxer = try { MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4) } catch (_: Exception) {
            try { codec.stop(); codec.release() } catch (_: Exception) { }; try { ar.release() } catch (_: Exception) { }; return false
        }

        run = true
        try { ar.startRecording() } catch (_: Exception) {
            run = false
            try { codec.stop(); codec.release() } catch (_: Exception) { }
            try { muxer.release() } catch (_: Exception) { }
            try { ar.release() } catch (_: Exception) { }
            return false
        }

        th = Thread {
            var track = -1
            var started = false
            val info = MediaCodec.BufferInfo()
            val buf = ShortArray(1024)
            val bytes = ByteArray(2048)
            var total = 0L
            fun drain(wait: Int) {
                var oi = codec.dequeueOutputBuffer(info, wait.toLong())
                while (oi != MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (oi == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (!started) { track = muxer.addTrack(codec.outputFormat); muxer.start(); started = true }
                    } else if (oi >= 0) {
                        val ob = codec.getOutputBuffer(oi)
                        if (ob != null && info.size > 0 && started && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            ob.position(info.offset); ob.limit(info.offset + info.size)
                            muxer.writeSampleData(track, ob, info); wrote = true
                        }
                        codec.releaseOutputBuffer(oi, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return
                    }
                    oi = codec.dequeueOutputBuffer(info, 0)
                }
            }
            try {
                while (run) {
                    val n = ar.read(buf, 0, buf.size)
                    if (n > 0) {
                        var pk = 0
                        for (i in 0 until n) {
                            var v = (buf[i] * gain).toInt()
                            if (v > 32767) v = 32767 else if (v < -32768) v = -32768
                            val a = if (v < 0) -v else v; if (a > pk) pk = a
                            bytes[i * 2] = (v and 0xff).toByte()
                            bytes[i * 2 + 1] = ((v shr 8) and 0xff).toByte()
                        }
                        peak = pk
                        val ii = codec.dequeueInputBuffer(10000)
                        if (ii >= 0) {
                            val ib = codec.getInputBuffer(ii)
                            if (ib != null) { ib.clear(); ib.put(bytes, 0, n * 2) }
                            codec.queueInputBuffer(ii, 0, n * 2, total * 1_000_000L / sr, 0)
                            total += n
                        }
                        drain(0)
                    }
                }
                val ii = codec.dequeueInputBuffer(10000)
                if (ii >= 0) codec.queueInputBuffer(ii, 0, 0, total * 1_000_000L / sr, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                drain(10000)
            } catch (_: Exception) {
            } finally {
                try { ar.stop() } catch (_: Exception) { }
                try { ar.release() } catch (_: Exception) { }
                try { codec.stop() } catch (_: Exception) { }
                try { codec.release() } catch (_: Exception) { }
                try { if (started) muxer.stop() } catch (_: Exception) { }
                try { muxer.release() } catch (_: Exception) { }
            }
        }.also { it.start() }
        return true
    }

    fun stop() { run = false; try { th?.join(2000) } catch (_: Exception) { }; th = null }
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
                .setColor(0xFF002F94.toInt()).setOngoing(true).setOnlyAlertOnce(true).build())
            else NotificationCompat.Builder(this, Notifier.CH_ON)
                .setSmallIcon(R.drawable.ic_stat_call)
                .setContentTitle(t("Inarekodi simu", "Recording call"))
                .setContentText(who)
                .setColor(0xFFD92D20.toInt())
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
