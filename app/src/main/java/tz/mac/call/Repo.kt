package tz.mac.call

import android.content.ContentValues
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.BlockedNumberContract
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.provider.ContactsContract.CommonDataKinds.StructuredPostal
import android.util.LruCache
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

data class CallItem(
    val id: Long, val number: String, val name: String?, val type: Int, val date: Long,
    val duration: Long, val account: String?, val photo: String?
)

data class Contact(
    val id: Long, val lookup: String, val name: String, val altName: String, val numbers: List<String>,
    val photo: String?, val starred: Boolean, val ringtone: String?
)

data class Hit(val id: Long, val lookup: String, val name: String, val photo: String?)
data class SmsLast(val body: String, val date: Long, val sent: Boolean)

object Repo {

    // ---------------- Kumbukumbu za simu ----------------
    fun calls(ctx: Context, numberFilter: String? = null, limit: Int = 3000): List<CallItem> {
        val out = ArrayList<CallItem>()
        val proj = arrayOf(
            Calls._ID, Calls.NUMBER, Calls.CACHED_NAME, Calls.TYPE, Calls.DATE, Calls.DURATION,
            Calls.PHONE_ACCOUNT_ID, Calls.CACHED_PHOTO_URI
        )
        var sel: String? = null
        var args: Array<String>? = null
        if (numberFilter != null) {
            val k = Prefs.key(numberFilter)
            if (k.isEmpty()) return out
            sel = "${Calls.NUMBER} LIKE ?"; args = arrayOf("%$k")
        }
        try {
            ctx.contentResolver.query(Calls.CONTENT_URI, proj, sel, args, "${Calls.DATE} DESC")?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    out += CallItem(
                        c.getLong(0), c.getString(1) ?: "", c.getString(2)?.takeIf { it.isNotBlank() },
                        c.getInt(3), c.getLong(4), c.getLong(5), c.getString(6), c.getString(7)
                    )
                }
            }
        } catch (_: Exception) { }
        // Namba za Private (Mac - SMS): zisionekane kabisa kwenye call logs; ziondoe pia kwenye kumbukumbu za mfumo
        val priv = PrivateBridge.privateKeys(ctx, out.map { it.number })
        if (priv.isNotEmpty()) {
            priv.forEach { k -> PrivateBridge.deleteFromSystemLog(ctx, k) }
            out.retainAll { Prefs.key(it.number) !in priv }
        }
        // Namba isiyo kwenye anwani za simu: tumia jina la mteja lililoandikwa kwenye Mac-POS
        val pos = PosBridge.names(ctx, out.filter { it.name == null }.map { it.number })
        if (pos.isNotEmpty()) for (i in out.indices) { val it = out[i]; if (it.name == null) pos[Prefs.key(it.number)]?.let { n -> out[i] = it.copy(name = n) } }
        return out
    }

    fun deleteAll(ctx: Context): Boolean = try { ctx.contentResolver.delete(Calls.CONTENT_URI, null, null); true } catch (_: Exception) { false }

    fun deleteIds(ctx: Context, ids: List<Long>): Boolean {
        if (ids.isEmpty()) return true
        return try {
            ids.chunked(200).forEach { ch ->
                ctx.contentResolver.delete(Calls.CONTENT_URI, "${Calls._ID} IN (${ch.joinToString(",")})", null)
            }
            true
        } catch (_: Exception) { false }
    }

    fun deleteNumber(ctx: Context, number: String): Boolean {
        val k = Prefs.key(number); if (k.isEmpty()) return false
        return try { ctx.contentResolver.delete(Calls.CONTENT_URI, "${Calls.NUMBER} LIKE ?", arrayOf("%$k")); true } catch (_: Exception) { false }
    }

    fun markMissedRead(ctx: Context) {
        try {
            val v = ContentValues().apply { put(Calls.NEW, 0); put(Calls.IS_READ, 1) }
            ctx.contentResolver.update(Calls.CONTENT_URI, v, "${Calls.TYPE}=? AND ${Calls.NEW}=1", arrayOf(Calls.MISSED_TYPE.toString()))
        } catch (_: Exception) { }
    }

    fun lastCall(ctx: Context, number: String?): CallItem? = if (number.isNullOrBlank()) null else calls(ctx, number, 1).firstOrNull()

    // ---------------- Anwani (Contacts) ----------------
    fun contacts(ctx: Context): List<Contact> {
        data class M(val id: Long, val lookup: String, var name: String, var alt: String, val nums: LinkedHashMap<String, String>,
                     var photo: String?, var starred: Boolean, var ring: String?)
        val map = LinkedHashMap<Long, M>()
        val proj = arrayOf(
            ContactsContract.Data.CONTACT_ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY, Phone.NUMBER,
            ContactsContract.Contacts.PHOTO_THUMBNAIL_URI, ContactsContract.Contacts.STARRED,
            ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.CUSTOM_RINGTONE,
            ContactsContract.Contacts.DISPLAY_NAME_ALTERNATIVE
        )
        try {
            ctx.contentResolver.query(Phone.CONTENT_URI, proj, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val id = c.getLong(0)
                    val num = c.getString(2)
                    if (num != null) {
                        val m = map.getOrPut(id) {
                            val n = c.getString(1) ?: num
                            M(id, c.getString(5) ?: "", n, c.getString(7) ?: n, LinkedHashMap(), c.getString(3), c.getInt(4) == 1, c.getString(6))
                        }
                        val k = Prefs.key(num)
                        if (k.isNotEmpty() && !m.nums.containsKey(k)) m.nums[k] = num
                    }
                }
            }
        } catch (_: Exception) { }
        val nameLast = Prefs.str("name_fmt", "first") == "last"
        val sortLast = Prefs.str("sort", "first") == "last"
        val list = map.values.map {
            Contact(it.id, it.lookup, if (nameLast) it.alt else it.name, if (nameLast) it.name else it.alt,
                it.nums.values.toList(), it.photo, it.starred, it.ring)
        }
        return list.sortedBy { (if (sortLast xor nameLast) it.altName else it.name).lowercase() }
    }

    private val hitCache = LruCache<String, Hit>(200)
    fun clearCache() = hitCache.evictAll()

    /** Inatafuta jina la mwenye namba kwenye Contacts. */
    fun lookup(ctx: Context, number: String?): Hit? {
        if (number.isNullOrBlank()) return null
        val k = Prefs.key(number)
        hitCache.get(k)?.let { return it }
        return try {
            val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
            ctx.contentResolver.query(
                uri, arrayOf(ContactsContract.PhoneLookup._ID, ContactsContract.PhoneLookup.DISPLAY_NAME,
                    ContactsContract.PhoneLookup.PHOTO_THUMBNAIL_URI, ContactsContract.PhoneLookup.LOOKUP_KEY), null, null, null
            )?.use { c ->
                if (c.moveToFirst()) Hit(c.getLong(0), c.getString(3) ?: "", c.getString(1) ?: number, c.getString(2)) else null
            }?.also { hitCache.put(k, it) }
        } catch (_: Exception) { null }
    }

    /** Anwani ya makazi iliyohifadhiwa kwenye Contacts (kama ipo). */
    fun address(ctx: Context, contactId: Long?): Loc? {
        if (contactId == null) return null
        return try {
            ctx.contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                arrayOf(StructuredPostal.REGION, StructuredPostal.CITY, StructuredPostal.NEIGHBORHOOD, StructuredPostal.STREET),
                "${ContactsContract.Data.CONTACT_ID}=? AND ${ContactsContract.Data.MIMETYPE}=?",
                arrayOf(contactId.toString(), StructuredPostal.CONTENT_ITEM_TYPE), null
            )?.use { c ->
                if (c.moveToFirst()) Loc(c.getString(0) ?: "", c.getString(1) ?: "", c.getString(2) ?: c.getString(3) ?: "").takeIf { !it.isEmpty() } else null
            }
        } catch (_: Exception) { null }
    }

    fun setStarred(ctx: Context, id: Long, starred: Boolean): Boolean = try {
        val v = ContentValues().apply { put(ContactsContract.Contacts.STARRED, if (starred) 1 else 0) }
        ctx.contentResolver.update(ContactsContract.Contacts.CONTENT_URI, v, "${ContactsContract.Contacts._ID}=?", arrayOf(id.toString())) > 0
    } catch (_: Exception) { false }

    fun setRingtone(ctx: Context, id: Long, uri: String?): Boolean = try {
        val v = ContentValues().apply { put(ContactsContract.Contacts.CUSTOM_RINGTONE, uri) }
        ctx.contentResolver.update(ContactsContract.Contacts.CONTENT_URI, v, "${ContactsContract.Contacts._ID}=?", arrayOf(id.toString())) > 0
    } catch (_: Exception) { false }

    fun contactUri(c: Contact): Uri = ContactsContract.Contacts.getLookupUri(c.id, c.lookup)

    // ---------------- SMS ya mwisho ----------------
    fun lastSms(ctx: Context, number: String?): SmsLast? {
        val k = Prefs.key(number); if (k.length < 6) return null
        return try {
            ctx.contentResolver.query(
                Uri.parse("content://sms"), arrayOf("body", "date", "type"), "address LIKE ?", arrayOf("%$k"), "date DESC"
            )?.use { c -> if (c.moveToFirst()) SmsLast(c.getString(0) ?: "", c.getLong(1), c.getInt(2) == 2) else null }
        } catch (_: Exception) { null }
    }
}

/** Picha ndogo za anwani. */
object Photos {
    private val cache = LruCache<String, ImageBitmap>(80)
    fun load(ctx: Context, uri: String): ImageBitmap? {
        cache.get(uri)?.let { return it }
        return try {
            ctx.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()?.also { cache.put(uri, it) }
        } catch (_: Exception) { null }
    }
}

/** Namba zilizozuiwa: orodha ya mfumo (inahitaji Mac-Call iwe app ya simu ya msingi) + orodha ya ndani. */
object Blocker {
    fun can(ctx: Context): Boolean = try { BlockedNumberContract.canCurrentUserBlockNumbers(ctx) } catch (_: Exception) { false }

    fun list(ctx: Context): List<Pair<Long, String>> {
        val out = ArrayList<Pair<Long, String>>()
        try {
            ctx.contentResolver.query(
                BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                arrayOf(BlockedNumberContract.BlockedNumbers.COLUMN_ID, BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER),
                null, null, null
            )?.use { c -> while (c.moveToNext()) out += c.getLong(0) to (c.getString(1) ?: "") }
        } catch (_: Exception) { }
        val sys = out.map { Prefs.key(it.second) }.toSet()
        Prefs.set("blocked_local").filter { it !in sys }.forEach { out += -1L to "0$it" }
        return out
    }

    fun isBlocked(ctx: Context, n: String?): Boolean {
        if (n.isNullOrBlank()) return false
        if (Prefs.key(n) in Prefs.set("blocked_local")) return true
        return try { BlockedNumberContract.isBlocked(ctx, n) } catch (_: Exception) { false }
    }

    fun block(ctx: Context, n: String): Boolean {
        val ok = try {
            val v = ContentValues().apply { put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, n) }
            ctx.contentResolver.insert(BlockedNumberContract.BlockedNumbers.CONTENT_URI, v) != null
        } catch (_: Exception) { false }
        if (!ok) Prefs.putSet("blocked_local", Prefs.set("blocked_local") + Prefs.key(n))
        Store.bump()
        return true
    }

    fun unblock(ctx: Context, n: String) {
        try { BlockedNumberContract.unblock(ctx, n) } catch (_: Exception) { }
        Prefs.putSet("blocked_local", Prefs.set("blocked_local") - Prefs.key(n))
        Store.bump()
    }
}

/** Data inayoonyeshwa kwenye skrini. */
object Store {
    val calls = mutableStateOf<List<CallItem>>(emptyList())
    val contacts = mutableStateOf<List<Contact>>(emptyList())
    val byKey = mutableStateOf<Map<String, Contact>>(emptyMap())
    val rev = mutableStateOf(0)
    fun bump() { rev.value = rev.value + 1 }

    fun reload(ctx: Context) {
        Repo.clearCache()
        val c = Repo.contacts(ctx)
        val m = HashMap<String, Contact>()
        c.forEach { ct -> ct.numbers.forEach { m[Prefs.key(it)] = ct } }
        val l = Repo.calls(ctx)
        contacts.value = c
        byKey.value = m
        calls.value = l
        bump()
    }
}
