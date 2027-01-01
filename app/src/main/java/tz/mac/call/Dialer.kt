package tz.mac.call

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.telecom.PhoneAccount
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SmsManager
import android.telephony.TelephonyManager
import android.widget.Toast
import androidx.compose.runtime.mutableStateOf

object Dialer {
    fun tm(ctx: Context): TelecomManager = ctx.getSystemService(TelecomManager::class.java)

    fun isDefault(ctx: Context): Boolean = try {
        if (Build.VERSION.SDK_INT >= 29) ctx.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_DIALER)
        else tm(ctx).defaultDialerPackage == ctx.packageName
    } catch (_: Exception) { false }

    /** Ukurasa wa mfumo wa kuiweka Mac-Call iwe app ya simu. Android 9 kushuka haina RoleManager. */
    fun defaultIntent(ctx: Context): Intent = if (Build.VERSION.SDK_INT >= 29) ctx.getSystemService(RoleManager::class.java).createRequestRoleIntent(RoleManager.ROLE_DIALER)
        else Intent(TelecomManager.ACTION_CHANGE_DEFAULT_DIALER).putExtra(TelecomManager.EXTRA_CHANGE_DEFAULT_DIALER_PACKAGE_NAME, ctx.packageName)

    fun accounts(ctx: Context): List<PhoneAccountHandle> = try { tm(ctx).callCapablePhoneAccounts } catch (_: Exception) { emptyList() }

    fun account(ctx: Context, h: PhoneAccountHandle): PhoneAccount? = try { tm(ctx).getPhoneAccount(h) } catch (_: Exception) { null }

    /** "SIM 1", "SIM 2 · Vodacom" n.k. Inarudisha null kama kuna SIM moja tu. */
    fun simLabel(ctx: Context, h: PhoneAccountHandle?): String? {
        if (h == null) return null
        val list = accounts(ctx)
        if (list.size < 2) return null
        val i = list.indexOfFirst { it.id == h.id }
        val lbl = account(ctx, h)?.label?.toString()
        return if (i >= 0) "SIM ${i + 1}" + (lbl?.let { " · $it" } ?: "") else lbl
    }

    fun simLabelById(ctx: Context, id: String?): String? {
        if (id == null) return null
        val list = accounts(ctx)
        if (list.size < 2) return null
        val i = list.indexOfFirst { it.id == id }
        return if (i >= 0) "SIM ${i + 1}" else null
    }

    fun defaultHandle(ctx: Context): PhoneAccountHandle? {
        val id = Prefs.str("default_sim")
        if (id.isEmpty()) return null
        return accounts(ctx).firstOrNull { it.id == id }
    }

    fun needsPick(ctx: Context): Boolean = accounts(ctx).size > 1 && defaultHandle(ctx) == null

    fun place(ctx: Context, raw: String, handle: PhoneAccountHandle? = null): Boolean {
        var n = raw.trim()
        if (n.isEmpty()) return false
        val isCode = n.startsWith("*") || n.startsWith("#")
        if (!isCode) {
            n = assisted(ctx, n)
            if (Prefs.bool("hide_id")) n = "#31#$n"
        }
        val extras = Bundle()
        (handle ?: defaultHandle(ctx))?.let { extras.putParcelable(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it) }
        return try {
            tm(ctx).placeCall(Uri.fromParts(PhoneAccount.SCHEME_TEL, n, null), extras); true
        } catch (_: SecurityException) {
            Toast.makeText(ctx, t("Ruhusu Mac-Call kupiga simu (Ruhusa > Simu)", "Allow Mac-Call to make calls"), Toast.LENGTH_LONG).show(); false
        } catch (e: Exception) {
            Toast.makeText(ctx, e.message ?: "Error", Toast.LENGTH_SHORT).show(); false
        }
    }

    fun voicemail(ctx: Context) {
        val vm = Prefs.str("vm")
        if (vm.isNotBlank()) { place(ctx, vm); return }
        try {
            tm(ctx).placeCall(Uri.fromParts(PhoneAccount.SCHEME_VOICEMAIL, "", null), Bundle())
        } catch (_: Exception) {
            Toast.makeText(ctx, t("Weka namba ya voicemail kwenye Mipangilio > Voicemail", "Set a voicemail number in Settings"), Toast.LENGTH_LONG).show()
        }
    }

    /** Upigaji uliosaidiwa: ukiwa nje ya nchi, 07xx inabadilishwa kuwa +2557xx. */
    fun assisted(ctx: Context, n: String): String {
        if (!Prefs.bool("assisted", true)) return n
        val net = try { ctx.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.lowercase() } catch (_: Exception) { null }
        if (net.isNullOrEmpty() || net == Prefs.str("home_iso", "tz")) return n
        if (n.startsWith("0") && !n.startsWith("00")) return "+" + Prefs.str("home_cc", "255") + n.substring(1).filter { it.isDigit() }
        return n
    }

    fun networkCountry(ctx: Context): String = try {
        ctx.getSystemService(TelephonyManager::class.java)?.networkCountryIso?.uppercase() ?: ""
    } catch (_: Exception) { "" }

    fun openSms(ctx: Context, number: String, body: String? = null) {
        try {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (body != null) i.putExtra("sms_body", body)
            ctx.startActivity(i)
        } catch (_: Exception) { }
    }

    /** Tuma SMS moja kwa moja (majibu ya haraka). Ikishindikana, fungua app ya SMS. */
    fun sendSms(ctx: Context, number: String?, text: String) {
        if (number.isNullOrBlank() || text.isBlank()) return
        try {
            @Suppress("DEPRECATION")
            val sm: SmsManager = ctx.getSystemService(SmsManager::class.java) ?: SmsManager.getDefault()
            val parts = sm.divideMessage(text)
            if (parts.size > 1) sm.sendMultipartTextMessage(number, null, parts, null, null)
            else sm.sendTextMessage(number, null, text, null, null)
            Toast.makeText(ctx, t("Ujumbe umetumwa", "Message sent"), Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            openSms(ctx, number, text)
        }
    }

    fun share(ctx: Context, text: String) {
        try {
            ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) { }
    }
}

/** Inaonyesha kidirisha cha kuchagua SIM inapohitajika. */
object CallUi {
    val pick = mutableStateOf<String?>(null)
    fun call(ctx: Context, number: String) {
        if (number.isBlank()) return
        if (Dialer.needsPick(ctx)) pick.value = number else Dialer.place(ctx, number)
    }
}
