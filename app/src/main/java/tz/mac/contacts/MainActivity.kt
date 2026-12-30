package tz.mac.contacts

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.ContactsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import tz.mac.contacts.ui.*

class MainActivity : ComponentActivity() {
    private val ok = mutableStateOf(false); private var asked = false
    private val main = Handler(Looper.getMainLooper())
    private val reload = Runnable { Thread { Store.reload(applicationContext) }.start() }
    private val obs = object : ContentObserver(main) { override fun onChange(self: Boolean) { main.removeCallbacks(reload); main.postDelayed(reload, 500) } }
    private val perm = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { asked = true; check() }

    private fun granted() = ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_CONTACTS) == PackageManager.PERMISSION_GRANTED
    private fun check() { val g = granted(); if (g && !ok.value) { contentResolver.registerContentObserver(ContactsContract.AUTHORITY_URI, true, obs); ok.value = true } }
    private fun ask() {
        if (asked && !shouldShowRequestPermissionRationale(Manifest.permission.READ_CONTACTS)) { startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null))); return }
        perm.launch(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS, Manifest.permission.CALL_PHONE) + if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.POST_NOTIFICATIONS) else emptyArray())
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b); enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)); check(); if (b == null) route(intent)
        setContent { MacTheme { if (ok.value) Root() else Welcome(::ask) } }
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); route(i) }
    override fun onResume() { super.onResume(); check(); if (Nav.owner !== this) route(intent) }
    override fun onDestroy() { try { contentResolver.unregisterContentObserver(obs) } catch (_: Exception) { }; super.onDestroy() }

    /** Maombi kutoka Mac-Call, Mac - SMS na app nyingine. */
    private fun route(i: Intent) {
        if (i.data?.scheme == "macapp") i.setAction(Intent.ACTION_MAIN).setData(null) // imefunguliwa na Mac-App-Store
        Nav.owner = this; Nav.exit = null; Nav.pick.value = Pick.NONE; Nav.reset(); val u = i.data; val type = i.type ?: u?.let { try { contentResolver.getType(it) } catch (_: Exception) { null } } ?: ""
        when (i.action) {
            Intent.ACTION_INSERT -> { Nav.exit = { setResult(Activity.RESULT_OK); finish() }; Nav.go(Form(name = i.getStringExtra(ContactsContract.Intents.Insert.NAME) ?: "", phone = i.getStringExtra(ContactsContract.Intents.Insert.PHONE) ?: "", email = i.getStringExtra(ContactsContract.Intents.Insert.EMAIL) ?: "")) }
            Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT -> { Nav.pick.value = if (type.contains("phone")) Pick.PHONE else Pick.CONTACT
                Nav.onPick = { r -> setResult(Activity.RESULT_OK, Intent().setData(r).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); finish() } }
            Intent.ACTION_VIEW, Intent.ACTION_EDIT -> if (u != null) { if (type.contains("vcard")) { if (granted()) { Thread { Store.reload(applicationContext); main.post { importFrom(this, u) } }.start() } }
                else if (granted() && !type.contains(".dir/")) Repo.idFrom(this, u)?.let { Nav.exit = { setResult(Activity.RESULT_OK); finish() }; if (i.action == Intent.ACTION_EDIT) { Nav.go(Person(it)); Nav.go(Form(it)) } else Nav.go(Person(it)) } }
            else -> when (i.getStringExtra("open")) { "bday" -> Nav.go(Bdays); "biz" -> Nav.tab.intValue = 2 }
        }
    }
}

@Composable private fun Welcome(on: () -> Unit) = Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF0A43BD), BrandBlue, BrandNavy))).systemBarsPadding().padding(28.dp)) {
    Spacer(Modifier.weight(1f)); Box(Modifier.size(92.dp).clip(RoundedCornerShape(30.dp)).background(BrandGreen), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Contacts, null, tint = BrandNavy, modifier = Modifier.size(46.dp)) }
    Text("Mac-Contacts", Modifier.padding(top = 24.dp), color = Color.White, fontSize = 38.sp, fontWeight = FontWeight.Black)
    Text(t("Watu wako wote mahali pamoja, salama kwenye Google, na wameunganishwa na Mac-Call, Mac - SMS na Mac POS.", "Everyone in one place, safe in Google and connected to Mac-Call, Mac - SMS and Mac POS."), Modifier.padding(top = 10.dp), color = Color.White.copy(.88f), fontSize = 17.sp, lineHeight = 25.sp)
    Spacer(Modifier.weight(1f)); Button(on, Modifier.fillMaxWidth().height(58.dp), shape = RoundedCornerShape(20.dp), colors = ButtonDefaults.buttonColors(BrandGreen, BrandNavy)) { Text(t("Ruhusu anwani na uanze", "Allow contacts and start"), fontSize = 17.sp, fontWeight = FontWeight.Bold) }
}
