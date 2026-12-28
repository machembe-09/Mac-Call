package tz.mac.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Email
import android.provider.ContactsContract.CommonDataKinds.Event
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.provider.ContactsContract.Contacts
import android.util.Base64
import java.io.File

data class Card(val name: String, val fields: List<Field>, val photo: ByteArray?)

/** Kusoma na kuandika vCard (.vcf): nakala za usalama, Pipa na kushiriki. */
object Vcf {
    fun of(c: Context, k: Contact): ByteArray? = try {
        c.contentResolver.openAssetFileDescriptor(Uri.withAppendedPath(Contacts.CONTENT_VCARD_URI, Uri.encode(k.lookup)), "r")?.use { it.createInputStream().readBytes() }?.takeIf { it.size > 20 }
    } catch (_: Exception) { null }

    /** Huandika wote; hurudisha idadi iliyofanikiwa. */
    fun write(c: Context, l: List<Contact>, out: java.io.OutputStream, step: (Int) -> Unit = {}): Int {
        var n = 0
        out.buffered().use { o -> l.forEachIndexed { i, k -> of(c, k)?.let { o.write(it); n++ }; step(i + 1) } }
        return n
    }

    fun parse(text: String): List<Card> {
        // Mistari iliyokunjwa: ya kawaida huanza na nafasi; ya quoted-printable huisha na "="
        val lines = ArrayList<String>()
        text.replace("\r\n", "\n").replace('\r', '\n').split('\n').forEach { ln ->
            val last = lines.lastOrNull()
            when {
                (ln.startsWith(" ") || ln.startsWith("\t")) && last != null -> lines[lines.size - 1] = last + ln.substring(1)
                last != null && last.endsWith("=") && last.substringBefore(':').contains("QUOTED-PRINTABLE", true) -> lines[lines.size - 1] = last.dropLast(1) + ln
                else -> lines.add(ln)
            }
        }
        val out = ArrayList<Card>()
        var fn = ""; var n = ""; var org = ""; var title = ""; var f = ArrayList<Field>(); var photo: ByteArray? = null; var on = false
        for (ln in lines) {
            val i = ln.indexOf(':'); if (i < 0) continue
            val head = ln.substring(0, i).split(';'); val key = head[0].substringAfterLast('.').uppercase(); val par = head.drop(1).joinToString(";").uppercase()
            var v = ln.substring(i + 1)
            if (par.contains("QUOTED-PRINTABLE")) v = qp(v)
            fun parts() = Regex("(?<!\\\\);").split(v).map { un(it) }
            when (key) {
                "BEGIN" -> if (v.trim().equals("VCARD", true)) { fn = ""; n = ""; org = ""; title = ""; f = ArrayList(); photo = null; on = true }
                "FN" -> fn = un(v)
                "N" -> { val p = parts(); n = listOf(p.getOrElse(3) { "" }, p.getOrElse(1) { "" }, p.getOrElse(2) { "" }, p.getOrElse(0) { "" }, p.getOrElse(4) { "" }).filter { it.isNotBlank() }.joinToString(" ") }
                "TEL" -> un(v).removePrefix("tel:").let { if (it.all { ch -> ch.isDigit() || ch in "+ -().\u00A0" }) it.filter { ch -> ch.isDigit() || ch == '+' } else it }.takeIf { it.isNotBlank() }?.let { f.add(Field(null, K.PHONE, it, when { par.contains("WORK") -> Phone.TYPE_WORK; par.contains("HOME") -> Phone.TYPE_HOME; else -> Phone.TYPE_MOBILE })) }
                "EMAIL" -> un(v).takeIf { it.isNotBlank() }?.let { f.add(Field(null, K.EMAIL, it, if (par.contains("WORK")) Email.TYPE_WORK else Email.TYPE_HOME)) }
                "ADR" -> parts().filter { it.isNotBlank() }.joinToString(", ").takeIf { it.isNotBlank() }?.let { f.add(Field(null, K.ADDRESS, it, if (par.contains("WORK")) StructuredPostal.TYPE_WORK else StructuredPostal.TYPE_HOME)) }
                "ORG" -> org = parts().filter { it.isNotBlank() }.joinToString(", ")
                "TITLE" -> title = un(v)
                "NOTE" -> un(v).takeIf { it.isNotBlank() }?.let { f.add(Field(null, K.NOTE, it, 0)) }
                "URL" -> un(v).takeIf { it.isNotBlank() }?.let { f.add(Field(null, K.WEB, it, 0)) }
                "BDAY" -> day(v.trim())?.let { f.add(Field(null, K.EVENT, it, Event.TYPE_BIRTHDAY)) }
                "PHOTO" -> photo = try { Base64.decode(v.substringAfter("base64,").filter { !it.isWhitespace() }, Base64.DEFAULT).takeIf { it.size > 100 } } catch (_: Exception) { null }
                "END" -> if (on) { on = false
                    if (org.isNotBlank() || title.isNotBlank()) f.add(Field(null, K.ORG, org, 0, title))
                    val name = fn.ifBlank { n }.trim()
                    if (name.isNotEmpty() || f.isNotEmpty()) out.add(Card(name.ifEmpty { f.first().value }, f, photo)) }
            }
        }
        return out
    }
    private fun day(v: String): String? { val d = v.filter { it.isDigit() }; return when { v.startsWith("--") && d.length == 4 -> "--${d.take(2)}-${d.drop(2)}"; d.length >= 8 -> "${d.take(4)}-${d.substring(4, 6)}-${d.substring(6, 8)}"; else -> null } }
    private fun un(s: String): String { val b = StringBuilder(); var i = 0; while (i < s.length) { if (s[i] == '\\' && i + 1 < s.length) { i++; b.append(if (s[i] == 'n' || s[i] == 'N') '\n' else s[i]) } else b.append(s[i]); i++ }; return b.toString().trim() }
    private fun qp(s: String): String { val o = java.io.ByteArrayOutputStream(); var i = 0
        while (i < s.length) { val h = if (s[i] == '=' && i + 2 < s.length + 0) s.substring(i + 1, i + 3).toIntOrNull(16) else null
            if (h != null) { o.write(h); i += 3 } else { o.write(s[i].toString().toByteArray()); i++ } }
        return o.toString("UTF-8") }

    /** Huingiza waliomo; mwenye namba iliyopo tayari harudiwi. (walioingia, waliorukwa) */
    fun import(c: Context, cards: List<Card>, acc: Acc?, step: (Int) -> Unit = {}): Pair<Int, Int> {
        val have = HashSet(Store.index.value.keys); var a = 0; var b = 0
        cards.forEachIndexed { i, k ->
            val keys = k.fields.filter { it.kind == K.PHONE }.map { Prefs.key(it.value) }.filter { it.length >= 6 }
            if (keys.isNotEmpty() && keys.all { it in have }) b++
            else try { Repo.insert(c, acc, k.name, k.fields, k.photo); have.addAll(keys); a++ } catch (_: Exception) { }
            step(i + 1)
        }
        Repo.sync(acc); return a to b
    }
}

/** Pipa: waliofutwa wanahifadhiwa siku 30 ndani ya app. */
object Trash {
    data class Item(val file: File, val name: String, val at: Long)
    private const val DAYS = 30L
    private fun dir(c: Context) = File(c.filesDir, "pipa").apply { mkdirs() }
    fun put(c: Context, k: Contact): Boolean = try {
        val v = Vcf.of(c, k)
        if (v == null) false else { File(dir(c), "${System.currentTimeMillis()}_${k.id}_" + Uri.encode(k.name.take(40)) + ".vcf").writeBytes(v); true }
    } catch (_: Exception) { false }
    fun list(c: Context): List<Item> = (dir(c).listFiles() ?: emptyArray()).mapNotNull { f ->
        val p = f.nameWithoutExtension.split("_", limit = 3); val at = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        if (System.currentTimeMillis() - at > DAYS * 86_400_000L) { f.delete(); null } else Item(f, Uri.decode(p.getOrElse(2) { "" }), at)
    }.sortedByDescending { it.at }
    fun restore(c: Context, i: Item, acc: Acc?): Boolean = try {
        val k = Vcf.parse(i.file.readText()).first(); Repo.insert(c, acc, k.name, k.fields, k.photo); i.file.delete(); Repo.sync(acc); true
    } catch (_: Exception) { false }
}

object Backup {
    fun dir(c: Context) = File(c.filesDir, "nakala").apply { mkdirs() }
    fun list(c: Context) = (dir(c).listFiles() ?: emptyArray()).sortedByDescending { it.lastModified() }
    /** Nakala ya ndani kabla ya kazi kubwa; zinabaki 5 za mwisho. Hurudisha false kama haikukamilika. */
    fun auto(c: Context, l: List<Contact>): Boolean = try {
        val f = File(dir(c), "anwani-" + java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", java.util.Locale.US).format(java.util.Date()) + ".vcf")
        val n = Vcf.write(c, l, f.outputStream()); list(c).drop(5).forEach { it.delete() }; n >= l.size
    } catch (_: Exception) { false }
}
