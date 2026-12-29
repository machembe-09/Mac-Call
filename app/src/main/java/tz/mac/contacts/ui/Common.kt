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

sealed interface Scr
data object Home : Scr
data class Person(val id: Long) : Scr
data class Form(val id: Long? = null, val name: String = "", val phone: String = "", val email: String = "") : Scr
data object Dups : Scr
data object Move : Scr
data object Bin : Scr
data object Bdays : Scr
data object Safe : Scr
data object Setup : Scr
data object Mine : Scr
data class LabelScr(val title: String) : Scr

/** Kuchagua mtu kwa ajili ya app nyingine. */
enum class Pick { NONE, CONTACT, PHONE }

object Nav {
    val stack = mutableStateListOf<Scr>(Home)
    val tab = mutableIntStateOf(0)
    var pick = mutableStateOf(Pick.NONE)
    var onPick: (Uri) -> Unit = {}
    fun go(s: Scr) { stack.add(s) }
    /** Ikiwa app nyingine ndiyo iliyofungua skrini hii, kurudi kunarudi kwenye app hiyo. */
    var exit: (() -> Unit)? = null
    var owner: Any? = null
    fun pop() { val x = exit; if (x != null && stack.size == 2) x() else if (stack.size > 1) stack.removeAt(stack.size - 1) }
    fun reset(vararg s: Scr) { stack.clear(); stack.add(Home); s.forEach { stack.add(it) } }
}

/** Kazi ndefu (kuhamisha, kuhifadhi wengi) zikiwa na hatua zinazoonekana. */
object Work {
    val title = mutableStateOf<String?>(null); val done = mutableIntStateOf(0); val total = mutableIntStateOf(0)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    fun run(c: Context, name: String, n: Int, block: (step: (Int) -> Unit) -> String) {
        if (title.value != null) return
        val app = c.applicationContext; title.value = name; done.intValue = 0; total.intValue = n
        scope.launch {
            val msg = withContext(Dispatchers.IO) { val m = try { block { done.intValue = it } } catch (e: Exception) { e.message ?: t("Imeshindikana.", "Failed.") }; Store.reload(app); m }
            title.value = null; toast(app, msg)
        }
    }
    /** Kazi ndogo isiyo na dirisha. */
    fun quick(c: Context, after: () -> Unit = {}, block: () -> String?) { val app = c.applicationContext
        scope.launch { val m = withContext(Dispatchers.IO) { val r = try { block() } catch (e: Exception) { e.message ?: t("Imeshindikana.", "Failed.") }; Store.reload(app); r }; if (m != null) toast(app, m); after() } }
}

fun toast(c: Context, m: String) = Toast.makeText(c, m, Toast.LENGTH_LONG).show()
fun start(c: Context, i: Intent) = try { c.startActivity(i); true } catch (_: Exception) { false }
fun has(c: Context, p: String) = try { c.packageManager.getPackageInfo(p, 0); true } catch (_: Exception) { false }
fun call(c: Context, n: String) { val u = Uri.fromParts("tel", n, null)
    val ok = androidx.core.content.ContextCompat.checkSelfPermission(c, android.Manifest.permission.CALL_PHONE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    if (!(ok && start(c, Intent(Intent.ACTION_CALL, u))) && !start(c, Intent(Intent.ACTION_DIAL, u))) toast(c, t("Hakuna app ya simu.", "No phone app.")) }
/** Mac - SMS kwanza; kama haipo, app ya SMS ya simu. */
fun sms(c: Context, n: String) { val i = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n, null))
    if (!(has(c, "tz.mac.sms") && start(c, Intent(i).setPackage("tz.mac.sms"))) && !start(c, i)) toast(c, t("Hakuna app ya SMS.", "No SMS app.")) }
fun intl(n: String): String { val d = n.filter { it.isDigit() }; return if (n.trim().startsWith("+")) d else if (d.startsWith("0") && d.length == 10) "255" + d.drop(1) else d }
fun waPkg(c: Context) = listOf("com.whatsapp", "com.whatsapp.w4b").firstOrNull { has(c, it) }
fun whatsapp(c: Context, n: String) { val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/" + intl(n)))
    val p = waPkg(c)
    if (!(p != null && start(c, Intent(i).setPackage(p))) && !start(c, i)) toast(c, t("WhatsApp haipo.", "WhatsApp not found.")) }
fun pretty(n: String): String { val d = n.filter { it.isDigit() || it == '+' }; return when {
    d.length == 10 && d.startsWith("0") -> "${d.substring(0, 4)} ${d.substring(4, 7)} ${d.substring(7)}"
    d.length == 13 && d.startsWith("+255") -> "+255 ${d.substring(4, 7)} ${d.substring(7, 10)} ${d.substring(10)}"; else -> n } }
fun initials(n: String): String { val p = n.trim().split(Regex("\\s+")).filter { it.firstOrNull()?.isLetter() == true }; return when { p.isEmpty() -> ""; p.size == 1 -> p[0].take(1).uppercase(); else -> (p[0].take(1) + p[1].take(1)).uppercase() } }
fun tint(n: String) = avatarColors[(n.hashCode() and 0x7fffffff) % avatarColors.size]
fun shareText(c: Context, s: String) = start(c, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, s), null))
fun shareFile(c: Context, f: java.io.File) { val u = androidx.core.content.FileProvider.getUriForFile(c, "tz.mac.contacts.files", f)
    start(c, Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/x-vcard").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null)) }

@Composable fun Avatar(name: String, photo: String?, size: Dp, modifier: Modifier = Modifier) {
    val c = LocalContext.current
    val b by produceState<ImageBitmap?>(null, photo) { value = photo?.let { withContext(Dispatchers.IO) { Repo.thumb(c, it) } } }
    val col = tint(name)
    Box(modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(col, lerp(col, Color.Black, .28f)))), contentAlignment = Alignment.Center) {
        val i = initials(name); val x = b
        if (x != null) Image(x, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (i.isNotEmpty()) Text(i, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * .36f).sp, maxLines = 1)
        else Icon(Icons.Filled.Person, null, tint = Color.White, modifier = Modifier.size(size * .55f))
    }
}
@Composable fun Card_(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Surface(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainer, contentColor = MaterialTheme.colorScheme.onSurface) { Column(content = content) }
@Composable fun Head(s: String, action: String? = null, on: () -> Unit = {}) = Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 14.dp).heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(s, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold); if (action != null) TextButton(onClick = on) { Text(action) } }
@Composable fun Line(icon: ImageVector, title: String, sub: String? = null, color: Color = MaterialTheme.colorScheme.primary, end: @Composable (() -> Unit)? = null, on: (() -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().then(if (on != null) Modifier.clickable(onClick = on) else Modifier).heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = .14f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = color, modifier = Modifier.size(22.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(title, fontWeight = FontWeight.SemiBold); if (!sub.isNullOrBlank()) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        end?.invoke()
    }
@Composable fun Empty(icon: ImageVector, title: String, sub: String, button: String? = null, on: () -> Unit = {}) = Column(Modifier.fillMaxWidth().padding(36.dp), horizontalAlignment = Alignment.CenterHorizontally) {
    Box(Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer), contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(38.dp)) }
    Spacer(Modifier.height(16.dp)); Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
    Text(sub, Modifier.padding(top = 6.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    if (button != null) Button(onClick = on, Modifier.padding(top = 18.dp)) { Text(button) } }
@Composable fun Page(title: String, actions: @Composable RowScope.() -> Unit = {}, content: @Composable (PaddingValues) -> Unit) = Scaffold(
    topBar = { TopAppBar(title = { Text(title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis) }, navigationIcon = { IconButton(onClick = { Nav.pop() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Rudi", "Back")) } }, actions = actions) }, content = content)
@Composable fun Ask(title: String, body: String, ok: String, danger: Boolean = false, close: () -> Unit, on: () -> Unit) = AlertDialog(onDismissRequest = close, title = { Text(title) }, text = { Text(body) },
    confirmButton = { TextButton(onClick = { close(); on() }) { Text(ok, color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold) } }, dismissButton = { TextButton(onClick = close) { Text(t("Ghairi", "Cancel")) } })
@Composable fun PersonRow(k: Contact, sub: String? = null, sel: Boolean = false, end: @Composable (() -> Unit)? = null, long: (() -> Unit)? = null, on: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(18.dp)).background(if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent).combinedClickable(onClick = on, onLongClick = long).padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        if (sel) Box(Modifier.size(46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.onPrimary) } else Avatar(k.name, k.photo, 46.dp)
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) { Text(k.name.ifBlank { k.phones.firstOrNull()?.let(::pretty) ?: t("(Bila jina)", "(No name)") }, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
            val s = sub ?: k.org.ifBlank { null }; if (s != null) Text(s, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        end?.invoke()
    }
}

/** Kuchagua akaunti ya Google itakayohifadhi namba. */
@Composable fun rememberPickAccount(done: (Acc) -> Unit = {}): () -> Unit {
    val c = LocalContext.current
    val l = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val n = r.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_NAME); val ty = r.data?.getStringExtra(android.accounts.AccountManager.KEY_ACCOUNT_TYPE)
        if (n != null && ty != null) { val a = Acc(n, ty); Prefs.setAccount(a); Repo.sync(a); toast(c, t("Namba mpya zitahifadhiwa kwenye $n", "New contacts will be saved to $n")); done(a) }
    }
    return { try { l.launch(android.accounts.AccountManager.newChooseAccountIntent(Prefs.account.value?.takeIf { it.google }?.let { it.android() }, null, arrayOf(Acc.GOOGLE), null, null, null, null)) } catch (_: Exception) { toast(c, t("Google haipo kwenye simu hii.", "Google is not available on this phone.")) } }
}

/** Hutoa akaunti ya Google; ikiwa haijachaguliwa, humwuliza mtumiaji kisha huendelea. */
@Composable fun rememberWithGoogle(): ((Acc) -> Unit) -> Unit {
    var next by remember { mutableStateOf<((Acc) -> Unit)?>(null) }
    val ask = rememberPickAccount { a -> next?.invoke(a); next = null }
    return { f -> val a = Prefs.account.value; if (a != null && a.google) f(a) else { next = f; ask() } }
}
