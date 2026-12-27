package tz.mac.call

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Simu ya ofisi: rekodi HAZIWEKWI kwenye folda ya simu.
 * Hukaa kwa muda ndani ya Mac-Call (sehemu ya siri isiyoonekana kwenye Files, Music wala Gallery)
 * mpaka Mac - SMS izitume Mac Ofisi, kisha hufutwa papo hapo. Bila mtandao zinasubiri hapo.
 */
object Outbox {
    private const val TTL_MS = 60_000L
    @Volatile private var at = 0L
    @Volatile private var known = false

    /** Je, simu hii inatuma kumbukumbu Mac Ofisi? (Mac - SMS ndiyo inayojua) */
    fun on(ctx: Context): Boolean {
        val now = System.currentTimeMillis()
        if (now - at < TTL_MS) return known
        try {
            ctx.contentResolver.query(Uri.parse("content://tz.mac.sms.privatecheck/office"), null, null, null, null)?.use { c ->
                if (c.getColumnIndex("office") >= 0) {
                    known = c.moveToFirst(); at = now
                    if (Prefs.bool("office_only") != known) Prefs.put("office_only", known)
                    return known
                }
            }
        } catch (_: Exception) { }
        // Mac - SMS haikujibu sasa hivi: tumia jibu la mwisho
        return Prefs.bool("office_only")
    }

    fun dir(ctx: Context): File = File(ctx.noBackupFilesDir, "rec").apply { mkdirs() }
    fun part(ctx: Context, name: String): File = File(dir(ctx), "$name.part")
    fun files(ctx: Context): List<File> = dir(ctx).listFiles { f -> f.name.endsWith(".m4a") && f.length() > 0 }?.sortedBy { it.name.takeLast(19) } ?: emptyList()

    // ---------- Rekodi ndefu: hukatwa vipande kabla ya kutumwa ----------
    private const val HALF = 30 * 60_000L
    private const val BIG = 45L * 1024 * 1024
    private val failed = HashSet<String>()
    @Volatile private var cutting = false

    /** Zaidi ya saa 1 (au kubwa kuliko seva inavyokubali). Muda husomwa kwa faili kubwa tu. */
    private fun isLong(f: File): Boolean = f.length() > MIN_LONG && f.name !in failed && (f.length() > BIG || duration(f) > 2 * HALF)
    var MIN_LONG = 8L * 1024 * 1024

    /** Zilizo tayari kutumwa. Ndefu zinakatwa kwanza, na zinarudi hapa zikiwa vipande. */
    fun ready(ctx: Context): List<File> {
        val (long, ok) = files(ctx).partition { isLong(it) }
        if (long.isNotEmpty() && !cutting) {
            cutting = true
            val app = ctx.applicationContext
            Thread {
                try { long.forEach { f -> if (!split(app, f)) synchronized(failed) { failed.add(f.name) } } } finally { cutting = false }
            }.start()
        }
        return ok
    }

    /** Hukata bila kubadilisha ubora wa sauti: saa 1+ = vipande 2 vya dakika 30+, saa 1.5+ = vitatu, n.k. */
    fun split(ctx: Context, f: File): Boolean {
        val durUs = duration(f) * 1000
        val n = maxOf(2, (durUs / 1000 / HALF).toInt(), Math.ceil(f.length() / (BIG * 0.9)).toInt())
        if (durUs <= 0) return false
        val start = startOf(f); val each = durUs / n
        val who = f.name.removeSuffix(".m4a").dropLast(16)
        val fmt = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
        val parts = (0 until n).map { i -> part(ctx, "${who}_sehemu_${i + 1}_ya_${n}_${fmt.format(java.util.Date(start + each * i / 1000))}.m4a") }
        val ex = android.media.MediaExtractor()
        var mux: android.media.MediaMuxer? = null
        try {
            ex.setDataSource(f.path)
            val t = (0 until ex.trackCount).first { ex.getTrackFormat(it).getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
            ex.selectTrack(t)
            val format = ex.getTrackFormat(t)
            val buf = java.nio.ByteBuffer.allocate(256 * 1024)
            val info = android.media.MediaCodec.BufferInfo()
            var i = -1; var track = 0; var base = 0L
            while (true) {
                val size = ex.readSampleData(buf, 0)
                if (size < 0) break
                val ts = ex.sampleTime
                val k = (ts / each).toInt().coerceIn(0, n - 1)
                if (k > i) {
                    mux?.let { it.stop(); it.release() }
                    i = k; base = ts
                    mux = android.media.MediaMuxer(parts[i].path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                    track = mux.addTrack(format); mux.start()
                }
                info.set(0, size, ts - base, android.media.MediaCodec.BUFFER_FLAG_KEY_FRAME)
                mux!!.writeSampleData(track, buf, info)
                ex.advance()
            }
            mux?.let { it.stop(); it.release() }; mux = null
            // Hakikisha hakuna kilichopotea kabla ya kufuta rekodi nzima
            val total = parts.sumOf { duration(it) } * 1000
            if (parts.any { !it.exists() || it.length() <= 0 } || total < durUs - n * 1_000_000L) { parts.forEach { it.delete() }; return false }
            if (!parts.all { commit(it) }) return false
            return f.delete()
        } catch (_: Exception) {
            try { mux?.release() } catch (_: Exception) { }
            parts.forEach { it.delete() }
            return false
        } finally { try { ex.release() } catch (_: Exception) { } }
    }
    fun commit(f: File): Boolean = f.renameTo(File(f.parentFile, f.name.removeSuffix(".part")))

    /** Vipande vilivyoachwa simu ikizimika katikati ya kurekodi (haviwezi kusikilizwa). */
    fun sweep(ctx: Context) {
        val old = System.currentTimeMillis() - 24 * 3600_000L
        dir(ctx).listFiles { f -> f.name.endsWith(".part") && f.lastModified() < old }?.forEach { it.delete() }
    }

    /** Muda wa kuanza kurekodi, kutoka kwenye jina la faili (…_yyyyMMdd_HHmmss.m4a). */
    fun startOf(f: File): Long = try {
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).parse(f.name.removeSuffix(".m4a").takeLast(15))!!.time
    } catch (_: Exception) { f.lastModified() }

    fun duration(f: File): Long {
        val r = MediaMetadataRetriever()
        return try { r.setDataSource(f.path); r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L } catch (_: Exception) { 0L }
        finally { try { r.release() } catch (_: Exception) { } }
    }

    /** Rekodi za zamani zilizo kwenye folda ya simu na hazijafika seva: zihamishiwe hapa ili zitumwe. */
    fun adopt(ctx: Context, r: Recording) {
        if (!r.name.endsWith(".m4a") || r.name.contains('/')) return
        val dst = File(dir(ctx), r.name)
        if (!dst.exists()) {
            val tmp = part(ctx, r.name)
            try {
                val src = ctx.contentResolver.openInputStream(r.uri) ?: return
                val n = src.use { i -> tmp.outputStream().use { o -> i.copyTo(o) } }
                if (n <= 0L || !commit(tmp)) { tmp.delete(); return }
            } catch (_: Exception) { tmp.delete(); return }
        }
        Recorder.delete(ctx, r)
    }
}

/** Mlango wa rekodi zinazosubiri: Mac - SMS PEKE YAKE huzisoma, huzituma Mac Ofisi, kisha huzifuta. */
class RecProvider : ContentProvider() {
    override fun onCreate() = true

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val ctx = context ?: return null
        if (!allowed(ctx)) return null
        Prefs.init(ctx)
        val out = MatrixCursor(arrayOf("name", "at", "dur", "size"))
        Outbox.ready(ctx).take(8).forEach { out.addRow(arrayOf<Any>(it.name, Outbox.startOf(it), Outbox.duration(it), it.length())) }
        RecCleaner.maybe(ctx)
        return out
    }

    private fun file(ctx: Context, uri: Uri): File? = uri.lastPathSegment?.let { n -> Outbox.files(ctx).firstOrNull { it.name == n } }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val ctx = context ?: return null
        if (mode != "r" || !allowed(ctx)) throw SecurityException("Mac - SMS pekee")
        return file(ctx, uri)?.let { ParcelFileDescriptor.open(it, ParcelFileDescriptor.MODE_READ_ONLY) }
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        val ctx = context ?: return 0
        if (!allowed(ctx)) return 0
        return if (file(ctx, uri)?.delete() == true) 1 else 0
    }

    private fun allowed(ctx: Context): Boolean {
        if (callingPackage != MAC_SMS) return false
        val cert = certHash(ctx) ?: return false
        val sp = ctx.getSharedPreferences("rec_door", Context.MODE_PRIVATE)
        val pinned = sp.getString("pin", null)
        if (pinned == null) { sp.edit().putString("pin", cert).apply(); return true }
        return pinned == cert
    }

    @Suppress("DEPRECATION")
    private fun certHash(ctx: Context): String? = try {
        val pm = ctx.packageManager
        val sig = if (Build.VERSION.SDK_INT >= 28) pm.getPackageInfo(MAC_SMS, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo?.apkContentsSigners?.firstOrNull()
            else pm.getPackageInfo(MAC_SMS, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        sig?.toByteArray()?.let { b -> MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) } }
    } catch (_: Exception) { null }

    override fun getType(uri: Uri): String = "audio/mp4"
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object { private const val MAC_SMS = "tz.mac.sms" }
}
