package dk.ypsopump.reminder

/**
 * Tjek af telefonens Android-version mod den højeste version, som YpsoPump-appen understøtter.
 * Den højeste version vælger man selv under ☰ → Android-version og retter, når YpsoPump-appen får
 * understøttelse af en nyere version. Det gælder YpsoPump-appen, ikke denne app.
 */

/** Laveste Android-version, der kan vælges: den laveste, denne app kører på (minSdk 26 = Android 8). */
const val MIN_ANDROID_VERSION = 8

/** CamAPS FX' svar på »Hvilke operativsystemer er kompatible med CamAPS FX?«. */
const val CAMAPS_COMPATIBILITY_URL = "https://camdiab.com/dk/faq/20"

/** Højeste Android-version, der kan vælges i Indstillinger. */
const val MAX_ANDROID_VERSION_CHOICE = 30

enum class AndroidSupport {
    /** Den højeste understøttede version er ikke valgt i Indstillinger: gråt ikon. */
    NOT_SET,

    /** Telefonens version er den valgte eller ældre: grønt ikon. */
    SUPPORTED,

    /** Telefonens version er nyere end den valgte: rødt ikon. */
    TOO_NEW
}

fun androidSupport(current: Int, maxSupported: Int?): AndroidSupport = when {
    maxSupported == null -> AndroidSupport.NOT_SET
    current > maxSupported -> AndroidSupport.TOO_NEW
    else -> AndroidSupport.SUPPORTED
}

/**
 * Hovedversionen af Android, fx 16, ud fra Build.VERSION.RELEASE ("16", "8.1.0") og, hvis den
 * ikke er et tal (fx på en testversion), ud fra API-niveauet Build.VERSION.SDK_INT.
 */
fun androidMajorVersion(release: String?, sdkInt: Int): Int =
    release?.trim()?.takeWhile { it in '0'..'9' }?.toIntOrNull()?.takeIf { it >= MIN_ANDROID_VERSION }
        ?: androidVersionForSdk(sdkInt)

/** Android-versionen for et API-niveau: 26–27 = 8, 28 = 9, …, 31–32 = 12, 33 = 13, 36 = 16. */
fun androidVersionForSdk(sdkInt: Int): Int = when {
    sdkInt <= 27 -> 8
    sdkInt <= 30 -> sdkInt - 19
    sdkInt <= 32 -> 12
    else -> sdkInt - 20
}

/**
 * −/+ ved »Højeste version« i Indstillinger. Er der ikke valgt en version endnu, vælger det
 * første tryk telefonens egen version [phone]; derefter flyttes én version pr. tryk.
 */
fun stepMaxAndroidVersion(maxSupported: Int?, delta: Int, phone: Int): Int =
    if (maxSupported == null) {
        phone.coerceIn(MIN_ANDROID_VERSION, MAX_ANDROID_VERSION_CHOICE)
    } else {
        (maxSupported + delta).coerceIn(MIN_ANDROID_VERSION, MAX_ANDROID_VERSION_CHOICE)
    }

/** Teksten i popup'en, når man trykker på Android-ikonet. */
fun androidStatusText(current: Int, maxSupported: Int?): String {
    val phone = "Telefonen har Android $current."
    return when (androidSupport(current, maxSupported)) {
        AndroidSupport.NOT_SET ->
            "$phone\nHøjeste Android-version, som YpsoPump-appen understøtter: ikke valgt.\n\n" +
                "Vælg den med »Ret version« eller under ☰ → Android-version, så bliver ikonet grønt eller rødt."
        AndroidSupport.SUPPORTED ->
            "$phone\nHøjeste Android-version, som YpsoPump-appen understøtter: Android $maxSupported.\n\n" +
                "Telefonens Android-version er understøttet."
        AndroidSupport.TOO_NEW ->
            "$phone\nHøjeste Android-version, som YpsoPump-appen understøtter: Android $maxSupported.\n\n" +
                "Telefonen har en nyere Android-version, end YpsoPump-appen understøtter. Ret den " +
                "højeste version med »Ret version«, når YpsoPump-appen understøtter Android $current."
    }
}

/** Ikonets beskrivelse til skærmlæsere. */
fun androidStatusDescription(current: Int, maxSupported: Int?): String = when (androidSupport(current, maxSupported)) {
    AndroidSupport.NOT_SET -> "Android $current. Højeste understøttede version er ikke valgt"
    AndroidSupport.SUPPORTED -> "Android $current, understøttet af YpsoPump-appen"
    AndroidSupport.TOO_NEW -> "Android $current, nyere end YpsoPump-appen understøtter"
}
