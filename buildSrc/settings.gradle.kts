// buildSrc holds the build logic that has to be tested: the PACKAGE-VERSIONING derivation and the release
// signing reader. It reads the root version catalog so JUnit is pinned in one place.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    val conventionsMavenDir = settingsDir.parentFile.resolve("gradle/maven-repo")
    val conventionsPinFile = settingsDir.parentFile.resolve("gradle/android-conventions.sha256")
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
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "buildSrc"
