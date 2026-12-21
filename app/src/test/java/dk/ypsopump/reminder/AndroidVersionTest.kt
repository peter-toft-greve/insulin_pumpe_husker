package dk.ypsopump.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AndroidVersionTest {

    @Test
    fun iconIsRedOnlyWhenThePhoneIsNewerThanTheChosenVersion() {
        assertEquals(AndroidSupport.NOT_SET, androidSupport(16, null))
        assertEquals(AndroidSupport.SUPPORTED, androidSupport(15, 15))
        assertEquals(AndroidSupport.SUPPORTED, androidSupport(14, 15))
        assertEquals(AndroidSupport.TOO_NEW, androidSupport(16, 15))
    }

    @Test
    fun majorVersionComesFromReleaseOrApiLevel() {
        assertEquals(16, androidMajorVersion("16", 36))
        assertEquals(8, androidMajorVersion("8.1.0", 27))
        assertEquals(12, androidMajorVersion(" 12 ", 32))
        // Ikke et tal (fx en testversion): brug API-niveauet.
        assertEquals(17, androidMajorVersion("Baklava", 37))
        assertEquals(15, androidMajorVersion(null, 35))
        assertEquals(15, androidMajorVersion("", 35))
    }

    @Test
    fun apiLevelsMapToAndroidVersions() {
        assertEquals(8, androidVersionForSdk(26))
        assertEquals(8, androidVersionForSdk(27))
        assertEquals(9, androidVersionForSdk(28))
        assertEquals(10, androidVersionForSdk(29))
        assertEquals(11, androidVersionForSdk(30))
        assertEquals(12, androidVersionForSdk(31))
        assertEquals(12, androidVersionForSdk(32))
        assertEquals(13, androidVersionForSdk(33))
        assertEquals(14, androidVersionForSdk(34))
        assertEquals(15, androidVersionForSdk(35))
        assertEquals(16, androidVersionForSdk(36))
    }

    @Test
    fun plusAndMinusStartAtThePhonesVersion() {
        assertEquals(16, stepMaxAndroidVersion(null, 1, phone = 16))
        assertEquals(16, stepMaxAndroidVersion(null, -1, phone = 16))
        assertEquals(15, stepMaxAndroidVersion(16, -1, phone = 16))
        assertEquals(17, stepMaxAndroidVersion(16, 1, phone = 16))
        assertEquals(MIN_ANDROID_VERSION, stepMaxAndroidVersion(MIN_ANDROID_VERSION, -1, phone = 16))
        assertEquals(MAX_ANDROID_VERSION_CHOICE, stepMaxAndroidVersion(MAX_ANDROID_VERSION_CHOICE, 1, phone = 16))
    }

    @Test
    fun popupShowsBothVersions() {
        val tooNew = androidStatusText(16, 15)
        assertTrue(tooNew.startsWith("Telefonen har Android 16.\n"))
        assertTrue(tooNew.contains("understøtter: Android 15."))
        assertTrue(tooNew.contains("nyere Android-version"))
        val supported = androidStatusText(15, 15)
        assertTrue(supported.contains("Telefonen har Android 15."))
        assertTrue(supported.contains("understøtter: Android 15."))
        assertTrue(supported.contains("er understøttet"))
        assertTrue(androidStatusText(16, null).contains("ikke valgt"))
        assertEquals("Android 16, nyere end YpsoPump-appen understøtter", androidStatusDescription(16, 15))
    }

    @Test
    fun compatibilityAnswerIsCamApsFaq() {
        assertEquals("https://camdiab.com/dk/faq/20", CAMAPS_COMPATIBILITY_URL)
    }
}
