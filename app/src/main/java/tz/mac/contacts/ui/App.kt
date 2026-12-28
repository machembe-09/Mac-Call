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

@Composable fun Root() {
    val c = LocalContext.current
    BackHandler(Nav.stack.size > 1) { Nav.pop() }
    // Alama za saa na betri: nyeupe juu ya picha ya mtu na kwenye giza
    val light = MaterialTheme.colorScheme.background.luminance() > .5f && Nav.stack.last() !is Person; val view = LocalView.current
    SideEffect { (c as? android.app.Activity)?.window?.let { androidx.core.view.WindowInsetsControllerCompat(it, view).isAppearanceLightStatusBars = light } }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Store.reload(c); if (Prefs.account.value == null) Repo.accounts(c).firstOrNull()?.let { withContext(Dispatchers.Main) { Prefs.setAccount(it) } } } }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        AnimatedContent(Nav.stack.last(), transitionSpec = { (fadeIn() + slideInHorizontally { it / 12 }) togetherWith fadeOut() }, label = "skrini") { s ->
            when (s) {
                Home -> HomeScreen(); is Person -> PersonScreen(s.id); is Form -> FormScreen(s); Dups -> DupScreen(); Move -> MoveScreen(); Bin -> BinScreen()
                Bdays -> BdayScreen(); Safe -> SafeScreen(); Setup -> SetupScreen(); Mine -> MineScreen(); is LabelScr -> LabelScreen(s.title)
            }
        }
    }
    Work.title.value?.let { ti -> val n = Work.total.intValue; val d = Work.done.intValue
        AlertDialog(onDismissRequest = {}, confirmButton = {}, title = { Text(ti) }, text = { Column { if (n > 0) LinearProgressIndicator(progress = { d.toFloat() / n }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if (n > 0) t("$d kati ya $n", "$d of $n") else t("Subiri kidogo…", "Please wait…"), Modifier.padding(top = 12.dp)); Text(t("Usifunge app.", "Keep the app open."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } }) }
}

@Composable fun HomeScreen() {
    val pick = Nav.pick.value != Pick.NONE
    val tab = if (pick) 0 else Nav.tab.intValue
    BackHandler(!pick && tab != 0) { Nav.tab.intValue = 0 }
    Scaffold(
        bottomBar = { if (!pick) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            listOf(Triple(Icons.Filled.Contacts, t("Anwani", "Contacts"), 0), Triple(Icons.AutoMirrored.Filled.Label, t("Lebo", "Labels"), 1), Triple(Icons.Filled.Storefront, t("Biashara", "Business"), 2), Triple(Icons.Filled.AutoAwesome, t("Zana", "Tools"), 3))
                .forEach { (i, l, n) -> NavigationBarItem(selected = tab == n, onClick = { Nav.tab.intValue = n }, icon = { Icon(i, null) }, label = { Text(l) }, colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.secondaryContainer, selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer)) } } },
        floatingActionButton = { if (!pick && tab == 0) FloatingActionButton(onClick = { Nav.go(Form()) }, containerColor = BrandGreen, contentColor = BrandNavy, shape = RoundedCornerShape(20.dp)) { Icon(Icons.Filled.PersonAdd, t("Ongeza mtu", "Add contact")) } }
    ) { p -> Box(Modifier.padding(p)) { when (tab) { 0 -> ListTab(pick); 1 -> LabelTab(); 2 -> BizTab(); else -> ToolTab() } } }
}

private sealed interface It { data class H(val s: String) : It; data class P(val k: Contact) : It }

@Composable fun ListTab(pick: Boolean) {
    val c = LocalContext.current; val scope = rememberCoroutineScope(); val hap = LocalHapticFeedback.current
    var q by remember { mutableStateOf("") }; var lab by remember { mutableStateOf<String?>(null) }
    val sel = remember { mutableStateListOf<Long>() }; var askDel by remember { mutableStateOf(false) }; var askLab by remember { mutableStateOf(false) }
    val all = Store.contacts.value; val labels = Store.labels.value
    BackHandler(sel.isNotEmpty()) { sel.clear() }; BackHandler(q.isNotEmpty() && sel.isEmpty()) { q = "" }
    val shown = remember(all, q, lab, labels) {
        val ids = labels.firstOrNull { it.title == lab }?.ids?.values?.toSet(); val base = if (ids == null) all else all.filter { k -> k.groups.any { it in ids } }
        if (q.isBlank()) base else { val w = q.trim().lowercase(); val d = w.filter { it.isDigit() }.trimStart('0').removePrefix("255"); val num = w.all { it.isDigit() || it in "+ -()" }
            base.filter { k -> k.name.lowercase().contains(w) || k.org.lowercase().contains(w) || k.emails.any { it.lowercase().contains(w) } || (num && d.length >= 2 && k.phones.any { p -> p.filter { it.isDigit() }.contains(d) }) }
                .sortedByDescending { k -> k.name.lowercase().split(' ').any { it.startsWith(w) } } }
    }
    val items = remember(shown, q) { if (q.isNotBlank()) shown.map { It.P(it) } else shown.groupBy { Repo.letter(it) }.flatMap { (l, v) -> listOf<It>(It.H(l)) + v.map { It.P(it) } } }
    val fav = remember(all) { all.filter { it.starred } }
    val st = rememberLazyListState()
    val lead = (if (q.isBlank() && lab == null && fav.isNotEmpty() && !pick) 1 else 0)
    Column(Modifier.fillMaxSize()) {
        if (sel.isNotEmpty()) Row(Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { sel.clear() }) { Icon(Icons.Filled.Close, t("Acha", "Cancel")) }; Text("${sel.size}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            IconButton(onClick = { sel.clear(); sel.addAll(shown.map { it.id }) }) { Icon(Icons.Filled.SelectAll, t("Chagua wote", "Select all")) }
            if (sel.size > 1) IconButton(onClick = { val l = all.filter { it.id in sel }; sel.clear(); Work.quick(c) { Repo.merge(c, l); t("Wameunganishwa", "Merged") } }) { Icon(Icons.Filled.MergeType, t("Unganisha", "Merge")) }
            IconButton(onClick = { askLab = true }) { Icon(Icons.AutoMirrored.Filled.Label, t("Weka lebo", "Add label")) }
            IconButton(onClick = { val l = all.filter { it.id in sel }; sel.clear(); Work.quick(c) { val f = java.io.File(c.cacheDir, "share").apply { mkdirs() }.resolve("anwani.vcf"); Vcf.write(c, l, f.outputStream()); shareFile(c, f); null } }) { Icon(Icons.Filled.Share, t("Shiriki", "Share")) }
            IconButton(onClick = { askDel = true }) { Icon(Icons.Filled.Delete, t("Futa", "Delete"), tint = MaterialTheme.colorScheme.error) }
        } else {
            if (pick) Text(t("Chagua mtu", "Choose a contact"), Modifier.padding(start = 24.dp, top = 12.dp), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            TextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), placeholder = { Text(t("Tafuta kati ya watu ${all.size}", "Search ${all.size} contacts")) }, singleLine = true, shape = CircleShape,
                leadingIcon = { Icon(Icons.Filled.Search, null) }, trailingIcon = { if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Close, t("Futa", "Clear")) } else IconButton(onClick = { Nav.go(Mine) }) { Icon(Icons.Filled.QrCode2, t("Kadi yangu", "My card")) } },
                colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent, focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh))
        }
        if (labels.isNotEmpty() && q.isBlank()) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(lab == null, { lab = null }, { Text(t("Wote", "All")) }, shape = CircleShape) }
            items(labels) { l -> FilterChip(lab == l.title, { lab = if (lab == l.title) null else l.title }, { Text(l.title) }, shape = CircleShape) } }
        Box(Modifier.weight(1f)) {
            when {
                !Store.loaded.value -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                all.isEmpty() -> Empty(Icons.Filled.Contacts, t("Bado hakuna mtu", "No contacts yet"), t("Ongeza mtu wa kwanza. Atahifadhiwa kwenye Google yako.", "Add your first contact. It will be saved to your Google account."), t("Ongeza mtu", "Add contact")) { Nav.go(Form()) }
                shown.isEmpty() -> Empty(Icons.Filled.SearchOff, t("Hayupo", "No match"), if (q.count { it.isDigit() } >= 6) t("Namba hii haijahifadhiwa.", "This number is not saved.") else t("Jaribu jina au namba nyingine.", "Try another name or number."), if (q.count { it.isDigit() } >= 6) t("Hifadhi namba hii", "Save this number") else null) { Nav.go(Form(phone = q.trim())) }
                else -> {
                    LazyColumn(state = st, contentPadding = PaddingValues(bottom = 96.dp, end = if (q.isBlank()) 18.dp else 0.dp)) {
                        if (lead == 1) item { Column { Head(t("Vipendwa", "Favorites")); LazyRow(contentPadding = PaddingValues(horizontal = 14.dp)) { items(fav, key = { it.id }) { k ->
                            Column(Modifier.width(82.dp).clip(RoundedCornerShape(18.dp)).clickable { Nav.go(Person(k.id)) }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) { Avatar(k.name, k.photo, 60.dp); Text(k.name.substringBefore(' '), Modifier.padding(top = 6.dp, start = 4.dp, end = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelLarge) } } } } }
                        items.forEach { x -> when (x) {
                            is It.H -> stickyHeader(key = "h" + x.s) { Text(x.s, Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 26.dp, top = 8.dp, bottom = 4.dp), color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.Black) }
                            is It.P -> item(key = x.k.id) { val k = x.k; PersonRow(k, if (q.isNotBlank()) (k.phones.firstOrNull { p -> p.filter { it.isDigit() }.contains(q.filter { it.isDigit() }.trimStart('0').ifEmpty { "x" }) } ?: k.phones.firstOrNull())?.let(::pretty) else null, k.id in sel,
                                long = if (pick) null else ({ hap.performHapticFeedback(HapticFeedbackType.LongPress); if (k.id in sel) sel.remove(k.id) else sel.add(k.id) })) {
                                if (sel.isNotEmpty()) { if (k.id in sel) sel.remove(k.id) else sel.add(k.id) }
                                else if (Nav.pick.value == Pick.CONTACT) Nav.onPick(Repo.uri(k)) else Nav.go(Person(k.id)) } }
                        } }
                    }
                    if (q.isBlank() && items.size > 25) { val heads = remember(items) { items.withIndex().filter { it.value is It.H }.map { (it.value as It.H).s to it.index } }
                        Scroller(heads.map { it.first }, Modifier.align(Alignment.CenterEnd)) { i -> hap.performHapticFeedback(HapticFeedbackType.TextHandleMove); scope.launch { st.scrollToItem(heads[i].second + lead) } } }
                }
            }
        }
    }
    if (askDel) { val l = all.filter { it.id in sel }; Ask(t("Futa watu ${l.size}?", "Delete ${l.size} contacts?"), t("Watafutwa kwenye simu na Google. Unaweza kuwarudisha kutoka Pipa ndani ya siku 30.", "They will be deleted from the phone and Google. You can restore them from Trash within 30 days."), t("Futa", "Delete"), true, { askDel = false }) {
        sel.clear(); Work.run(c, t("Inafuta", "Deleting"), l.size) { step -> var n = 0; l.forEachIndexed { i, k -> if (Repo.delete(c, k)) n++; step(i + 1) }; if (n == l.size) t("Wamefutwa $n", "$n deleted") else t("Wamefutwa $n. ${l.size - n} hawakufutwa kwa sababu nakala yao haikuhifadhiwa.", "$n deleted. ${l.size - n} were kept because they could not be backed up.") } } }
    if (askLab) { val l = all.filter { it.id in sel }; LabelDialog({ askLab = false }) { ti -> sel.clear(); Work.quick(c) { Repo.addTo(c, ti, l); t("Wamewekwa kwenye $ti", "Added to $ti") } } }
}

@Composable fun Scroller(l: List<String>, modifier: Modifier, on: (Int) -> Unit) {
    var h by remember { mutableIntStateOf(1) }; var cur by remember { mutableIntStateOf(-1) }; val go by rememberUpdatedState(on); val n by rememberUpdatedState(l.size)
    fun at(y: Float) { val i = (y / h * n).toInt().coerceIn(0, n - 1); if (i != cur) { cur = i; go(i) } }
    Row(modifier.fillMaxHeight().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (cur in l.indices) Box(Modifier.padding(end = 14.dp).size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) { Text(l[cur], color = MaterialTheme.colorScheme.onPrimary, fontSize = 28.sp, fontWeight = FontWeight.Black) }
        Column(Modifier.width(26.dp).onSizeChanged { h = it.height.coerceAtLeast(1) }.pointerInput(Unit) { awaitEachGesture { val d = awaitFirstDown(); at(d.position.y); d.consume(); while (true) { val e = awaitPointerEvent().changes.first(); if (!e.pressed) break; at(e.position.y); e.consume() }; cur = -1 } }, horizontalAlignment = Alignment.CenterHorizontally) {
            l.forEachIndexed { i, s -> Text(s, Modifier.padding(vertical = 1.dp), fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, color = if (i == cur) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant) } }
    }
}

// ---------- Lebo ----------
@Composable fun LabelDialog(close: () -> Unit, on: (String) -> Unit) { var s by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, title = { Text(t("Weka lebo", "Add label")) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { OutlinedTextField(s, { s = it }, Modifier.fillMaxWidth(), label = { Text(t("Lebo mpya", "New label")) }, singleLine = true); Spacer(Modifier.height(10.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Store.labels.value.forEach { l -> AssistChip({ close(); on(l.title) }, { Text(l.title) }) } } } },
        confirmButton = { TextButton(enabled = s.isNotBlank(), onClick = { close(); on(s.trim()) }) { Text(t("Weka", "Add")) } }, dismissButton = { TextButton(onClick = close) { Text(t("Ghairi", "Cancel")) } }) }

@Composable fun LabelTab() { val c = LocalContext.current; var new by remember { mutableStateOf(false) }; val ls = Store.labels.value; val all = Store.contacts.value
    LazyColumn(contentPadding = PaddingValues(bottom = 30.dp)) {
        item { Head(t("Lebo", "Labels"), t("+ Lebo mpya", "+ New label")) { new = true } }
        if (ls.isEmpty()) item { Empty(Icons.AutoMirrored.Filled.Label, t("Panga watu kwa makundi", "Organise people into groups"), t("Mfano: Familia, Wateja, Kanisani. Lebo zinaonekana pia kwenye Google Contacts.", "For example Family, Customers, Church. Labels also appear in Google Contacts."), t("Tengeneza lebo", "Create a label")) { new = true } }
        else item { Card_ { ls.forEach { l -> val g = l.ids.values.toSet(); val m = all.filter { k -> k.groups.any { it in g } }; Line(Icons.AutoMirrored.Filled.Label, l.title, t("Watu ${m.size}", "${m.size} people"), tint(l.title).let { if (MaterialTheme.colorScheme.background.luminance() < .2f) lerp(it, Color.White, .5f) else it }, { Row { m.take(3).forEach { Avatar(it.name, it.photo, 30.dp, Modifier.padding(start = 2.dp)) } } }) { Nav.go(LabelScr(l.title)) } } } }
    }
    if (new) { var s by remember { mutableStateOf("") }; AlertDialog(onDismissRequest = { new = false }, title = { Text(t("Lebo mpya", "New label")) }, text = { OutlinedTextField(s, { s = it }, singleLine = true, label = { Text(t("Jina", "Name")) }) },
        confirmButton = { TextButton(enabled = s.isNotBlank(), onClick = { new = false; Work.quick(c) { Repo.groupId(c, Prefs.account.value, s.trim()); Repo.sync(Prefs.account.value); null } }) { Text(t("Tengeneza", "Create")) } }) }
}
@Composable fun LabelScreen(title: String) { val c = LocalContext.current; val l = Store.labels.value.firstOrNull { it.title == title }; val g = l?.ids?.values?.toSet() ?: emptySet(); val m = Store.contacts.value.filter { k -> k.groups.any { it in g } }
    var menu by remember { mutableStateOf(false) }; var del by remember { mutableStateOf(false) }; var ren by remember { mutableStateOf(false) }; var add by remember { mutableStateOf(false) }
    Page(title, { IconButton(onClick = { add = true }) { Icon(Icons.Filled.PersonAdd, t("Ongeza watu", "Add people")) }; IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, t("Zaidi", "More")) }
        DropdownMenu(menu, { menu = false }) { DropdownMenuItem({ Text(t("Badilisha jina", "Rename")) }, { menu = false; ren = true }); DropdownMenuItem({ Text(t("Futa lebo", "Delete label")) }, { menu = false; del = true }) } }) { p ->
        LazyColumn(Modifier.padding(p)) { if (m.isEmpty()) item { Empty(Icons.Filled.Group, t("Hakuna mtu hapa", "Nobody here yet"), t("Ongeza watu kwenye lebo hii.", "Add people to this label."), t("Ongeza watu", "Add people")) { add = true } }
            items(m, key = { it.id }) { k -> PersonRow(k, end = { IconButton(onClick = { l?.let { x -> Work.quick(c) { Repo.removeFrom(c, x, k); null } } }) { Icon(Icons.Filled.RemoveCircleOutline, t("Ondoa", "Remove")) } }) { Nav.go(Person(k.id)) } } } }
    if (del && l != null) Ask(t("Futa lebo $title?", "Delete label $title?"), t("Watu waliomo hawafutwi.", "The people in it are not deleted."), t("Futa", "Delete"), true, { del = false }) { Nav.pop(); Work.quick(c) { Repo.deleteLabel(c, l); null } }
    if (ren && l != null) { var s by remember { mutableStateOf(title) }; AlertDialog(onDismissRequest = { ren = false }, title = { Text(t("Badilisha jina", "Rename")) }, text = { OutlinedTextField(s, { s = it }, singleLine = true) }, confirmButton = { TextButton(enabled = s.isNotBlank(), onClick = { ren = false; Nav.pop(); Work.quick(c) { Repo.renameLabel(c, l, s.trim()); null } }) { Text(t("Hifadhi", "Save")) } }) }
    if (add) { val s = remember { mutableStateListOf<Long>() }; var q by remember { mutableStateOf("") }; val rest = Store.contacts.value.filter { it !in m && (q.isBlank() || it.name.contains(q, true)) }
        ModalBottomSheet({ add = false }) { Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) { OutlinedTextField(q, { q = it }, Modifier.weight(1f), singleLine = true, placeholder = { Text(t("Tafuta", "Search")) }); Button({ val x = Store.contacts.value.filter { it.id in s }; add = false; Work.quick(c) { Repo.addTo(c, title, x); null } }, Modifier.padding(start = 10.dp), enabled = s.isNotEmpty()) { Text(t("Ongeza ${s.size}", "Add ${s.size}")) } }
            LazyColumn(Modifier.heightIn(max = 520.dp)) { items(rest, key = { it.id }) { k -> PersonRow(k, sel = k.id in s) { if (k.id in s) s.remove(k.id) else s.add(k.id) } } } } }
}
