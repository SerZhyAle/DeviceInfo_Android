package com.sza.deviceinfo.buildlogic

import com.sza.build.conventions.ReleaseSigning
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Upload key lookup and release guard tests against `com.sza.build:android-conventions`. */
class ReleaseSigningTest {

    @get:Rule
    val folder = TemporaryFolder()

    private fun keystoreProperties(directory: File, text: String): File =
        File(directory, ReleaseSigning.DEFAULT_FILE_NAME).apply { writeText(text, Charsets.UTF_8) }

    @Test
    fun thePropertyWinsOverTheEnvironmentAndBlankCountsAsUnset() {
        val propDir = folder.newFolder("propDir")
        val envDir = folder.newFolder("envDir")
        val propFile = keystoreProperties(propDir, "storeFile=u.jks\n")
        val envFile = keystoreProperties(envDir, "storeFile=e.jks\n")

        assertNull(
            ReleaseSigning.locate(
                rootDir = folder.root,
                spec = DeviceInfoConventions.SIGNING_LOOKUP,
                propertyProvider = { null },
                envProvider = { null },
            ),
        )
        assertNull(
            ReleaseSigning.locate(
                rootDir = folder.root,
                spec = DeviceInfoConventions.SIGNING_LOOKUP,
                propertyProvider = { "  " },
                envProvider = { "" },
            ),
        )
        assertEquals(
            propFile,
            ReleaseSigning.locate(
                rootDir = folder.root,
                spec = DeviceInfoConventions.SIGNING_LOOKUP,
                propertyProvider = { propDir.path },
                envProvider = { envDir.path },
            ),
        )
        assertEquals(
            envFile,
            ReleaseSigning.locate(
                rootDir = folder.root,
                spec = DeviceInfoConventions.SIGNING_LOOKUP,
                propertyProvider = { "" },
                envProvider = { envDir.path },
            ),
        )
    }

    @Test
    fun rootFallbackIsDisabledForDeviceInfo() {
        keystoreProperties(folder.root, "storeFile=upload.jks\n")
        assertNull(
            ReleaseSigning.locate(
                rootDir = folder.root,
                spec = DeviceInfoConventions.SIGNING_LOOKUP,
                propertyProvider = { null },
                envProvider = { null },
            ),
        )
    }

    @Test
    fun aHalfConfiguredFileIsAnErrorThatNamesTheMissingKeys() {
        val file = keystoreProperties(folder.root, "storeFile=upload.jks\nkeyAlias=upload\n")
        val error = assertThrows(IllegalArgumentException::class.java) {
            ReleaseSigning.load(file, DeviceInfoConventions.SIGNING_LOOKUP.uploadPrefix)
        }
        assertTrue(error.message, error.message!!.contains("storePassword"))
        assertTrue(error.message, error.message!!.contains("keyPassword"))
    }

    @Test
    fun aKeyStoreThatDoesNotExistIsAnError() {
        val file = keystoreProperties(
            folder.root,
            "storeFile=missing.jks\nstorePassword=x\nkeyAlias=upload\nkeyPassword=y\n",
        )
        assertThrows(IllegalArgumentException::class.java) {
            ReleaseSigning.load(file, DeviceInfoConventions.SIGNING_LOOKUP.uploadPrefix)
        }
    }

    @Test
    fun aCompleteFileIsReadWithARelativeStoreFileResolvedAgainstTheDirectoryAndPreservesPasswordWhitespace() {
        val store = folder.newFile("upload.jks")
        val file = keystoreProperties(
            folder.root,
            "storeFile=upload.jks\nstorePassword=\\ store-secret \nkeyAlias= upload \nkeyPassword=\\ key-secret \n",
        )
        val keys = ReleaseSigning.load(file, DeviceInfoConventions.SIGNING_LOOKUP.uploadPrefix)
        assertNull(keys.upload)
        assertEquals(store.canonicalFile, keys.appSigning.storeFile.canonicalFile)
        assertEquals(" store-secret ", keys.appSigning.storePassword)
        assertEquals("upload", keys.appSigning.keyAlias)
        assertEquals(" key-secret ", keys.appSigning.keyPassword)
    }

    @Test
    fun anAbsoluteStoreFileIsKeptAsIs() {
        val store = folder.newFile("elsewhere.jks")
        val file = keystoreProperties(
            folder.root,
            "storeFile=${store.absolutePath.replace("\\", "/")}\nstorePassword=a\nkeyAlias=b\nkeyPassword=c\n",
        )
        val keys = ReleaseSigning.load(file, DeviceInfoConventions.SIGNING_LOOKUP.uploadPrefix)
        assertEquals(store.canonicalFile, keys.appSigning.storeFile.canonicalFile)
    }

    @Test
    fun theRefusalNamesTheModuleTheDirectoryPropertyAndTheEnvironmentVariable() {
        val message = ReleaseSigning.missingKeyMessage("phone", DeviceInfoConventions.SIGNING_LOOKUP)
        assertTrue(message.contains(":phone"))
        assertTrue(message.contains(DeviceInfoConventions.SIGNING_DIRECTORY_PROPERTY))
        assertTrue(message.contains(DeviceInfoConventions.SIGNING_DIRECTORY_ENV))
    }

    @Test
    fun releaseGuardRefusesUnsignedPackagingTasksAndAllowsDebugTasks() {
        val refusedPhone = ReleaseSigning.evaluateReleaseGuard(
            releaseTasks = listOf("bundleStoreRelease"),
            hasSigning = false,
            isPinned = false,
            refuseUnsignedRelease = true,
            requirePinnedVersion = false,
            modulePath = ":phone",
            signingSpec = DeviceInfoConventions.SIGNING_LOOKUP,
            pinProperties = DeviceInfoConventions.PHONE_PIN_PROPERTIES,
        )
        assertNotNull(refusedPhone)
        assertTrue(refusedPhone!!.contains(":phone"))

        val allowedDebug = ReleaseSigning.evaluateReleaseGuard(
            releaseTasks = emptyList(),
            hasSigning = false,
            isPinned = false,
            refuseUnsignedRelease = true,
            requirePinnedVersion = false,
            modulePath = ":wear",
            signingSpec = DeviceInfoConventions.SIGNING_LOOKUP,
            pinProperties = DeviceInfoConventions.WEAR_PIN_PROPERTIES,
        )
        assertNull(allowedDebug)
    }

    @Test
    fun aggregateAndPerVariantReleasePackagingTasksNeedTheKey() {
        listOf(
            "assembleRelease", "bundleRelease", "packageRelease", "packageReleaseBundle", "signReleaseBundle",
            "assembleStoreRelease", "bundleStoreRelease", "packageStoreRelease", "packageStoreReleaseBundle",
            "signStoreReleaseBundle",
        ).forEach { assertTrue("$it must need the key", ReleaseSigning.isPackagingTask(it)) }
    }

    @Test
    fun debugAndNonPackagingTasksNeedNoKey() {
        listOf(
            "assembleDebug", "assembleStoreDebug", "assembleRestrictedDebug", "bundleStoreDebug",
            "testStoreDebugUnitTest", "testDebugUnitTest", "compileStoreReleaseKotlin", "packageStoreReleaseResources",
            "lintVitalStoreRelease", "bundleStoreReleaseClasspath",
        ).forEach { assertFalse("$it must not need the key", ReleaseSigning.isPackagingTask(it)) }
    }
}
