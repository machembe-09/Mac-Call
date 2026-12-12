package tz.mac.call

/**
 * Inatambua nchi, mtandao (kwa kianzio cha namba) na mkoa kwa simu za mezani.
 * KUMBUKA: namba za simu za mkononi hazina mahali (mkoa/wilaya/kijiji) ndani yake,
 * na mtu anaweza kuhamisha namba kwenda mtandao mwingine. Kwa hiyo mahali kamili
 * kunatoka kwenye anwani ya mtu (Contacts) au ulichohifadhi wewe kwenye Mac-Call.
 */
data class NumInfo(val country: String?, val operator: String?, val area: String?, val note: String?) {
    fun line(): String = listOfNotNull(note, operator, area, country).filter { it.isNotBlank() }.distinct().joinToString(" · ")
}

object NumberInfo {
    private val countries = mapOf(
        "255" to "Tanzania", "254" to "Kenya", "256" to "Uganda", "250" to "Rwanda", "257" to "Burundi",
        "243" to "DR Congo", "258" to "Msumbiji", "265" to "Malawi", "260" to "Zambia", "263" to "Zimbabwe",
        "27" to "Afrika Kusini", "251" to "Ethiopia", "252" to "Somalia", "253" to "Djibouti", "211" to "Sudan Kusini",
        "249" to "Sudan", "234" to "Nigeria", "233" to "Ghana", "20" to "Misri", "212" to "Moroko", "267" to "Botswana",
        "264" to "Namibia", "266" to "Lesotho", "268" to "Eswatini", "261" to "Madagaska", "269" to "Komoro",
        "230" to "Morisi", "248" to "Shelisheli", "244" to "Angola", "237" to "Kameruni", "225" to "Ivory Coast",
        "221" to "Senegali", "1" to "Marekani/Kanada", "44" to "Uingereza", "91" to "India", "92" to "Pakistani",
        "880" to "Bangladeshi", "86" to "China", "81" to "Japani", "82" to "Korea Kusini", "971" to "Falme za Kiarabu (UAE)",
        "966" to "Saudi Arabia", "968" to "Oman", "974" to "Qatar", "965" to "Kuwait", "973" to "Bahrain",
        "90" to "Uturuki", "49" to "Ujerumani", "33" to "Ufaransa", "39" to "Italia", "34" to "Hispania",
        "351" to "Ureno", "31" to "Uholanzi", "32" to "Ubelgiji", "41" to "Uswisi", "46" to "Uswidi", "47" to "Norwei",
        "45" to "Denmaki", "7" to "Urusi", "61" to "Australia", "55" to "Brazili", "52" to "Meksiko", "65" to "Singapore",
        "60" to "Malaysia", "62" to "Indonesia", "66" to "Thailand", "84" to "Vietnam", "63" to "Ufilipino"
    )
    private val tzMobile = mapOf(
        "61" to "Halotel", "62" to "Halotel", "65" to "Yas (Tigo)", "67" to "Yas (Tigo)", "71" to "Yas (Tigo)",
        "77" to "Yas (Zantel)", "66" to "Smile", "68" to "Airtel", "69" to "Airtel", "78" to "Airtel",
        "73" to "TTCL", "74" to "Vodacom", "75" to "Vodacom", "76" to "Vodacom", "79" to "Vodacom"
    )
    // Simu za mezani (takriban, kwa kanda)
    private val tzLand = mapOf(
        "22" to "Dar es Salaam", "23" to "Morogoro / Pwani / Lindi / Mtwara", "24" to "Zanzibar",
        "25" to "Mbeya / Songwe / Rukwa / Ruvuma / Njombe", "26" to "Dodoma / Singida / Tabora / Iringa",
        "27" to "Arusha / Kilimanjaro / Tanga / Manyara", "28" to "Mwanza / Kagera / Mara / Shinyanga / Kigoma / Geita / Simiyu"
    )
    private val emergency = mapOf("112" to "Dharura", "114" to "Zimamoto", "115" to "Gari la wagonjwa", "111" to "Polisi")

    fun lookup(raw: String?): NumInfo {
        if (raw.isNullOrBlank()) return NumInfo(null, null, null, t("Namba iliyofichwa", "Private number"))
        val trimmed = raw.trim()
        if (trimmed.startsWith("*") || (trimmed.startsWith("#") && trimmed.endsWith("#")))
            return NumInfo(null, null, null, t("Msimbo wa USSD / huduma", "USSD / service code"))
        val d = trimmed.filter { it.isDigit() }
        val intl = trimmed.startsWith("+") || d.startsWith("00")
        if (!intl) {
            emergency[d]?.let { return NumInfo(null, null, null, t(it, "Emergency")) }
            if (d.length <= 6) return NumInfo(null, null, null, if (d.length >= 3) t("Namba fupi ya huduma", "Short service number") else null)
            val nsn = when {
                d.length == 10 && d.startsWith("0") -> d.substring(1)
                d.length == 9 -> d
                else -> return NumInfo(null, null, null, null)
            }
            return tz(nsn)
        }
        val x = if (d.startsWith("00")) d.substring(2) else d
        for (len in 3 downTo 1) {
            if (x.length > len) {
                val cc = x.substring(0, len)
                val name = countries[cc]
                if (name != null) return if (cc == "255") tz(x.substring(3)) else NumInfo(name, null, null, "+$cc")
            }
        }
        return NumInfo(t("Nje ya nchi", "International"), null, null, null)
    }

    private fun tz(nsn: String): NumInfo {
        val p = nsn.take(2)
        tzMobile[p]?.let { return NumInfo("Tanzania", it, null, null) }
        tzLand[p]?.let { return NumInfo("Tanzania", t("Simu ya mezani", "Landline"), it, null) }
        if (nsn.startsWith("8")) return NumInfo("Tanzania", t("Namba ya bure/huduma", "Toll-free / service"), null, null)
        return NumInfo("Tanzania", null, null, null)
    }
}
