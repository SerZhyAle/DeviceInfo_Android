package com.sza.deviceinfo.buildlogic

import com.sza.build.conventions.AndroidConventionsExtension
import com.sza.build.conventions.AndroidConventionsPlugin
import com.sza.build.conventions.CodeRule
import com.sza.build.conventions.KeystoreProperties
import com.sza.build.conventions.PackageFamilyRule
import com.sza.build.conventions.PinPropertyNames
import com.sza.build.conventions.ReleaseSigning
import com.sza.build.conventions.ResolvedVersion
import com.sza.build.conventions.SigningLookupSpec
import com.sza.build.conventions.VersionStamp
import org.gradle.api.Project
import org.gradle.kotlin.dsl.getByType

/**
 * DeviceInfo package families, sentinel keys, 3-property pin contract, and vault-only signing lookup
 * wired onto `com.sza.build:android-conventions` (PACKAGE-VERSIONING 0.14, GOOGLE-PLAY 0.15).
 */
object DeviceInfoConventions {
    const val PIN_NAME = "deviceinfo.pin.versionName"
    const val PIN_CODE_PHONE = "deviceinfo.pin.versionCode.phone"
    const val PIN_CODE_WEAR = "deviceinfo.pin.versionCode.wear"

    const val SENTINEL_NAME = "deviceinfo.sentinel.versionName"
    const val SENTINEL_CODE_PHONE = "deviceinfo.sentinel.versionCode.phone"
    const val SENTINEL_CODE_WEAR = "deviceinfo.sentinel.versionCode.wear"

    const val BUILD_INSTANT = "deviceinfo.buildInstant"

    const val SIGNING_DIRECTORY_PROPERTY = "deviceinfo.signing.dir"
    const val SIGNING_DIRECTORY_ENV = "DEVICEINFO_SIGNING_DIR"

    val PHONE_FAMILY = PackageFamilyRule(name = "phone", rule = CodeRule.TEN_MIN)
    val WEAR_FAMILY = PackageFamilyRule(name = "wear", rule = CodeRule.FIFTEEN_MIN)

    val PHONE_PIN_PROPERTIES = PinPropertyNames(versionName = PIN_NAME, versionCode = PIN_CODE_PHONE)
    val WEAR_PIN_PROPERTIES = PinPropertyNames(versionName = PIN_NAME, versionCode = PIN_CODE_WEAR)

    val SIGNING_LOOKUP = SigningLookupSpec(
        directoryProperty = SIGNING_DIRECTORY_PROPERTY,
        directoryEnvVar = SIGNING_DIRECTORY_ENV,
        rootFileName = ReleaseSigning.DEFAULT_FILE_NAME,
        uploadPrefix = "",
        allowRootFallback = false,
    )

    data class Resolved(
        val version: ResolvedVersion,
        val releaseSigning: KeystoreProperties?,
    )

    private val RELEASE_TASK = Regex("release", RegexOption.IGNORE_CASE)

    /** True for a task name that builds a release variant (`assembleRelease`, `:phone:bundleRelease`, ..). */
    fun isReleaseTask(taskName: String): Boolean = RELEASE_TASK.containsMatchIn(taskName)

    fun pinPropertiesFor(family: PackageFamilyRule): PinPropertyNames =
        if (family.name == PHONE_FAMILY.name) PHONE_PIN_PROPERTIES else WEAR_PIN_PROPERTIES

    /**
     * Validates the checked-in sentinel properties for [family] using `com.sza.build.conventions.VersionStamp`
     * and returns the verified `yyMMddHHmm` instant.
     */
    fun verifiedSentinelInstant(family: PackageFamilyRule, property: (String) -> String?): String {
        val name = requireNotNull(property(SENTINEL_NAME)) { "gradle.properties has no $SENTINEL_NAME." }
        val codeKey = if (family.name == PHONE_FAMILY.name) SENTINEL_CODE_PHONE else SENTINEL_CODE_WEAR
        val code = requireNotNull(property(codeKey)) { "gradle.properties has no $codeKey." }
        val instant = VersionStamp.instantOfName(name)
        val expected = VersionStamp.versionCode(family, instant)
        require(code == expected.toString()) {
            "The ${family.name} sentinel does not describe one instant of its partition: versionName " +
                "$name implies versionCode $expected, got '$code'."
        }
        return instant
    }

    /**
     * Resolves version stamping using `com.sza.build.conventions.VersionStamp.resolve`:
     *  1. explicit 3-property pin (`deviceinfo.pin.versionName`, `.phone`, `.wear` together or none);
     *  2. clock reading when any task name matches [isReleaseTask];
     *  3. checked-in sentinel instant from `gradle.properties`.
     */
    fun selectVersion(
        family: PackageFamilyRule,
        taskNames: List<String>,
        property: (String) -> String?,
        clockInstant: () -> String,
    ): ResolvedVersion {
        val pinnedName = property(PIN_NAME)
        val pinnedPhoneCode = property(PIN_CODE_PHONE)
        val pinnedWearCode = property(PIN_CODE_WEAR)
        val anyPinned = pinnedName != null || pinnedPhoneCode != null || pinnedWearCode != null
        if (anyPinned) {
            require(pinnedName != null && pinnedPhoneCode != null && pinnedWearCode != null) {
                "$PIN_NAME, $PIN_CODE_PHONE and $PIN_CODE_WEAR are pinned together or not at all."
            }
            val pinnedInstant = VersionStamp.instantOfName(pinnedName)
            val phoneResolved = VersionStamp.resolve(
                family = PHONE_FAMILY,
                pinnedName = pinnedName,
                pinnedCode = pinnedPhoneCode,
                stampInstant = null,
                sentinelInstant = pinnedInstant,
                pinProperties = PHONE_PIN_PROPERTIES,
                built = true,
            )
            val wearResolved = VersionStamp.resolve(
                family = WEAR_FAMILY,
                pinnedName = pinnedName,
                pinnedCode = pinnedWearCode,
                stampInstant = null,
                sentinelInstant = pinnedInstant,
                pinProperties = WEAR_PIN_PROPERTIES,
                built = true,
            )
            return if (family.name == PHONE_FAMILY.name) phoneResolved else wearResolved
        }

        val sentinelInstant = verifiedSentinelInstant(family, property)
        val stampInstant = if (taskNames.any(::isReleaseTask)) clockInstant() else null
        return VersionStamp.resolve(
            family = family,
            pinnedName = null,
            pinnedCode = null,
            stampInstant = stampInstant,
            sentinelInstant = sentinelInstant,
            pinProperties = pinPropertiesFor(family),
            built = true,
        )
    }

    /**
     * Applies `com.sza.build.android-conventions`, registers DeviceInfo's package families, sentinel,
     * pin properties, and vault-only signing lookup, resolves the module version and optional release
     * signing key, and leaves the plugin's `gradle.taskGraph.whenReady` unsigned-release refusal active.
     */
    fun configure(project: Project, family: PackageFamilyRule): Resolved {
        project.pluginManager.apply(AndroidConventionsPlugin.PLUGIN_ID)
        val extension = project.extensions.getByType<AndroidConventionsExtension>()
        val propertyLookup: (String) -> String? = { key -> project.providers.gradleProperty(key).orNull }
        val sentinelInstant = verifiedSentinelInstant(family, propertyLookup)
        val pinProps = pinPropertiesFor(family)

        extension.family(PHONE_FAMILY.name, PHONE_FAMILY.rule)
        extension.family(WEAR_FAMILY.name, WEAR_FAMILY.rule)
        extension.pinVersionNameProperty = pinProps.versionName
        extension.pinVersionCodeProperty = pinProps.versionCode
        extension.sentinelInstant = sentinelInstant
        extension.clockExtraKey = BUILD_INSTANT
        extension.signingLookup = SIGNING_LOOKUP
        extension.refuseUnsignedRelease = true
        extension.requirePinnedVersion = false

        val version = selectVersion(
            family = family,
            taskNames = project.gradle.startParameter.taskNames,
            property = propertyLookup,
            clockInstant = { extension.sharedClockReading(project) },
        )
        val releaseRequested = project.gradle.startParameter.taskNames.any(::isReleaseTask)
        val releaseSigning: KeystoreProperties? = if (releaseRequested) {
            extension.resolveReleaseSigning(project)?.appSigning
        } else {
            null
        }
        extension.signingResolvedOverride = { releaseSigning != null }

        project.logger.lifecycle(
            "[deviceinfo] ${project.path} ${version.name} (${version.code}) from ${version.source.name.lowercase()}",
        )
        return Resolved(version = version, releaseSigning = releaseSigning)
    }
}
