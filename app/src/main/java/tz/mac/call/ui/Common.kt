@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package tz.mac.call.ui

import android.provider.CallLog.Calls
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tz.mac.call.Photos
import tz.mac.call.Prefs
import tz.mac.call.t
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------------- Avatar ----------------
@Composable
fun Avatar(name: String?, photo: String?, size: Dp, spam: Boolean = false, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val show = Prefs.bool("show_photos", true)
    val bmp by produceState<ImageBitmap?>(null, photo, show) {
        value = if (photo != null && show) withContext(Dispatchers.IO) { Photos.load(ctx, photo) } else null
    }
    val key = name ?: ""
    val color = if (spam) BrandRed else avatarColors[(key.hashCode() and 0x7fffffff) % avatarColors.size]
    Box(modifier.size(size).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        val b = bmp
        when {
            spam -> Icon(Icons.Filled.Report, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
            b != null -> Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            key.any { it.isLetter() } -> Text(initials(key), color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.38f).sp)
            else -> Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
        }
    }
}

fun initials(n: String): String {
    val parts = n.trim().split(Regex("\\s+")).filter { p -> p.firstOrNull()?.isLetter() == true }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(1).uppercase()
        else -> (parts[0].take(1) + parts[1].take(1)).uppercase()
    }
}

// ---------------- Muundo wa tarehe / muda ----------------
object Fmt {
    fun time(ms: Long): String {
        val now = Calendar.getInstance(); val c = Calendar.getInstance().apply { timeInMillis = ms }
        val sameDay = now.get(Calendar.YEAR) == c.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == c.get(Calendar.DAY_OF_YEAR)
        val pattern = when {
            sameDay -> "HH:mm"
            System.currentTimeMillis() - ms < 6L * 86_400_000 -> "EEE HH:mm"
            now.get(Calendar.YEAR) == c.get(Calendar.YEAR) -> "d MMM, HH:mm"
            else -> "d MMM yyyy"
        }
        return SimpleDateFormat(pattern, Locale.getDefault()).format(Date(ms))
    }

    fun relative(ms: Long): String {
        val days = dayDiff(ms)
        val hm = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
        return when (days) {
            0 -> t("leo saa $hm", "today at $hm")
            1 -> t("jana saa $hm", "yesterday at $hm")
            in 2..6 -> t("siku $days zilizopita", "$days days ago")
            else -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))
        }
    }

    fun dayDiff(ms: Long): Int {
        val a = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
        val diff = a.timeInMillis - ms
        return if (diff <= 0) 0 else (diff / 86_400_000L).toInt() + 1
    }

    fun group(ms: Long): String = when (val d = dayDiff(ms)) {
        0 -> t("Leo", "Today")
        1 -> t("Jana", "Yesterday")
        in 2..6 -> t("Wiki hii", "This week")
        in 7..30 -> t("Mwezi huu", "This month")
        else -> if (d < 365) t("Miezi iliyopita", "Earlier") else t("Zamani", "Older")
    }

    fun dur(sec: Long): String = when {
        sec <= 0 -> ""
        sec < 60 -> t("sek $sec", "${sec}s")
        sec < 3600 -> t("dak ${sec / 60} sek ${sec % 60}", "${sec / 60}m ${sec % 60}s")
        else -> t("saa ${sec / 3600} dak ${(sec % 3600) / 60}", "${sec / 3600}h ${(sec % 3600) / 60}m")
    }

    fun clock(sec: Long): String = if (sec >= 3600) String.format(Locale.US, "%d:%02d:%02d", sec / 3600, (sec % 3600) / 60, sec % 60)
    else String.format(Locale.US, "%02d:%02d", sec / 60, sec % 60)

    /** 0754123456 -> 0754 123 456 */
    fun number(n: String): String {
        val d = n.filter { it.isDigit() || it == '+' }
        return when {
            d.length == 10 && d.startsWith("0") -> "${d.substring(0, 4)} ${d.substring(4, 7)} ${d.substring(7)}"
            d.length == 13 && d.startsWith("+255") -> "+255 ${d.substring(4, 7)} ${d.substring(7, 10)} ${d.substring(10)}"
            else -> n
        }
    }

    fun typeText(type: Int): String = when (type) {
        Calls.INCOMING_TYPE -> t("Inayoingia", "Incoming")
        Calls.OUTGOING_TYPE -> t("Uliyopiga", "Outgoing")
        Calls.MISSED_TYPE -> t("Uliyokosa", "Missed")
        Calls.REJECTED_TYPE -> t("Uliyokataa", "Declined")
        Calls.BLOCKED_TYPE -> t("Iliyozuiwa", "Blocked")
        Calls.VOICEMAIL_TYPE -> "Voicemail"
        Calls.ANSWERED_EXTERNALLY_TYPE -> t("Ilipokelewa kwingine", "Answered elsewhere")
        else -> t("Simu", "Call")
    }

    fun typeIcon(type: Int): ImageVector = when (type) {
        Calls.INCOMING_TYPE -> Icons.Filled.CallReceived
        Calls.OUTGOING_TYPE -> Icons.Filled.CallMade
        Calls.MISSED_TYPE -> Icons.Filled.CallMissed
        Calls.REJECTED_TYPE -> Icons.Filled.CallEnd
        Calls.BLOCKED_TYPE -> Icons.Filled.Block
        Calls.VOICEMAIL_TYPE -> Icons.Filled.Voicemail
        else -> Icons.Filled.Call
    }
}

@Composable
fun typeColor(type: Int): Color = when (type) {
    Calls.MISSED_TYPE, Calls.REJECTED_TYPE, Calls.BLOCKED_TYPE -> MaterialTheme.colorScheme.error
    Calls.INCOMING_TYPE -> CallGreen
    else -> MaterialTheme.colorScheme.primary
}

// ---------------- Vipengele vya Mipangilio ----------------
@Composable
fun PageScaffold(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}, content: LazyListScope.() -> Unit) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, t("Rudi", "Back")) } },
                actions = actions
            )
        }
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
            content()
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(text, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp, top = 20.dp, bottom = 8.dp))
}

fun groupShape(i: Int, n: Int): RoundedCornerShape {
    val big = 22.dp; val small = 4.dp
    return RoundedCornerShape(
        topStart = if (i == 0) big else small, topEnd = if (i == 0) big else small,
        bottomStart = if (i == n - 1) big else small, bottomEnd = if (i == n - 1) big else small
    )
}

@Composable
fun GroupItem(i: Int, n: Int, content: @Composable () -> Unit) {
    Surface(shape = groupShape(i, n), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 1.5.dp)) {
        content()
    }
}

@Composable
fun RowItem(icon: ImageVector?, title: String, sub: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(20.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
            if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
    }
}

@Composable
fun SwitchItem(i: Int, n: Int, title: String, sub: String?, key: String, def: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit = {}) {
    var v by remember(key) { mutableStateOf(Prefs.bool(key, def)) }
    GroupItem(i, n) {
        RowItem(icon, title, sub, onClick = { v = !v; Prefs.put(key, v); onChange(v) }) {
            Switch(checked = v, onCheckedChange = { v = it; Prefs.put(key, it); onChange(it) })
        }
    }
}

@Composable
fun RadioItems(options: List<Pair<String, String?>>, selected: Int, onSelect: (Int) -> Unit) {
    options.forEachIndexed { i, (title, sub) ->
        GroupItem(i, options.size) {
            RowItem(null, title, sub, onClick = { onSelect(i) }) {
                RadioButton(selected = selected == i, onClick = { onSelect(i) })
            }
        }
    }
}

@Composable
fun InfoCard(text: String, icon: ImageVector = Icons.Filled.Info) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(Modifier.padding(16.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(12.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}

@Composable
fun TextInputDialog(title: String, initial: String, label: String, keyboardPhone: Boolean = false, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = v, onValueChange = { v = it }, label = { Text(label) }, singleLine = keyboardPhone,
                keyboardOptions = if (keyboardPhone) androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone)
                else androidx.compose.foundation.text.KeyboardOptions.Default,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = { TextButton(onClick = { onOk(v) }) { Text(t("Sawa", "OK")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Ghairi", "Cancel")) } }
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, ok: String, onDismiss: () -> Unit, onOk: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onOk(); onDismiss() }) { Text(ok, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("Ghairi", "Cancel")) } }
    )
}

@Composable
fun LocationDialog(number: String, onDismiss: () -> Unit) {
    val cur = Prefs.location(number)
    var mkoa by remember { mutableStateOf(cur?.mkoa ?: "") }
    var wilaya by remember { mutableStateOf(cur?.wilaya ?: "") }
    var kijiji by remember { mutableStateOf(cur?.kijiji ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("Mahali pa namba hii", "Location of this number")) },
        text = {
            Column {
                Text(Fmt.number(number), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(mkoa, { mkoa = it }, label = { Text(t("Mkoa", "Region")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(wilaya, { wilaya = it }, label = { Text(t("Wilaya", "District")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(kijiji, { kijiji = it }, label = { Text(t("Kijiji / Mtaa", "Village / Street")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(t("Itaonekana kila namba hii inapokupigia.", "Shown every time this number calls you."), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { Prefs.setLocation(number, tz.mac.call.Loc(mkoa, wilaya, kijiji)); onDismiss() }) { Text(t("Hifadhi", "Save")) } },
        dismissButton = {
            Row {
                if (cur != null) TextButton(onClick = { Prefs.setLocation(number, null); onDismiss() }) { Text(t("Futa", "Remove")) }
                TextButton(onClick = onDismiss) { Text(t("Ghairi", "Cancel")) }
            }
        }
    )
}
