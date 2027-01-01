@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package tz.mac.call.ui

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.net.Uri
import android.provider.CallLog.Calls
import android.provider.Settings
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tz.mac.call.*

private fun openSys(ctx: android.content.Context, i: Intent) = safeStart(ctx, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

@Composable
fun SettingsScreen(nav: Nav, page: String) {
    if (Prefs.settingsLocked() && !Prefs.settingsUnlocked.value) {
        SettingsLockGate(nav); return
    }
    when (page) {
        "callerid" -> CallerIdPage(nav)
        "a11y" -> AccessibilityPage(nav)
        "assisted" -> AssistedPage(nav)
        "blocked" -> BlockedPage(nav)
        "accounts" -> AccountsPage(nav)
        "display" -> DisplayPage(nav)
        "gesture" -> GesturePage(nav)
        "quick" -> QuickPage(nav)
        "sounds" -> SoundsPage(nav)
        "voicemail" -> VoicemailPage(nav)
        "emoji" -> EmojiPage(nav)
        "ringtones" -> RingtonesPage(nav)
        "card" -> CardPage(nav)
        "speed" -> SpeedPage(nav)
        "stats" -> StatsPage(nav)
        "about" -> AboutPage(nav)
        "recordings" -> RecordingsPage(nav)
        else -> MainSettings(nav)
    }
}

class SItem(val icon: ImageVector, val title: String, val sub: String?, val page: String?, val action: (() -> Unit)? = null)

// ------------------------------------------------------------------ Kufuli ya Settings
@Composable
fun SettingsLockGate(nav: Nav) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    PageScaffold(t("Mipangilio imefungwa", "Settings locked"), { nav.pop() }) {
        item {
            Spacer(Modifier.height(40.dp))
            Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Lock, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(18.dp))
                Text(t("Weka nenosiri kuingia", "Enter password to continue"), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(18.dp))
                OutlinedTextField(pin, { pin = it; err = false }, label = { Text(t("Nenosiri", "Password")) },
                    singleLine = true, isError = err,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth())
                if (err) { Spacer(Modifier.height(6.dp)); Text(t("Nenosiri si sahihi", "Wrong password"), color = MaterialTheme.colorScheme.error, fontSize = 13.sp) }
                Spacer(Modifier.height(18.dp))
                Button(onClick = { if (Prefs.checkPin(pin)) Prefs.settingsUnlocked.value = true else { err = true; pin = "" } },
                    enabled = pin.isNotBlank(), modifier = Modifier.fillMaxWidth()) { Text(t("Fungua", "Unlock")) }
            }
        }
    }
}

@Composable
fun LockSetDialog(onDismiss: () -> Unit) {
    var p1 by remember { mutableStateOf("") }
    var p2 by remember { mutableStateOf("") }
    val ctx = LocalContext.current
    val on = Prefs.settingsLocked()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (on) t("Badilisha nenosiri", "Change password") else t("Weka nenosiri la Settings", "Set Settings password")) },
        text = {
            Column {
                Text(t("Nenosiri litahitajika kila unapofungua Mipangilio.", "The password is required each time Settings is opened."), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(p1, { p1 = it }, label = { Text(t("Nenosiri jipya", "New password")) }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(p2, { p2 = it }, label = { Text(t("Thibitisha nenosiri", "Confirm password")) }, singleLine = true,
                    visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (p1.isNotBlank() && p1 == p2) {
                    Prefs.setPin(p1); Prefs.settingsUnlocked.value = true
                    Toast.makeText(ctx, t("Nenosiri limewekwa", "Password set"), Toast.LENGTH_SHORT).show(); onDismiss()
                } else Toast.makeText(ctx, t("Nenosiri hazilingani", "Passwords don't match"), Toast.LENGTH_SHORT).show()
            }) { Text(t("Hifadhi", "Save")) }
        },
        dismissButton = {
            Row {
                if (on) TextButton(onClick = {
                    Prefs.setPin(""); Prefs.settingsUnlocked.value = true
                    Toast.makeText(ctx, t("Nenosiri limeondolewa", "Password removed"), Toast.LENGTH_SHORT).show(); onDismiss()
                }) { Text(t("Ondoa", "Remove"), color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text(t("Ghairi", "Cancel")) }
            }
        }
    )
}

@Composable
fun MainSettings(nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val pv = Prefs.version.intValue
    var lockDlg by remember { mutableStateOf(false) }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val ok = try {
                ctx.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { w ->
                    w.write("Jina,Namba,Aina,Tarehe,Muda (sekunde),SIM\n")
                    Store.calls.value.forEach { c ->
                        val name = (Store.byKey.value[Prefs.key(c.number)]?.name ?: c.name ?: "").replace("\"", "'")
                        w.write("\"$name\",\"${c.number}\",\"${Fmt.typeText(c.type)}\",\"${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.US).format(java.util.Date(c.date))}\",${c.duration},\"${Dialer.simLabelById(ctx, c.account) ?: ""}\"\n")
                    }
                }
                true
            } catch (_: Exception) { false }
            launch(Dispatchers.Main) { Toast.makeText(ctx, if (ok) t("Imehifadhiwa", "Saved") else t("Imeshindikana", "Failed"), Toast.LENGTH_SHORT).show() }
        }
    }
    val general = listOf(
        SItem(Icons.Filled.Accessibility, t("Ufikivu", "Accessibility"), t("Kutangaza jina, flash, maandishi makubwa", "Announce caller, flash, large text"), "a11y"),
        SItem(Icons.Filled.Public, t("Upigaji uliosaidiwa", "Assisted dialing"), t("Ongeza +255 ukiwa nje ya nchi", "Add country code when abroad"), "assisted"),
        SItem(Icons.Filled.Block, t("Namba zilizozuiwa", "Blocked numbers"), null, "blocked"),
        SItem(Icons.Filled.SimCard, t("Akaunti za kupiga (SIM)", "Calling accounts"), t("SIM ya msingi, kuhamisha simu, simu ikisubiri", "Default SIM, forwarding, waiting"), "accounts"),
        SItem(Icons.Filled.Palette, t("Chaguo za mwonekano", "Display options"), t("Giza/mwanga, lugha, mpangilio wa majina", "Theme, language, names"), "display"),
        SItem(Icons.Filled.Swipe, t("Ishara ya simu inayoingia", "Incoming call gesture"), null, "gesture"),
        SItem(Icons.Filled.Chat, t("Majibu ya haraka", "Quick responses"), null, "quick"),
        SItem(Icons.Filled.VolumeUp, t("Sauti na mtetemo", "Sounds and vibration"), null, "sounds"),
        SItem(Icons.Filled.Voicemail, t("Ujumbe wa sauti (Voicemail)", "Voicemail"), null, "voicemail"),
        SItem(Icons.Filled.MusicNote, t("Milio ya anwani", "Contact ringtones"), null, "ringtones"),
        SItem(Icons.Filled.ContactPage, t("Kadi ya simu", "Calling card"), t("Kadi yako na mandhari ya skrini ya simu", "Your card & call screen style"), "card")
    )
    val more = listOf(
        SItem(Icons.Filled.Lock, t("Funga Settings kwa nenosiri", "Lock Settings with a password"),
            if (pv >= 0 && Prefs.settingsLocked()) t("Imewashwa ✓ — gusa kubadilisha au kuondoa", "On ✓ — tap to change or remove")
            else t("Weka nenosiri la kuingia Mipangilio", "Set a password to open Settings"), null) { lockDlg = true },
        SItem(Icons.Filled.FiberManualRecord, t("Rekodi za simu", "Call recordings"), t("Sikiliza, shiriki au futa", "Play, share or delete"), "recordings"),
        SItem(Icons.Filled.Speed, t("Upigaji wa haraka", "Speed dial"), t("Vitufe 2-9", "Keys 2-9"), "speed"),
        SItem(Icons.Filled.BarChart, t("Takwimu za simu", "Call statistics"), null, "stats"),
        SItem(Icons.Filled.FileDownload, t("Hifadhi kumbukumbu za simu (CSV)", "Export call history (CSV)"), t("Faili la Excel/Sheets", "Opens in Excel/Sheets"), null) {
            exporter.launch("Mac-Call-kumbukumbu.csv")
        },
        SItem(Icons.Filled.PhoneAndroid, t("Weka kama app ya simu ya msingi", "Set as default phone app"),
            if (Dialer.isDefault(ctx)) t("Tayari ni ya msingi ✓", "Already default ✓") else t("Bado", "Not yet"), null) { Actions.setDefault() },
        SItem(Icons.Filled.Info, t("Kuhusu Mac-Call", "About Mac-Call"), null, "about")
    )
    PageScaffold(t("Mipangilio", "Settings"), { nav.pop() }) {
        item {
            Spacer(Modifier.height(8.dp))
            GroupItem(0, 1) {
                RowItem(Icons.Filled.Report, t("Kitambulisho cha mpigaji na spam", "Caller ID & spam"),
                    t("Jina, mtandao, mahali na kuchuja spam", "Name, network, location & spam filter"), onClick = { nav.push(Route.Settings("callerid")) })
            }
        }
        item { Text(t("Jumla", "General"), color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, top = 22.dp, bottom = 8.dp)) }
        items(general.size) { i ->
            val s = general[i]
            GroupItem(i, general.size) { RowItem(s.icon, s.title, s.sub, onClick = { s.page?.let { nav.push(Route.Settings(it)) } ?: s.action?.invoke() }) }
        }
        item { SectionTitle(t("Zaidi", "More")) }
        items(more.size) { i ->
            val s = more[i]
            GroupItem(i, more.size) { RowItem(s.icon, s.title, s.sub, onClick = { s.page?.let { nav.push(Route.Settings(it)) } ?: s.action?.invoke() }) }
        }
    }
    if (lockDlg) LockSetDialog { lockDlg = false }
}

// ------------------------------------------------------------------ Caller ID & spam
@Composable
fun CallerIdPage(nav: Nav) {
    val ctx = LocalContext.current
    var addDialog by remember { mutableStateOf(false) }
    val pv = Prefs.version.intValue
    val spamList = remember(pv) { Prefs.set("spam").sorted() }
    val screeningHeld = remember(pv) {
        try { if (android.os.Build.VERSION.SDK_INT >= 29) ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING) else Dialer.isDefault(ctx) } catch (_: Exception) { false }
    }
    PageScaffold(t("Kitambulisho cha mpigaji na spam", "Caller ID & spam"), { nav.pop() }) {
        item { SectionTitle(t("Kitambulisho", "Caller ID")) }
        item { SwitchItem(0, 3, t("Onyesha mtandao na mahali", "Show network & location"), t("Mtandao (Vodacom, Airtel, Yas, Halotel, TTCL…), nchi, na Mkoa/Wilaya/Kijiji ulichohifadhi au kilicho kwenye anwani", "Network, country and saved location"), "caller_id", true) }
        item { SwitchItem(1, 3, t("Onyesha ujumbe na simu ya mwisho", "Show last message & call"), t("Chini ya jina la anayepiga", "Below the caller's name"), "history_on_call", true) }
        item { SwitchItem(2, 3, t("Onyesha deni la mteja simu inapoita", "Show customer debt while ringing"), t("Mteja wa Mac-POS. Ukizima, deni litaonekana baada ya kupokea simu tu. Inahitaji Mac - SMS iliyoingia kwenye akaunti ya Mac-POS", "Mac-POS customers. When off, debt shows only after answering. Needs Mac - SMS signed in to Mac-POS"), "pos_debt", true) }
        item { SectionTitle("Spam") }
        item { SwitchItem(0, 4, t("Chuja simu za spam", "Filter spam calls"), t("Namba ulizoripoti kama spam hazitaita kabisa", "Reported numbers won't ring"), "spam_filter", true) }
        item { SwitchItem(1, 4, t("Tambua spam kiotomatiki", "Auto-detect spam"), t("Namba isiyo kwenye anwani iliyokupigia mara 3+ ndani ya saa 24 bila kupokelewa inawekwa alama ya SPAM", "Unknown numbers calling 3+ times in 24h get flagged"), "spam_auto", true) }
        item { SwitchItem(2, 4, t("Zuia namba zisizo kwenye anwani", "Block unknown numbers"), t("Tahadhari: hata simu muhimu kutoka kwa wasiojulikana zitazuiwa", "Careful: blocks all unknown callers"), "block_unknown", false) }
        item { SwitchItem(3, 4, t("Zuia namba zilizofichwa", "Block private numbers"), t("Simu zisizoonyesha namba (Private/Unknown)", "Calls with hidden caller ID"), "block_private", false) }
        if (!screeningHeld) item {
            InfoCard(t("Ili spam izuiwe kabla haijaita, ruhusu Mac-Call kuchuja simu.", "Allow Mac-Call to screen calls so spam is blocked before ringing."), Icons.Filled.Shield)
            Button(onClick = { Actions.setScreening() }, modifier = Modifier.fillMaxWidth()) { Text(t("Ruhusu kuchuja simu", "Allow call screening")) }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { SectionTitle(t("Namba ulizoripoti kama spam (${spamList.size})", "Reported spam (${spamList.size})")) }
                TextButton(onClick = { addDialog = true }) { Icon(Icons.Filled.Add, null); Text(t("Ongeza", "Add")) }
            }
        }
        if (spamList.isEmpty()) item { Text(t("Hakuna bado. Bonyeza kwa muda mrefu simu kwenye Za karibuni > Ripoti kama spam.", "None yet."), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp)) }
        items(spamList.size) { i ->
            val k = spamList[i]
            GroupItem(i, spamList.size) {
                RowItem(Icons.Filled.Report, "0$k", NumberInfo.lookup("0$k").line()) {
                    IconButton(onClick = { Prefs.markSpam(k, false) }) { Icon(Icons.Filled.Close, t("Ondoa", "Remove")) }
                }
            }
        }
        item {
            Spacer(Modifier.height(12.dp))
            InfoCard(t(
                "Kuhusu mahali: namba za simu za mkononi hazibebi taarifa ya Mkoa, Wilaya wala Kijiji — hata Truecaller haiwezi kujua mahali halisi bila kuambiwa. " +
                    "Mac-Call inaonyesha: (1) mtandao na nchi kwa kianzio cha namba, (2) mkoa kwa simu za mezani, " +
                    "(3) anwani ya makazi iliyo kwenye Contacts, na (4) Mkoa/Wilaya/Kijiji unachohifadhi wewe kwa kila namba (bonyeza simu kwa muda mrefu > Weka mahali). " +
                    "Kumbuka: mtu akihamisha namba kwenda mtandao mwingine, jina la mtandao linaweza lisiwe sahihi.",
                "Mobile numbers don't carry region/district/village info. Mac-Call shows the network & country from the prefix, landline region, the contact's saved address, and the location you save for each number."
            ), Icons.Filled.LocationOn)
        }
    }
    if (addDialog) TextInputDialog(t("Ongeza namba ya spam", "Add spam number"), "", t("Namba", "Number"), true, { addDialog = false }) {
        if (it.isNotBlank()) Prefs.markSpam(it, true); addDialog = false
    }
}

// ------------------------------------------------------------------ Accessibility
@Composable
fun AccessibilityPage(nav: Nav) {
    val ctx = LocalContext.current
    var announce by remember { mutableIntStateOf(Prefs.int("announce", 0)) }
    PageScaffold(t("Ufikivu", "Accessibility"), { nav.pop() }) {
        item { SectionTitle(t("Tangaza jina la anayepiga", "Announce caller ID")) }
        item {
            RadioItems(listOf(
                t("Kamwe", "Never") to null,
                t("Kila mara", "Always") to t("Simu ikiita, simu inasema \"Simu kutoka kwa …\"", "Speaks the caller's name while ringing"),
                t("Ukiwa na headphone tu", "Only with headset") to t("Headphone ya waya au Bluetooth", "Wired or Bluetooth")
            ), announce) { announce = it; Prefs.put("announce", it) }
        }
        item { SectionTitle(t("Mwonekano na arifa", "Visual & alerts")) }
        item { SwitchItem(0, 3, t("Flash ikiita", "Flash when ringing"), t("Taa ya kamera inawaka-zima simu ikiingia", "Camera light blinks on incoming calls"), "flash", false, Icons.Filled.FlashOn) }
        item { SwitchItem(1, 3, t("Maandishi makubwa", "Large text"), t("Kwenye Mac-Call yote", "Across Mac-Call"), "large_text", false, Icons.Filled.TextFields) }
        item { SwitchItem(2, 3, t("Vitufe vya sauti vinyamazishe mlio", "Volume keys silence ringer"), t("Bonyeza kitufe cha sauti simu ikiita", "Press a volume key while ringing"), "vol_silence", true, Icons.Filled.VolumeOff) }
        item { SectionTitle(t("Wakati wa simu", "During calls")) }
        item { SwitchItem(0, 1, t("Zima skrini likifunikwa na shavu", "Turn screen off near the ear"),
            t("Skrini izime kwa kitambuzi cha ukaribu wakati wa kuongea. Kama skrini inatetemeka au inazimika hovyo kwa sababu kitambuzi cha simu yako kina kelele, zima kipengele hiki.",
              "Turns the screen off using the proximity sensor during a call. If the screen flickers or turns off for no reason because your sensor is noisy, switch this off."),
            "proximity", true, Icons.Filled.ScreenLockPortrait) }
        item { SectionTitle(t("Za mfumo wa simu", "System settings")) }
        item {
            GroupItem(0, 2) {
                RowItem(Icons.Filled.Hearing, t("TTY, vifaa vya kusikia (HAC) na RTT", "TTY, hearing aids & RTT"), t("Inafungua mipangilio ya simu yako", "Opens your phone's settings"),
                    onClick = { openSys(ctx, Intent(TelecomManager.ACTION_SHOW_CALL_ACCESSIBILITY_SETTINGS)) })
            }
            GroupItem(1, 2) {
                RowItem(Icons.Filled.PowerSettingsNew, t("Kitufe cha Power kukata simu", "Power button ends call"), t("Ufikivu wa simu yako", "Phone accessibility settings"),
                    onClick = { openSys(ctx, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
            }
        }
    }
}

// ------------------------------------------------------------------ Assisted dialing
private val homeCountries = listOf(
    Triple("tz", "255", "Tanzania"), Triple("ke", "254", "Kenya"), Triple("ug", "256", "Uganda"), Triple("rw", "250", "Rwanda"),
    Triple("bi", "257", "Burundi"), Triple("cd", "243", "DR Congo"), Triple("zm", "260", "Zambia"), Triple("mw", "265", "Malawi"),
    Triple("mz", "258", "Msumbiji"), Triple("za", "27", "Afrika Kusini")
)

@Composable
fun AssistedPage(nav: Nav) {
    val ctx = LocalContext.current
    var home by remember { mutableStateOf(Prefs.str("home_iso", "tz")) }
    val net = remember { Dialer.networkCountry(ctx) }
    PageScaffold(t("Upigaji uliosaidiwa", "Assisted dialing"), { nav.pop() }) {
        item {
            InfoCard(t("Ukisafiri nje ya nchi, ukipiga 0754 123 456 Mac-Call itaipiga kama +255 754 123 456 ili simu ifike.",
                "When abroad, 0754 123 456 is dialed as +255 754 123 456 automatically."), Icons.Filled.Public)
        }
        item { SwitchItem(0, 1, t("Washa upigaji uliosaidiwa", "Use assisted dialing"), null, "assisted", true) }
        item {
            Text(t("Mtandao uliopo sasa: ", "Current network country: ") + net.ifBlank { "—" },
                modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item { SectionTitle(t("Nchi yako ya nyumbani", "Home country")) }
        item {
            RadioItems(homeCountries.map { "${it.third} (+${it.second})" to null }, homeCountries.indexOfFirst { it.first == home }.coerceAtLeast(0)) { i ->
                home = homeCountries[i].first
                Prefs.put("home_iso", homeCountries[i].first); Prefs.put("home_cc", homeCountries[i].second)
            }
        }
    }
}

// ------------------------------------------------------------------ Blocked numbers
@Composable
fun BlockedPage(nav: Nav) {
    val ctx = LocalContext.current
    val rev = Store.rev.value
    var add by remember { mutableStateOf(false) }
    val list = remember(rev) { Blocker.list(ctx) }
    val can = remember(rev) { Blocker.can(ctx) }
    PageScaffold(t("Namba zilizozuiwa", "Blocked numbers"), { nav.pop() }, actions = {
        IconButton(onClick = { add = true }) { Icon(Icons.Filled.Add, t("Ongeza", "Add")) }
    }) {
        if (!can) item {
            InfoCard(t("Weka Mac-Call kama app ya simu ya msingi ili namba zizuiwe na mfumo wa simu wenyewe (hata kwa SMS).",
                "Set Mac-Call as default phone app to use the system block list."), Icons.Filled.Warning)
        }
        item { SwitchItem(0, 2, t("Namba zisizojulikana", "Unknown"), t("Zuia simu kutoka namba zisizo kwenye anwani", "Block callers not in contacts"), "block_unknown", false) }
        item { SwitchItem(1, 2, t("Namba zilizofichwa", "Private / hidden"), t("Zuia simu zisizoonyesha namba", "Block calls with hidden numbers"), "block_private", false) }
        item { SectionTitle(t("Orodha (${list.size})", "List (${list.size})")) }
        if (list.isEmpty()) item { Text(t("Hujazuia namba yoyote.", "No blocked numbers."), modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list.size) { i ->
            val (_, n) = list[i]
            val name = Store.byKey.value[Prefs.key(n)]?.name
            GroupItem(i, list.size) {
                RowItem(Icons.Filled.Block, name ?: Fmt.number(n), if (name != null) Fmt.number(n) else NumberInfo.lookup(n).line()) {
                    TextButton(onClick = { Blocker.unblock(ctx, n) }) { Text(t("Ondoa", "Unblock")) }
                }
            }
        }
    }
    if (add) BlockPickerDialog { add = false }
}

/** Chagua namba/majina kutoka phonebook (kwa mkupuo) au andika namba, kisha zuia zote. */
@Composable
private fun BlockPickerDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var q by remember { mutableStateOf("") }
    val all by produceState(initialValue = Store.contacts.value) {
        if (value.isEmpty()) value = withContext(Dispatchers.IO) { Repo.contacts(ctx) }
    }
    val selected = remember { mutableStateListOf<Long>() }
    var rawChecked by remember { mutableStateOf(false) }
    val digits = q.filter { it.isDigit() }
    val looksNumber = digits.length >= 3 && q.all { it.isDigit() || it in "+ -()" }
    val filtered = remember(q, all) {
        if (q.isBlank()) all else all.filter { c ->
            c.name.contains(q, true) || (digits.isNotEmpty() && c.numbers.any { it.filter { d -> d.isDigit() }.contains(digits) })
        }
    }
    val count = selected.size + if (looksNumber && rawChecked) 1 else 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Zuia namba", "Block numbers")) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(t("Tafuta jina au andika namba", "Search name or type a number")) })
                Spacer(Modifier.height(8.dp))
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    if (looksNumber) item {
                        Row(Modifier.fillMaxWidth().clickable { rawChecked = !rawChecked }.padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Phone, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(12.dp))
                            Text(t("Zuia namba: ", "Block number: ") + q.trim(), modifier = Modifier.weight(1f))
                            Checkbox(rawChecked, { rawChecked = it })
                        }
                    }
                    items(filtered, key = { it.id }) { c ->
                        val on = selected.contains(c.id)
                        Row(Modifier.fillMaxWidth().clickable { if (on) selected.remove(c.id) else selected.add(c.id) }
                            .padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(c.name, c.photo, 38.dp)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.name, fontWeight = FontWeight.Medium, maxLines = 1)
                                Text(c.numbers.firstOrNull()?.let { Fmt.number(it) } ?: "",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                            Checkbox(on, { if (it) selected.add(c.id) else selected.remove(c.id) })
                        }
                    }
                    if (filtered.isEmpty() && !looksNumber) item {
                        Text(t("Hakuna anwani.", "No contacts."), modifier = Modifier.padding(8.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = count > 0, onClick = {
                val byId = all.associateBy { it.id }
                var n = 0
                selected.forEach { id -> byId[id]?.numbers?.forEach { Blocker.block(ctx, it); n++ } }
                if (looksNumber && rawChecked) { Blocker.block(ctx, q.trim()); n++ }
                Toast.makeText(ctx, t("Imezuia namba $n", "$n blocked"), Toast.LENGTH_SHORT).show()
                onDismiss()
            }) { Text(t("Zuia", "Block") + if (count > 0) " ($count)" else "") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Ghairi", "Cancel")) } }
    )
}

// ------------------------------------------------------------------ Calling accounts
@Composable
fun AccountsPage(nav: Nav) {
    val ctx = LocalContext.current
    val accts = remember { Dialer.accounts(ctx) }
    var def by remember { mutableStateOf(Prefs.str("default_sim")) }
    var fwd by remember { mutableStateOf(false) }
    PageScaffold(t("Akaunti za kupiga (SIM)", "Calling accounts"), { nav.pop() }) {
        item { SectionTitle(t("Piga kwa", "Make calls with")) }
        item {
            val opts = listOf(t("Uliza kila mara", "Ask every time") to t("Utachagua SIM kila unapopiga", "Choose a SIM for each call")) +
                accts.mapIndexed { i, h ->
                    val a = Dialer.account(ctx, h)
                    "SIM ${i + 1} · ${a?.label ?: ""}" to (a?.address?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: a?.shortDescription?.toString())
                }
            val sel = if (def.isEmpty()) 0 else (accts.indexOfFirst { it.id == def } + 1).coerceAtLeast(0)
            RadioItems(opts, sel) { i ->
                def = if (i == 0) "" else accts[i - 1].id
                Prefs.put("default_sim", def)
            }
            if (accts.isEmpty()) Text(t("Hakuna SIM iliyopatikana (au ruhusa ya Simu haijatolewa).", "No SIM found."), modifier = Modifier.padding(8.dp))
        }
        item { SectionTitle(t("Faragha", "Privacy")) }
        item { SwitchItem(0, 1, t("Ficha namba yangu", "Hide my number"), t("Huongeza #31# mbele ya namba unazopiga (inategemea mtandao)", "Adds #31# before numbers (network dependent)"), "hide_id", false, Icons.Filled.VisibilityOff) }
        item { SectionTitle(t("Huduma za mtandao", "Network services")) }
        item {
            val rows = listOf<Triple<ImageVector, String, () -> Unit>>(
                Triple(Icons.Filled.PhoneForwarded, t("Hamisha simu zote kwenda namba nyingine", "Forward all calls")) { fwd = true },
                Triple(Icons.Filled.PhoneDisabled, t("Zima kuhamisha simu", "Turn off forwarding")) { Dialer.place(ctx, "##21#") },
                Triple(Icons.Filled.Help, t("Angalia hali ya kuhamisha simu", "Check forwarding status")) { Dialer.place(ctx, "*#21#") },
                Triple(Icons.Filled.PhonePaused, t("Washa simu ikisubiri (call waiting)", "Turn on call waiting")) { Dialer.place(ctx, "*43#") },
                Triple(Icons.Filled.PhonePaused, t("Zima simu ikisubiri", "Turn off call waiting")) { Dialer.place(ctx, "#43#") },
                Triple(Icons.Filled.Settings, t("Mipangilio ya SIM ya mfumo", "System calling accounts")) { openSys(ctx, Intent(TelecomManager.ACTION_CHANGE_PHONE_ACCOUNTS)) }
            )
            rows.forEachIndexed { i, (icon, title, act) -> GroupItem(i, rows.size) { RowItem(icon, title, onClick = act) } }
        }
    }
    if (fwd) TextInputDialog(t("Hamisha simu kwenda", "Forward calls to"), "", t("Namba ya simu", "Phone number"), true, { fwd = false }) {
        fwd = false
        if (it.isNotBlank()) Dialer.place(ctx, "**21*${it.trim()}#")
    }
}

// ------------------------------------------------------------------ Display options
@Composable
fun DisplayPage(nav: Nav) {
    var theme by remember { mutableIntStateOf(Prefs.int("theme", 0)) }
    var lang by remember { mutableIntStateOf(if (Prefs.str("lang", "sw") == "en") 1 else 0) }
    var sort by remember { mutableIntStateOf(if (Prefs.str("sort", "first") == "last") 1 else 0) }
    var fmt by remember { mutableIntStateOf(if (Prefs.str("name_fmt", "first") == "last") 1 else 0) }
    PageScaffold(t("Chaguo za mwonekano", "Display options"), { nav.pop() }) {
        item { SectionTitle(t("Mandhari", "Theme")) }
        item { RadioItems(listOf(t("Fuata simu", "System default") to null, t("Mwanga", "Light") to null, t("Giza", "Dark") to null), theme) { theme = it; Prefs.put("theme", it) } }
        item { SectionTitle(t("Lugha", "Language")) }
        item { RadioItems(listOf("Kiswahili" to null, "English" to null), lang) { lang = it; Prefs.put("lang", if (it == 1) "en" else "sw") } }
        item { SectionTitle(t("Anwani", "Contacts")) }
        item {
            Text(t("Panga kwa", "Sort by"), modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            RadioItems(listOf(t("Jina la kwanza", "First name") to null, t("Jina la mwisho", "Last name") to null), sort) {
                sort = it; Prefs.put("sort", if (it == 1) "last" else "first"); Actions.reload()
            }
            Text(t("Muundo wa jina", "Name format"), modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            RadioItems(listOf(t("Jina la kwanza kwanza", "First name first") to null, t("Jina la mwisho kwanza", "Last name first") to null), fmt) {
                fmt = it; Prefs.put("name_fmt", if (it == 1) "last" else "first"); Actions.reload()
            }
        }
        item { Spacer(Modifier.height(12.dp)); SwitchItem(0, 1, t("Onyesha picha za anwani", "Show contact photos"), null, "show_photos", true) }
    }
}

// ------------------------------------------------------------------ Incoming call gesture
@Composable
fun GesturePage(nav: Nav) {
    var g by remember { mutableIntStateOf(Prefs.int("gesture", 0)) }
    PageScaffold(t("Ishara ya simu inayoingia", "Incoming call gesture"), { nav.pop() }) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            RadioItems(listOf(
                t("Telezesha", "Swipe") to t("Telezesha juu kupokea, chini kukataa. Inazuia kupokea kwa bahati mbaya mfukoni.", "Swipe up to answer, down to decline"),
                t("Gusa vitufe", "Tap buttons") to t("Vitufe viwili: kijani kupokea, chekundu kukataa", "Green to answer, red to decline")
            ), g) { g = it; Prefs.put("gesture", it) }
        }
        item {
            Spacer(Modifier.height(20.dp))
            Box(Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(24.dp)).background(Brush.verticalGradient(gradients[0])), contentAlignment = Alignment.Center) {
                if (g == 0) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Filled.KeyboardArrowUp, null, tint = Color.White)
                    Box(Modifier.size(64.dp).clip(CircleShape).background(CallGreen), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, null, tint = Color.White) }
                    Icon(Icons.Filled.KeyboardArrowDown, null, tint = Color.White)
                } else Row(horizontalArrangement = Arrangement.spacedBy(60.dp)) {
                    Box(Modifier.size(64.dp).clip(CircleShape).background(BrandRed), contentAlignment = Alignment.Center) { Icon(Icons.Filled.CallEnd, null, tint = Color.White) }
                    Box(Modifier.size(64.dp).clip(CircleShape).background(CallGreen), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Call, null, tint = Color.White) }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Quick responses
@Composable
fun QuickPage(nav: Nav) {
    val pv = Prefs.version.intValue
    val list = remember(pv) { Prefs.quick() }
    var edit by remember { mutableStateOf<Int?>(null) }
    PageScaffold(t("Majibu ya haraka", "Quick responses"), { nav.pop() }, actions = {
        TextButton(onClick = { Prefs.setQuick(null) }) { Text(t("Rejesha", "Reset")) }
    }) {
        item { InfoCard(t("Simu ikiingia, bonyeza \"Jibu kwa ujumbe\" ili kukataa na kutuma mojawapo ya haya. Gusa kuhariri.",
            "Used when declining a call with a message. Tap to edit.")) }
        items(list.size) { i -> GroupItem(i, list.size) { RowItem(Icons.Filled.Chat, list[i], onClick = { edit = i }) } }
    }
    edit?.let { i ->
        TextInputDialog(t("Hariri jibu", "Edit response"), list[i], t("Ujumbe", "Message"), false, { edit = null }) { v ->
            if (v.isNotBlank()) Prefs.setQuick(list.toMutableList().also { it[i] = v.trim() })
            edit = null
        }
    }
}

// ------------------------------------------------------------------ Sounds and vibration
@Composable
fun SoundsPage(nav: Nav) {
    val ctx = LocalContext.current
    PageScaffold(t("Sauti na mtetemo", "Sounds and vibration"), { nav.pop() }) {
        item { SectionTitle(t("Mlio wa simu", "Ringtone")) }
        item {
            GroupItem(0, 2) {
                RowItem(Icons.Filled.MusicNote, t("Mlio wa simu na mtetemo wa simu ikiita", "Phone ringtone & vibrate when ringing"),
                    t("Mipangilio ya sauti ya simu yako", "Your phone's sound settings"), onClick = { openSys(ctx, Intent(Settings.ACTION_SOUND_SETTINGS)) })
            }
            GroupItem(1, 2) {
                RowItem(Icons.Filled.NotificationsActive, t("Sauti ya arifa ya simu uliyokosa", "Missed call notification sound"), null, onClick = {
                    openSys(ctx, Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName).putExtra(Settings.EXTRA_CHANNEL_ID, Notifier.CH_MISS))
                })
            }
        }
        item { SectionTitle(t("Kibodi ya kupiga", "Dialpad")) }
        item { SwitchItem(0, 2, t("Milio ya vitufe", "Dialpad tones"), null, "dial_tones", true) }
        item { SwitchItem(1, 2, t("Mtetemo ukibonyeza", "Vibrate on tap"), null, "dial_haptic", true) }
        item { SectionTitle(t("Wakati wa simu", "During calls")) }
        item { SwitchItem(0, 2, t("Tetemeka simu ikipokelewa", "Vibrate when call connects"), t("Mitetemo miwili simu inapopokelewa — ukimpigia mtu akipokea, au wewe ukipokea", "Two short buzzes when the call is answered — by them or by you"), "vib_connect", true) }
        item { SwitchItem(1, 2, t("Tetemeka simu ikikatika", "Vibrate when call ends"), null, "vib_end", false) }
    }
}

// ------------------------------------------------------------------ Voicemail
@Composable
fun VoicemailPage(nav: Nav) {
    val ctx = LocalContext.current
    var edit by remember { mutableStateOf(false) }
    val pv = Prefs.version.intValue
    val carrierVm = remember {
        try { ctx.getSystemService(TelephonyManager::class.java)?.voiceMailNumber } catch (_: Exception) { null } ?: ""
    }
    val vm = remember(pv) { Prefs.str("vm") }
    PageScaffold(t("Ujumbe wa sauti (Voicemail)", "Voicemail"), { nav.pop() }) {
        item { Spacer(Modifier.height(8.dp)) }
        item {
            GroupItem(0, 3) {
                RowItem(Icons.Filled.Dialpad, t("Namba ya voicemail", "Voicemail number"),
                    vm.ifBlank { carrierVm.ifBlank { t("Haijawekwa", "Not set") } + if (carrierVm.isNotBlank()) t(" (ya mtandao)", " (carrier)") else "" },
                    onClick = { edit = true })
            }
            GroupItem(1, 3) { RowItem(Icons.Filled.Voicemail, t("Piga voicemail sasa", "Call voicemail"), t("Au bonyeza 1 kwa muda mrefu kwenye kibodi", "Or long-press 1"), onClick = { Dialer.voicemail(ctx) }) }
            GroupItem(2, 3) {
                RowItem(Icons.Filled.Settings, t("Mipangilio ya voicemail ya mtandao", "Carrier voicemail settings"), null,
                    onClick = { openSys(ctx, Intent(TelephonyManager.ACTION_CONFIGURE_VOICEMAIL)) })
            }
        }
        item { InfoCard(t("Si kila mtandao Tanzania una huduma ya voicemail. Uliza mtandao wako namba sahihi.", "Not all carriers offer voicemail.")) }
    }
    if (edit) TextInputDialog(t("Namba ya voicemail", "Voicemail number"), vm.ifBlank { carrierVm }, t("Namba", "Number"), true, { edit = false }) {
        Prefs.put("vm", it.trim()); edit = false
    }
}

// ------------------------------------------------------------------ Audio Emoji
@Composable
fun EmojiPage(nav: Nav) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    PageScaffold("Audio Emoji", { nav.pop() }) {
        item { InfoCard(t("Wakati wa simu, bonyeza kitufe 😊 \"Audio Emoji\" ili kutuma mlio mfupi wa sauti (kama shangwe au kengele) ambao upande wa pili utasikia.",
            "During a call, tap Audio Emoji to send a short tone melody the other person hears."), Icons.Filled.EmojiEmotions) }
        item { SwitchItem(0, 1, t("Onyesha Audio Emoji wakati wa simu", "Show Audio Emoji during calls"), null, "emoji_on", true) }
        item { SectionTitle(t("Sikiliza (gusa)", "Preview (tap)")) }
        items(audioEmojis.size) { i ->
            val e = audioEmojis[i]
            GroupItem(i, audioEmojis.size) {
                RowItem(null, "${e.emoji}   ${t(e.sw, e.en)}", null, onClick = {
                    scope.launch { for (ch in e.tones) { if (ch == ' ') { delay(250) } else { Effects.key(ctx, ch, force = true); delay(180) } } }
                }) { Icon(Icons.Filled.PlayArrow, null) }
            }
        }
    }
}

// ------------------------------------------------------------------ Contact ringtones
@Composable
fun RingtonesPage(nav: Nav) {
    val ctx = LocalContext.current
    val contacts = Store.contacts.value
    var picking by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<Contact?>(null) }
    var q by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val c = target
        if (r.resultCode == Activity.RESULT_OK && c != null) { Repo.setRingtone(ctx, c.id, pickedUri(r.data)?.toString()); Actions.reload() }
        target = null
    }
    val withRing = contacts.filter { !it.ringtone.isNullOrBlank() }
    PageScaffold(t("Milio ya anwani", "Contact ringtones"), { nav.pop() }) {
        item { InfoCard(t("Mpe mtu mlio wake maalum ili ujue ni nani anapiga bila kuangalia simu.", "Give someone their own ringtone."), Icons.Filled.MusicNote) }
        item {
            Button(onClick = { picking = true }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Chagua anwani", "Choose a contact")) }
        }
        item { SectionTitle(t("Anwani zenye mlio maalum (${withRing.size})", "Contacts with custom ringtone (${withRing.size})")) }
        items(withRing.size) { i ->
            val c = withRing[i]
            GroupItem(i, withRing.size) {
                RowItem(Icons.Filled.Person, c.name, ringtoneName(ctx, c.ringtone), onClick = { target = c; launcher.launch(ringtonePicker(c.name, c.ringtone)) }) {
                    IconButton(onClick = { Repo.setRingtone(ctx, c.id, null); Actions.reload() }) { Icon(Icons.Filled.Close, t("Ondoa", "Remove")) }
                }
            }
        }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(t("Chagua anwani", "Choose contact")) },
            text = {
                Column {
                    OutlinedTextField(q, { q = it }, singleLine = true, leadingIcon = { Icon(Icons.Filled.Search, null) }, modifier = Modifier.fillMaxWidth())
                    LazyColumn(Modifier.heightIn(max = 380.dp)) {
                        items(contacts.filter { it.name.contains(q, true) }.take(200), key = { it.id }) { c ->
                            Row(Modifier.fillMaxWidth().clickable {
                                picking = false; target = c; launcher.launch(ringtonePicker(c.name, c.ringtone))
                            }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(c.name, c.photo, 36.dp); Spacer(Modifier.width(12.dp)); Text(c.name)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { picking = false }) { Text(t("Ghairi", "Cancel")) } }
        )
    }
}

// ------------------------------------------------------------------ Calling card
@Composable
fun CardPage(nav: Nav) {
    val ctx = LocalContext.current
    var name by remember { mutableStateOf(Prefs.str("card_name")) }
    var title by remember { mutableStateOf(Prefs.str("card_title")) }
    var phone by remember { mutableStateOf(Prefs.str("card_phone")) }
    var bg by remember { mutableIntStateOf(Prefs.int("bg", 0)) }
    val names = gradientNames()
    PageScaffold(t("Kadi ya simu", "Calling card"), { nav.pop() }) {
        item {
            Spacer(Modifier.height(8.dp))
            Box(Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(28.dp)).background(Brush.verticalGradient(gradients[bg])).padding(22.dp)) {
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Avatar(name.ifBlank { "M" }, null, 72.dp)
                    Spacer(Modifier.height(10.dp))
                    Text(name.ifBlank { t("Jina lako", "Your name") }, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    if (title.isNotBlank()) Text(title, color = Color.White.copy(alpha = 0.8f))
                    if (phone.isNotBlank()) Text(Fmt.number(phone), color = Color.White.copy(alpha = 0.8f))
                }
            }
        }
        item { SectionTitle(t("Maelezo yako", "Your details")) }
        item {
            OutlinedTextField(name, { name = it; Prefs.put("card_name", it) }, label = { Text(t("Jina", "Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(title, { title = it; Prefs.put("card_title", it) }, label = { Text(t("Kazi / Biashara", "Title / Business")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(phone, { phone = it; Prefs.put("card_phone", it) }, label = { Text(t("Namba yako", "Your number")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        item { SectionTitle(t("Mandhari (pia ni ya skrini ya simu)", "Style (also used on the call screen)")) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(gradients.size) { i ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(78.dp).clickable { bg = i; Prefs.put("bg", i) }) {
                        Box(Modifier.size(64.dp).clip(CircleShape).background(Brush.verticalGradient(gradients[i]))
                            .then(if (bg == i) Modifier.border(3.dp, MaterialTheme.colorScheme.secondary, CircleShape) else Modifier))
                        Text(names[i], fontSize = 11.sp, maxLines = 2)
                    }
                }
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            Button(onClick = {
                val vcard = "BEGIN:VCARD\nVERSION:3.0\nFN:$name\nTITLE:$title\nTEL;TYPE=CELL:$phone\nEND:VCARD"
                Dialer.share(ctx, "$name\n$title\n$phone\n\n$vcard")
            }, modifier = Modifier.fillMaxWidth(), enabled = name.isNotBlank() || phone.isNotBlank()) {
                Icon(Icons.Filled.Share, null); Spacer(Modifier.width(8.dp)); Text(t("Shiriki kadi yako", "Share your card"))
            }
        }
    }
}

// ------------------------------------------------------------------ Speed dial
@Composable
fun SpeedPage(nav: Nav) {
    val pv = Prefs.version.intValue
    var edit by remember { mutableStateOf<Char?>(null) }
    PageScaffold(t("Upigaji wa haraka", "Speed dial"), { nav.pop() }) {
        item { InfoCard(t("Kwenye kibodi, bonyeza kwa muda mrefu kitufe 2-9 ili kupiga namba uliyoiweka. Kitufe 1 ni voicemail.", "Long-press 2-9 on the keypad."), Icons.Filled.Speed) }
        val digits = ('2'..'9').toList()
        items(digits.size) { i ->
            val d = digits[i]
            val n = remember(pv) { Prefs.speed(d) }
            val name = Store.byKey.value[Prefs.key(n)]?.name
            GroupItem(i, digits.size) {
                RowItem(null, "$d   " + (name ?: n.ifBlank { t("Haijawekwa", "Not set") }), if (name != null) n else null, onClick = { edit = d }) {
                    if (n.isNotBlank()) IconButton(onClick = { Prefs.setSpeed(d, "") }) { Icon(Icons.Filled.Close, null) }
                }
            }
        }
    }
    edit?.let { d ->
        TextInputDialog(t("Kitufe $d", "Key $d"), Prefs.speed(d), t("Namba ya simu", "Phone number"), true, { edit = null }) { Prefs.setSpeed(d, it); edit = null }
    }
}

// ------------------------------------------------------------------ Stats
@Composable
fun StatsPage(nav: Nav) {
    val calls = Store.calls.value
    val byKey = Store.byKey.value
    val month = remember(calls) { calls.filter { Fmt.dayDiff(it.date) <= 30 } }
    val inc = month.count { it.type == Calls.INCOMING_TYPE }
    val out = month.count { it.type == Calls.OUTGOING_TYPE }
    val miss = month.count { it.type == Calls.MISSED_TYPE }
    val talk = month.sumOf { it.duration }
    val outTalk = month.filter { it.type == Calls.OUTGOING_TYPE }.sumOf { it.duration }
    val topPeople = remember(month, byKey) {
        month.filter { it.number.isNotBlank() }.groupBy { Prefs.key(it.number) }
            .map { (k, l) -> Triple(byKey[k]?.name ?: Fmt.number(l.first().number), l.size, l.sumOf { it.duration }) }
            .sortedByDescending { it.third }.take(8)
    }
    PageScaffold(t("Takwimu za simu (siku 30)", "Call stats (30 days)"), { nav.pop() }) {
        item {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(t("Ulizopokea", "Incoming"), "$inc", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                StatTile(t("Ulizopiga", "Outgoing"), "$out", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile(t("Ulizokosa", "Missed"), "$miss", MaterialTheme.colorScheme.error, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(t("Muda wa kuongea", "Talk time"), Fmt.dur(talk).ifBlank { "0" }, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                StatTile(t("Muda wa simu ulizopiga", "Outgoing time"), Fmt.dur(outTalk).ifBlank { "0" }, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
            }
        }
        item { SectionTitle(t("Unaoongea nao zaidi", "Top contacts")) }
        val max = (topPeople.maxOfOrNull { it.third } ?: 1L).coerceAtLeast(1L)
        items(topPeople.size) { i ->
            val (n, cnt, d) = topPeople[i]
            Column(Modifier.padding(vertical = 6.dp, horizontal = 8.dp)) {
                Row { Text(n, Modifier.weight(1f), fontWeight = FontWeight.Medium); Text(t("simu $cnt · ", "$cnt calls · ") + Fmt.dur(d), style = MaterialTheme.typography.bodySmall) }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                    Box(Modifier.fillMaxWidth((d.toFloat() / max).coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary))
                }
            }
        }
    }
}

@Composable
fun StatTile(label: String, value: String, color: Color, modifier: Modifier) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(value, color = color, fontSize = 22.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------ About
@Composable
fun AboutPage(nav: Nav) {
    val ctx = LocalContext.current
    val ver = remember { try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName } catch (_: Exception) { "" } }
    PageScaffold(t("Kuhusu Mac-Call", "About Mac-Call"), { nav.pop() }) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)).background(BrandBlue), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Call, null, tint = Color.White, modifier = Modifier.size(44.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Mac-Call", fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(t("Toleo ", "Version ") + (ver ?: ""), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Machembe", color = MaterialTheme.colorScheme.secondary, fontWeight = FontWeight.SemiBold)
            }
        }
        item {
            Spacer(Modifier.height(16.dp))
            InfoCard(t("Mambo ambayo Android hairuhusu app za kawaida: kurekodi simu (Android 10+), na kujua mahali halisi pa mtu kwa namba yake tu.",
                "Not allowed by Android for regular apps: call recording (Android 10+) and real location from a phone number."), Icons.Filled.Info)
        }
        item {
            Button(onClick = { openSys(ctx, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }, modifier = Modifier.fillMaxWidth()) {
                Text(t("Ruhusa za app", "App permissions"))
            }
        }
    }
}

// ------------------------------------------------------------------ Recordings
@Composable
fun RecordingsPage(nav: Nav) {
    val ctx = LocalContext.current
    var rev by remember { mutableIntStateOf(0) }
    val office = remember(rev) { Outbox.on(ctx) }
    val waiting = remember(rev) { Outbox.files(ctx) }
    val list = remember(rev) { if (office) emptyList() else Recorder.list(ctx) }
    var del by remember { mutableStateOf<Recording?>(null) }
    PageScaffold(t("Rekodi za simu", "Call recordings"), { nav.pop() }) {
        item {
            InfoCard(t(
                "Wakati wa simu bonyeza kitufe ⏺ Rekodi. Android hairuhusu app kuchukua sauti ya simu moja kwa moja, " +
                    "kwa hiyo Mac-Call inarekodi kupitia maikrofoni na kuwasha spika ili sauti ya upande wa pili isikike. " +
                    "Kwenye baadhi ya simu sauti ya upande wa pili inaweza kuwa ndogo. Mjulishe unayeongea naye kuwa unarekodi.",
                "Tap Record during a call. Android blocks direct call-audio capture, so Mac-Call records via the microphone with speaker on."
            ), Icons.Filled.FiberManualRecord)
        }
        item {
            val on = remember(rev) { Recorder.a11yOn(ctx) }
            GroupItem(0, 1) {
                RowItem(Icons.Filled.Accessibility, t("Ruhusa ya kurekodi sauti (Ufikivu)", "Recording permission (Accessibility)"),
                    if (on) t("Imewashwa ✓", "Enabled ✓") else t("Haijawashwa — bila hii rekodi zinaweza kuwa kimya. Gusa: Installed apps > Mac-Call > Washa.",
                        "Off — recordings may be silent. Tap: Installed apps > Mac-Call > On."),
                    onClick = { safeStart(ctx, Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)); rev++ })
            }
            Spacer(Modifier.height(8.dp))
        }
        item { SwitchItem(0, 4, t("Rekodi simu zote kiotomatiki", "Record all calls automatically"), t("Kila simu ikipokelewa au ikipigwa inarekodiwa yenyewe (si namba za Private). Rekodi zikishapakiwa kwenye seva ya Mac Ofisi zinafutwa kwenye simu hii.", "Every connected call is recorded (not Private numbers). Allow microphone first."), "rec_auto", false) {
            if (it && androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                (ctx as? android.app.Activity)?.let { a -> androidx.core.app.ActivityCompat.requestPermissions(a, arrayOf(android.Manifest.permission.RECORD_AUDIO), 41) }
        } }
        item { SwitchItem(1, 4, t("Washa spika unaporekodi", "Turn on speaker when recording"), t("Imezimwa — simu haitajiweka spika yenyewe; muuzaji ndiye ataamua. Washa tu ukitaka spika iwashwe moja kwa moja.", "Off — the phone won't force speaker; the user decides. Turn on only if you want speaker forced automatically."), "rec_speaker", false) }
        item { SwitchItem(2, 4, t("Ongeza sauti ya mteja (bila spika)", "Boost caller audio (no speaker)"), t("Hupandisha sauti ya mazungumzo hadi juu wakati wa kurekodi ili sauti ya mteja inaswe vizuri hata bila kuwasha spika; hurudishwa simu ikiisha.", "Raises in-call volume to max while recording so the other party is captured clearly even without speaker; restored when the call ends."), "rec_boost", true) }
        item { SwitchItem(3, 4, t("Rekodi kimya kimya", "Record silently"), t("Ficha alama zote za kurekodi kwenye simu hii: arifa, kiashiria cha ‘REC’ na ujumbe. (Android yenyewe huonyesha nukta ya kijani maikrofoni inapotumika — hiyo haiwezi kuondolewa na app yoyote.)", "Hide all recording indicators on this phone: the notification, the ‘REC’ badge and messages. (Android itself shows a green mic dot while the mic is in use — no app can remove that.)"), "rec_silent", false) }
        if (office) item {
            SectionTitle("Mac Ofisi")
            InfoCard(t("Simu hii haihifadhi rekodi. Kila rekodi inatumwa Mac Ofisi, kisha inafutwa hapa papo hapo.", "This phone keeps no recordings. Each one is sent to Mac Ofisi, then deleted here.") + "\n" +
                (if (waiting.isEmpty()) t("Hakuna inayosubiri kutumwa ✓", "Nothing waiting to be sent ✓")
                else t("Zinazosubiri mtandao: ${waiting.size}", "Waiting for network: ${waiting.size}")), Icons.Filled.FiberManualRecord)
        }
        if (!office) item { SectionTitle(t("Rekodi (${list.size})", "Recordings (${list.size})")) }
        if (!office && list.isEmpty()) item { Text(t("Bado hakuna rekodi.", "No recordings yet."), modifier = Modifier.padding(8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant) }
        items(list.size) { i ->
            val r = list[i]
            GroupItem(i, list.size) {
                RowItem(Icons.Filled.PlayArrow, r.name.removePrefix("MacCall_").removeSuffix(".m4a").replace('_', ' '),
                    Fmt.time(r.date) + (if (r.durationMs > 0) " · " + Fmt.clock(r.durationMs / 1000) else ""),
                    onClick = {
                        safeStart(ctx, Intent(Intent.ACTION_VIEW).setDataAndType(r.uri, "audio/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    }) {
                    Row {
                        IconButton(onClick = {
                            safeStart(ctx, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("audio/*").putExtra(Intent.EXTRA_STREAM, r.uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
                        }) { Icon(Icons.Filled.Share, t("Shiriki", "Share")) }
                        IconButton(onClick = { del = r }) { Icon(Icons.Filled.Delete, t("Futa", "Delete")) }
                    }
                }
            }
        }
    }
    del?.let { r ->
        ConfirmDialog(t("Futa rekodi?", "Delete recording?"), r.name, t("Futa", "Delete"), { del = null }) { Recorder.delete(ctx, r); rev++ }
    }
}
