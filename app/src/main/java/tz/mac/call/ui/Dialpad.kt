@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package tz.mac.call.ui

import android.provider.CallLog.Calls
import android.telecom.PhoneAccountHandle
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tz.mac.call.*

object T9 {
    fun digit(ch: Char): Char? = when (ch.lowercaseChar()) {
        in 'a'..'c' -> '2'; in 'd'..'f' -> '3'; in 'g'..'i' -> '4'; in 'j'..'l' -> '5'; in 'm'..'o' -> '6'
        in 'p'..'s' -> '7'; in 't'..'v' -> '8'; in 'w'..'z' -> '9'; in '0'..'9' -> ch; else -> null
    }

    private fun words(name: String): List<String> =
        name.split(Regex("\\s+")).map { w -> w.mapNotNull { digit(it) }.joinToString("") }.filter { it.isNotEmpty() }

    /** Inalinganisha herufi za jina (2=ABC, 3=DEF…) au tarakimu za namba. */
    fun match(contacts: List<Contact>, q: String): List<Pair<Contact, String>> {
        val d = q.filter { it.isDigit() }
        if (d.isEmpty()) return emptyList()
        return contacts.mapNotNull { c ->
            if (c.numbers.isEmpty()) return@mapNotNull null
            val num = c.numbers.firstOrNull { it.filter { ch -> ch.isDigit() }.contains(d) }
            val ws = words(c.name)
            val nameHit = ws.any { it.startsWith(d) } || ws.joinToString("").startsWith(d)
            when {
                num != null -> c to num
                nameHit -> c to c.numbers.first()
                else -> null
            }
        }
    }
}

private val keys = listOf(
    '1' to "VM", '2' to "ABC", '3' to "DEF",
    '4' to "GHI", '5' to "JKL", '6' to "MNO",
    '7' to "PQRS", '8' to "TUV", '9' to "WXYZ",
    '*' to "", '0' to "+", '#' to ""
)

@Composable
fun DialpadScreen(nav: Nav, initial: String) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var num by rememberSaveable(initial) { mutableStateOf(initial) }
    var speedAsk by remember { mutableStateOf<Char?>(null) }
    val contacts = Store.contacts.value
    val sugg = remember(num, contacts) { T9.match(contacts, num).take(40) }
    val info = remember(num, Prefs.version.intValue) { if (num.count { it.isDigit() } >= 3) subtitleFor(num) else "" }
    val accts = remember { Dialer.accounts(ctx) }
    val ask = accts.size > 1 && Dialer.defaultHandle(ctx) == null

    fun press(c: Char, tone: Boolean = true) { num += c; if (tone) Effects.key(ctx, c) }
    fun doCall(h: PhoneAccountHandle?) {
        if (num.isBlank()) {
            num = Store.calls.value.firstOrNull { it.type == Calls.OUTGOING_TYPE }?.number ?: ""
            return
        }
        if (h != null) Dialer.place(ctx, num, h) else CallUi.call(ctx, num)
    }
    fun long(d: Char) {
        when (d) {
            '0' -> press('+', false)
            '1' -> if (num.isEmpty()) Dialer.voicemail(ctx) else press('1')
            in '2'..'9' -> if (num.isEmpty()) {
                val s = Prefs.speed(d)
                if (s.isNotBlank()) CallUi.call(ctx, s) else speedAsk = d
            } else press(d)
            '*' -> press(',', false)
            '#' -> press(';', false)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(t("Piga simu", "Dial")) },
                navigationIcon = { IconButton(onClick = { nav.pop() }) { Icon(Icons.Filled.ArrowBack, null) } }
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(top = pad.calculateTopPadding())) {
            LazyColumn(Modifier.weight(1f)) {
                items(sugg, key = { "${it.first.id}_${it.second}" }) { (c, n) ->
                    Row(
                        Modifier.fillMaxWidth().combinedClickable(onClick = { CallUi.call(ctx, n) }, onLongClick = { nav.push(Route.Detail(n, c.id)) })
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(c.name, c.photo, 40.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.name, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Fmt.number(n), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(Icons.Filled.Call, null, tint = CallGreen)
                    }
                }
                if (num.isNotBlank() && sugg.isEmpty() && num.any { it.isDigit() }) {
                    item {
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            MenuLine(Icons.Filled.PersonAdd, t("Ongeza kwenye anwani", "Add to contacts")) { safeStart(ctx, addContactIntent(num)) }
                            MenuLine(Icons.Filled.Sms, t("Tuma SMS", "Send SMS")) { Dialer.openSms(ctx, num) }
                        }
                    }
                }
            }
            Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
                Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Spacer(Modifier.width(48.dp))
                        Text(
                            num.ifEmpty { " " }, fontSize = if (num.length > 14) 24.sp else 32.sp, maxLines = 1, textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1f).combinedClickable(onClick = {}, onLongClick = {
                                val p = clip.getText()?.text?.filter { it.isDigit() || it in "+*#,;" }
                                if (!p.isNullOrBlank()) num = p
                            })
                        )
                        if (num.isNotEmpty()) {
                            Box(Modifier.size(48.dp).clip(CircleShape).combinedClickable(onClick = { num = num.dropLast(1) }, onLongClick = { num = "" }),
                                contentAlignment = Alignment.Center) { Icon(Icons.Filled.Backspace, t("Futa", "Delete")) }
                        } else Spacer(Modifier.width(48.dp))
                    }
                    Text(info.ifBlank { if (num.isEmpty()) t("Bonyeza kwa muda mrefu kunakili (paste)", "Long-press to paste") else " " },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    keys.chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 5.dp)) {
                            row.forEach { (d, letters) ->
                                DialKey(d, letters, Modifier.weight(1f), onClick = { press(d) }, onLong = { long(d) })
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    if (ask) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            accts.take(2).forEachIndexed { i, h ->
                                Button(onClick = { doCall(h) }, modifier = Modifier.weight(1f).height(60.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = if (i == 0) CallGreen else Color(0xFF3E6FD9), contentColor = Color.White),
                                    shape = RoundedCornerShape(30.dp)) {
                                    Icon(Icons.Filled.Call, null); Spacer(Modifier.width(8.dp)); Text("SIM ${i + 1}", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Box(Modifier.size(width = 120.dp, height = 64.dp).clip(RoundedCornerShape(32.dp)).background(CallGreen)
                            .combinedClickable(onClick = { doCall(null) }), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Call, t("Piga", "Call"), tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                    }
                }
            }
        }
    }

    speedAsk?.let { d ->
        TextInputDialog(t("Upigaji wa haraka: kitufe $d", "Speed dial key $d"), "", t("Namba ya simu", "Phone number"), true,
            onDismiss = { speedAsk = null }) { v -> Prefs.setSpeed(d, v); speedAsk = null }
    }
}

@Composable
fun DialKey(d: Char, letters: String, modifier: Modifier, onClick: () -> Unit, onLong: () -> Unit) {
    Box(
        modifier.height(62.dp).clip(RoundedCornerShape(31.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .combinedClickable(onClick = onClick, onLongClick = onLong),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(d.toString(), fontSize = 26.sp, fontWeight = FontWeight.Medium)
            if (letters.isNotEmpty()) Text(letters, fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, letterSpacing = 1.sp)
        }
    }
}
