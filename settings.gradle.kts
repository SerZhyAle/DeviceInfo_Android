pluginManagement {
    val conventionsMavenDir = settingsDir.resolve("gradle/maven-repo")
    val conventionsPinFile = settingsDir.resolve("gradle/android-conventions.sha256")
    if (!conventionsPinFile.isFile) {
        throw org.gradle.api.GradleException(
            "Missing SHA-256 pin file: ${conventionsPinFile.path}",
        )
    }
    val pinLines = conventionsPinFile.readLines(Charsets.UTF_8)
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
    if (pinLines.isEmpty()) {
        throw org.gradle.api.GradleException(
            "SHA-256 pin file is empty: ${conventionsPinFile.path}",
        )
    }
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    for (line in pinLines) {
        val parts = line.split(Regex("\\s+"), limit = 2)
        if (parts.size != 2 || !parts[0].matches(Regex("^[0-9a-fA-F]{64}$"))) {
            throw org.gradle.api.GradleException(
                "Malformed line in ${conventionsPinFile.path}: $line",
            )
        }
        val expectedHash = parts[0].lowercase()
        val relPath = parts[1]
        val artifactFile = conventionsMavenDir.resolve(relPath)
        if (!artifactFile.isFile) {
            throw org.gradle.api.GradleException(
                "Missing pinned artifact for android-conventions: $relPath",
            )
        }
        digest.reset()
        val actualHash = digest.digest(artifactFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (actualHash != expectedHash) {
            throw org.gradle.api.GradleException(
                "SHA-256 mismatch for $relPath (expected $expectedHash, actual $actualHash)",
            )
        }
    }
    repositories {
        maven {
            name = "szaAndroidConventionsLocal"
            url = uri(conventionsMavenDir)
            content {
                includeGroup("com.sza.build")
                includeGroup("com.sza.build.android-conventions")
            }
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    val wearKitMavenDir = settingsDir.resolve("gradle/maven-repo")
    val wearKitPinFile = settingsDir.resolve("gradle/wear-kit-core.sha256")
    if (!wearKitPinFile.isFile) {
        throw org.gradle.api.GradleException(
            "Missing SHA-256 pin file: ${wearKitPinFile.path}",
        )
    }
    val wearKitPinLines = wearKitPinFile.readLines(Charsets.UTF_8)
        .map { it.trim() }
        .filter { it.isNotEmpty() && !it.startsWith("#") }
    if (wearKitPinLines.isEmpty()) {
        throw org.gradle.api.GradleException(
            "SHA-256 pin file is empty: ${wearKitPinFile.path}",
        )
    }
    val wearKitDigest = java.security.MessageDigest.getInstance("SHA-256")
    for (line in wearKitPinLines) {
        val parts = line.split(Regex("\\s+"), limit = 2)
        if (parts.size != 2 || !parts[0].matches(Regex("^[0-9a-fA-F]{64}$"))) {
            throw org.gradle.api.GradleException(
                "Malformed line in ${wearKitPinFile.path}: $line",
            )
        }
        val expectedHash = parts[0].lowercase()
        val relPath = parts[1]
        val artifactFile = wearKitMavenDir.resolve(relPath)
        if (!artifactFile.isFile) {
            throw org.gradle.api.GradleException(
                "Missing pinned artifact for wear-kit-core: $relPath",
            )
        }
        wearKitDigest.reset()
        val actualHash = wearKitDigest.digest(artifactFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (actualHash != expectedHash) {
            throw org.gradle.api.GradleException(
                "SHA-256 mismatch for $relPath (expected $expectedHash, actual $actualHash)",
            )
        }
    }
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven {
            name = "szaWearKitLocal"
            url = uri(wearKitMavenDir)
            content {
                includeModule("com.sza.ui", "wear-kit-core")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "DeviceInfo"

include(":phone")
include(":wear")

val useSzaCoreLocal = providers.gradleProperty("szaCoreLocal")
    .orElse("false")
    .get()
    .equals("true", ignoreCase = true)

if (useSzaCoreLocal) {
    val releaseTaskPattern = Regex("(?i)^(assemble|bundle|package)[a-z0-9]*release(?:[a-z0-9]*(?:bundle|apk|aar))?$")
    gradle.taskGraph.whenReady {
        val releaseTasks = allTasks.filter { releaseTaskPattern.matches(it.name) }.map { it.path }
        if (releaseTasks.isNotEmpty()) {
            throw org.gradle.api.GradleException(
                "Release packaging tasks (${releaseTasks.joinToString()}) refuse -PszaCoreLocal=true. " +
                    "Remove -PszaCoreLocal=true and consume pinned com.sza.ui:wear-kit-core from Maven (ANDROID-CORE-ENGINE rule 19).",
            )
        }
    }

    val szaCoreRepoDir = providers.gradleProperty("szaCoreRepoDir")
        .orElse(providers.environmentVariable("SZA_ANDROID_CORE_REPO_DIR"))
        .orElse("P:/ANDROID/sza-android-core")
        .get()

    includeBuild(szaCoreRepoDir) {
        dependencySubstitution {
            substitute(module("com.sza.ui:wear-kit-core")).using(project(":wear-kit-core"))
        }
    }
}
