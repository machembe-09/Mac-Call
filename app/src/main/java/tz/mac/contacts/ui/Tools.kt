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

// ---------- Biashara ----------
@Composable fun BizTab() {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val user = Pos.user.value; val all = Pos.people.value; val ix = Store.index.value; val withG = rememberWithGoogle()
    var kind by remember { mutableStateOf(BK.CUSTOMER) }; var busy by remember { mutableStateOf(false) }; var ask by remember { mutableStateOf<List<Biz>?>(null) }; var q by remember { mutableStateOf("") }; var newOnly by remember { mutableStateOf(false) }
    fun sync() { if (!busy) { busy = true; scope.launch { val m = withContext(Dispatchers.IO) { try { Pos.sync(c); null } catch (e: java.io.IOException) { t("Hakuna mtandao.", "No internet.") } catch (e: Exception) { e.message } }; busy = false; if (m != null) toast(c, m) } } }
    LaunchedEffect(user) { if (user.isNotEmpty() && System.currentTimeMillis() - Pos.at.value > 10 * 60_000) sync() }
    if (user.isEmpty()) { Login(); return }
    val mine = all.filter { it.kind == kind }; val miss = mine.filter { it.key !in ix }.distinctBy { it.key }; val shown = (if (newOnly) miss else mine).filter { q.isBlank() || it.name.contains(q, true) || it.phone.filter { ch -> ch.isDigit() }.contains(q.filter { ch -> ch.isDigit() }.trimStart('0').ifEmpty { "x" }) }
    LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
        item { Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Text(t("Watu wa Machembe", "Machembe people"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold); Text("@$user", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall) }
            if (busy) CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 3.dp) else IconButton({ sync() }) { Icon(Icons.Filled.Refresh, t("Sasisha", "Refresh")) } } }
        item { LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(BK.entries) { b -> val n = all.count { it.kind == b }; if (n > 0 || b == BK.CUSTOMER) FilterChip(kind == b, { kind = b }, { Text(b.title() + " $n") }, shape = CircleShape) } } }
        if (miss.isNotEmpty()) item { Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(24.dp), color = BrandBlue) { Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF0A43BD), BrandBlue, BrandNavy))).padding(20.dp)) { Text(t("${miss.size} hawapo kwenye phonebook", "${miss.size} not in your phonebook"), color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold); Text(t("Wahifadhi wote kwenye Google kwa mara moja. Watapata lebo ya \"${kind.label()}\".", "Save them all to Google at once, labelled \"${kind.label()}\"."), Modifier.padding(top = 4.dp, bottom = 14.dp), color = Color.White.copy(.88f)); Button({ ask = miss }, colors = ButtonDefaults.buttonColors(BrandGreen, BrandNavy)) { Text(t("Hifadhi wote ${miss.size}", "Save all ${miss.size}"), fontWeight = FontWeight.Bold) } } } }
        if (kind == BK.CUSTOMER) mine.sumOf { it.debt }.takeIf { it > 0 }?.let { d -> item { Card_ { Line(Icons.Filled.AccountBalanceWallet, money(d), t("Jumla wanayodaiwa wateja ${mine.count { it.debt > 0 }}", "Total owed by ${mine.count { it.debt > 0 }} customers"), MaterialTheme.colorScheme.error) } } }
        item { Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(q, { q = it }, Modifier.weight(1f), placeholder = { Text(t("Tafuta", "Search")) }, singleLine = true, shape = CircleShape, leadingIcon = { Icon(Icons.Filled.Search, null) }); FilterChip(newOnly, { newOnly = !newOnly }, { Text(t("Wapya", "New")) }, Modifier.padding(start = 10.dp), shape = CircleShape) } }
        if (shown.isEmpty()) item { Empty(Icons.Filled.Storefront, t("Hakuna wa kuonyesha", "Nothing to show"), if (busy) t("Inapakia…", "Loading…") else t("Orodha hii iko wazi.", "This list is empty.")) }
        items(shown, key = { it.kind.name + it.key }) { b -> val k = ix[b.key]
            Row(Modifier.fillMaxWidth().clickable { if (k != null) Nav.go(Person(k.id)) else call(c, b.phone) }.padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(b.name, k?.photo, 46.dp)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(b.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(if (b.debt > 0) t("Anadaiwa ", "Owes ") + money(b.debt) else b.sub.ifBlank { pretty(b.phone) }, style = MaterialTheme.typography.bodySmall, color = if (b.debt > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                IconButton({ sms(c, b.phone) }) { Icon(Icons.AutoMirrored.Filled.Message, "SMS", Modifier.size(21.dp)) }
                if (k == null) FilledTonalIconButton({ Nav.go(Form(name = b.name, phone = Pos.intl(b.phone))) }) { Icon(Icons.Filled.PersonAdd, t("Hifadhi", "Save"), Modifier.size(20.dp)) } else IconButton({ call(c, b.phone) }) { Icon(Icons.Filled.Call, t("Piga", "Call"), tint = MaterialTheme.colorScheme.secondary) } } }
    }
    ask?.let { l -> Ask(t("Hifadhi watu ${l.size}?", "Save ${l.size} people?"), t("Wataingia kwenye akaunti yako ya Google", "They will be added to your Google account") + (Prefs.account.value?.takeIf { it.google }?.let { " (${it.name})" } ?: "") + ". " + t("Waliopo tayari hawarudiwi.", "People you already have are skipped."), t("Hifadhi", "Save"), close = { ask = null }) {
        withG { a -> Work.run(c, t("Inahifadhi kwenye Google", "Saving to Google"), l.size) { st -> val n = Pos.save(c, l, a, st); t("Watu $n wamehifadhiwa kwenye ${a.name}", "$n people saved to ${a.name}") } } } }
}
@Composable fun Login() { val c = LocalContext.current; val scope = rememberCoroutineScope(); var u by remember { mutableStateOf("") }; var p by remember { mutableStateOf("") }; var e by remember { mutableStateOf("") }; var b by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp)) { Box(Modifier.size(72.dp).clip(RoundedCornerShape(24.dp)).background(BrandBlue), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Storefront, null, tint = BrandGreen, modifier = Modifier.size(36.dp)) }
        Text(t("Unganisha na app zako", "Connect your apps"), Modifier.padding(top = 18.dp), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold); Text(t("Ingia kwa username na password ya Mac POS. Utaona wateja na madeni yao, wasambazaji, wafanyakazi na wateja wa Mac Pesa.", "Sign in with your Mac POS username and password to see customers and their debts, suppliers, staff and Mac Pesa customers."), Modifier.padding(top = 6.dp, bottom = 18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(u, { u = it }, Modifier.fillMaxWidth(), label = { Text("Username") }, singleLine = true, shape = RoundedCornerShape(16.dp)); OutlinedTextField(p, { p = it }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text("Password") }, singleLine = true, shape = RoundedCornerShape(16.dp), visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        if (e.isNotEmpty()) Text(e, Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.error)
        Button({ b = true; e = ""; scope.launch { e = withContext(Dispatchers.IO) { try { Pos.login(c, u, p); "" } catch (x: java.io.IOException) { t("Hakuna mtandao. Jaribu tena.", "No internet. Try again.") } catch (x: Exception) { x.message ?: "?" } }; b = false } }, Modifier.fillMaxWidth().padding(top = 16.dp).height(54.dp), enabled = !b && u.isNotBlank() && p.isNotBlank(), shape = RoundedCornerShape(16.dp)) { Text(if (b) t("Inaingia…", "Signing in…") else t("Ingia", "Sign in")) } } }

// ---------- Zana ----------
@Composable fun ToolTab() {
    val c = LocalContext.current; val all = Store.contacts.value; val dups by produceState(0, all) { value = withContext(Dispatchers.Default) { Repo.duplicates(all).size } }; val out = remember(all) { Repo.notInGoogle(all) }; val a = Prefs.account.value; val pick = rememberPickAccount()
    val sync by produceState(true, a) { value = a == null || withContext(Dispatchers.IO) { Repo.syncOn(a) } }; val bd = remember(all) { all.count { (Bday.next(it.bday)?.first ?: 999) <= 30 } }; val inG = all.count { it.inGoogle }
    LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
        item { Surface(Modifier.fillMaxWidth().padding(16.dp), shape = RoundedCornerShape(28.dp), color = BrandBlue) { Column(Modifier.background(Brush.linearGradient(listOf(Color(0xFF0A43BD), BrandBlue, BrandNavy))).padding(22.dp)) {
            Text(if (all.isEmpty()) "0%" else "${inG * 100 / all.size}%", color = Color.White, fontSize = 46.sp, fontWeight = FontWeight.Black); Text(t("ya watu wako wako salama kwenye Google ($inG kati ya ${all.size})", "of your contacts are safe in Google ($inG of ${all.size})"), color = Color.White)
            LinearProgressIndicator(progress = { if (all.isEmpty()) 0f else inG.toFloat() / all.size }, Modifier.fillMaxWidth().padding(vertical = 14.dp).height(8.dp).clip(CircleShape), color = BrandGreen, trackColor = Color.White.copy(.2f))
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(if (a?.google == true) Icons.Filled.CloudDone else Icons.Filled.CloudOff, null, tint = Color.White, modifier = Modifier.size(20.dp)); Text(if (a?.google == true) a.name ?: "" else t("Hujachagua akaunti ya Google", "No Google account chosen"), Modifier.weight(1f).padding(horizontal = 10.dp), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis); TextButton({ pick() }) { Text(if (a?.google == true) t("Badilisha", "Change") else t("Chagua", "Choose"), color = BrandGreen, fontWeight = FontWeight.Bold) } } } } }
        if (!sync) item { Card_ { Line(Icons.Filled.SyncProblem, t("Usawazishaji wa Google umezimwa", "Google sync is off"), t("Washa Contacts kwenye mipangilio ya akaunti ili namba zifike Gmail.", "Turn on Contacts in account settings so numbers reach Gmail."), MaterialTheme.colorScheme.error) { start(c, Intent(android.provider.Settings.ACTION_SYNC_SETTINGS)) } } }
        item { Card_ {
            Line(Icons.Filled.DriveFileMove, t("Hamisha zote kwenda Google", "Move everything to Google"), if (out.isEmpty()) t("Zote ziko Google tayari", "Everything is already in Google") else t("Watu ${out.size} wako kwenye simu au SIM tu", "${out.size} contacts are only on the phone or SIM"), end = { Num(out.size) }) { Nav.go(Move) }
            Line(Icons.Filled.MergeType, t("Unganisha wanaojirudia", "Merge duplicates"), if (dups == 0) t("Hakuna anayejirudia", "No duplicates") else t("Makundi $dups yanajirudia", "$dups duplicate groups"), Gold, { Num(dups) }) { Nav.go(Dups) }
            Line(Icons.Filled.Cake, t("Siku za kuzaliwa", "Birthdays"), if (bd == 0) t("Hakuna ndani ya siku 30", "None in the next 30 days") else t("$bd ndani ya siku 30", "$bd in the next 30 days"), Color(0xFF9C4DCC)) { Nav.go(Bdays) }
            Line(Icons.Filled.Backup, t("Nakala ya usalama", "Backup and import"), t("Hifadhi au ingiza faili la vCard", "Export or import a vCard file"), MaterialTheme.colorScheme.secondary) { Nav.go(Safe) }
            Line(Icons.Filled.Delete, t("Pipa", "Trash"), t("Rudisha waliofutwa ndani ya siku 30", "Restore people deleted in the last 30 days"), Color(0xFF7C8AA8)) { Nav.go(Bin) } } }
        item { Card_ { Line(Icons.Filled.QrCode2, t("Kadi yangu", "My card"), t("Mpe mtu namba yako kwa QR", "Share your number with a QR code")) { Nav.go(Mine) }; Line(Icons.Filled.Settings, t("Mipangilio", "Settings"), t("Mandhari, lugha, Mac POS", "Theme, language, Mac POS")) { Nav.go(Setup) } } }
    }
}
@Composable private fun Num(n: Int) { if (n > 0) Box(Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.error).padding(horizontal = 9.dp, vertical = 2.dp)) { Text("$n", color = MaterialTheme.colorScheme.onError, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold) } }

@Composable fun DupScreen() { val c = LocalContext.current; val all = Store.contacts.value; val d by produceState<List<Repo.Dup>?>(null, all) { value = withContext(Dispatchers.Default) { Repo.duplicates(all) } }; val sure = d?.filter { it.sure } ?: emptyList()
    Page(t("Wanaojirudia", "Duplicates")) { p -> LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(bottom = 30.dp)) { val l = d
        if (l == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) } else if (l.isEmpty()) item { Empty(Icons.Filled.DoneAll, t("Safi kabisa", "All clean"), t("Hakuna mtu anayejirudia.", "No duplicate contacts.")) }
        else { item { Text(t("Kuunganisha hakufuti taarifa yoyote; namba zote zinakaa kwa mtu mmoja. Unaweza kutenganisha baadaye.", "Merging deletes nothing; all numbers end up under one person. You can separate them later."), Modifier.padding(horizontal = 24.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            if (sure.size > 1) item { Button({ Work.run(c, t("Inaunganisha", "Merging"), sure.size) { s -> sure.forEachIndexed { i, x -> Repo.merge(c, x.list); s(i + 1) }; t("Makundi ${sure.size} yameunganishwa", "${sure.size} groups merged") } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(52.dp), shape = RoundedCornerShape(16.dp)) { Text(t("Unganisha ${sure.size} wenye jina na namba sawa", "Merge ${sure.size} with same name and number")) } }
            items(l) { g -> Card_(Modifier.padding(top = 4.dp)) { g.list.forEach { k -> PersonRow(k, k.phones.joinToString(", ") { pretty(it) }) { Nav.go(Person(k.id)) } }
                if (!g.sure) Text(t("Angalia kwanza: majina au namba zao zinatofautiana.", "Check first: their names or numbers differ."), Modifier.padding(horizontal = 18.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                TextButton({ Work.quick(c) { Repo.merge(c, g.list); t("Wameunganishwa", "Merged") } }, Modifier.align(Alignment.End).padding(end = 10.dp)) { Text(t("Unganisha", "Merge"), fontWeight = FontWeight.Bold) } } } } } } }

@Composable fun MoveScreen() { val c = LocalContext.current; val all = Store.contacts.value; val l = remember(all) { Repo.notInGoogle(all) }; val withG = rememberWithGoogle(); var ask by remember { mutableStateOf(false) }
    Page(t("Hamisha kwenda Google", "Move to Google")) { p -> LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(bottom = 30.dp)) {
        if (l.isEmpty()) item { Empty(Icons.Filled.CloudDone, t("Zote ziko salama", "Everything is safe"), t("Watu wako wote wako kwenye Google.", "All your contacts are in Google.")) }
        else { item { Text(t("Watu hawa ${l.size} wako kwenye simu hii au SIM tu. Simu ikipotea nao wanapotea. App itatengeneza nakala ya usalama kwanza, kisha itawahamisha.", "These ${l.size} contacts exist only on this phone or SIM. If the phone is lost, so are they. The app makes a backup first, then moves them."), Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) }
            item { Button({ ask = true }, Modifier.fillMaxWidth().padding(16.dp).height(54.dp), shape = RoundedCornerShape(16.dp)) { Icon(Icons.Filled.CloudUpload, null); Text(t("Hamisha wote ${l.size}", "Move all ${l.size}"), Modifier.padding(start = 10.dp)) } }; items(l, key = { it.id }) { k -> PersonRow(k, k.phones.firstOrNull()?.let(::pretty)) { Nav.go(Person(k.id)) } } } } }
    if (ask) Ask(t("Hamisha watu ${l.size}?", "Move ${l.size} contacts?"), t("Watahifadhiwa kwenye Google na kuondolewa kwenye hifadhi ya simu pekee. Walio kwenye SIM card wanabaki SIM pia.", "They will be saved in Google and removed from phone-only storage. SIM card contacts also stay on the SIM."), t("Hamisha", "Move"), close = { ask = false }) {
        withG { a -> Work.run(c, t("Inahamisha kwenda ${a.name}", "Moving to ${a.name}"), l.size) { s -> if (!Backup.auto(c, l)) error(t("Nakala ya usalama haikukamilika, kwa hiyo sijahamisha mtu yeyote.", "The backup did not complete, so nothing was moved.")); val n = Repo.toGoogle(c, a, l, s); t("Watu $n wako Google sasa", "$n contacts are now in Google") } } } }

@Composable fun BdayScreen() { val l = Store.contacts.value.mapNotNull { k -> Bday.next(k.bday)?.let { k to it } }.sortedBy { it.second.first }; val c = LocalContext.current
    Page(t("Siku za kuzaliwa", "Birthdays")) { p -> LazyColumn(Modifier.padding(p)) { if (l.isEmpty()) item { Empty(Icons.Filled.Cake, t("Hakuna tarehe bado", "No birthdays yet"), t("Ongeza tarehe ya kuzaliwa ukimhariri mtu, nasi tutakukumbusha siku ikifika.", "Add a birthday when editing a contact and you will be reminded on the day.")) }
        items(l, key = { it.first.id }) { (k, d) -> PersonRow(k, day(k.bday!!) + (d.second?.let { t(", anatimiza $it", ", turning $it") } ?: ""), end = { if (d.first == 0) FilledTonalButton({ k.phones.firstOrNull()?.let { sms(c, it) } }) { Text(t("Mpongeze", "Wish")) } else Text(if (d.first == 1) t("Kesho", "Tomorrow") else t("Siku ${d.first}", "${d.first} days"), fontWeight = FontWeight.Bold, color = if (d.first < 8) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant) }) { Nav.go(Person(k.id)) } } } } }

@Composable fun SafeScreen() { val c = LocalContext.current; val all = Store.contacts.value; var ver by remember { mutableIntStateOf(0) }; val files = remember(ver, Work.title.value) { Backup.list(c) }
    val ex = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/x-vcard")) { u -> if (u != null) Work.run(c, t("Inahifadhi nakala", "Saving backup"), all.size) { s -> val n = c.contentResolver.openOutputStream(u)!!.use { Vcf.write(c, all, it, s) }; t("Watu $n kati ya ${all.size} wamehifadhiwa kwenye faili", "$n of ${all.size} contacts saved to the file") } }
    val im = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u -> if (u != null) importFrom(c, u) }
    Page(t("Nakala ya usalama", "Backup and import")) { p -> LazyColumn(Modifier.padding(p)) { item { Card_ { Line(Icons.Filled.Download, t("Hifadhi wote kwenye faili", "Export all to a file"), t("Watu ${all.size}, faili la .vcf linalofunguka kwenye simu yoyote", "${all.size} contacts, a .vcf file any phone can open")) { ex.launch("Mac-Contacts-" + java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date()) + ".vcf") }
        Line(Icons.Filled.Upload, t("Ingiza kutoka faili", "Import from a file"), t("Waliopo tayari hawarudiwi", "People you already have are skipped"), MaterialTheme.colorScheme.secondary) { im.launch(arrayOf("text/x-vcard", "text/vcard", "text/directory", "application/octet-stream")) } } }
        if (files.isNotEmpty()) { item { Head(t("Nakala za kabla ya kuhamisha", "Backups made before moving")) }; items(files) { f -> Card_ { Line(Icons.Filled.Inventory2, f.nameWithoutExtension, "${f.length() / 1024} KB", end = { IconButton({ shareFile(c, f) }) { Icon(Icons.Filled.Share, t("Shiriki", "Share")) } }) } } } } } }
fun importFrom(c: Context, u: Uri) = Work.run(c, t("Inaingiza", "Importing"), 0) { s -> val k = Vcf.parse(c.contentResolver.openInputStream(u)!!.use { it.readBytes().toString(Charsets.UTF_8) }); if (k.isEmpty()) error(t("Faili hili halina anwani.", "This file has no contacts.")); Work.total.intValue = k.size; val (a, b) = Vcf.import(c, k, Prefs.account.value, s); t("Wameingia $a. Waliokuwepo $b.", "$a added, $b already there.") }

@Composable fun BinScreen() { val c = LocalContext.current; var v by remember { mutableIntStateOf(0) }; val l = remember(v, Store.contacts.value) { Trash.list(c) }
    Page(t("Pipa", "Trash")) { p -> LazyColumn(Modifier.padding(p)) { if (l.isEmpty()) item { Empty(Icons.Filled.Delete, t("Pipa ni tupu", "Trash is empty"), t("Utakaowafuta kwenye app hii watakaa hapa siku 30.", "People you delete in this app stay here for 30 days.")) }
        items(l, key = { it.file.name }) { i -> Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) { Avatar(i.name, null, 46.dp); Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(i.name, fontWeight = FontWeight.SemiBold); Text(t("Zimebaki siku ", "Days left: ") + (30 - (System.currentTimeMillis() - i.at) / 86_400_000L), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            FilledTonalButton({ Work.quick(c, { v++ }) { if (Trash.restore(c, i, Prefs.account.value)) t("${i.name} amerudi", "${i.name} restored") else t("Imeshindikana.", "Failed.") } }) { Text(t("Rudisha", "Restore")) } } } } } }

@Composable fun MineScreen() { val c = LocalContext.current; var n by remember { mutableStateOf(Prefs.str("myName")) }; var ph by remember { mutableStateOf(Prefs.str("myPhone")) }; var em by remember { mutableStateOf(Prefs.str("myEmail")) }; var og by remember { mutableStateOf(Prefs.str("myOrg")) }
    val v = card(n.ifBlank { ph }, listOf(ph).filter { it.isNotBlank() }, listOf(em).filter { it.isNotBlank() }, og)
    Page(t("Kadi yangu", "My card"), { if (ph.isNotBlank()) IconButton({ shareText(c, listOf(n, og, ph, em).filter { it.isNotBlank() }.joinToString("\n")) }) { Icon(Icons.Filled.Share, t("Shiriki", "Share")) } }) { p -> Column(Modifier.padding(p).verticalScroll(rememberScrollState()).imePadding().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(32.dp)).background(Brush.linearGradient(listOf(Color(0xFF0A43BD), BrandBlue, BrandNavy))).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { if (ph.isNotBlank()) QrBox(v, 230.dp) else Icon(Icons.Filled.QrCode2, null, tint = Color.White.copy(.5f), modifier = Modifier.size(140.dp)); Text(n.ifBlank { t("Jina lako", "Your name") }, Modifier.padding(top = 16.dp), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold); if (og.isNotBlank()) Text(og, color = Color.White.copy(.85f)); Text(if (ph.isBlank()) t("Jaza namba yako hapa chini", "Enter your number below") else pretty(ph), color = BrandGreen, fontWeight = FontWeight.Bold) }
        listOf(listOf("myName", t("Jina", "Name")), listOf("myPhone", t("Simu", "Phone")), listOf("myEmail", t("Barua pepe", "Email")), listOf("myOrg", t("Kampuni", "Company"))).forEach { (key, l) -> OutlinedTextField(when (key) { "myName" -> n; "myPhone" -> ph; "myEmail" -> em; else -> og }, { x -> when (key) { "myName" -> n = x; "myPhone" -> ph = x; "myEmail" -> em = x; else -> og = x }; Prefs.put(key, x) }, Modifier.fillMaxWidth().padding(top = 10.dp), label = { Text(l) }, singleLine = true, shape = RoundedCornerShape(16.dp), keyboardOptions = KeyboardOptions(keyboardType = if (key == "myPhone") KeyboardType.Phone else KeyboardType.Text)) } } } }

@Composable fun SetupScreen() { val c = LocalContext.current; var bd by remember { mutableStateOf(Prefs.bool("bday", true)) }; var au by remember { mutableStateOf(Prefs.bool("autoSave", false)) }; val pick = rememberPickAccount(); val withG = rememberWithGoogle(); var out by remember { mutableStateOf(false) }
    Page(t("Mipangilio", "Settings")) { p -> LazyColumn(Modifier.padding(p), contentPadding = PaddingValues(bottom = 30.dp)) {
        item { Head("Google"); Card_ { Line(Icons.Filled.CloudDone, Prefs.account.value?.name ?: t("Chagua akaunti", "Choose an account"), t("Watu wapya wanahifadhiwa hapa", "New contacts are saved here")) { pick() }; Prefs.account.value?.let { a -> Line(Icons.Filled.Sync, t("Sawazisha sasa", "Sync now"), t("Tuma mabadiliko kwenda Gmail", "Send changes to Gmail"), MaterialTheme.colorScheme.secondary) { Repo.sync(a); toast(c, t("Google inasawazisha", "Google is syncing")) } } } }
        item { Head("Mac POS"); Card_ { if (Pos.user.value.isEmpty()) Line(Icons.Filled.Storefront, t("Ingia Mac POS", "Sign in to Mac POS")) { Nav.pop(); Nav.tab.intValue = 2 } else { Line(Icons.Filled.Storefront, "@" + Pos.user.value, t("Bonyeza kutoka", "Tap to sign out")) { out = true }
            Line(Icons.Filled.AutoMode, t("Hifadhi wateja wapya zenyewe", "Save new customers automatically"), t("Kila mteja mpya wa Mac POS anaingia Google bila wewe kufanya kitu", "Every new Mac POS customer is added to Google for you"), MaterialTheme.colorScheme.secondary, { Switch(au, { x -> if (!x) { au = false; Prefs.put("autoSave", false) } else withG { au = true; Prefs.put("autoSave", true) } }) }) } } }
        item { Head(t("Taarifa", "Alerts")); Card_ { Line(Icons.Filled.Cake, t("Nikumbushe siku za kuzaliwa", "Birthday reminders"), null, Gold, { Switch(bd, { bd = it; Prefs.put("bday", it) }) }) } }
        item { Head(t("Mwonekano", "Appearance")); Card_ { Column(Modifier.padding(16.dp)) { Text(t("Mandhari", "Theme"), fontWeight = FontWeight.SemiBold); Seg(listOf(t("Simu", "System"), t("Mwanga", "Light"), t("Giza", "Dark")), Prefs.theme.intValue) { Prefs.setTheme(it) }
            Text(t("Lugha", "Language"), Modifier.padding(top = 14.dp), fontWeight = FontWeight.SemiBold); Seg(listOf("Kiswahili", "English"), if (Prefs.en.value) 1 else 0) { Prefs.setEn(it == 1) }
            Text(t("Panga kwa", "Sort by"), Modifier.padding(top = 14.dp), fontWeight = FontWeight.SemiBold); Seg(listOf(t("Jina la kwanza", "First name"), t("Jina la mwisho", "Last name")), if (Prefs.byLast.value) 1 else 0) { Prefs.setByLast(it == 1); Work.quick(c) { null } } } } }
        item { Text("Mac-Contacts " + (try { c.packageManager.getPackageInfo(c.packageName, 0).versionName } catch (_: Exception) { "" }), Modifier.fillMaxWidth().padding(20.dp), textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant) } } }
    if (out) Ask(t("Toka Mac POS?", "Sign out of Mac POS?"), t("Waliohifadhiwa kwenye Google wanabaki.", "People saved in Google stay."), t("Toka", "Sign out"), close = { out = false }) { Pos.logout(c) } }
@Composable private fun Seg(l: List<String>, cur: Int, on: (Int) -> Unit) = SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 8.dp)) { l.forEachIndexed { i, s -> SegmentedButton(i == cur, { on(i) }, SegmentedButtonDefaults.itemShape(i, l.size)) { Text(s, maxLines = 1) } } }
