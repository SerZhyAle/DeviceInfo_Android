package com.sza.deviceinfo.buildlogic

import com.sza.build.conventions.ResolvedVersion
import com.sza.build.conventions.VersionSource
import com.sza.build.conventions.VersionStamp
import com.sza.deviceinfo.buildlogic.DeviceInfoConventions.PHONE_FAMILY
import com.sza.deviceinfo.buildlogic.DeviceInfoConventions.WEAR_FAMILY
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * PACKAGE-VERSIONING section 4, rung 2: the contract's own example instant rendered by rules 1 to 3 via
 * `com.sza.build:android-conventions` and compared with the expected strings, plus the partition, ordering,
 * 3-property pin and sentinel obligations of DeviceInfo.
 * The same vectors are checked by scripts/release/check-version-parity.ps1 (the second toolchain, rule 8).
 */
class VersionStampTest {

    private val clockFormat = DateTimeFormatter.ofPattern("yyMMddHHmm")

    private fun instantOf(year: Int, month: Int, day: Int, hour: Int, minute: Int) =
        LocalDateTime.of(year, month, day, hour, minute).format(clockFormat)

    @Test
    fun theContractExampleRendersTheRegisteredStrings() {
        // 2026-09-26 23:22, the example of PACKAGE-VERSIONING rule 2 and the registered codes of rule 3.
        assertEquals("2.60.9262.322", VersionStamp.versionName("2609262322"))
        assertEquals(260926232, VersionStamp.versionCode(PHONE_FAMILY, "2609262322"))
        assertEquals(260926237, VersionStamp.versionCode(WEAR_FAMILY, "2609262322"))
    }

    @Test
    fun theNameIsOneInstantInBothFamilies() {
        for (minute in 0..59) {
            val instant = instantOf(2026, 11, 13, 8, minute)
            assertEquals(
                VersionStamp.resolve(PHONE_FAMILY, null, null, instant, "2611100000").name,
                VersionStamp.resolve(WEAR_FAMILY, null, null, instant, "2611100000").name,
            )
        }
    }

    @Test
    fun thePhoneBandIsZeroToFiveInTenMinuteSlots() {
        val expected = mapOf(0 to 0, 9 to 0, 10 to 1, 19 to 1, 20 to 2, 29 to 2, 30 to 3, 39 to 3, 40 to 4, 49 to 4, 50 to 5, 59 to 5)
        for ((minute, band) in expected) {
            assertEquals("minute $minute", 261113080 + band, VersionStamp.versionCode(PHONE_FAMILY, instantOf(2026, 11, 13, 8, minute)))
        }
    }

    @Test
    fun theWatchBandIsSixToNineInFifteenMinuteSlots() {
        val expected = mapOf(0 to 6, 14 to 6, 15 to 7, 29 to 7, 30 to 8, 44 to 8, 45 to 9, 59 to 9)
        for ((minute, band) in expected) {
            assertEquals("minute $minute", 261113080 + band, VersionStamp.versionCode(WEAR_FAMILY, instantOf(2026, 11, 13, 8, minute)))
        }
    }

    @Test
    fun theTwoFamiliesNeverRepeatACodeUnderOneId() {
        for (minute in 0..59) {
            val instant = instantOf(2026, 11, 13, 8, minute)
            val phone = VersionStamp.versionCode(PHONE_FAMILY, instant)
            val wear = VersionStamp.versionCode(WEAR_FAMILY, instant)
            assertNotEquals("minute $minute", phone, wear)
            assertTrue("phone band, minute $minute", phone % 10 in 0..5)
            assertTrue("watch band, minute $minute", wear % 10 in 6..9)
        }
    }

    @Test
    fun aLaterSlotAlwaysOrdersAboveAnEarlierOneAcrossEveryBoundary() {
        val pairs = listOf(
            "2611130809" to "2611130810",
            "2611130859" to "2611130900",
            "2611132359" to "2611140000",
            "2611302359" to "2612010000",
            "2612312359" to "2701010000",
            "2802282359" to "2802290000",
            "2802292359" to "2803010000",
        )
        for (family in listOf(PHONE_FAMILY, WEAR_FAMILY)) {
            for ((earlier, later) in pairs) {
                val before = VersionStamp.versionCode(family, earlier)
                val after = VersionStamp.versionCode(family, later)
                assertTrue("${family.name} $earlier -> $later", after >= before)
            }
        }
        assertTrue(VersionStamp.versionCode(PHONE_FAMILY, "2611130810") > VersionStamp.versionCode(PHONE_FAMILY, "2611130809"))
        assertTrue(VersionStamp.versionCode(WEAR_FAMILY, "2611130815") > VersionStamp.versionCode(WEAR_FAMILY, "2611130814"))
        assertTrue(VersionStamp.versionCode(PHONE_FAMILY, "2612312359") < VersionStamp.versionCode(PHONE_FAMILY, "2701010000"))
    }

    @Test
    fun anInstantThatIsNotARealDateAndTimeIsRefused() {
        val refused = listOf(
            "260926232",    // nine digits
            "26092623222",  // eleven digits
            "26a9262322",   // not a digit
            "2613010000",   // month 13
            "2600010000",   // month 0
            "2611310000",   // 31 November
            "2602290000",   // 2026 is not a leap year
            "2611132400",   // hour 24
            "2611130860",   // minute 60
        )
        for (instant in refused) {
            assertThrows(instant, IllegalArgumentException::class.java) { VersionStamp.versionName(instant) }
        }
        assertEquals("2.80.2290.000", VersionStamp.versionName("2802290000")) // 2028 is a leap year
    }

    @Test
    fun aPinPairThatDescribesOneInstantOfEachFamilyIsAccepted() {
        val props = sentinelProperties().apply {
            setProperty(DeviceInfoConventions.PIN_NAME, "2.60.9262.322")
            setProperty(DeviceInfoConventions.PIN_CODE_PHONE, "260926232")
            setProperty(DeviceInfoConventions.PIN_CODE_WEAR, "260926237")
        }
        assertEquals(
            ResolvedVersion("2.60.9262.322", 260926232, VersionSource.PINNED),
            DeviceInfoConventions.selectVersion(PHONE_FAMILY, listOf(":phone:assembleDebug"), props.lookup()) { "2611130822" },
        )
        assertEquals(
            ResolvedVersion("2.60.9262.322", 260926237, VersionSource.PINNED),
            DeviceInfoConventions.selectVersion(WEAR_FAMILY, listOf(":wear:bundleRelease"), props.lookup()) { "2611130822" },
        )
    }

    @Test
    fun aOneSidedOrMismatchedPinIsRefused() {
        fun propsOf(name: String?, phone: String?, wear: String?): Properties = Properties().apply {
            if (name != null) setProperty(DeviceInfoConventions.PIN_NAME, name)
            if (phone != null) setProperty(DeviceInfoConventions.PIN_CODE_PHONE, phone)
            if (wear != null) setProperty(DeviceInfoConventions.PIN_CODE_WEAR, wear)
        }
        listOf(
            propsOf("2.60.9262.322", null, null),
            propsOf(null, "260926232", "260926237"),
            propsOf("2.60.9262.322", "260926232", null),
            propsOf("2.60.9262.322", null, "260926237"),
            propsOf("2.60.9262.322", "260926233", "260926237"),
            propsOf("2.60.9262.322", "260926237", "260926232"),
            propsOf("2.60.9262", "260926232", "260926237"),
            propsOf("2.61.3010.000", "261301000", "261301006"),
        ).forEach { props ->
            assertThrows(IllegalArgumentException::class.java) {
                DeviceInfoConventions.selectVersion(PHONE_FAMILY, listOf(":phone:bundleRelease"), props.lookup()) { "2611130822" }
            }
        }
    }

    @Test
    fun aDebugInvocationCarriesTheSentinelAndAReleaseInvocationStampsItself() {
        val props = sentinelProperties()
        val instant = "2611130822"

        val debugPhone = DeviceInfoConventions.selectVersion(PHONE_FAMILY, listOf(":phone:assembleDebug"), props.lookup()) { instant }
        assertEquals(ResolvedVersion("2.61.1100.000", 261110000, VersionSource.SENTINEL), debugPhone)
        val debugWear = DeviceInfoConventions.selectVersion(WEAR_FAMILY, listOf(":wear:assembleDebug"), props.lookup()) { instant }
        assertEquals(ResolvedVersion("2.61.1100.000", 261110006, VersionSource.SENTINEL), debugWear)

        val releasePhone = DeviceInfoConventions.selectVersion(PHONE_FAMILY, listOf(":phone:bundleRelease"), props.lookup()) { instant }
        assertEquals(ResolvedVersion("2.61.1130.822", 261113082, VersionSource.STAMPED), releasePhone)
        val releaseWear = DeviceInfoConventions.selectVersion(WEAR_FAMILY, listOf("assembleRelease"), props.lookup()) { instant }
        assertEquals(ResolvedVersion("2.61.1130.822", 261113087, VersionSource.STAMPED), releaseWear)
    }

    @Test
    fun theCheckedInSentinelsAreTheFormulaAppliedToTheirInstant() {
        val props = Properties()
        File("../gradle.properties").reader(Charsets.UTF_8).use { props.load(it) }
        val phoneInstant = DeviceInfoConventions.verifiedSentinelInstant(PHONE_FAMILY, props.lookup())
        val wearInstant = DeviceInfoConventions.verifiedSentinelInstant(WEAR_FAMILY, props.lookup())
        assertEquals("2611100000", phoneInstant)
        assertEquals(phoneInstant, wearInstant)
    }

    @Test
    fun releaseTasksAreRecognisedByTheirNames() {
        assertTrue(DeviceInfoConventions.isReleaseTask(":phone:bundleRelease"))
        assertTrue(DeviceInfoConventions.isReleaseTask("assembleRelease"))
        assertTrue(DeviceInfoConventions.isReleaseTask(":wear:packageReleaseBundle"))
        assertTrue(!DeviceInfoConventions.isReleaseTask(":phone:assembleDebug"))
        assertTrue(!DeviceInfoConventions.isReleaseTask(":phone:testDebugUnitTest"))
    }

    private fun Properties.lookup(): (String) -> String? = { key -> getProperty(key) }

    private fun sentinelProperties(): Properties = Properties().apply {
        setProperty(DeviceInfoConventions.SENTINEL_NAME, "2.61.1100.000")
        setProperty(DeviceInfoConventions.SENTINEL_CODE_PHONE, "261110000")
        setProperty(DeviceInfoConventions.SENTINEL_CODE_WEAR, "261110006")
    }
}
