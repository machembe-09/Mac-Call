@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package tz.mac.call.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tz.mac.call.*

fun pickedUri(i: Intent?): Uri? = if (Build.VERSION.SDK_INT >= 33)
    i?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
else @Suppress("DEPRECATION") i?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)

fun ringtonePicker(title: String, current: String?): Intent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_RINGTONE)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, true)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, title)
    .putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, current?.let { Uri.parse(it) })

fun ringtoneName(ctx: Context, uri: String?): String {
    if (uri.isNullOrBlank()) return t("Mlio wa kawaida wa simu", "Default ringtone")
    return try { RingtoneManager.getRingtone(ctx, Uri.parse(uri))?.getTitle(ctx) ?: "—" } catch (_: Exception) { "—" }
}

@Composable
fun DetailScreen(nav: Nav, number: String?, contactId: Long?) {
    val ctx = LocalContext.current
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val contacts = Store.contacts.value
    val byKey = Store.byKey.value
    val rev = Store.rev.value
    val pv = Prefs.version.intValue
    val contact = remember(contacts, contactId, number) {
        contactId?.let { id -> contacts.firstOrNull { it.id == id } } ?: number?.let { byKey[Prefs.key(it)] }
    }
    val main = number ?: contact?.numbers?.firstOrNull() ?: ""
    val history by produceState(emptyList<CallItem>(), main, contact, rev) {
        value = withContext(Dispatchers.IO) {
            val nums = contact?.numbers ?: listOf(main)
            nums.flatMap { Repo.calls(ctx, it, 300) }.distinctBy { it.id }.sortedByDescending { it.date }
        }
    }
    val address by produceState<Loc?>(null, contact) { value = withContext(Dispatchers.IO) { Repo.address(ctx, contact?.id) } }
    val blocked = remember(main, rev) { Blocker.isBlocked(ctx, main) }
    val spam = remember(main, pv) { Prefs.isSpam(main) }
    val saved = remember(main, pv) { Prefs.location(main) }
    var locDialog by remember { mutableStateOf(false) }
    var clearDialog by remember { mutableStateOf(false) }
    val ringLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK && contact != null) {
            Repo.setRingtone(ctx, contact.id, pickedUri(r.data)?.toString())
            Actions.reload()
        }
    }
    val pos by produceState<PosClient?>(null, main) {
        value = withContext(Dispatchers.IO) { PosBridge.find(ctx, main) }
        withContext(Dispatchers.IO) { PosBridge.fresh(ctx, main) }?.let { value = it }
    }
    val title = contact?.name ?: pos?.name ?: if (main.isBlank()) t("Namba iliyofichwa", "Private number") else Fmt.number(main)
    val info = remember(main) { NumberInfo.lookup(main).line() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.Filled.ArrowBack, null) } },
                actions = {
                    if (contact != null) {
                        IconButton(onClick = {
                            scope.launch(Dispatchers.IO) { Repo.setStarred(ctx, contact.id, !contact.starred); Store.reload(ctx) }
                        }) { Icon(if (contact.starred) Icons.Filled.Star else Icons.Filled.StarBorder, t("Kipendwa", "Favorite"), tint = if (contact.starred) Gold else MaterialTheme.colorScheme.onSurface) }
                        IconButton(onClick = { safeStart(ctx, Intent(Intent.ACTION_EDIT, Repo.contactUri(contact))) }) { Icon(Icons.Filled.Edit, t("Hariri", "Edit")) }
                    }
                }
            )
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(title, contact?.photo, 104.dp, spam)
                    Spacer(Modifier.height(12.dp))
                    Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                    pos?.let { Text(t("Mac-POS: ", "Mac-POS: ") + PosBridge.debtText(it), fontWeight = FontWeight.SemiBold,
                        color = if (it.debt > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary) }
                    if ((contact != null || pos != null) && main.isNotBlank()) Text(Fmt.number(main), color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.clip16().clickable { copyNumber(ctx, clip, main) }.padding(horizontal = 6.dp, vertical = 2.dp))
                    if (info.isNotBlank()) Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val loc = saved ?: address
                    if (loc != null) {
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.LocationOn, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.secondary)
                            Text(loc.text(), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (spam || blocked) {
                        Spacer(Modifier.height(6.dp))
                        AssistChip(onClick = {}, label = { Text(listOfNotNull(if (spam) "SPAM" else null, if (blocked) t("Imezuiwa", "Blocked") else null).joinToString(" · ")) },
                            leadingIcon = { Icon(Icons.Filled.Report, null, tint = BrandRed) })
                    }
                    Spacer(Modifier.height(16.dp))
                    if (main.isNotBlank()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        BigAction(Icons.Filled.Call, t("Piga", "Call")) { CallUi.call(ctx, main) }
                        BigAction(Icons.Filled.Sms, t("Ujumbe", "Message")) { Dialer.openSms(ctx, main) }
                        BigAction(Icons.Filled.LocationOn, t("Mahali", "Location")) { locDialog = true }
                        BigAction(Icons.Filled.Share, t("Shiriki", "Share")) { Dialer.share(ctx, "$title\n$main") }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            if (contact != null && contact.numbers.size > 1) {
                item { SectionTitle(t("Namba", "Numbers")) }
                items(contact.numbers.size) { i ->
                    val n = contact.numbers[i]
                    GroupItem(i, contact.numbers.size) {
                        RowItem(Icons.Filled.Phone, Fmt.number(n), NumberInfo.lookup(n).line(), onClick = { CallUi.call(ctx, n) }) {
                            IconButton(onClick = { Dialer.openSms(ctx, n) }) { Icon(Icons.Filled.Sms, null) }
                        }
                    }
                }
            }
            if (main.isNotBlank()) {
                item { SectionTitle(t("Chaguo", "Options")) }
                val opts = buildList<Opt> {
                    add(Opt(Icons.Filled.ContentCopy, t("Nakili namba", "Copy number"), { copyNumber(ctx, clip, main) }))
                    if (contact == null) add(Opt(Icons.Filled.PersonAdd, t("Ongeza kwenye anwani", "Add to contacts"), { safeStart(ctx, addContactIntent(main)) }))
                    add(Opt(Icons.Filled.Block, if (blocked) t("Ondoa kizuizi", "Unblock") else t("Zuia namba hii", "Block this number"),
                        { if (blocked) Blocker.unblock(ctx, main) else Blocker.block(ctx, main) }))
                    add(Opt(if (spam) Icons.Filled.CheckCircle else Icons.Filled.Report, if (spam) t("Si spam", "Not spam") else t("Ripoti kama spam", "Report as spam"),
                        { Prefs.markSpam(main, !spam) }))
                    if (contact != null) add(Opt(Icons.Filled.MusicNote, t("Mlio wa simu: ", "Ringtone: ") + ringtoneName(ctx, contact.ringtone),
                        { ringLauncher.launch(ringtonePicker(contact.name, contact.ringtone)) }))
                    add(Opt(Icons.Filled.Delete, t("Futa historia ya namba hii", "Delete call history"), { clearDialog = true }))
                }
                items(opts.size) { i ->
                    val o = opts[i]
                    GroupItem(i, opts.size) { RowItem(o.icon, o.text, onClick = o.action) }
                }
            }
            item { SectionTitle(t("Historia ya simu (${history.size})", "Call history (${history.size})")) }
            if (history.isEmpty()) item { Text(t("Hamjawahi kuwasiliana kwa simu.", "No calls yet."), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
            items(history.take(150), key = { it.id }) { c ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Fmt.typeIcon(c.type), null, tint = typeColor(c.type), modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(Fmt.typeText(c.type) + (Dialer.simLabelById(ctx, c.account)?.let { " · $it" } ?: ""), fontWeight = FontWeight.Medium)
                        Text(Fmt.time(c.date) + (Fmt.dur(c.duration).takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (locDialog) LocationDialog(main) { locDialog = false }
    if (clearDialog) ConfirmDialog(t("Futa historia?", "Delete history?"), t("Kumbukumbu zote za simu za namba hii zitafutwa.", "All calls with this number will be deleted."),
        t("Futa", "Delete"), { clearDialog = false }) {
        scope.launch(Dispatchers.IO) { (contact?.numbers ?: listOf(main)).forEach { Repo.deleteNumber(ctx, it) }; Store.reload(ctx) }
    }
}

class Opt(val icon: ImageVector, val text: String, val action: () -> Unit)

@Composable
fun BigAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip16().clickable(onClick = onClick).padding(8.dp)) {
        Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Icon(icon, null, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
