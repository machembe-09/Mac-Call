@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package tz.mac.call.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.CallLog
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tz.mac.call.*

sealed class Route {
    data object Home : Route()
    data class Dial(val number: String) : Route()
    data class Detail(val number: String?, val contactId: Long?) : Route()
    data class Settings(val page: String) : Route()
}

class Nav(val stack: SnapshotStateList<Route>) {
    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }
    fun home() { while (stack.size > 1) stack.removeAt(stack.lastIndex) }
}

/** Vitendo vinavyohitaji Activity (kuweka app ya msingi n.k.). */
object Actions {
    var setDefault: () -> Unit = {}
    var setScreening: () -> Unit = {}
    var reload: () -> Unit = {}
}

val neededPerms: Array<String> = buildList {
    add(Manifest.permission.CALL_PHONE); add(Manifest.permission.READ_CALL_LOG); add(Manifest.permission.WRITE_CALL_LOG)
    add(Manifest.permission.READ_CONTACTS); add(Manifest.permission.WRITE_CONTACTS); add(Manifest.permission.READ_PHONE_STATE)
    add(Manifest.permission.READ_PHONE_NUMBERS); add(Manifest.permission.ANSWER_PHONE_CALLS)
    add(Manifest.permission.READ_SMS); add(Manifest.permission.SEND_SMS)
    if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
}.toTypedArray()

fun missingPerms(ctx: Context) = neededPerms.filter { ContextCompat.checkSelfPermission(ctx, it) != PackageManager.PERMISSION_GRANTED }

@Composable
fun AppRoot(act: MainActivity) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Route>(Route.Home) }
    val nav = remember { Nav(stack) }
    var isDefault by remember { mutableStateOf(Dialer.isDefault(ctx)) }

    val reload: () -> Unit = { scope.launch(Dispatchers.IO) { Store.reload(ctx) } }

    val screenLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val requestScreening: () -> Unit = {
        // Android 9 kushuka: app ya simu iliyochaguliwa ndiyo inayochuja, haihitaji ruhusa nyingine
        if (Build.VERSION.SDK_INT >= 29) try {
            val rm = ctx.getSystemService(RoleManager::class.java)
            if (rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING) && !rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING))
                screenLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
        } catch (_: Exception) { }
    }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        isDefault = Dialer.isDefault(ctx)
        reload()
        if (isDefault && !Prefs.bool("asked_screen")) { Prefs.put("asked_screen", true); requestScreening() }
    }
    val requestDefault: () -> Unit = {
        try { roleLauncher.launch(Dialer.defaultIntent(ctx)) } catch (_: Exception) { }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        reload()
        if (!isDefault && !Prefs.bool("asked_role")) { Prefs.put("asked_role", true); requestDefault() }
    }
    SideEffect {
        Actions.setDefault = requestDefault
        Actions.setScreening = requestScreening
        Actions.reload = reload
    }

    LaunchedEffect(Unit) {
        val missing = missingPerms(ctx)
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
        else {
            reload()
            if (!isDefault && !Prefs.bool("asked_role")) { Prefs.put("asked_role", true); requestDefault() }
        }
    }

    // Sasisha orodha kumbukumbu za simu au anwani zikibadilika
    DisposableEffect(Unit) {
        var pending = false
        val obs = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                if (pending) return
                pending = true
                scope.launch { delay(400); pending = false; reload() }
            }
        }
        try {
            ctx.contentResolver.registerContentObserver(CallLog.Calls.CONTENT_URI, true, obs)
            ctx.contentResolver.registerContentObserver(ContactsContract.Contacts.CONTENT_URI, true, obs)
        } catch (_: Exception) { }
        onDispose { ctx.contentResolver.unregisterContentObserver(obs) }
    }

    val openDial = act.openDial.intValue
    LaunchedEffect(openDial) {
        if (openDial > 0) {
            stack.removeAll { it is Route.Dial }
            stack.add(Route.Dial(act.dialNumber.value ?: ""))
        }
    }
    val openRec = act.openRecents.intValue
    LaunchedEffect(openRec) { if (openRec > 0) nav.home() }

    val atHome = stack.last() == Route.Home
    LaunchedEffect(atHome) { if (atHome) Prefs.settingsUnlocked.value = false }

    BackHandler(enabled = stack.size > 1) { nav.pop() }

    when (val r = stack.last()) {
        Route.Home -> HomeScreen(nav, act, isDefault)
        is Route.Dial -> DialpadScreen(nav, r.number)
        is Route.Detail -> DetailScreen(nav, r.number, r.contactId)
        is Route.Settings -> SettingsScreen(nav, r.page)
    }

    SimPickDialog()
}

@Composable
fun SimPickDialog() {
    val ctx = LocalContext.current
    val number = CallUi.pick.value ?: return
    val accts = remember(number) { Dialer.accounts(ctx) }
    var keep by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { CallUi.pick.value = null },
        title = { Text(t("Piga kwa SIM ipi?", "Call with which SIM?")) },
        text = {
            Column {
                Text(Fmt.number(number), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                accts.forEachIndexed { i, h ->
                    val acc = Dialer.account(ctx, h)
                    Surface(
                        shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable {
                            CallUi.pick.value = null
                            if (keep) Prefs.put("default_sim", h.id)
                            Dialer.place(ctx, number, h)
                        }
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.SimCard, null, tint = if (i == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text("SIM ${i + 1}", fontWeight = FontWeight.SemiBold)
                                Text(acc?.label?.toString() ?: "", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { keep = !keep }) {
                    Checkbox(checked = keep, onCheckedChange = { keep = it })
                    Text(t("Tumia hii kila mara", "Always use this"))
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = { CallUi.pick.value = null }) { Text(t("Ghairi", "Cancel")) } }
    )
}

@Composable
fun HomeScreen(nav: Nav, act: MainActivity, isDefault: Boolean) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }
    val tab = act.homeTab.intValue
    val missingCount = remember(Store.rev.value) { missingPerms(ctx).size }

    Scaffold(
        topBar = {
            Column(Modifier.statusBarsPadding().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(28.dp), singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Search, null) },
                        placeholder = { Text(t("Tafuta anwani na namba", "Search contacts & numbers")) },
                        trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, null) } },
                        colors = OutlinedTextFieldDefaults.colors(
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unfocusedBorderColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    )
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, null) }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text(t("Mipangilio", "Settings")) }, leadingIcon = { Icon(Icons.Filled.Settings, null) },
                                onClick = { menu = false; nav.push(Route.Settings("main")) })
                            DropdownMenuItem(text = { Text(t("Futa kumbukumbu zote za simu", "Clear call history")) }, leadingIcon = { Icon(Icons.Filled.DeleteSweep, null) },
                                onClick = { menu = false; confirmClear = true })
                            DropdownMenuItem(text = { Text(t("Namba zilizozuiwa", "Blocked numbers")) }, leadingIcon = { Icon(Icons.Filled.Block, null) },
                                onClick = { menu = false; nav.push(Route.Settings("blocked")) })
                            DropdownMenuItem(text = { Text(t("Takwimu za simu", "Call statistics")) }, leadingIcon = { Icon(Icons.Filled.BarChart, null) },
                                onClick = { menu = false; nav.push(Route.Settings("stats")) })
                            DropdownMenuItem(text = { Text(t("Upigaji wa haraka", "Speed dial")) }, leadingIcon = { Icon(Icons.Filled.Speed, null) },
                                onClick = { menu = false; nav.push(Route.Settings("speed")) })
                        }
                    }
                }
                if (!isDefault) {
                    Banner(t("Mac-Call bado si app ya simu ya msingi. Iweke ili kupokea simu na kuzuia spam.", "Mac-Call is not your default phone app yet."),
                        t("Weka", "Set")) { Actions.setDefault() }
                } else if (missingCount > 0) {
                    Banner(t("Baadhi ya ruhusa hazijatolewa (SMS, anwani…). Vipengele vingine havitafanya kazi.", "Some permissions are missing."),
                        t("Ruhusu", "Allow")) {
                        try {
                            ctx.startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", ctx.packageName, null)))
                        } catch (_: Exception) { }
                    }
                }
            }
        },
        bottomBar = {
            if (query.isEmpty()) NavigationBar {
                val items = listOf(
                    Triple(Icons.Filled.Star, t("Vipendwa", "Favorites"), 0),
                    Triple(Icons.Filled.History, t("Za karibuni", "Recents"), 1),
                    Triple(Icons.Filled.Contacts, t("Anwani", "Contacts"), 2)
                )
                items.forEach { (icon, label, i) ->
                    NavigationBarItem(selected = tab == i, onClick = { act.homeTab.intValue = i }, icon = { Icon(icon, null) }, label = { Text(label) })
                }
            }
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { nav.push(Route.Dial("")) }, containerColor = BrandGreen, contentColor = BrandNavy,
                shape = RoundedCornerShape(20.dp)) {
                Icon(Icons.Filled.Dialpad, t("Kibodi", "Keypad"))
            }
        }
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(pad)) {
            when {
                query.isNotBlank() -> SearchResults(nav, query)
                tab == 0 -> FavoritesTab(nav)
                tab == 1 -> RecentsTab(nav)
                else -> ContactsTab(nav)
            }
        }
    }

    if (confirmClear) ConfirmDialog(
        t("Futa kumbukumbu zote?", "Clear all call history?"),
        t("Kumbukumbu zote za simu ulizopiga, kupokea na kukosa zitafutwa. Haiwezi kurudishwa.", "All call history will be deleted. This can't be undone."),
        t("Futa zote", "Clear"), { confirmClear = false }
    ) {
        scope.launch(Dispatchers.IO) {
            val ok = Repo.deleteAll(ctx); Store.reload(ctx)
            if (!ok) launch(Dispatchers.Main) { android.widget.Toast.makeText(ctx, t("Imeshindikana. Ruhusu Mac-Call kusimamia kumbukumbu za simu.", "Failed. Allow call log permission."), android.widget.Toast.LENGTH_LONG).show() }
        }
    }
}

@Composable
fun Banner(text: String, button: String, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp, end = 12.dp)) {
        Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            TextButton(onClick = onClick) { Text(button, fontWeight = FontWeight.Bold) }
        }
    }
}
