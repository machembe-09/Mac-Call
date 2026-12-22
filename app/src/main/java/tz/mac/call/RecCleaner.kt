package tz.mac.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Rekodi zikishapakiwa kwenye seva ya Mac Ofisi (na Mac-SMS), zinafutwa kwenye simu hii.
 * Mac-Call huuliza seva yenyewe ni rekodi zipi tayari zipo huko, hivyo hakuna rekodi inayofutwa kabla haijafika seva.
 */
object RecCleaner {
    private const val SBU = "https://tajxjovqsagjxdxrdjrm.supabase.co"
    private const val SBK = "sb_publishable_2g_gKeXCe6QpETo6jmi4Uw_ti7vnrTO"
    @Volatile private var busy = false

    fun run(ctx: Context, done: (() -> Unit)? = null) {
        if (busy) { done?.invoke(); return }
        busy = true
        val app = ctx.applicationContext
        Thread {
            try {
                val list = Recorder.list(app).filter { it.name.startsWith("MacCall_") }
                    .take(200)
                if (list.isNotEmpty()) {
                    val names = JSONArray(); list.forEach { names.put(it.name) }
                    val h = URL("$SBU/rest/v1/rpc/office_rec_done").openConnection() as HttpURLConnection
                    h.requestMethod = "POST"; h.connectTimeout = 15000; h.readTimeout = 20000
                    h.setRequestProperty("apikey", SBK); h.setRequestProperty("Content-Type", "application/json")
                    h.doOutput = true
                    h.outputStream.use { it.write(JSONObject().put("p_names", names).toString().toByteArray()) }
                    if (h.responseCode in 200..299) {
                        val got = JSONArray(h.inputStream.bufferedReader().use { it.readText() })
                        val up = HashSet<String>(); for (i in 0 until got.length()) up += got.optString(i)
                        list.filter { it.name in up }.forEach { Recorder.delete(app, it) }
                    } else h.errorStream?.close()
                }
            } catch (_: Exception) { } finally { busy = false; done?.invoke() }
        }.start()
    }
}

/** Mac-SMS hutuma ishara hii baada ya kupakia rekodi; Mac-Call hukagua seva kisha kufuta zilizopakiwa. */
class RecSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val p = goAsync()
        RecCleaner.run(context) { try { p.finish() } catch (_: Exception) { } }
    }
}
