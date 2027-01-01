@file:OptIn(ExperimentalMaterial3Api::class)

package tz.mac.call

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.TelecomManager
import android.telecom.VideoProfile
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tz.mac.call.ui.*
import kotlin.math.roundToInt

data class AEmoji(val emoji: String, val sw: String, val en: String, val tones: String)

val audioEmojis = listOf(
    AEmoji("🎉", "Shangwe", "Celebrate", "159#951"),
    AEmoji("🔔", "Kengele", "Bell", "#*#*#*"),
    AEmoji("👏", "Hongera", "Applause", "3131313"),
    AEmoji("💓", "Mapigo ya moyo", "Heartbeat", "00 00 00"),
    AEmoji("🎵", "Wimbo mfupi", "Tune", "1235321"),
    AEmoji("😂", "Kicheko", "Laugh", "9898989"),
    AEmoji("⏰", "Kengele ya saa", "Alarm", "########"),
    AEmoji("🙏", "Asante", "Thanks", "741")
)

class InCallActivity : ComponentActivity() {
    private var sm: android.hardware.SensorManager? = null
    private var proxSensor: android.hardware.Sensor? = null

    private val micPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startRecording()
        else Toast.makeText(this, t("Ruhusu Maikrofoni ili kurekodi", "Allow microphone to record"), Toast.LENGTH_LONG).show()
    }

    fun toggleRecording() {
        if (Recorder.active.value) { Recorder.stop(this); return }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPerm.launch(Manifest.permission.RECORD_AUDIO); return
        }
        startRecording()
    }

    private fun startRecording() {
        if (!Recorder.a11yOn(this)) Toast.makeText(this, t("Kidokezo: washa Mac-Call kwenye Ufikivu (Mipangilio > Rekodi za simu) ili sauti irekodiwe.",
            "Tip: enable Mac-Call in Accessibility (Settings > Call recordings) so audio is captured."), Toast.LENGTH_LONG).show()
        val n = CallManager.primary()?.number()
        val who = PosBridge.nameOf(this, n) ?: n ?: ""
        if (Prefs.bool("rec_speaker", false) && CallManager.audio.value?.route != CallAudioState.ROUTE_SPEAKER)
            CallManager.setRoute(CallAudioState.ROUTE_SPEAKER)
        try {
            ContextCompat.startForegroundService(this, Intent(this, RecordService::class.java).putExtra("who", who))
        } catch (_: Exception) {
            Toast.makeText(this, t("Imeshindikana kuanza kurekodi", "Couldn't start recording"), Toast.LENGTH_LONG).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Prefs.init(this)
        if (android.os.Build.VERSION.SDK_INT >= 27) setShowWhenLocked(true)
        if (android.os.Build.VERSION.SDK_INT >= 27) setTurnScreenOn(true)
        // Washa kioo na onyesha juu ya lock hata kwenye matoleo ya zamani ya Android
        window.addFlags(
            WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        enableEdgeToEdge()
        handle(intent)
        setContent { MacTheme(forceDark = true) { InCallScreen(this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        if (i?.getStringExtra("action") == "answer") {
            i.removeExtra("action")
            CallManager.ringing()?.let { answer(it) }
        }
    }

    fun answer(c: Call) {
        Effects.stopAlert()
        c.answer(VideoProfile.STATE_AUDIO_ONLY)
    }

    fun decline(c: Call) {
        Effects.stopAlert()
        PrivateBridge.recordDeclined(this, c.number())
        c.reject(false, null)
    }

    fun silence() {
        Effects.stopAlert()
        try { getSystemService(TelecomManager::class.java).silenceRinger() } catch (_: Exception) { }
    }

    /**
     * useProximity=true: skrini izime KWA kitambuzi cha ukaribu pekee (shavu likifunika).
     *   Hapa HATUshiki FLAG_KEEP_SCREEN_ON kwa sababu inagombana na proximity na kusababisha
     *   skrini kuzimika hovyo.
     * useProximity=false (spika, headphone, Bluetooth au simu haiendelei): skrini IBAKI wazi
     *   ili uweze kubonyeza vitufe; hapa hatutumii proximity kabisa.
     */
    // Hali ya "shavu limefunika kioo" — skrini ya simu huangalia hii ili kuweka weusi na kuzuia kugusa.
    val covered = androidx.compose.runtime.mutableStateOf(false)
    private val proxHandler = Handler(Looper.getMainLooper())
    private var proxActive = false
    // Mtumiaji akizima kitambuzi kwa simu hii (kwa kubonyeza volume skrini ikiwa nyeusi), kinakaa kimezimwa.
    private var proxDisabled = false
    private val proxListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            if (!proxActive) return
            val max = proxSensor?.maximumRange ?: 5f
            val near = e.values.isNotEmpty() && e.values[0] >= 0f && e.values[0] < minOf(max, 5f)
            proxHandler.removeCallbacksAndMessages(null)
            // Zima TU shavu likikaa kwenye kioo kwa zaidi ya nusu sekunde (kuepuka kuzima hovyo); amka mara moja ikiondolewa.
            if (near) proxHandler.postDelayed({ if (proxActive) setCovered(true) }, 600)
            else proxHandler.postDelayed({ if (proxActive) setCovered(false) }, 60)
        }
        override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
    }

    /** Zima kitambuzi kwa simu hii na amsha skrini — njia ya kutoroka skrini ikikwama nyeusi. */
    private fun disableProximityForCall() {
        proxDisabled = true
        proxActive = false
        try { sm?.unregisterListener(proxListener) } catch (_: Exception) {}
        proxHandler.removeCallbacksAndMessages(null)
        setCovered(false)
        android.widget.Toast.makeText(this, t("Kitambuzi kimezimwa kwa simu hii — skrini itabaki wazi", "Sensor off for this call — screen stays on"), android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun setCovered(v: Boolean) {
        if (covered.value == v) return
        covered.value = v
        // Ficha sehemu ya juu/chini ya simu wakati shavu limefunika (kinga ya ziada)
        try {
            val ctl = androidx.core.view.WindowInsetsControllerCompat(window, window.decorView)
            if (v) {
                ctl.systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                ctl.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else ctl.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
        } catch (_: Exception) {}
        try {
            val lp = window.attributes
            lp.screenBrightness = if (v) 0.0f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            window.attributes = lp
        } catch (_: Exception) {}
    }

    /**
     * useProximity=true: tunasoma kitambuzi chetu wenyewe. Skrini IKAA WAZI (KEEP_SCREEN_ON),
     *   na inakuwa nyeusi + haipokei kugusa TU shavu linapofunika kioo kwa zaidi ya sekunde.
     *   Hii inaepuka hitilafu ya mfumo iliyokuwa inazimisha skrini hovyo.
     * useProximity=false: skrini inabaki wazi kabisa (spika, headphone, Bluetooth, au simu haiendelei).
     */
    fun screenMode(useProximity: Boolean) {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (sm == null) {
            sm = getSystemService(android.hardware.SensorManager::class.java)
            proxSensor = sm?.getDefaultSensor(android.hardware.Sensor.TYPE_PROXIMITY)
        }
        if (useProximity && proxSensor != null && !proxDisabled) {
            if (!proxActive) {
                proxActive = true
                try { sm?.registerListener(proxListener, proxSensor, android.hardware.SensorManager.SENSOR_DELAY_UI) } catch (_: Exception) {}
            }
        } else {
            if (proxActive) {
                proxActive = false
                try { sm?.unregisterListener(proxListener) } catch (_: Exception) {}
            }
            proxHandler.removeCallbacksAndMessages(null)
            setCovered(false)
        }
    }

    fun proximity(on: Boolean) = screenMode(false)

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            // Simu inaita: nyamazisha mlio
            if (CallManager.ringing() != null && Prefs.bool("vol_silence", true)) { silence(); return true }
            // Skrini imekuwa nyeusi na kitambuzi (hasa usiku ikikwama): amsha na zima kitambuzi kwa simu hii
            if (covered.value) { disableProximityForCall(); return true }
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onDestroy() {
        proxActive = false
        try { sm?.unregisterListener(proxListener) } catch (_: Exception) {}
        proxHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    fun addCall() {
        try {
            startActivity(Intent(this, MainActivity::class.java).putExtra("add_call", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }
}

private val W = Color.White
private val W70 = Color.White.copy(alpha = 0.75f)
private val Glass = Color.White.copy(alpha = 0.13f)

data class CallerData(val hit: Hit?, val loc: Loc?, val info: String, val spam: Boolean, val sms: SmsLast?, val last: CallItem?)

@Composable
fun InCallScreen(act: InCallActivity) {
    val calls by CallManager.calls.collectAsState()
    val tick by CallManager.tick.collectAsState()
    val audio by CallManager.audio.collectAsState()
    val top = remember(calls, tick) { CallManager.top() }
    val primary = remember(calls, tick) { CallManager.primary() }
    val waiting = remember(calls, tick) { top.firstOrNull { it.st() == Call.STATE_RINGING && it != primary } }
    val held = remember(calls, tick) { top.firstOrNull { it != primary && it.st() == Call.STATE_HOLDING } }
    val bg = gradients.getOrElse(Prefs.int("bg", 0)) { gradients[0] }
    var keypad by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf(false) }
    var emoji by remember { mutableStateOf(false) }

    val alive = top.any { it.st() != Call.STATE_DISCONNECTED }
    LaunchedEffect(alive) {
        if (!alive) {
            if (CallManager.top().none { it.st() != Call.STATE_DISCONNECTED }) act.finish()
        }
    }
    val state = primary?.st()
    val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    LaunchedEffect(state, route) {
        // Proximity KWA sikio pekee (si spika/headphone/Bluetooth), kwenye hali zote za simu
        // (inaita, inaunganishwa, imeunganishwa): skrini izime shavu likifunika kioo, iwake ikiondolewa.
        val useProx = Prefs.bool("proximity", true) &&
            (state == Call.STATE_ACTIVE || state == Call.STATE_DIALING || state == Call.STATE_CONNECTING ||
                state == Call.STATE_PULLING_CALL) &&
            route == CallAudioState.ROUTE_EARPIECE
        act.screenMode(useProx)
    }

    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(bg)).systemBarsPadding()) {
        if (primary == null) {
            // Hakuna simu — funga papo hapo bila kuonyesha "Simu imekatika"
            LaunchedEffect(Unit) { act.finish() }
        } else Column(Modifier.fillMaxSize().padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (waiting != null) WaitingBanner(waiting, primary, act)
            if (held != null) HeldStrip(held)
            Spacer(Modifier.height(20.dp))
            StatusLine(primary, state ?: -1)
            Spacer(Modifier.height(18.dp))
            CallerBlock(primary, compact = keypad, state = state ?: -1)
            Spacer(Modifier.weight(1f))
            when (state) {
                Call.STATE_RINGING -> RingingControls(primary, act) { quick = true }
                Call.STATE_SELECT_PHONE_ACCOUNT -> SimSelect(primary)
                else -> if (keypad) InCallKeypad(primary) { keypad = false }
                else ActiveControls(primary, top, held, audio, act, onKeypad = { keypad = true }, onEmoji = { emoji = true })
            }
            if (state != Call.STATE_RINGING) {
                Spacer(Modifier.height(18.dp))
                RoundButton(Icons.Filled.CallEnd, BrandRed, null, size = 74) { primary.disconnect() }
            }
            Spacer(Modifier.height(28.dp))
        }

        // Shavu likifunika kioo: weusi kamili + zuia kugusa kwa bahati mbaya
        if (act.covered.value) {
            Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color.Black)
                .pointerInput(Unit) { awaitPointerEventScope { while (true) { awaitPointerEvent().changes.forEach { it.consume() } } } })
        }
    }

    if (quick) QuickReplySheet(primary, act) { quick = false }
    if (emoji && primary != null) EmojiSheet(primary) { emoji = false }
}

@Composable
fun StatusLine(call: Call, state: Int) {
    val ctx = LocalContext.current
    val now by produceState(System.currentTimeMillis()) { while (true) { delay(1000); value = System.currentTimeMillis() } }
    val sim = remember(call) { Dialer.simLabel(ctx, call.details.accountHandle) }
    val st = state
    val text = when (st) {
        Call.STATE_RINGING -> t("Simu inaingia", "Incoming call")
        Call.STATE_DIALING, Call.STATE_CONNECTING, Call.STATE_NEW -> t("Inapiga…", "Calling…")
        Call.STATE_ACTIVE -> { val ct = call.details.connectTimeMillis; if (ct > 0) Fmt.clock(((now - ct) / 1000).coerceAtLeast(0)) else "00:00" }
        Call.STATE_HOLDING -> t("Imesitishwa", "On hold")
        Call.STATE_DISCONNECTING -> t("Inakata…", "Ending…")
        Call.STATE_DISCONNECTED -> t("Simu imekatika", "Call ended") +
            (call.details.disconnectCause?.label?.toString()?.takeIf { it.isNotBlank() }?.let { " · $it" } ?: "")
        Call.STATE_SELECT_PHONE_ACCOUNT -> t("Chagua SIM", "Choose SIM")
        else -> ""
    }
    Text(listOfNotNull(text, sim).joinToString("   ·   "), color = W70, fontSize = 16.sp, letterSpacing = 0.5.sp)
    val rec by Recorder.active.collectAsState()
    val recStart by Recorder.startedAt.collectAsState()
    val recSilent = remember { Prefs.bool("rec_silent") }
    if (rec && !recSilent) {
        Spacer(Modifier.height(6.dp))
        Surface(color = BrandRed, shape = RoundedCornerShape(50)) {
            Text("●  REC  " + Fmt.clock(((now - recStart) / 1000).coerceAtLeast(0)), color = W, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
        }
    }
}

fun loadCaller(ctx: android.content.Context, number: String?): CallerData {
    val hit = Repo.lookup(ctx, number)
    val loc = Prefs.location(number) ?: Repo.address(ctx, hit?.id)
    return CallerData(hit, loc, NumberInfo.lookup(number).line(), Prefs.isSpam(number), Repo.lastSms(ctx, number), Repo.lastCall(ctx, number))
}

@Composable
fun CallerBlock(call: Call, compact: Boolean, state: Int) {
    val ctx = LocalContext.current
    val number = call.number()
    val conf = call.isConf()
    // Namba ya Private (Mac - SMS): "Private" tu — bila jina, namba, mahali wala historia
    val privNumber = remember(number) { PrivateBridge.isPrivate(ctx, number) }
    // Simu ya Private: jina linaonekana TU baada ya kuipokea (maongezi yameanza).
    // Ikikatwa bila kupokelewa, inabaki "Private" muda wote.
    var answered by remember(call) { mutableStateOf(false) }
    // "state" inapitishwa kutoka juu ili sehemu hii ijisasishe simu ikipokelewa
    if (state == Call.STATE_ACTIVE || call.st() == Call.STATE_ACTIVE) answered = true
    val priv = privNumber && !answered
    val hidden = priv || number == null || call.details.handlePresentation != TelecomManager.PRESENTATION_ALLOWED
    val data by produceState<CallerData?>(null, number, priv) {
        value = if (priv) null else withContext(Dispatchers.IO) { loadCaller(ctx, number) }
    }
    // Mteja wa Mac-POS: kwanza kilichohifadhiwa kwenye simu (papo hapo), kisha deni la sasa hivi kutoka seva
    val pos by produceState<PosClient?>(null, number, priv) {
        if (priv || number == null) { value = null; return@produceState }
        value = withContext(Dispatchers.IO) { PosBridge.find(ctx, number) }
        withContext(Dispatchers.IO) { PosBridge.fresh(ctx, number) }?.let { value = it }
    }
    val d = data
    val name = when {
        conf -> t("Simu ya kikundi", "Conference call") + " (${call.children.size})"
        priv -> PrivateBridge.LABEL
        hidden -> t("Namba iliyofichwa", "Private number")
        else -> d?.hit?.name ?: pos?.name ?: Fmt.number(number ?: "")
    }
    val showId = Prefs.bool("caller_id", true)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (!compact) {
            Avatar(name, d?.hit?.photo, 112.dp, spam = d?.spam == true)
            Spacer(Modifier.height(16.dp))
        }
        Text(name, color = W, fontSize = if (name.length > 18) 26.sp else 32.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!priv && !hidden && !conf) pos?.let { PosCard(it, d?.hit?.name, answered) }
        if (!priv && (d?.hit != null || pos != null) && number != null) Text(Fmt.number(number), color = W70, fontSize = 16.sp)
        if (showId && !hidden && !conf && d != null) {
            d.loc?.let { l ->
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.LocationOn, null, tint = BrandGreen, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(l.text(), color = W, fontSize = 15.sp)
                }
            }
            if (d.info.isNotBlank()) Text(d.info, color = W70, fontSize = 13.sp, textAlign = TextAlign.Center)
        }
        if (d?.spam == true) {
            Spacer(Modifier.height(8.dp))
            Surface(color = BrandRed, shape = RoundedCornerShape(50)) {
                Text(t("⚠  Inashukiwa kuwa SPAM", "⚠  Suspected SPAM"), color = W, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp))
            }
        }
        if (!compact && !hidden && !conf && d != null && Prefs.bool("history_on_call", true)) {
            Spacer(Modifier.height(16.dp))
            HistoryCard(d)
        }
    }
}

/** Mteja wa Mac-POS: deni lake, chini ya jina. Likizimwa kwenye Mipangilio, linaonekana baada ya kupokea tu. */
@Composable
fun PosCard(p: PosClient, contactName: String?, answered: Boolean) {
    val show = answered || Prefs.bool("pos_debt", true)
    val owes = p.debt > 0
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 8.dp)) {
        if (show) Surface(color = if (owes) Color(0xFFFFE2A8) else Color(0xFFC9F7D8), shape = RoundedCornerShape(16.dp)) {
            Text(PosBridge.debtText(p), color = if (owes) Color(0xFF5A3600) else Color(0xFF0B4D26), fontWeight = FontWeight.Bold,
                fontSize = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
        }
        Spacer(Modifier.height(5.dp))
        val other = if (contactName != null && !contactName.equals(p.name, true)) ": " + p.name else ""
        Text(t("Mteja wa Mac-POS", "Mac-POS customer") + other, color = W70, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun HistoryCard(d: CallerData) {
    Surface(color = Glass, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            if (d.sms == null && d.last == null) {
                Text(t("Hamjawahi kuwasiliana kabla", "First time contact"), color = W70, fontSize = 14.sp)
            }
            d.sms?.let { s ->
                Row(verticalAlignment = Alignment.Top) {
                    Icon(Icons.Filled.Sms, null, tint = W70, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text((if (s.sent) t("Wewe: ", "You: ") else "") + s.body, color = W, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(t("Ujumbe wa mwisho · ", "Last message · ") + Fmt.relative(s.date), color = W70, fontSize = 12.sp)
                    }
                }
            }
            if (d.sms != null && d.last != null) Spacer(Modifier.height(10.dp))
            d.last?.let { c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Fmt.typeIcon(c.type), null, tint = W70, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(t("Simu ya mwisho: ", "Last call: ") + Fmt.typeText(c.type).lowercase() + " · " + Fmt.relative(c.date) +
                        (Fmt.dur(c.duration).takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""),
                        color = W, fontSize = 14.sp, maxLines = 2)
                }
            }
        }
    }
}

@Composable
fun RoundButton(icon: ImageVector, color: Color, label: String?, size: Int = 72, iconRotate: Float = 0f, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size.dp).clip(CircleShape).background(color).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = W, modifier = Modifier.size((size * 0.42f).dp).rotate(iconRotate))
        }
        if (label != null) { Spacer(Modifier.height(6.dp)); Text(label, color = W70, fontSize = 13.sp) }
    }
}

@Composable
fun RingingControls(call: Call, act: InCallActivity, onQuick: () -> Unit) {
    val ctx = LocalContext.current
    if (remember(call) { PrivateBridge.isPrivate(ctx, call.number()) }) { PrivateRingControls(call, act); return }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundButton(Icons.Filled.Sms, Glass, t("Jibu kwa ujumbe", "Reply with SMS"), size = 54, onClick = onQuick)
        RoundButton(Icons.Filled.NotificationsOff, Glass, t("Nyamazisha", "Silence"), size = 54) { act.silence() }
    }
    Spacer(Modifier.height(28.dp))
    if (Prefs.int("gesture", 0) == 0) SwipeAnswer({ act.answer(call) }, { act.decline(call) })
    else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundButton(Icons.Filled.CallEnd, BrandRed, t("Kataa", "Decline"), size = 76) { act.decline(call) }
        RoundButton(Icons.Filled.Call, CallGreen, t("Pokea", "Answer"), size = 76) { act.answer(call) }
    }
}

/**
 * Simu ya namba ya Private: kitufe kimoja tu.
 * Gusa MARA MBILI = pokea · Gusa MARA MOJA = kata.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun PrivateRingControls(call: Call, act: InCallActivity) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        RoundButton(Icons.Filled.NotificationsOff, Glass, t("Nyamazisha", "Silence"), size = 54) { act.silence() }
    }
    Spacer(Modifier.height(28.dp))
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(CallGreen)
                .combinedClickable(onClick = { act.decline(call) }, onDoubleClick = { act.answer(call) }),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Call, null, tint = W, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
fun SwipeAnswer(onAnswer: () -> Unit, onDecline: () -> Unit) {
    val scope = rememberCoroutineScope()
    val off = remember { Animatable(0f) }
    val limit = with(LocalDensity.current) { 130.dp.toPx() }
    val pulse = rememberInfiniteTransition(label = "pulse")
    val s by pulse.animateFloat(1f, 1.12f, infiniteRepeatable(tween(750), RepeatMode.Reverse), label = "s")
    val v = off.value
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.KeyboardArrowUp, null, tint = W70)
        Text(t("Telezesha juu kupokea", "Swipe up to answer"), color = W70, fontSize = 13.sp)
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier.offset { IntOffset(0, v.roundToInt()) }
                .scale(if (v == 0f) s else 1f)
                .size(84.dp).clip(CircleShape)
                .background(if (v > 20f) BrandRed else CallGreen)
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            scope.launch {
                                val cur = off.value
                                when {
                                    cur < -limit * 0.75f -> { onAnswer(); off.snapTo(0f) }
                                    cur > limit * 0.75f -> { onDecline(); off.snapTo(0f) }
                                    else -> off.animateTo(0f)
                                }
                            }
                        },
                        onDragCancel = { scope.launch { off.animateTo(0f) } },
                        onVerticalDrag = { change, dy ->
                            change.consume()
                            scope.launch { off.snapTo((off.value + dy).coerceIn(-limit, limit)) }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Call, null, tint = W, modifier = Modifier.size(36.dp).rotate(if (v > 20f) 135f else 0f))
        }
        Spacer(Modifier.height(14.dp))
        Text(t("Telezesha chini kukataa", "Swipe down to decline"), color = W70, fontSize = 13.sp)
        Icon(Icons.Filled.KeyboardArrowDown, null, tint = W70)
    }
}

class Ctl(val icon: ImageVector, val label: String, val on: Boolean, val action: () -> Unit)

@Composable
fun ActiveControls(call: Call, top: List<Call>, held: Call?, audio: CallAudioState?, act: InCallActivity, onKeypad: () -> Unit, onEmoji: () -> Unit) {
    val muted = audio?.isMuted == true
    val route = audio?.route ?: CallAudioState.ROUTE_EARPIECE
    val bt = ((audio?.supportedRouteMask ?: 0) and CallAudioState.ROUTE_BLUETOOTH) != 0
    val st = call.st()
    val onHold = st == Call.STATE_HOLDING
    val canHold = call.details.can(Call.Details.CAPABILITY_HOLD) || call.details.can(Call.Details.CAPABILITY_SUPPORT_HOLD)
    val confable = call.conferenceableCalls
    val rec by Recorder.active.collectAsState()
    val recSilent = remember { Prefs.bool("rec_silent") }
    val canMerge = confable.isNotEmpty() || call.details.can(Call.Details.CAPABILITY_MERGE_CONFERENCE)
    val btns = buildList {
        add(Ctl(if (muted) Icons.Filled.MicOff else Icons.Filled.Mic, t("Nyamazisha", "Mute"), muted) { CallManager.setMuted(!muted) })
        add(Ctl(Icons.Filled.Dialpad, t("Kibodi", "Keypad"), false, onKeypad))
        add(Ctl(Icons.Filled.VolumeUp, t("Spika", "Speaker"), route == CallAudioState.ROUTE_SPEAKER) {
            CallManager.setRoute(if (route == CallAudioState.ROUTE_SPEAKER) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_SPEAKER)
        })
        if (bt) add(Ctl(Icons.Filled.Bluetooth, "Bluetooth", route == CallAudioState.ROUTE_BLUETOOTH) {
            CallManager.setRoute(if (route == CallAudioState.ROUTE_BLUETOOTH) CallAudioState.ROUTE_WIRED_OR_EARPIECE else CallAudioState.ROUTE_BLUETOOTH)
        })
        if (held != null) add(Ctl(Icons.Filled.SwapCalls, t("Badilisha", "Swap"), false) { held.unhold() })
        if (canMerge) add(Ctl(Icons.Filled.CallMerge, t("Unganisha", "Merge"), false) {
            if (confable.isNotEmpty()) call.conference(confable[0]) else call.mergeConference()
        })
        if (!recSilent) add(Ctl(if (rec) Icons.Filled.Stop else Icons.Filled.FiberManualRecord,
            if (rec) t("Simamisha", "Stop rec") else t("Rekodi", "Record"), rec) { act.toggleRecording() })
        add(Ctl(Icons.Filled.AddIcCall, t("Ongeza simu", "Add call"), false) { act.addCall() })
        call.number()?.takeIf { !PrivateBridge.isPrivate(act, it) }?.let { n -> add(Ctl(Icons.Filled.Sms, t("Ujumbe", "Message"), false) { Dialer.openSms(act, n) }) }
    }
    btns.chunked(3).forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            row.forEach { c -> CtlButton(c) }
            repeat(3 - row.size) { Spacer(Modifier.width(80.dp)) }
        }
    }
}

@Composable
fun CtlButton(c: Ctl) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(80.dp)) {
        Box(Modifier.size(64.dp).clip(CircleShape).background(if (c.on) W else Glass).clickable(onClick = c.action), contentAlignment = Alignment.Center) {
            Icon(c.icon, c.label, tint = if (c.on) BrandBlue else W, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(c.label, color = W70, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun InCallKeypad(call: Call, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var typed by remember { mutableStateOf("") }
    Text(typed.takeLast(18).ifEmpty { " " }, color = W, fontSize = 30.sp)
    Spacer(Modifier.height(8.dp))
    listOf("123", "456", "789", "*0#").forEach { row ->
        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            row.forEach { ch ->
                Box(Modifier.size(68.dp).clip(CircleShape).background(Glass).clickable {
                    typed += ch
                    call.playDtmfTone(ch)
                    if (Prefs.bool("dial_haptic", true)) Effects.vibrate(ctx, 15)
                    scope.launch { delay(160); call.stopDtmfTone() }
                }, contentAlignment = Alignment.Center) { Text(ch.toString(), color = W, fontSize = 28.sp) }
            }
        }
    }
    TextButton(onClick = onClose) { Text(t("Ficha kibodi", "Hide keypad"), color = W) }
}

@Composable
fun SimSelect(call: Call) {
    val ctx = LocalContext.current
    val accts = remember { Dialer.accounts(ctx) }
    Text(t("Piga kwa SIM ipi?", "Call with which SIM?"), color = W, fontSize = 18.sp)
    Spacer(Modifier.height(12.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
        accts.forEachIndexed { i, h ->
            Button(onClick = { call.phoneAccountSelected(h, false) }, colors = ButtonDefaults.buttonColors(containerColor = if (i == 0) CallGreen else Color(0xFF3E6FD9))) {
                Icon(Icons.Filled.SimCard, null); Spacer(Modifier.width(6.dp))
                Text("SIM ${i + 1} " + (Dialer.account(ctx, h)?.label ?: ""))
            }
        }
    }
}

@Composable
fun WaitingBanner(ring: Call, active: Call, act: InCallActivity) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val n = ring.number()
    val privW = remember(n) { PrivateBridge.isPrivate(ctx, n) }
    val name by produceState(if (privW) PrivateBridge.LABEL else n?.let { Fmt.number(it) } ?: t("Namba iliyofichwa", "Private number"), n) {
        if (privW) return@produceState
        withContext(Dispatchers.IO) { PosBridge.nameOf(ctx, n) }?.let { value = it }
    }
    Surface(color = W, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.padding(14.dp)) {
            Text(t("Simu nyingine inaingia", "Another call is coming in"), color = BrandBlue, fontSize = 13.sp)
            Text(name, color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val pad = PaddingValues(horizontal = 6.dp, vertical = 4.dp); val hgt = Modifier.heightIn(min = 50.dp)
                @Composable fun lab(s: String, c: Color) = Text(s, color = c, fontSize = 14.sp, lineHeight = 17.sp, maxLines = 2, textAlign = TextAlign.Center)
                OutlinedButton(onClick = { ring.reject(false, null) }, modifier = hgt.weight(1f), contentPadding = pad) { lab(t("Kataa", "Decline"), BrandRed) }
                Button(onClick = { act.answer(ring) }, modifier = hgt.weight(1.2f), contentPadding = pad, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0B7A35))) {
                    lab(t("Shikilia\nna pokea", "Hold and\nanswer"), Color.White)
                }
                Button(onClick = { active.disconnect(); scope.launch { delay(600); act.answer(ring) } }, modifier = hgt.weight(1.2f), contentPadding = pad,
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue)) { lab(t("Kata\nna pokea", "End and\nanswer"), Color.White) }
            }
        }
    }
}

@Composable
fun HeldStrip(held: Call) {
    val ctx = LocalContext.current
    val n = held.number()
    val privH = remember(n) { PrivateBridge.isPrivate(ctx, n) }
    val name by produceState(if (privH) PrivateBridge.LABEL else n?.let { Fmt.number(it) } ?: "", n) {
        if (!privH) withContext(Dispatchers.IO) { PosBridge.nameOf(ctx, n) }?.let { value = it }
    }
    Surface(color = Glass, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp).clickable { held.unhold() }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.PhonePaused, null, tint = Gold)
            Spacer(Modifier.width(10.dp))
            Text(t("Imesitishwa: ", "On hold: ") + name, color = W, modifier = Modifier.weight(1f))
            Text(t("Gusa kubadilisha", "Tap to swap"), color = W70, fontSize = 12.sp)
        }
    }
}

@Composable
fun QuickReplySheet(call: Call?, act: InCallActivity, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var custom by remember { mutableStateOf("") }
    val number = call?.number()
    fun send(text: String) {
        if (call != null) act.decline(call)
        Dialer.sendSms(ctx, number, text)
        onDismiss()
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text(t("Kataa na tuma ujumbe", "Decline with message"), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            Prefs.quick().forEach { q ->
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { send(q) }) {
                    Text(q, modifier = Modifier.padding(16.dp))
                }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(custom, { custom = it }, modifier = Modifier.fillMaxWidth(), placeholder = { Text(t("Andika ujumbe wako…", "Write your own…")) },
                trailingIcon = { IconButton(onClick = { if (custom.isNotBlank()) send(custom) }) { Icon(Icons.Filled.Send, null) } })
        }
    }
}

@Composable
fun EmojiSheet(call: Call, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Text("Audio Emoji", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(t("Upande wa pili utasikia mlio wa sauti.", "The other person will hear a short tone melody."),
                style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(12.dp))
            audioEmojis.chunked(4).forEach { row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    row.forEach { e ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(80.dp).clip(RoundedCornerShape(16.dp)).clickable {
                            scope.launch { playEmoji(call, e.tones) }
                        }.padding(8.dp)) {
                            Text(e.emoji, fontSize = 34.sp)
                            Text(t(e.sw, e.en), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

suspend fun playEmoji(call: Call, tones: String) {
    for (ch in tones) {
        if (ch == ' ') { delay(250); continue }
        call.playDtmfTone(ch)
        delay(120)
        call.stopDtmfTone()
        delay(60)
    }
}
