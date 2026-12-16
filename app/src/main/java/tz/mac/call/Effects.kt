package tz.mac.call

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.telecom.Call
import java.util.Locale

/** Flash ya kamera, kutangaza jina la anayepiga, mitetemo na milio ya vitufe. */
object Effects {
    private val h = Handler(Looper.getMainLooper())
    private var flashing = false
    private var torchOn = false
    private var cam: CameraManager? = null
    private var camId: String? = null
    private var tts: TextToSpeech? = null
    private var tone: ToneGenerator? = null

    private val flashLoop = object : Runnable {
        override fun run() {
            if (!flashing) return
            torchOn = !torchOn
            try { camId?.let { cam?.setTorchMode(it, torchOn) } } catch (_: Exception) { }
            h.postDelayed(this, 350)
        }
    }

    fun startAlert(ctx: Context, call: Call) {
        if (Prefs.bool("flash")) startFlash(ctx)
        val mode = Prefs.int("announce", 0)
        if (mode == 1 || (mode == 2 && headset(ctx))) announce(ctx, call.number())
    }

    fun stopAlert() {
        flashing = false
        h.removeCallbacks(flashLoop)
        if (torchOn) try { camId?.let { cam?.setTorchMode(it, false) } } catch (_: Exception) { }
        torchOn = false
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
    }

    private fun startFlash(ctx: Context) {
        val cm = ctx.getSystemService(CameraManager::class.java) ?: return
        val id = try {
            cm.cameraIdList.firstOrNull { cm.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
        } catch (_: Exception) { null } ?: return
        cam = cm; camId = id; flashing = true
        h.post(flashLoop)
    }

    private fun headset(ctx: Context): Boolean = try {
        val am = ctx.getSystemService(AudioManager::class.java)
        am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET
        }
    } catch (_: Exception) { false }

    private fun announce(ctx: Context, number: String?) {
        val name = Repo.lookup(ctx, number)?.name
            ?: number?.filter { it.isDigit() }?.toCharArray()?.joinToString(" ")
            ?: t("namba iliyofichwa", "a private number")
        val text = t("Simu kutoka kwa $name", "Call from $name")
        tts = TextToSpeech(ctx.applicationContext) { status ->
            val e = tts
            if (status == TextToSpeech.SUCCESS && e != null) {
                val loc = if (Prefs.lang.value == "en") Locale.ENGLISH else Locale("sw", "TZ")
                val r = e.setLanguage(loc)
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) e.setLanguage(Locale.getDefault())
                e.speak(text, TextToSpeech.QUEUE_FLUSH, null, "a1")
                e.playSilentUtterance(2500, TextToSpeech.QUEUE_ADD, "s1")
                e.speak(text, TextToSpeech.QUEUE_ADD, null, "a2")
            }
        }
    }

    private fun vibrator(ctx: Context): Vibrator = if (Build.VERSION.SDK_INT >= 31)
        ctx.getSystemService(VibratorManager::class.java).defaultVibrator
    else @Suppress("DEPRECATION") ctx.getSystemService(Vibrator::class.java)

    fun vibrate(ctx: Context, ms: Long) {
        try { vibrator(ctx).vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Exception) { }
    }

    /** Mtetemo wa mfululizo — mfano mitetemo miwili kuonyesha simu imepokelewa. */
    fun vibratePattern(ctx: Context, pattern: LongArray) {
        try { vibrator(ctx).vibrate(VibrationEffect.createWaveform(pattern, -1)) } catch (_: Exception) { }
    }

    /**
     * Mtetemo wa "simu imepokelewa" — mitetemo miwili yenye nguvu kamili.
     * Hujaribu njia kadhaa ili ufanye kazi kwenye simu nyingi, hata wakati wa simu.
     */
    fun vibrateConnected(ctx: Context) {
        try {
            val v = vibrator(ctx)
            if (!v.hasVibrator()) return
            // Nguvu kamili: washa-zima-washa
            val timings = longArrayOf(0, 120, 120, 120)
            val amplitudes = intArrayOf(0, 255, 0, 255)
            val attrs = android.media.AudioAttributes.Builder()
                .setUsage(android.media.AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                .setContentType(android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
            val effect = try { VibrationEffect.createWaveform(timings, amplitudes, -1) }
            catch (_: Exception) { VibrationEffect.createWaveform(timings, -1) }
            @Suppress("DEPRECATION")
            v.vibrate(effect, attrs)
        } catch (_: Exception) {
            try { vibrator(ctx).vibrate(VibrationEffect.createOneShot(200, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Exception) { }
        }
    }

    fun toneFor(c: Char): Int = when (c) {
        '0' -> ToneGenerator.TONE_DTMF_0; '1' -> ToneGenerator.TONE_DTMF_1; '2' -> ToneGenerator.TONE_DTMF_2
        '3' -> ToneGenerator.TONE_DTMF_3; '4' -> ToneGenerator.TONE_DTMF_4; '5' -> ToneGenerator.TONE_DTMF_5
        '6' -> ToneGenerator.TONE_DTMF_6; '7' -> ToneGenerator.TONE_DTMF_7; '8' -> ToneGenerator.TONE_DTMF_8
        '9' -> ToneGenerator.TONE_DTMF_9; '*' -> ToneGenerator.TONE_DTMF_S; else -> ToneGenerator.TONE_DTMF_P
    }

    /** Mlio wa kitufe kwenye kibodi ya kupiga. */
    fun key(ctx: Context, c: Char, force: Boolean = false) {
        if (force || Prefs.bool("dial_tones", true)) {
            try {
                if (tone == null) tone = ToneGenerator(AudioManager.STREAM_DTMF, 80)
                tone?.startTone(toneFor(c), 120)
            } catch (_: Exception) { }
        }
        if (!force && Prefs.bool("dial_haptic", true)) vibrate(ctx, 15)
    }
}
