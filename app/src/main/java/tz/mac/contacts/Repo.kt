package tz.mac.contacts

import android.content.ContentProviderOperation
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.ContactsContract.AggregationExceptions
import android.provider.ContactsContract.CommonDataKinds.*
import android.provider.ContactsContract.Contacts
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import android.util.LruCache
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.text.Collator
import java.util.Locale

data class Acc(val name: String?, val type: String?) {
    fun android() = android.accounts.Account(name ?: "", type ?: "")
    val google get() = type == GOOGLE
    val sim get() = type?.contains("sim", true) == true
    companion object { const val GOOGLE = "com.google" }
}
data class Raw(val id: Long, val contact: Long, val acc: Acc)
data class Contact(
    val id: Long, val lookup: String, val name: String, val photo: String?, val starred: Boolean,
    val phones: List<String>, val emails: List<String>, val org: String, val groups: Set<Long>,
    val bday: String?, val raws: List<Raw>
) {
    val keys: Set<String> by lazy { phones.map { Prefs.key(it) }.filter { it.length >= 6 }.toSet() }
    val inGoogle get() = raws.any { it.acc.google }
}
/** Lebo: jina moja linaweza kuwa kwenye akaunti kadhaa. */
data class Label(val title: String, val ids: Map<Acc, Long>)

enum class K { PHONE, EMAIL, ADDRESS, ORG, EVENT, WEB, NOTE }
data class Row(val id: Long, val raw: Long, val kind: K, val value: String, val type: Int, val label: String, val extra: String = "")
/** Kipengele kimoja kwenye fomu. id = null ni kipya. */
data class Field(val id: Long?, val kind: K, val value: String, val type: Int, val extra: String = "")

object Repo {
    private val MIME = mapOf(
        K.PHONE to Phone.CONTENT_ITEM_TYPE, K.EMAIL to Email.CONTENT_ITEM_TYPE, K.ADDRESS to StructuredPostal.CONTENT_ITEM_TYPE,
        K.ORG to Organization.CONTENT_ITEM_TYPE, K.EVENT to Event.CONTENT_ITEM_TYPE, K.WEB to Website.CONTENT_ITEM_TYPE, K.NOTE to Note.CONTENT_ITEM_TYPE)
    private val READ_ONLY = listOf("whatsapp", "telegram", "facebook", "viber", "tachyon", "skype", "imo", "signal", "securesms", "truecaller", "instagram", "linkedin")
    fun writable(a: Acc) = a.type == null || READ_ONLY.none { a.type.contains(it, true) }

    private inline fun Cursor?.each(f: (Cursor) -> Unit) { this?.use { while (it.moveToNext()) f(it) } }

    // ---------- Kusoma ----------
    fun load(c: Context): List<Contact> {
        val cr = c.contentResolver
        val raws = HashMap<Long, MutableList<Raw>>()
        cr.query(RawContacts.CONTENT_URI, arrayOf(RawContacts._ID, RawContacts.CONTACT_ID, RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE),
            "${RawContacts.DELETED}=0", null, null).each { raws.getOrPut(it.getLong(1)) { ArrayList(1) }.add(Raw(it.getLong(0), it.getLong(1), Acc(it.getString(2), it.getString(3)))) }
        class B { val ph = LinkedHashMap<String, String>(); val em = LinkedHashSet<String>(); var org = ""; val gr = HashSet<Long>(); var bd: String? = null }
        val m = HashMap<Long, B>()
        cr.query(Data.CONTENT_URI, arrayOf(Data.CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA4),
            "${Data.MIMETYPE} IN (?,?,?,?,?)", arrayOf(Phone.CONTENT_ITEM_TYPE, Email.CONTENT_ITEM_TYPE, Organization.CONTENT_ITEM_TYPE,
                GroupMembership.CONTENT_ITEM_TYPE, Event.CONTENT_ITEM_TYPE), "${Data.IS_SUPER_PRIMARY} DESC, ${Data._ID}").each {
            val v = it.getString(2)
            val b = m.getOrPut(it.getLong(0)) { B() }
            when (it.getString(1)) {
                Phone.CONTENT_ITEM_TYPE -> if (!v.isNullOrBlank()) b.ph.putIfAbsent(Prefs.key(v).ifEmpty { v }, v)
                Email.CONTENT_ITEM_TYPE -> if (!v.isNullOrBlank()) b.em.add(v)
                Organization.CONTENT_ITEM_TYPE -> if (b.org.isEmpty()) b.org = listOfNotNull(it.getString(4), v).filter { s -> s.isNotBlank() }.joinToString(" · ")
                GroupMembership.CONTENT_ITEM_TYPE -> b.gr.add(it.getLong(2))
                Event.CONTENT_ITEM_TYPE -> if (it.getInt(3) == Event.TYPE_BIRTHDAY) b.bd = v
            }
        }
        val out = ArrayList<Contact>()
        cr.query(Contacts.CONTENT_URI, arrayOf(Contacts._ID, Contacts.LOOKUP_KEY, Contacts.DISPLAY_NAME_PRIMARY, Contacts.PHOTO_THUMBNAIL_URI, Contacts.STARRED),
            null, null, null).each {
            val id = it.getLong(0); val b = m[id]
            out.add(Contact(id, it.getString(1) ?: "", it.getString(2) ?: "", it.getString(3), it.getInt(4) == 1,
                b?.ph?.values?.toList() ?: emptyList(), b?.em?.toList() ?: emptyList(), b?.org ?: "", b?.gr ?: emptySet(), b?.bd, raws[id] ?: emptyList()))
        }
        return sort(out)
    }

    fun sortName(n: String): String = if (!Prefs.byLast.value) n.trim() else n.trim().let { val i = it.lastIndexOf(' '); if (i < 0) it else it.substring(i + 1) + " " + it.substring(0, i) }
    fun letter(c: Contact): String { val ch = sortName(c.name).firstOrNull() ?: '#'; return if (ch.isLetter()) ch.uppercase() else "#" }
    fun sort(l: List<Contact>): List<Contact> {
        val col = Collator.getInstance(Locale.ROOT).apply { strength = Collator.PRIMARY }
        return l.map { Triple(if (letter(it) == "#") 1 else 0, col.getCollationKey(sortName(it.name)), it) }
            .sortedWith(compareBy<Triple<Int, java.text.CollationKey, Contact>> { it.first }.thenBy { it.second }).map { it.third }
    }

    fun rows(c: Context, contactId: Long): List<Row> {
        val out = ArrayList<Row>()
        c.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID, Data.RAW_CONTACT_ID, Data.MIMETYPE, Data.DATA1, Data.DATA2, Data.DATA3, Data.DATA4),
            "${Data.CONTACT_ID}=?", arrayOf(contactId.toString()), Data._ID).each {
            val kind = MIME.entries.firstOrNull { e -> e.value == it.getString(2) }?.key ?: return@each
            val v = it.getString(3) ?: ""; val type = it.getInt(4); val lb = it.getString(5)
            val ex = if (kind == K.ORG) it.getString(6) ?: "" else ""
            if (v.isBlank() && ex.isBlank()) return@each
            out.add(Row(it.getLong(0), it.getLong(1), kind, v, type, typeLabel(c, kind, type, lb), ex))
        }
        return out
    }

    fun types(k: K): List<Int> = when (k) {
        K.PHONE -> listOf(Phone.TYPE_MOBILE, Phone.TYPE_HOME, Phone.TYPE_WORK, Phone.TYPE_MAIN, Phone.TYPE_OTHER)
        K.EMAIL -> listOf(Email.TYPE_HOME, Email.TYPE_WORK, Email.TYPE_OTHER)
        K.ADDRESS -> listOf(StructuredPostal.TYPE_HOME, StructuredPostal.TYPE_WORK, StructuredPostal.TYPE_OTHER)
        K.EVENT -> listOf(Event.TYPE_BIRTHDAY, Event.TYPE_ANNIVERSARY, Event.TYPE_OTHER)
        else -> listOf(0)
    }
    fun typeLabel(c: Context, k: K, type: Int, custom: String? = null): String {
        if (type == 0 && !custom.isNullOrBlank()) return custom
        return when (k) {
            K.PHONE -> when (type) { Phone.TYPE_MOBILE -> t("Simu", "Mobile"); Phone.TYPE_HOME -> t("Nyumbani", "Home"); Phone.TYPE_WORK -> t("Kazini", "Work"); Phone.TYPE_MAIN -> t("Kuu", "Main"); Phone.TYPE_OTHER -> t("Nyingine", "Other")
                else -> Phone.getTypeLabel(c.resources, type, custom ?: "").toString() }
            K.EMAIL -> when (type) { Email.TYPE_HOME -> t("Binafsi", "Personal"); Email.TYPE_WORK -> t("Kazini", "Work"); else -> t("Barua pepe", "Email") }
            K.ADDRESS -> when (type) { StructuredPostal.TYPE_HOME -> t("Nyumbani", "Home"); StructuredPostal.TYPE_WORK -> t("Kazini", "Work"); else -> t("Anwani", "Address") }
            K.EVENT -> when (type) { Event.TYPE_BIRTHDAY -> t("Kuzaliwa", "Birthday"); Event.TYPE_ANNIVERSARY -> t("Kumbukumbu", "Anniversary"); else -> t("Tarehe", "Date") }
            K.ORG -> t("Kazi", "Work"); K.WEB -> t("Tovuti", "Website"); K.NOTE -> t("Maelezo", "Note")
        }
    }

    private val cache = LruCache<String, ImageBitmap>(200)
    fun thumb(c: Context, uri: String): ImageBitmap? = cache[uri] ?: try {
        c.contentResolver.openInputStream(Uri.parse(uri))?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()?.also { cache.put(uri, it) }
    } catch (_: Exception) { null }
    fun bigPhoto(c: Context, k: Contact): ImageBitmap? = try {
        Contacts.openContactPhotoInputStream(c.contentResolver, uri(k), true)?.use { BitmapFactory.decodeStream(it) }?.asImageBitmap()
    } catch (_: Exception) { null }
    fun clearPhotos() = cache.evictAll()
    fun uri(k: Contact): Uri = Contacts.getLookupUri(k.id, k.lookup)
    fun idFrom(c: Context, u: Uri): Long? = try {
        if (u.pathSegments.firstOrNull() == "raw_contacts") c.contentResolver.query(u, arrayOf(RawContacts.CONTACT_ID), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
        else c.contentResolver.query(u, arrayOf(Contacts._ID), null, null, null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
    } catch (_: Exception) { null }

    // ---------- Akaunti ----------
    /** Akaunti za Google zinazoonekana kwenye anwani, pamoja na uliyoichagua. */
    fun accounts(c: Context): List<Acc> {
        val s = LinkedHashSet<Acc>()
        Prefs.account.value?.let { s.add(it) }
        try { c.contentResolver.query(ContactsContract.Settings.CONTENT_URI, arrayOf(ContactsContract.Settings.ACCOUNT_NAME, ContactsContract.Settings.ACCOUNT_TYPE), null, null, null)
            .each { if (it.getString(1) == Acc.GOOGLE) s.add(Acc(it.getString(0), it.getString(1))) } } catch (_: Exception) { }
        try { c.contentResolver.query(RawContacts.CONTENT_URI, arrayOf(RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE), "${RawContacts.ACCOUNT_TYPE}=? AND ${RawContacts.DELETED}=0", arrayOf(Acc.GOOGLE), null)
            .each { s.add(Acc(it.getString(0), it.getString(1))) } } catch (_: Exception) { }
        return s.filter { it.google }
    }
    fun syncOn(a: Acc): Boolean = try { ContentResolver.getMasterSyncAutomatically() && ContentResolver.getSyncAutomatically(a.android(), ContactsContract.AUTHORITY) } catch (_: Exception) { true }
    fun sync(a: Acc?) {
        if (a == null || !a.google) return
        try { ContentResolver.requestSync(a.android(), ContactsContract.AUTHORITY, Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true); putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true) }) } catch (_: Exception) { }
    }

    // ---------- Kuandika ----------
    private fun values(f: Field) = ContentValues().apply {
        put(Data.MIMETYPE, MIME[f.kind])
        when (f.kind) {
            K.ORG -> { put(Organization.COMPANY, f.value); put(Organization.TITLE, f.extra); put(Organization.TYPE, Organization.TYPE_WORK) }
            K.WEB, K.NOTE -> put(Data.DATA1, f.value)
            else -> { put(Data.DATA1, f.value); if (f.type != 0) put(Data.DATA2, f.type) }
        }
    }
    private fun blank(f: Field) = f.value.isBlank() && f.extra.isBlank()

    /** Mtu mpya. Hurudisha raw id. */
    fun insert(c: Context, acc: Acc?, name: String, fields: List<Field>, photo: ByteArray? = null, starred: Boolean = false, labels: Collection<String> = emptyList()): Long {
        val groups = labels.mapNotNull { groupId(c, acc, it) }
        val ops = ArrayList<ContentProviderOperation>()
        ops.add(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_NAME, acc?.name).withValue(RawContacts.ACCOUNT_TYPE, acc?.type)
            .withValue(RawContacts.STARRED, if (starred) 1 else 0).build())
        fun data(v: ContentValues) = ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0).withValues(v).build())
        data(ContentValues().apply { put(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE); put(StructuredName.DISPLAY_NAME, name.trim()) })
        fields.filterNot(::blank).forEach { data(values(it)) }
        if (photo != null) data(ContentValues().apply { put(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE); put(Photo.PHOTO, photo) })
        groups.forEach { g -> data(ContentValues().apply { put(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE); put(GroupMembership.GROUP_ROW_ID, g) }) }
        val r = c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        return ContentUris.parseId(r[0].uri!!)
    }

    /** Kuhariri: hubadilisha safu zilizobadilika tu; taarifa nyingine za mtu hazifutwi. photo: null = usiguse, tupu = ondoa. */
    fun update(c: Context, k: Contact, name: String, fields: List<Field>, removed: Collection<Long>, before: List<Row>, photo: ByteArray?, labels: Set<String>, all: List<Label>) {
        val mine = k.raws.filter { writable(it.acc) }
        val main = mine.firstOrNull { it.acc.google } ?: mine.firstOrNull() ?: error(t("Mtu huyu hawezi kuhaririwa hapa.", "This contact is read-only."))
        val ops = ArrayList<ContentProviderOperation>()
        if (name.trim() != k.name.trim()) mine.forEach { r ->
            val row = c.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID), "${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf(r.id.toString(), StructuredName.CONTENT_ITEM_TYPE), null)?.use { if (it.moveToFirst()) it.getLong(0) else null }
            ops.add((if (row != null) ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, row))
                else ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, r.id).withValue(Data.MIMETYPE, StructuredName.CONTENT_ITEM_TYPE))
                .withValue(StructuredName.DISPLAY_NAME, name.trim()).build())
        }
        removed.forEach { ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, it)).build()) }
        fields.forEach { f ->
            val old = before.firstOrNull { it.id == f.id }
            when {
                f.id == null -> if (!blank(f)) ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, main.id).withValues(values(f)).build())
                blank(f) -> ops.add(ContentProviderOperation.newDelete(ContentUris.withAppendedId(Data.CONTENT_URI, f.id)).build())
                old == null || old.value != f.value || old.type != f.type || old.extra != f.extra ->
                    ops.add(ContentProviderOperation.newUpdate(ContentUris.withAppendedId(Data.CONTENT_URI, f.id)).withValues(values(f).apply { remove(Data.MIMETYPE) }).build())
            }
        }
        if (photo != null) {
            mine.forEach { r -> ops.add(ContentProviderOperation.newDelete(Data.CONTENT_URI).withSelection("${Data.RAW_CONTACT_ID}=? AND ${Data.MIMETYPE}=?", arrayOf(r.id.toString(), Photo.CONTENT_ITEM_TYPE)).build()) }
            if (photo.isNotEmpty()) ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, main.id).withValue(Data.MIMETYPE, Photo.CONTENT_ITEM_TYPE)
                .withValue(Photo.PHOTO, photo).withValue(Data.IS_SUPER_PRIMARY, 1).build())
        }
        val had = all.filter { l -> l.ids.values.any { it in k.groups } }.map { it.title }.toSet()
        (labels - had).forEach { title -> groupId(c, main.acc, title)?.let { g -> ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, main.id)
            .withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, g).build()) } }
        (had - labels).forEach { title -> all.first { it.title == title }.ids.values.filter { it in k.groups }.forEach { g -> ops.add(leave(k.id, g)) } }
        if (ops.isNotEmpty()) c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
        clearPhotos(); sync(main.acc)
    }
    private fun leave(contact: Long, g: Long) = ContentProviderOperation.newDelete(Data.CONTENT_URI)
        .withSelection("${Data.CONTACT_ID}=? AND ${Data.MIMETYPE}=? AND ${Data.DATA1}=?", arrayOf(contact.toString(), GroupMembership.CONTENT_ITEM_TYPE, g.toString())).build()

    fun star(c: Context, k: Contact, on: Boolean) { c.contentResolver.update(Contacts.CONTENT_URI, ContentValues().apply { put(Contacts.STARRED, if (on) 1 else 0) }, "${Contacts._ID}=?", arrayOf(k.id.toString())) }
    fun ringtone(c: Context, k: Contact, u: Uri?) { c.contentResolver.update(Contacts.CONTENT_URI, ContentValues().apply { put(Contacts.CUSTOM_RINGTONE, u?.toString()) }, "${Contacts._ID}=?", arrayOf(k.id.toString())) }
    fun ringtoneOf(c: Context, k: Contact): String? = try { c.contentResolver.query(uri(k), arrayOf(Contacts.CUSTOM_RINGTONE), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } } catch (_: Exception) { null }

    /** Kufuta: nakala inaingia Pipa kwanza. Bila nakala hafutwi. */
    fun delete(c: Context, k: Contact): Boolean {
        if (!Trash.put(c, k)) return false
        return c.contentResolver.delete(uri(k), null, null) > 0
    }

    // ---------- Lebo ----------
    fun labels(c: Context): List<Label> {
        val m = LinkedHashMap<String, HashMap<Acc, Long>>()
        c.contentResolver.query(Groups.CONTENT_URI, arrayOf(Groups._ID, Groups.TITLE, Groups.ACCOUNT_NAME, Groups.ACCOUNT_TYPE, Groups.AUTO_ADD, Groups.FAVORITES, Groups.SYSTEM_ID),
            "${Groups.DELETED}=0", null, Groups.TITLE).each {
            val title = (it.getString(1) ?: "").removePrefix("System Group: ").trim()
            if (title.isEmpty() || it.getInt(4) == 1 || it.getInt(5) == 1 || title == "My Contacts" || title == "Starred in Android") return@each
            m.getOrPut(title) { HashMap() }[Acc(it.getString(2), it.getString(3))] = it.getLong(0)
        }
        return m.map { Label(it.key, it.value) }
    }
    fun groupId(c: Context, acc: Acc?, title: String): Long? {
        val a = acc ?: Acc(null, null)
        labels(c).firstOrNull { it.title.equals(title, true) }?.ids?.get(a)?.let { return it }
        return try { c.contentResolver.insert(Groups.CONTENT_URI, ContentValues().apply {
            put(Groups.TITLE, title); put(Groups.ACCOUNT_NAME, a.name); put(Groups.ACCOUNT_TYPE, a.type); put(Groups.GROUP_VISIBLE, 1) })?.let { ContentUris.parseId(it) } } catch (_: Exception) { null }
    }
    fun addTo(c: Context, title: String, ks: Collection<Contact>) {
        val ops = ArrayList<ContentProviderOperation>()
        val cache = HashMap<Acc, Long?>()
        ks.forEach { k -> val r = k.raws.filter { writable(it.acc) }.let { l -> l.firstOrNull { it.acc.google } ?: l.firstOrNull() } ?: return@forEach
            val g = cache.getOrPut(r.acc) { groupId(c, r.acc, title) } ?: return@forEach
            if (g !in k.groups) ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValue(Data.RAW_CONTACT_ID, r.id).withValue(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE).withValue(GroupMembership.GROUP_ROW_ID, g).build()) }
        ops.chunked(200).forEach { c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(it)) }
        cache.keys.forEach { sync(it) }
    }
    fun removeFrom(c: Context, l: Label, k: Contact) { val o = ArrayList(l.ids.values.filter { it in k.groups }.map { leave(k.id, it) }); if (o.isNotEmpty()) c.contentResolver.applyBatch(ContactsContract.AUTHORITY, o) }
    fun renameLabel(c: Context, l: Label, title: String) = l.ids.values.forEach { c.contentResolver.update(ContentUris.withAppendedId(Groups.CONTENT_URI, it), ContentValues().apply { put(Groups.TITLE, title) }, null, null) }
    fun deleteLabel(c: Context, l: Label) = l.ids.values.forEach { c.contentResolver.delete(ContentUris.withAppendedId(Groups.CONTENT_URI, it), null, null) }

    // ---------- Wanaojirudia ----------
    data class Dup(val list: List<Contact>, val sure: Boolean)
    fun norm(n: String) = n.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() || it == ' ' }.split(' ').filter { it.isNotEmpty() }.sorted().joinToString(" ")
    fun duplicates(all: List<Contact>): List<Dup> {
        val p = IntArray(all.size) { it }
        fun f(i: Int): Int { var x = i; while (p[x] != x) { p[x] = p[p[x]]; x = p[x] }; return x }
        val seen = HashMap<String, Int>()
        all.forEachIndexed { i, k ->
            val ks = k.keys.filter { it.length >= 9 }.map { "n$it" } + norm(k.name).takeIf { it.length > 3 && it.any { ch -> ch.isLetter() } }.let { listOfNotNull(it?.let { s -> "j$s" }) }
            ks.forEach { key -> seen[key]?.let { p[f(i)] = f(it) } ?: seen.put(key, i) }
        }
        return all.indices.groupBy { f(it) }.values.filter { it.size > 1 }.map { g ->
            val l = g.map { all[it] }
            val common = l.map { it.keys }.reduce { a, b -> a intersect b }.any { it.length >= 9 }
            val names = l.map { norm(it.name) }.filter { it.any { ch -> ch.isLetter() } }.distinct()
            Dup(l, common && names.size <= 1)
        }.sortedByDescending { it.sure }
    }
    /** Kuunganisha: Android inawaonyesha kama mtu mmoja; hakuna taarifa inayofutwa. */
    fun merge(c: Context, l: List<Contact>) {
        val r = l.flatMap { it.raws }.map { it.id }.distinct(); val ops = ArrayList<ContentProviderOperation>()
        for (i in r.indices) for (j in i + 1 until r.size) ops.add(link(r[i], r[j], AggregationExceptions.TYPE_KEEP_TOGETHER))
        ops.chunked(300).forEach { c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ArrayList(it)) }
    }
    fun split(c: Context, k: Contact) {
        val r = k.raws.map { it.id }; val ops = ArrayList<ContentProviderOperation>()
        for (i in r.indices) for (j in i + 1 until r.size) ops.add(link(r[i], r[j], AggregationExceptions.TYPE_KEEP_SEPARATE))
        c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)
    }
    private fun link(a: Long, b: Long, type: Int) = ContentProviderOperation.newUpdate(AggregationExceptions.CONTENT_URI)
        .withValue(AggregationExceptions.TYPE, type).withValue(AggregationExceptions.RAW_CONTACT_ID1, a).withValue(AggregationExceptions.RAW_CONTACT_ID2, b).build()

    // ---------- Kuhamisha kwenda Google ----------
    fun notInGoogle(all: List<Contact>) = all.filter { k -> !k.inGoogle && k.raws.any { writable(it.acc) } && (k.phones.isNotEmpty() || k.emails.isNotEmpty() || k.name.isNotBlank()) }
    /** Hunakili kwanza; ya zamani hufutwa tu baada ya nakala mpya kuthibitishwa. Ya SIM card haifutwi. */
    fun toGoogle(c: Context, acc: Acc, l: List<Contact>, step: (Int) -> Unit): Int {
        val cols = (1..15).map { "data$it" }
        var n = 0
        l.forEachIndexed { i, k ->
            try {
                val old = k.raws.filter { writable(it.acc) }
                val ops = arrayListOf(ContentProviderOperation.newInsert(RawContacts.CONTENT_URI).withValue(RawContacts.ACCOUNT_NAME, acc.name).withValue(RawContacts.ACCOUNT_TYPE, acc.type)
                    .withValue(RawContacts.STARRED, if (k.starred) 1 else 0).build())
                val seen = HashSet<String>(); var name = false; var count = 0
                old.forEach { r ->
                    c.contentResolver.query(Data.CONTENT_URI, arrayOf(Data.MIMETYPE) + cols, "${Data.RAW_CONTACT_ID}=?", arrayOf(r.id.toString()), null).each { q ->
                        val mime = q.getString(0) ?: return@each
                        if (!mime.startsWith("vnd.android.cursor.item/") || mime == GroupMembership.CONTENT_ITEM_TYPE) return@each
                        if (mime == StructuredName.CONTENT_ITEM_TYPE) { if (name) return@each; name = true }
                        val v = ContentValues().apply { put(Data.MIMETYPE, mime) }
                        cols.forEachIndexed { x, col -> val z = x + 1
                            when { q.isNull(z) -> Unit; q.getType(z) == Cursor.FIELD_TYPE_BLOB -> v.put(col, q.getBlob(z)); mime == Photo.CONTENT_ITEM_TYPE -> Unit; else -> v.put(col, q.getString(z)) } }
                        // Picha: chukua kubwa, si kijipicha
                        if (mime == Photo.CONTENT_ITEM_TYPE) try { Contacts.openContactPhotoInputStream(c.contentResolver, uri(k), true)?.use { it.readBytes() }?.takeIf { it.size in 100..900_000 }?.let { v.put(Photo.PHOTO, it) } } catch (_: Exception) { }
                        if (v.size() < 2 || (mime != Photo.CONTENT_ITEM_TYPE && !seen.add(mime + v.getAsString("data1")))) return@each
                        ops.add(ContentProviderOperation.newInsert(Data.CONTENT_URI).withValueBackReference(Data.RAW_CONTACT_ID, 0).withValues(v).build()); count++
                    }
                }
                if (count > 0) {
                    val id = ContentUris.parseId(c.contentResolver.applyBatch(ContactsContract.AUTHORITY, ops)[0].uri!!)
                    val got = c.contentResolver.query(Data.CONTENT_URI, arrayOf(Data._ID), "${Data.RAW_CONTACT_ID}=?", arrayOf(id.toString()), null)?.use { it.count } ?: 0
                    if (got >= count) {
                        n++
                        old.forEach { r -> if (r.acc.sim) c.contentResolver.applyBatch(ContactsContract.AUTHORITY, arrayListOf(link(r.id, id, AggregationExceptions.TYPE_KEEP_TOGETHER)))
                            else c.contentResolver.delete(ContentUris.withAppendedId(RawContacts.CONTENT_URI, r.id), null, null) }
                    }
                }
            } catch (_: Exception) { }
            step(i + 1)
        }
        sync(acc); return n
    }
}

/** Orodha inayotumika na skrini zote. */
object Store {
    val contacts = mutableStateOf<List<Contact>>(emptyList())
    val labels = mutableStateOf<List<Label>>(emptyList())
    val loaded = mutableStateOf(false)
    val index = mutableStateOf<Map<String, Contact>>(emptyMap())
    @Synchronized fun reload(c: Context) {
        val l = try { Repo.load(c) } catch (_: Exception) { return }
        val g = try { Repo.labels(c) } catch (_: Exception) { emptyList() }
        val ix = HashMap<String, Contact>(); l.forEach { k -> k.keys.forEach { ix.putIfAbsent(it, k) } }
        index.value = ix; labels.value = g; contacts.value = l; loaded.value = true
    }
    fun find(number: String?) = index.value[Prefs.key(number)]
}
