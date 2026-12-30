import com.sza.deviceinfo.buildlogic.DeviceInfoConventions
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// PACKAGE-VERSIONING 0.14 / GOOGLE-PLAY 0.15 via com.sza.build:android-conventions: the 3-property pin wins
// (rule 5), a release invocation stamps itself from one shared clock reading (rule 6), and a debug build carries
// the checked-in sentinel (rule 7). The watch app owns band 6..9 of the last code digit. The plugin's whenReady
// guard refuses unsigned release packaging tasks.
val conventions = DeviceInfoConventions.configure(project, DeviceInfoConventions.WEAR_FAMILY)
val stamp = conventions.version
val releaseSigning = conventions.releaseSigning

android {
    // The code namespace keeps the .wear segment; only the install identity has to match the phone.
    namespace = "com.sza.deviceinfo.wear"
    compileSdk = libs.versions.compile.sdk.get().toInt()

    defaultConfig {
        // FROZEN since the Play Console app was created with it (2026-11-13). MUST stay identical to the phone's
        // applicationId: the Data Layer routes by (package name, signing certificate) and drops anything whose
        // package name differs across the two devices, below the app - a mismatch is invisible to both sides.
        // Declared once in gradle.properties; release keeps the bare id, while buildTypes.debug appends ".debug"
        // symmetrically on both phone and wear (DEVINF-0075).
        applicationId = providers.gradleProperty("deviceinfo.applicationId").get()
        minSdk = libs.versions.min.sdk.wear.get().toInt()
        targetSdk = libs.versions.target.sdk.get().toInt()
        versionCode = stamp.code
        versionName = stamp.name
    }

    signingConfigs {
        releaseSigning?.let { key ->
            create("release") {
                storeFile = key.storeFile
                storePassword = key.storePassword
                keyAlias = key.keyAlias
                keyPassword = key.keyPassword
            }
        }
    }

    buildTypes {
        debug {
            // DEVINF-0075: phone-debug and wear-debug share com.sza.deviceinfo.debug for Wear Data Layer
            // routing while installing side by side with the Google Play release build.
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-DEBUG"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            releaseSigning?.let { signingConfig = signingConfigs.getByName("release") }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        freeCompilerArgs.add("-Xannotation-default-target=param-property")
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material)
    implementation(libs.sza.wear.kit.core)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.protolayout)
    implementation(libs.androidx.concurrent.futures)

    implementation(libs.timber)
    implementation(libs.gson)
    implementation(libs.google.gms.play.services.wearable)
    implementation(libs.kotlinx.coroutines.play.services)

    implementation(libs.dagger.hilt.android)
    ksp(libs.dagger.hilt.android.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
}
