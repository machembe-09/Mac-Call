@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)

package tz.mac.contacts.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.*
import tz.mac.contacts.*

@Composable fun rememberPerson(id: Long): Contact? { val l = Store.contacts.value; val raws = remember { mutableStateOf<Set<Long>>(emptySet()) }
    // Android inaweza kubadilisha id baada ya kuhariri; mtafute kwa raw id zake
    val k = l.firstOrNull { it.id == id } ?: l.firstOrNull { x -> x.raws.any { it.id in raws.value } }
    LaunchedEffect(k) { if (k != null) raws.value = k.raws.map { it.id }.toSet() }; return k }

@Composable fun QrBox(text: String, size: Dp) { val m = remember(text) { try { com.google.zxing.qrcode.QRCodeWriter().encode(text, com.google.zxing.BarcodeFormat.QR_CODE, 0, 0, mapOf(com.google.zxing.EncodeHintType.CHARACTER_SET to "UTF-8", com.google.zxing.EncodeHintType.MARGIN to 2)) } catch (_: Exception) { null } }
    if (m != null) Canvas(Modifier.size(size).clip(RoundedCornerShape(20.dp)).background(Color.White)) { val s = this.size.width / m.width; for (y in 0 until m.height) for (x in 0 until m.width) if (m[x, y]) drawRect(BrandNavy, androidx.compose.ui.geometry.Offset(x * s, y * s), androidx.compose.ui.geometry.Size(s + .6f, s + .6f)) } }
private fun e(s: String) = s.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\n", "\\n")
fun card(name: String, phones: List<String>, emails: List<String> = emptyList(), org: String = "") = buildString { append("BEGIN:VCARD\nVERSION:3.0\nN:;${e(name)};;;\nFN:${e(name)}\n"); phones.forEach { append("TEL;TYPE=CELL:$it\n") }; emails.forEach { append("EMAIL:$it\n") }; if (org.isNotBlank()) append("ORG:${e(org)}\n"); append("END:VCARD") }

/** Ikoni halisi ya app iliyosakinishwa kwenye simu, ikijaza kitufe chetu; null kama app haipo. */
fun appIcon(c: Context, p: String, px: Int): ImageBitmap? = try { val d = c.packageManager.getApplicationIcon(p); val b = android.graphics.Bitmap.createBitmap(px, px, android.graphics.Bitmap.Config.ARGB_8888); val cv = android.graphics.Canvas(b)
    if (d is android.graphics.drawable.AdaptiveIconDrawable) { val o = px / 4; listOf(d.background, d.foreground).forEach { if (it != null) { it.setBounds(-o, -o, px + o, px + o); it.draw(cv) } } } else { d.setBounds(0, 0, px, px); d.draw(cv) }
    b.asImageBitmap() } catch (_: Exception) { null }
@Composable fun waIcon(): ImageBitmap? { val c = LocalContext.current; val px = with(LocalDensity.current) { 54.dp.roundToPx() }; return remember(px) { waPkg(c)?.let { appIcon(c, it, px) } } }

@Composable fun Act(icon: ImageVector, label: String, color: Color, img: ImageBitmap? = null, on: () -> Unit) = Column(Modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = on).padding(8.dp).widthIn(min = 64.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(54.dp).clip(RoundedCornerShape(19.dp)).background(color), contentAlignment = Alignment.Center) { if (img != null) Image(img, null, Modifier.fillMaxSize()) else Icon(icon, null, tint = Color.White, modifier = Modifier.size(25.dp)) }; Text(label, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelLarge) }

@Composable fun PersonScreen(id: Long) {
    val c = LocalContext.current; val k = rememberPerson(id); val clip = LocalClipboardManager.current
    if (k == null) { Page("") { p -> Box(Modifier.padding(p)) { if (Store.loaded.value) Empty(Icons.Filled.PersonOff, t("Mtu huyu hayupo tena", "This contact no longer exists"), t("Huenda amefutwa.", "It may have been deleted.")) } }; return }
    val rows by produceState(emptyList<Row>(), k) { value = withContext(Dispatchers.IO) { Repo.rows(c, k.id) } }
    val big by produceState<ImageBitmap?>(null, k.id, k.photo) { value = if (k.photo != null) withContext(Dispatchers.IO) { Repo.bigPhoto(c, k) } else null }
    val biz = remember(k, Pos.people.value) { Pos.find(k.keys) }; val pick = Nav.pick.value == Pick.PHONE
    var menu by remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }; var qr by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val phones = rows.filter { it.kind == K.PHONE }.distinctBy { Prefs.key(it.value) }
    fun num(f: (String) -> Unit) { when (k.phones.size) { 0 -> toast(c, t("Mtu huyu hana namba.", "No phone number.")); 1 -> f(k.phones[0]); else -> ask = f } }
    val ring = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r -> if (r.resultCode == android.app.Activity.RESULT_OK) { @Suppress("DEPRECATION") val u = r.data?.getParcelableExtra<Uri>(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI); Work.quick(c) { Repo.ringtone(c, k, u); t("Mlio umewekwa", "Ringtone set") } } }
    val col = tint(k.name)
    LazyColumn(contentPadding = PaddingValues(bottom = 40.dp)) {
        item { Box(Modifier.fillMaxWidth().height(if (big != null) 380.dp else 280.dp).clip(RoundedCornerShape(bottomStart = 36.dp, bottomEnd = 36.dp)).background(Brush.linearGradient(listOf(lerp(col, Color.White, .12f), col, lerp(col, Color.Black, .45f))))) {
            big?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(.42f), .35f to Color.Transparent, .55f to Color.Transparent, 1f to Color.Black.copy(.72f))))
            Row(Modifier.statusBarsPadding().padding(4.dp), verticalAlignment = Alignment.CenterVertically) { IconButton({ Nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Rudi", "Back"), tint = Color.White) }; Spacer(Modifier.weight(1f))
                IconButton({ Work.quick(c) { Repo.star(c, k, !k.starred); null } }) { Icon(if (k.starred) Icons.Filled.Star else Icons.Filled.StarBorder, t("Kipendwa", "Favorite"), tint = if (k.starred) Gold else Color.White) }
                IconButton({ Nav.go(Form(k.id)) }) { Icon(Icons.Filled.Edit, t("Hariri", "Edit"), tint = Color.White) }
                Box { IconButton({ menu = true }) { Icon(Icons.Filled.MoreVert, t("Zaidi", "More"), tint = Color.White) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text(t("Shiriki", "Share")) }, { menu = false; Work.quick(c) { val f = java.io.File(c.cacheDir, "share").apply { mkdirs() }.resolve(k.name.filter { it.isLetterOrDigit() || it == ' ' }.ifBlank { "mtu" } + ".vcf"); val b = Vcf.of(c, k) ?: error(t("Imeshindikana.", "Failed.")); f.writeBytes(b); shareFile(c, f); null } }, leadingIcon = { Icon(Icons.Filled.Share, null) })
                        DropdownMenuItem({ Text(t("Mlio wake wa simu", "Ringtone")) }, { menu = false; try { ring.launch(Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_RINGTONE).putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Repo.ringtoneOf(c, k)?.let { Uri.parse(it) })) } catch (_: Exception) { } }, leadingIcon = { Icon(Icons.Filled.MusicNote, null) })
                        if (k.raws.size > 1) DropdownMenuItem({ Text(t("Tenganisha waliounganishwa", "Separate merged")) }, { menu = false; Nav.pop(); Work.quick(c) { Repo.split(c, k); t("Wametenganishwa", "Separated") } }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallSplit, null) })
                        DropdownMenuItem({ Text(t("Futa", "Delete"), color = MaterialTheme.colorScheme.error) }, { menu = false; del = true }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) }) } } }
            if (big == null) Text(initials(k.name), Modifier.align(Alignment.Center).padding(bottom = 10.dp), color = Color.White.copy(.92f), fontSize = 84.sp, fontWeight = FontWeight.Black)
            Column(Modifier.align(Alignment.BottomStart).padding(22.dp)) { Text(k.name.ifBlank { k.phones.firstOrNull() ?: "" }, color = Color.White, fontSize = 29.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold); if (k.org.isNotBlank()) Text(k.org, color = Color.White.copy(.88f)) } } }
        item { Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            Act(Icons.Filled.Call, t("Piga", "Call"), CallGreen) { num { call(c, it) } }; Act(Icons.AutoMirrored.Filled.Message, "SMS", BrandBlue.let { if (MaterialTheme.colorScheme.background.luminance() < .2f) Color(0xFF2B5FD0) else it }) { num { sms(c, it) } }
            Act(Icons.AutoMirrored.Filled.Chat, "WhatsApp", Color(0xFF0B7A5A), waIcon()) { num { whatsapp(c, it) } }; Act(Icons.Filled.QrCode2, "QR", Color(0xFF5B6785)) { qr = true } } }
        biz.filter { it.kind == BK.CUSTOMER }.take(1).forEach { b -> item { Card_ { Line(Icons.Filled.Storefront, if (b.debt > 0) t("Anadaiwa ", "Owes ") + money(b.debt) else t("Mteja asiye na deni", "Customer with no debt"), t("Mteja wa Mac POS", "Mac POS customer") + (if (b.debt > 0 && b.since.isNotBlank()) t(", deni tangu ", ", since ") + day(b.since) else ""), if (b.debt > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary) } } }
        biz.filter { it.kind != BK.CUSTOMER }.let { o -> if (o.isNotEmpty()) item { Card_ { o.forEach { b -> Line(if (b.kind == BK.STAFF) Icons.Filled.Badge else if (b.kind == BK.SUPPLIER) Icons.Filled.LocalShipping else Icons.Filled.AccountBalanceWallet, b.kind.title(), b.sub) } } } }
        if (phones.isNotEmpty()) item { Card_ { phones.forEach { r -> Line(Icons.Filled.Phone, pretty(r.value), r.label, MaterialTheme.colorScheme.secondary, if (pick) null else ({ Row { IconButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(r.value)); toast(c, t("Imenakiliwa", "Copied")) }) { Icon(Icons.Filled.ContentCopy, t("Nakili", "Copy"), Modifier.size(19.dp)) }; IconButton({ sms(c, r.value) }) { Icon(Icons.AutoMirrored.Filled.Message, "SMS", Modifier.size(21.dp)) } } })) {
            if (pick) Nav.onPick(android.content.ContentUris.withAppendedId(android.provider.ContactsContract.Data.CONTENT_URI, r.id)) else call(c, r.value) } } } }
        val rest = rows.filter { it.kind != K.PHONE }.distinctBy { it.kind to it.value.lowercase() }
        if (rest.isNotEmpty()) item { Card_ { rest.forEach { r -> when (r.kind) {
            K.EMAIL -> Line(Icons.Filled.Email, r.value, r.label) { start(c, Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", r.value, null))) }
            K.ADDRESS -> Line(Icons.Filled.Place, r.value, r.label) { start(c, Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(r.value)))) }
            K.EVENT -> Line(Icons.Filled.Cake, day(r.value), r.label + (Bday.next(r.value)?.let { (d, a) -> (if (d == 0) t(", leo", ", today") else t(", bado siku $d", ", in $d days")) + (a?.let { x -> t(", anatimiza $x", ", turning $x") } ?: "") } ?: ""), Gold)
            K.ORG -> Line(Icons.Filled.Work, r.value.ifBlank { r.extra }, if (r.value.isBlank()) r.label else r.extra); K.WEB -> Line(Icons.Filled.Language, r.value, r.label) { start(c, Intent(Intent.ACTION_VIEW, Uri.parse(if ("://" in r.value) r.value else "https://" + r.value))) }
            else -> Line(Icons.AutoMirrored.Filled.Notes, r.value, r.label) } } } }
        val ls = Store.labels.value.filter { l -> l.ids.values.any { it in k.groups } }
        if (ls.isNotEmpty()) item { FlowRow(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { ls.forEach { l -> AssistChip({ Nav.go(LabelScr(l.title)) }, { Text(l.title) }, shape = CircleShape) } } }
        item { val a = k.raws.map { it.acc }.filter { Repo.writable(it) }.distinct(); Text(t("Amehifadhiwa: ", "Saved in: ") + a.joinToString(", ") { if (it.google) "Google (${it.name})" else if (it.sim) "SIM card" else t("simu hii tu", "this phone only") }.ifBlank { t("app nyingine", "another app") }, Modifier.padding(horizontal = 26.dp, vertical = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    if (del) Ask(t("Futa ${k.name}?", "Delete ${k.name}?"), t("Atafutwa kwenye simu na Google. Unaweza kumrudisha kutoka Pipa ndani ya siku 30.", "Will be deleted from the phone and Google. You can restore from Trash within 30 days."), t("Futa", "Delete"), true, { del = false }) { Nav.pop(); Work.quick(c) { if (Repo.delete(c, k)) t("Amefutwa", "Deleted") else t("Hakufutwa: nakala yake haikuhifadhiwa.", "Not deleted: could not back it up.") } }
    if (qr) AlertDialog({ qr = false }, confirmButton = { TextButton({ qr = false }) { Text(t("Funga", "Close")) } }, title = { Text(k.name) }, text = { Column(horizontalAlignment = Alignment.CenterHorizontally) { QrBox(card(k.name, k.phones, k.emails, k.org), 260.dp); Text(t("Scan kwa kamera ya simu nyingine kumhifadhi.", "Scan with another phone's camera to save."), Modifier.padding(top = 12.dp), textAlign = TextAlign.Center) } })
    ask?.let { f -> AlertDialog({ ask = null }, confirmButton = {}, title = { Text(t("Chagua namba", "Choose a number")) }, text = { Column { k.phones.forEach { n -> Text(pretty(n), Modifier.fillMaxWidth().clickable { ask = null; f(n) }.padding(vertical = 14.dp), fontSize = 18.sp) } } }) }
}
fun day(s: String): String { val m = Regex("(\\d{4}|-)-(\\d{1,2})-(\\d{1,2})").find(s) ?: return s; val n = if (Prefs.en.value) listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec") else listOf("Jan", "Feb", "Mac", "Apr", "Mei", "Jun", "Jul", "Ago", "Sep", "Okt", "Nov", "Des")
    return m.groupValues[3].toInt().toString() + " " + (n.getOrNull(m.groupValues[2].toInt() - 1) ?: "") + (m.groupValues[1].toIntOrNull()?.let { " $it" } ?: "") }

// ---------- Fomu ----------
private class Ed(val id: Long?, val kind: K, v: String, ty: Int, x: String = "") { var v by mutableStateOf(v); var type by mutableIntStateOf(ty); var x by mutableStateOf(x); var focus = false }
private fun jpeg(c: Context, u: Uri): ByteArray? = try { val b = if (android.os.Build.VERSION.SDK_INT < 28) c.contentResolver.openInputStream(u)!!.use { android.graphics.BitmapFactory.decodeStream(it) }.let { val s = 960f / maxOf(it.width, it.height); if (s < 1) android.graphics.Bitmap.createScaledBitmap(it, (it.width * s).toInt(), (it.height * s).toInt(), true) else it } else android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(c.contentResolver, u)) { d, i, _ -> val s = 960f / maxOf(i.size.width, i.size.height); if (s < 1) d.setTargetSize((i.size.width * s).toInt(), (i.size.height * s).toInt()); d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }
    java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 86, it) }.toByteArray() } catch (_: Exception) { null }

@Composable fun FormScreen(s: Form) {
    val c = LocalContext.current; val k = s.id?.let { rememberPerson(it) }
    if (s.id != null && k == null) { Page("") { }; return }
    var name by remember { mutableStateOf(k?.name ?: s.name) }; val ed = remember { mutableStateListOf<Ed>() }; var before by remember { mutableStateOf<List<Row>>(emptyList()) }; val gone = remember { mutableStateListOf<Long>() }
    val labs = remember { mutableStateListOf<String>() }; var ready by remember { mutableStateOf(false) }; var photo by remember { mutableStateOf<ByteArray?>(null) }; var saving by remember { mutableStateOf(false) }; var newLab by remember { mutableStateOf(false) }; var date by remember { mutableStateOf<Ed?>(null) }; var leave by remember { mutableStateOf(false) }
    var phoneOnly by remember { mutableStateOf(false) }
    val pickAcc = rememberPickAccount { phoneOnly = false }
    LaunchedEffect(Unit) {
        if (k != null) { val ok = k.raws.filter { Repo.writable(it.acc) }.map { it.id }; before = withContext(Dispatchers.IO) { Repo.rows(c, k.id) }.filter { it.raw in ok }; before.forEach { ed.add(Ed(it.id, it.kind, it.value, it.type, it.extra)) }
            labs.addAll(Store.labels.value.filter { l -> l.ids.values.any { it in k.groups } }.map { it.title }) }
        if (ed.none { it.kind == K.PHONE }) ed.add(0, Ed(null, K.PHONE, s.phone, Repo.types(K.PHONE)[0])) else if (s.phone.isNotBlank()) ed.add(Ed(null, K.PHONE, s.phone, Repo.types(K.PHONE)[0]))
        if (s.email.isNotBlank()) ed.add(Ed(null, K.EMAIL, s.email, Repo.types(K.EMAIL)[0])); ready = true
    }
    val cut = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { x -> val u = x.data?.data; if (x.resultCode == android.app.Activity.RESULT_OK && u != null) Work.quick(c) { photo = jpeg(c, u) ?: error(t("Picha haisomeki.", "Could not read the photo.")); null } }
    val gal = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) cut.launch(CropActivity.intent(c, u, 0f, false, t("sw", "en") == "en")) }
    val dirty = ready && (name != (k?.name ?: s.name) || photo != null || gone.isNotEmpty() || ed.any { x -> before.firstOrNull { it.id == x.id }?.let { it.value != x.v || it.extra != x.x || it.type != x.type } ?: (x.v.isNotBlank() && x.v != s.phone) })
    BackHandler(dirty) { leave = true }
    val dupe = if (k == null) ed.filter { it.kind == K.PHONE && Prefs.key(it.v).length >= 9 }.firstNotNullOfOrNull { Store.find(it.v) } else null
    fun save() { val nm = name.trim(); val f = ed.map { Field(it.id, it.kind, it.v.trim(), it.type, it.x.trim()) }
        if (nm.isEmpty() && f.none { it.value.isNotBlank() }) { toast(c, t("Weka jina au namba.", "Enter a name or number.")); return }
        saving = true; val acc = if (phoneOnly) null else Prefs.account.value; val nameOk = nm.ifEmpty { f.first { it.value.isNotBlank() }.value }; val old = before; val rm = gone.toList(); val lb = labs.toSet(); val ph = photo
        var ok = false; Work.quick(c, { saving = false; if (ok) Nav.pop() }) { if (k == null) { Repo.insert(c, acc, nameOk, f, ph, labels = lb); Repo.sync(acc) } else Repo.update(c, k, nameOk, f, rm, old, ph, lb, Store.labels.value); ok = true
            if (k != null) t("Imehifadhiwa", "Saved") else if (acc?.google == true) t("Amehifadhiwa kwenye ${acc.name}", "Saved to ${acc.name}") else t("Amehifadhiwa kwenye simu tu", "Saved on this phone only") } }
    Scaffold(topBar = { TopAppBar(title = { Text(if (k == null) t("Mtu mpya", "New contact") else t("Hariri", "Edit"), fontWeight = FontWeight.Bold) }, navigationIcon = { IconButton({ if (dirty) leave = true else Nav.pop() }) { Icon(Icons.Filled.Close, t("Funga", "Close")) } },
        actions = { Button({ save() }, enabled = ready && !saving, modifier = Modifier.padding(end = 12.dp)) { Text(t("Hifadhi", "Save")) } }) }) { p ->
        LazyColumn(Modifier.padding(p).imePadding(), contentPadding = PaddingValues(bottom = 40.dp)) {
            item { Column(Modifier.fillMaxWidth().padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(112.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer).clickable { gal.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, contentAlignment = Alignment.Center) { val ph = photo
                    val bm = remember(ph) { ph?.takeIf { it.isNotEmpty() }?.let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() } }
                    if (bm != null) Image(bm, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else if (ph == null && k?.photo != null) Avatar(k.name, k.photo, 112.dp) else Icon(Icons.Filled.AddAPhoto, t("Weka picha", "Add photo"), tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(36.dp)) }
                if (photo?.isNotEmpty() == true || (photo == null && k?.photo != null)) TextButton({ photo = ByteArray(0) }) { Text(t("Ondoa picha", "Remove photo")) } } }
            item { Box(Modifier.padding(horizontal = 16.dp)) { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(t("Jina kamili", "Full name")) }, singleLine = true, shape = RoundedCornerShape(16.dp), leadingIcon = { Icon(Icons.Filled.Person, null) }, keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)) } }
            if (dupe != null) item { Card_ { Line(Icons.Filled.Info, t("Namba hii tayari ni ya ${dupe.name}", "This number already belongs to ${dupe.name}"), t("Bonyeza kumfungua", "Tap to open"), Gold) { Nav.pop(); Nav.go(Person(dupe.id)) } } }
            items(ed) { x -> val fr = remember { androidx.compose.ui.focus.FocusRequester() }; LaunchedEffect(Unit) { if (x.focus) { x.focus = false; delay(120); try { fr.requestFocus() } catch (_: Exception) { } } }; Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) { var m by remember { mutableStateOf(false) }
                val (lb, kb) = when (x.kind) { K.PHONE -> t("Namba ya simu", "Phone") to KeyboardType.Phone; K.EMAIL -> t("Barua pepe", "Email") to KeyboardType.Email; K.ADDRESS -> t("Anwani ya makazi", "Address") to KeyboardType.Text; K.ORG -> t("Kampuni", "Company") to KeyboardType.Text; K.EVENT -> t("Tarehe", "Date") to KeyboardType.Text; K.WEB -> t("Tovuti", "Website") to KeyboardType.Uri; K.NOTE -> t("Maelezo", "Note") to KeyboardType.Text }
                Column(Modifier.weight(1f)) {
                    if (x.kind == K.ORG) OutlinedTextField(x.x, { x.x = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), label = { Text(t("Kazi au cheo", "Job title")) }, singleLine = true, shape = RoundedCornerShape(16.dp))
                    if (x.kind == K.EVENT) OutlinedCard({ date = x }, Modifier.fillMaxWidth().height(56.dp), shape = RoundedCornerShape(16.dp)) { Row(Modifier.fillMaxSize().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Cake, null); Text(if (x.v.isBlank()) t("Chagua tarehe", "Pick a date") else day(x.v), Modifier.padding(start = 14.dp)) } }
                    else OutlinedTextField(x.v, { x.v = it }, Modifier.fillMaxWidth().focusRequester(fr), label = { Text(lb) }, singleLine = x.kind != K.NOTE, shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = kb, capitalization = if (kb == KeyboardType.Text) KeyboardCapitalization.Sentences else KeyboardCapitalization.None)) }
                if (Repo.types(x.kind).size > 1) Box { TextButton({ m = true }) { Text(before.firstOrNull { it.id == x.id && it.type == x.type }?.label ?: Repo.typeLabel(c, x.kind, x.type), maxLines = 1) }; DropdownMenu(m, { m = false }) { Repo.types(x.kind).forEach { ty -> DropdownMenuItem({ Text(Repo.typeLabel(c, x.kind, ty)) }, { x.type = ty; m = false }) } } }
                IconButton({ x.id?.let { gone.add(it) }; ed.remove(x) }) { Icon(Icons.Filled.RemoveCircleOutline, t("Ondoa", "Remove"), tint = MaterialTheme.colorScheme.onSurfaceVariant) } } }
            item { Head(t("Ongeza", "Add")); FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(Triple(K.PHONE, t("Namba", "Phone"), Icons.Filled.Phone), Triple(K.EMAIL, t("Barua pepe", "Email"), Icons.Filled.Email), Triple(K.ORG, t("Kazi", "Work"), Icons.Filled.Work), Triple(K.ADDRESS, t("Anwani", "Address"), Icons.Filled.Place), Triple(K.EVENT, t("Kuzaliwa", "Birthday"), Icons.Filled.Cake), Triple(K.NOTE, t("Maelezo", "Note"), Icons.AutoMirrored.Filled.Notes), Triple(K.WEB, t("Tovuti", "Website"), Icons.Filled.Language))
                    .filter { (kd, _, _) -> kd in listOf(K.PHONE, K.EMAIL, K.ADDRESS, K.WEB) || ed.none { it.kind == kd } }.forEach { (kd, l, ic) -> AssistChip({ val n = Ed(null, kd, "", Repo.types(kd)[0]); n.focus = kd != K.EVENT; ed.add(n); if (kd == K.EVENT) date = n }, { Text(l) }, leadingIcon = { Icon(ic, null, Modifier.size(18.dp)) }, shape = CircleShape) } } }
            item { Head(t("Lebo", "Labels"), t("+ Mpya", "+ New")) { newLab = true }; FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { (Store.labels.value.map { it.title } + labs).distinct().forEach { l -> FilterChip(l in labs, { if (l in labs) labs.remove(l) else labs.add(l) }, { Text(l) }, shape = CircleShape) } } }
            if (k == null) item { Head(t("Mahali pa kuhifadhi", "Save to")); Card_ { val a = Prefs.account.value; Line(Icons.Filled.CloudDone, if (a?.google == true) a.name ?: "Google" else t("Chagua akaunti ya Google", "Choose a Google account"), t("Google: inabaki hata ukibadilisha simu", "Google: safe even if you change phones"), end = { RadioButton(!phoneOnly && a?.google == true, null) }) { if (phoneOnly && a?.google == true) phoneOnly = false else pickAcc() }
                Line(Icons.Filled.PhoneAndroid, t("Simu hii tu", "This phone only"), t("Itapotea simu ikipotea", "Lost if the phone is lost"), Color(0xFF7C8AA8), { RadioButton(phoneOnly || a?.google != true, null) }) { phoneOnly = true } } }
        }
    }
    if (leave) Ask(t("Uache bila kuhifadhi?", "Discard changes?"), t("Mabadiliko yako yatapotea.", "Your changes will be lost."), t("Acha", "Discard"), true, { leave = false }) { Nav.pop() }
    if (newLab) { var x by remember { mutableStateOf("") }; AlertDialog({ newLab = false }, title = { Text(t("Lebo mpya", "New label")) }, text = { OutlinedTextField(x, { x = it }, singleLine = true) }, confirmButton = { TextButton({ if (x.isNotBlank() && x.trim() !in labs) labs.add(x.trim()); newLab = false }) { Text(t("Ongeza", "Add")) } }) }
    date?.let { x -> DayDialog(x.v, { date = null }) { x.v = it; date = null } }
}

/** Siku, mwezi na mwaka (mwaka si lazima). */
@Composable private fun DayDialog(old: String, close: () -> Unit, on: (String) -> Unit) { val m0 = Regex("(\\d{4}|-)-(\\d{1,2})-(\\d{1,2})").find(old)
    var d by remember { mutableStateOf(m0?.groupValues?.get(3)?.trimStart('0') ?: "") }; var m by remember { mutableIntStateOf(m0?.groupValues?.get(2)?.toIntOrNull() ?: 0) }; var y by remember { mutableStateOf(m0?.groupValues?.get(1)?.takeIf { it.length == 4 } ?: "") }; var open by remember { mutableStateOf(false) }
    val names = if (Prefs.en.value) listOf("January", "February", "March", "April", "May", "June", "July", "August", "September", "October", "November", "December") else listOf("Januari", "Februari", "Machi", "Aprili", "Mei", "Juni", "Julai", "Agosti", "Septemba", "Oktoba", "Novemba", "Desemba")
    val now = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR); val di = d.toIntOrNull() ?: 0; val yi = y.toIntOrNull()
    val max = if (m == 0) 31 else java.time.YearMonth.of(yi?.takeIf { it > 1000 } ?: 2024, m).lengthOfMonth(); val ok = m > 0 && di in 1..max && (y.isEmpty() || (yi ?: 0) in 1900..now)
    AlertDialog(close, title = { Text(t("Tarehe", "Date")) }, text = { Column { Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(d, { d = it.filter { c -> c.isDigit() }.take(2) }, Modifier.weight(1f), label = { Text(t("Siku", "Day")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(y, { y = it.filter { c -> c.isDigit() }.take(4) }, Modifier.weight(1.4f), label = { Text(t("Mwaka", "Year")) }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) }
        Box(Modifier.padding(top = 12.dp)) { OutlinedButton({ open = true }, Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) { Text(if (m == 0) t("Chagua mwezi", "Choose month") else names[m - 1]) }; DropdownMenu(open, { open = false }) { names.forEachIndexed { i, n -> DropdownMenuItem({ Text(n) }, { m = i + 1; open = false }) } } }
        Text(t("Mwaka si lazima.", "The year is optional."), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall) } },
        confirmButton = { TextButton({ on((if (y.isEmpty()) "-" else y) + "-%02d-%02d".format(java.util.Locale.US, m, di)) }, enabled = ok) { Text(t("Sawa", "OK")) } }, dismissButton = { TextButton(close) { Text(t("Ghairi", "Cancel")) } }) }
