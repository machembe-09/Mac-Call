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
        Outbox.files(ctx).take(8).forEach { out.addRow(arrayOf<Any>(it.name, Outbox.startOf(it), Outbox.duration(it), it.length())) }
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
