@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package tz.mac.call.ui

import android.content.Context
import android.content.Intent
import android.provider.CallLog.Calls
import android.provider.ContactsContract
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tz.mac.call.*

data class Entry(val first: CallItem, val ids: List<Long>, val count: Int)

object Spam {
    /** Namba isiyo kwenye anwani iliyopiga mara 3+ ndani ya saa 24 bila kupokelewa. */
    fun auto(calls: List<CallItem>, byKey: Map<String, Contact>): Set<String> {
        if (!Prefs.bool("spam_auto", true)) return emptySet()
        val now = System.currentTimeMillis()
        return calls.asSequence()
            .filter { now - it.date < 86_400_000L && (it.type == Calls.MISSED_TYPE || it.type == Calls.REJECTED_TYPE) }
            .groupBy { Prefs.key(it.number) }
            .filter { (k, l) -> k.length >= 6 && l.size >= 3 && !byKey.containsKey(k) && l.all { it.name == null } && !Prefs.isNotSpam(k) }
            .keys
    }

    fun isSpam(n: String?, auto: Set<String>): Boolean = Prefs.isSpam(n) || (Prefs.key(n) in auto)

    fun entries(calls: List<CallItem>, filter: Int, byKey: Map<String, Contact>, auto: Set<String>): List<Entry> {
        val list = calls.filter { c ->
            when (filter) {
                1 -> c.type == Calls.MISSED_TYPE
                2 -> byKey.containsKey(Prefs.key(c.number))
                3 -> !isSpam(c.number, auto)
                4 -> isSpam(c.number, auto)
                else -> true
            }
        }
        val out = ArrayList<Entry>()
        var cur: CallItem? = null
        var ids = ArrayList<Long>()
        fun flush() { cur?.let { out += Entry(it, ids, ids.size) } }
        for (c in list) {
            val p = cur
            val same = p != null && Prefs.key(p.number) == Prefs.key(c.number) && p.number.isNotBlank() &&
                (p.type == Calls.MISSED_TYPE) == (c.type == Calls.MISSED_TYPE) && Fmt.dayDiff(p.date) == Fmt.dayDiff(c.date)
            if (same) ids.add(c.id) else { flush(); cur = c; ids = arrayListOf(c.id) }
        }
        flush()
        return out
    }
}

fun addContactIntent(number: String): Intent = Intent(ContactsContract.Intents.Insert.ACTION)
    .setType(ContactsContract.RawContacts.CONTENT_TYPE)
    .putExtra(ContactsContract.Intents.Insert.PHONE, number)

fun safeStart(ctx: Context, i: Intent) {
    // Kuhifadhi au kuhariri mtu: fungua Mac-Contacts kama ipo, la sivyo app ya anwani ya simu
    if (i.action == Intent.ACTION_INSERT || i.action == Intent.ACTION_EDIT) try { ctx.startActivity(Intent(i).setPackage("tz.mac.contacts")); return } catch (_: Exception) { }
    try { ctx.startActivity(i) } catch (_: Exception) { Toast.makeText(ctx, t("Haikuweza kufunguka", "Couldn't open"), Toast.LENGTH_SHORT).show() }
}

fun subtitleFor(number: String): String {
    if (!Prefs.bool("caller_id", true)) return ""
    Prefs.location(number)?.let { return "📍 " + it.text() }
    return NumberInfo.lookup(number).line()
}

// =============================== ZA KARIBUNI ===============================
@Composable
fun RecentsTab(nav: Nav) {
    val ctx = LocalContext.current
    val calls = Store.calls.value
    val byKey = Store.byKey.value
    val pv = Prefs.version.intValue
    val rev = Store.rev.value
    var filter by rememberSaveable { mutableIntStateOf(0) }
    var expanded by remember { mutableStateOf<Long?>(null) }
    var menuFor by remember { mutableStateOf<Entry?>(null) }
    var locFor by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) { Repo.markMissedRead(ctx) }
        Notifier.cancelMissed(ctx)
    }
    val auto = remember(calls, byKey, pv) { Spam.auto(calls, byKey) }
    val entries = remember(calls, filter, byKey, pv, rev, auto) { Spam.entries(calls, filter, byKey, auto) }
    val missedCount = remember(calls) { calls.count { it.type == Calls.MISSED_TYPE && Fmt.dayDiff(it.date) == 0 } }

    Column(Modifier.fillMaxSize()) {
        val chips = listOf(
            t("Zote", "All"), t("Ulizokosa", "Missed") + if (missedCount > 0) " ($missedCount)" else "",
            t("Anwani", "Contacts"), t("Si spam", "Non-spam"), "Spam"
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(chips.size) { i ->
                FilterChip(
                    selected = filter == i, onClick = { filter = i }, label = { Text(chips[i]) },
                    leadingIcon = if (filter == i) { { Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) } } else null,
                    shape = RoundedCornerShape(50)
                )
            }
        }
        if (entries.isEmpty()) {
            Empty(Icons.Filled.History, when (filter) {
                1 -> t("Hakuna simu uliyokosa", "No missed calls")
                4 -> t("Hakuna spam. Vizuri!", "No spam calls")
                else -> t("Hakuna kumbukumbu za simu bado", "No call history yet")
            })
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
            var last = ""
            entries.forEach { e ->
                val g = Fmt.group(e.first.date)
                if (g != last) {
                    last = g
                    item(key = "h_${e.first.id}") { GroupHeader(g) }
                }
                item(key = e.first.id) {
                    val contact = byKey[Prefs.key(e.first.number)]
                    CallRow(nav, e, contact, Spam.isSpam(e.first.number, auto), expanded == e.first.id,
                        onToggle = { expanded = if (expanded == e.first.id) null else e.first.id },
                        onLong = { menuFor = e }, onLocation = { locFor = e.first.number })
                }
            }
        }
    }

    menuFor?.let { e -> CallMenu(nav, e, byKey[Prefs.key(e.first.number)], { menuFor = null }, { locFor = it }) }
    locFor?.let { n -> LocationDialog(n) { locFor = null } }
}

@Composable
fun GroupHeader(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(start = 20.dp, top = 14.dp, bottom = 6.dp))
}

@Composable
fun Empty(icon: ImageVector, text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.outlineVariant)
        Spacer(Modifier.height(12.dp))
        Text(text, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CallRow(nav: Nav, e: Entry, contact: Contact?, spam: Boolean, expanded: Boolean, onToggle: () -> Unit, onLong: () -> Unit, onLocation: () -> Unit) {
    val ctx = LocalContext.current
    val c = e.first
    val hidden = c.number.isBlank()
    val title = contact?.name ?: c.name ?: if (hidden) t("Namba iliyofichwa", "Private number") else Fmt.number(c.number)
    val missed = c.type == Calls.MISSED_TYPE
    val sim = remember(c.account) { Dialer.simLabelById(ctx, c.account) }
    val sub = remember(c.number, Prefs.version.intValue) { if (hidden) "" else subtitleFor(c.number) }
    SwipeRow(c.number.takeIf { !hidden }) {
    Column(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = onToggle, onLongClick = onLong)
            .then(if (expanded) Modifier.background(MaterialTheme.colorScheme.surfaceContainer) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(title, contact?.photo ?: c.photo, 46.dp, spam)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title + if (e.count > 1) "  (${e.count})" else "", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (missed || spam) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Fmt.typeIcon(c.type), null, Modifier.size(15.dp), tint = typeColor(c.type))
                    Spacer(Modifier.width(4.dp))
                    Text(listOfNotNull(if (spam) "SPAM" else null, Fmt.typeText(c.type), sim, Fmt.time(c.date)).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (!hidden) IconButton(onClick = { CallUi.call(ctx, c.number) }) { Icon(Icons.Filled.Call, t("Piga", "Call"), tint = MaterialTheme.colorScheme.primary) }
        }
        AnimatedVisibility(expanded && !hidden) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp, start = 52.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                MiniAction(Icons.Filled.Sms, t("Ujumbe", "Message")) { Dialer.openSms(ctx, c.number) }
                MiniAction(Icons.Filled.History, t("Historia", "History")) { nav.push(Route.Detail(c.number, contact?.id)) }
                MiniAction(Icons.Filled.LocationOn, t("Mahali", "Location")) { onLocation() }
                if (contact == null) MiniAction(Icons.Filled.PersonAdd, t("Ongeza", "Add")) { safeStart(ctx, addContactIntent(c.number)) }
            }
        }
    }
    }
}

@Composable
fun MiniAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.clip16().clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

fun Modifier.clip16(): Modifier = this.then(Modifier.clip(RoundedCornerShape(16.dp)))

/** Nakili namba ya simu na onyesha ujumbe mfupi. */
fun copyNumber(ctx: android.content.Context, clip: androidx.compose.ui.platform.ClipboardManager, number: String?) {
    val n = number?.trim().orEmpty()
    if (n.isBlank()) return
    clip.setText(AnnotatedString(n))
    Toast.makeText(ctx, t("Namba imenakiliwa", "Number copied"), Toast.LENGTH_SHORT).show()
}

/**
 * Inafunika mstari ili uweze kuuteleza: kulia kupiga simu, kushoto kwenda kwenye ujumbe (SMS).
 */
@Composable
fun SwipeRow(number: String?, content: @Composable () -> Unit) {
    if (number.isNullOrBlank()) { content(); return }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val offset = remember(number) { Animatable(0f) }
    val d = LocalDensity.current
    val max = with(d) { 112.dp.toPx() }
    val threshold = with(d) { 78.dp.toPx() }
    val v = offset.value
    Box(Modifier.fillMaxWidth()) {
        Row(Modifier.matchParentSize().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
            // Kulia (teleza kulia) = Piga simu
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Call, null, tint = CallGreen, modifier = Modifier.size(26.dp).alpha((v / threshold).coerceIn(0f, 1f)))
                if (v > 20f) { Spacer(Modifier.width(8.dp)); Text(t("Piga", "Call"), color = CallGreen, fontWeight = FontWeight.SemiBold) }
            }
            Spacer(Modifier.weight(1f))
            // Kushoto (teleza kushoto) = Ujumbe
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (v < -20f) { Text(t("Ujumbe", "Message"), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold); Spacer(Modifier.width(8.dp)) }
                Icon(Icons.Filled.Sms, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp).alpha((-v / threshold).coerceIn(0f, 1f)))
            }
        }
        Box(
            Modifier.offset { IntOffset(v.roundToInt(), 0) }
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .pointerInput(number) {
                    detectHorizontalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                when {
                                    offset.value > threshold -> { CallUi.call(ctx, number); offset.animateTo(0f) }
                                    offset.value < -threshold -> { Dialer.openSms(ctx, number); offset.animateTo(0f) }
                                    else -> offset.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = { scope.launch { offset.animateTo(0f) } },
                        onHorizontalDrag = { change, dx -> change.consume(); scope.launch { offset.snapTo((offset.value + dx).coerceIn(-max, max)) } }
                    )
                }
        ) { content() }
    }
}

@Composable
fun CallMenu(nav: Nav, e: Entry, contact: Contact?, onDismiss: () -> Unit, onLocation: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val n = e.first.number
    val blocked = remember(n) { Blocker.isBlocked(ctx, n) }
    val spam = Prefs.isSpam(n)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(contact?.name ?: e.first.name ?: Fmt.number(n).ifBlank { t("Namba iliyofichwa", "Private number") }) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (n.isNotBlank()) {
                    MenuLine(Icons.Filled.ContentCopy, t("Nakili namba", "Copy number")) {
                        clip.setText(AnnotatedString(n)); Toast.makeText(ctx, t("Imenakiliwa", "Copied"), Toast.LENGTH_SHORT).show(); onDismiss()
                    }
                    MenuLine(Icons.Filled.Dialpad, t("Hariri namba kabla ya kupiga", "Edit number before call")) { onDismiss(); nav.push(Route.Dial(n)) }
                    MenuLine(Icons.Filled.LocationOn, t("Weka mahali (Mkoa/Wilaya/Kijiji)", "Set location")) { onDismiss(); onLocation(n) }
                    MenuLine(if (spam) Icons.Filled.CheckCircle else Icons.Filled.Report, if (spam) t("Si spam", "Not spam") else t("Ripoti kama spam", "Report as spam")) {
                        Prefs.markSpam(n, !spam); onDismiss()
                    }
                    MenuLine(Icons.Filled.Block, if (blocked) t("Ondoa kizuizi", "Unblock") else t("Zuia namba", "Block number")) {
                        if (blocked) Blocker.unblock(ctx, n) else Blocker.block(ctx, n); onDismiss()
                    }
                    if (contact == null) MenuLine(Icons.Filled.PersonAdd, t("Ongeza kwenye anwani", "Add to contacts")) { onDismiss(); safeStart(ctx, addContactIntent(n)) }
                }
                MenuLine(Icons.Filled.Delete, t("Futa kwenye kumbukumbu", "Delete from history")) {
                    onDismiss(); scope.launch(Dispatchers.IO) { Repo.deleteIds(ctx, e.ids); Store.reload(ctx) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Funga", "Close")) } }
    )
}

@Composable
fun MenuLine(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip16().clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(16.dp))
        Text(text)
    }
}

// =============================== VIPENDWA ===============================
data class Fav(val name: String, val number: String, val photo: String?, val contact: Contact?)

@Composable
fun FavoritesTab(nav: Nav) {
    val ctx = LocalContext.current
    val contacts = Store.contacts.value
    val calls = Store.calls.value
    val byKey = Store.byKey.value
    val favs = remember(contacts) { contacts.filter { it.starred && it.numbers.isNotEmpty() } }
    val frequent = remember(calls, byKey) {
        val now = System.currentTimeMillis()
        calls.asSequence()
            .filter { now - it.date < 30L * 86_400_000 && it.number.isNotBlank() && (it.type == Calls.OUTGOING_TYPE || it.type == Calls.INCOMING_TYPE) }
            .groupBy { Prefs.key(it.number) }
            .entries.sortedByDescending { it.value.size }
            .mapNotNull { (k, l) ->
                val ct = byKey[k]
                if (ct?.starred == true) null else Fav(ct?.name ?: Fmt.number(l.first().number), l.first().number, ct?.photo, ct)
            }
            .take(9).toList()
    }
    if (favs.isEmpty() && frequent.isEmpty()) {
        Empty(Icons.Filled.StarBorder, t("Bado huna vipendwa.\nFungua anwani kisha bonyeza ⭐ juu ili kumweka hapa.", "No favorites yet.\nOpen a contact and tap ⭐."))
        return
    }
    LazyVerticalGrid(GridCells.Adaptive(104.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 96.dp)) {
        if (favs.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { GroupHeader(t("Vipendwa", "Favorites")) }
            items(favs, key = { "f${it.id}" }) { c -> FavTile(Fav(c.name, c.numbers.first(), c.photo, c), nav) }
        }
        if (frequent.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { GroupHeader(t("Unaowasiliana nao mara kwa mara", "Frequently contacted")) }
            items(frequent, key = { "q${it.number}" }) { f -> FavTile(f, nav) }
        }
    }
}

@Composable
fun FavTile(f: Fav, nav: Nav) {
    val ctx = LocalContext.current
    Column(
        Modifier.padding(4.dp).clip16()
            .combinedClickable(onClick = { CallUi.call(ctx, f.number) }, onLongClick = { nav.push(Route.Detail(f.number, f.contact?.id)) })
            .padding(vertical = 12.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Avatar(f.name, f.photo, 72.dp)
        Spacer(Modifier.height(8.dp))
        Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

// =============================== ANWANI ===============================
@Composable
fun ContactsTab(nav: Nav) {
    val ctx = LocalContext.current
    val contacts = Store.contacts.value
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 96.dp)) {
        item {
            Row(Modifier.fillMaxWidth().clickable { safeStart(ctx, addContactIntent("")) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip16().background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.PersonAdd, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                Spacer(Modifier.width(14.dp))
                Text(t("Ongeza anwani mpya", "Create new contact"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            }
        }
        item {
            Text(t("Anwani ${contacts.size}", "${contacts.size} contacts"), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 20.dp, bottom = 4.dp))
        }
        var last = ""
        contacts.forEach { c ->
            val l = c.name.firstOrNull()?.uppercaseChar()?.let { if (it.isLetter()) it.toString() else "#" } ?: "#"
            if (l != last) {
                last = l
                stickyHeader(key = "s_${c.id}") { GroupHeader(l) }
            }
            item(key = c.id) { ContactRow(c, nav) }
        }
    }
}

@Composable
fun ContactRow(c: Contact, nav: Nav, sub: String? = null) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    SwipeRow(c.numbers.firstOrNull()) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = { nav.push(Route.Detail(null, c.id)) }, onLongClick = { copyNumber(ctx, clip, c.numbers.firstOrNull()) })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(c.name, c.photo, 44.dp)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(c.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (c.starred) Icon(Icons.Filled.Star, null, tint = Gold, modifier = Modifier.size(18.dp))
    }
    }
}

// =============================== KUTAFUTA ===============================
@Composable
fun SearchResults(nav: Nav, query: String) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    val contacts = Store.contacts.value
    val calls = Store.calls.value
    val byKey = Store.byKey.value
    val q = query.trim().lowercase()
    val digits = q.filter { it.isDigit() }
    // Gawa utafutaji katika maneno; kila neno lazima lionekane mahali popote ndani ya jina.
    val terms = remember(q) { q.split(Regex("\\s+")).filter { it.isNotBlank() } }
    val cMatches = remember(q, contacts) {
        contacts.filter { c ->
            val name = c.name.lowercase()
            val nameHit = terms.isNotEmpty() && terms.all { name.contains(it) }
            val numHit = digits.length >= 2 && c.numbers.any { it.filter(Char::isDigit).contains(digits) }
            nameHit || numHit
        }
    }
    val nMatches = remember(q, calls, byKey) {
        if (digits.length < 2) emptyList() else calls.asSequence()
            .filter { it.number.filter(Char::isDigit).contains(digits) && !byKey.containsKey(Prefs.key(it.number)) }
            .distinctBy { Prefs.key(it.number) }.take(20).toList()
    }
    val looksLikeNumber = query.trim().isNotEmpty() && query.trim().all { it.isDigit() || it in "+*# " }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
        if (looksLikeNumber) {
            item {
                MenuLine(Icons.Filled.Call, t("Piga ${query.trim()}", "Call ${query.trim()}")) { CallUi.call(ctx, query.trim()) }
                MenuLine(Icons.Filled.PersonAdd, t("Ongeza kwenye anwani", "Add to contacts")) { safeStart(ctx, addContactIntent(query.trim())) }
                MenuLine(Icons.Filled.Sms, t("Tuma SMS", "Send SMS")) { Dialer.openSms(ctx, query.trim()) }
            }
        }
        if (cMatches.isNotEmpty()) {
            item { GroupHeader(t("Anwani", "Contacts")) }
            items(cMatches, key = { "c${it.id}" }) { c -> ContactRow(c, nav, c.numbers.firstOrNull()?.let { Fmt.number(it) }) }
        }
        if (nMatches.isNotEmpty()) {
            item { GroupHeader(t("Kwenye kumbukumbu za simu", "In call history")) }
            items(nMatches, key = { "n${it.id}" }) { c ->
                Row(Modifier.fillMaxWidth().combinedClickable(onClick = { nav.push(Route.Detail(c.number, null)) }, onLongClick = { copyNumber(ctx, clip, c.number) }).padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Avatar(null, null, 44.dp, Prefs.isSpam(c.number))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.number(c.number), fontWeight = FontWeight.Medium)
                        Text(subtitleFor(c.number).ifBlank { Fmt.time(c.date) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { CallUi.call(ctx, c.number) }) { Icon(Icons.Filled.Call, null, tint = MaterialTheme.colorScheme.primary) }
                }
            }
        }
        if (cMatches.isEmpty() && nMatches.isEmpty() && !looksLikeNumber) {
            item { Empty(Icons.Filled.Search, t("Hakuna matokeo ya \"$query\"", "No results for \"$query\"")) }
        }
    }
}
