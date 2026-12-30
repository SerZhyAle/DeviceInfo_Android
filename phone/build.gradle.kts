import com.sza.deviceinfo.buildlogic.DeviceInfoConventions
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// PACKAGE-VERSIONING 0.14 / GOOGLE-PLAY 0.15 via com.sza.build:android-conventions: the 3-property pin wins
// (rule 5), a release invocation stamps itself from one shared clock reading (rule 6), and a debug build carries
// the checked-in sentinel (rule 7). The plugin's whenReady guard refuses unsigned release packaging tasks.
val conventions = DeviceInfoConventions.configure(project, DeviceInfoConventions.PHONE_FAMILY)
val stamp = conventions.version
val releaseSigning = conventions.releaseSigning

android {
    // The code namespace is not an install identity; only applicationId below is shared with the watch app.
    namespace = "com.sza.deviceinfo"
    compileSdk = libs.versions.compile.sdk.get().toInt()

    defaultConfig {
        // FROZEN since the Play Console app was created with it (2026-11-13). MUST stay identical to the watch app's
        // applicationId: the Data Layer drops messages whose package name differs across the two devices.
        // Declared once in gradle.properties; release keeps the bare id, while buildTypes.debug appends ".debug"
        // symmetrically on both phone and wear (DEVINF-0075).
        applicationId = providers.gradleProperty("deviceinfo.applicationId").get()
        minSdk = libs.versions.min.sdk.phone.get().toInt()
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

    // S0009 (owner decision, option 1): the seven extended diagnostics sections exist only in the `restricted`
    // flavor (src/restricted); `store` is the public build and the only one that is ever released. Neither flavor
    // sets an applicationIdSuffix or a version suffix: the base id stays shared by phone and watch (only
    // buildTypes.debug adds ".debug" / "-DEBUG" symmetrically across both modules).
    flavorDimensions += "distribution"
    productFlavors {
        create("store") { dimension = "distribution" }
        create("restricted") { dimension = "distribution" }
    }

    buildFeatures {
        // The System info report prints the app's own version name and code.
        buildConfig = true
        viewBinding = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // WearSystemInfoReportReceiver uses java.time, which the platform provides from API 26 (DEVINF-0148).
        isCoreLibraryDesugaringEnabled = true
    }

    lint {
        // Calls newer than minSdk compile and crash on Android 7, so release lint refuses them (DEVINF-0148).
        fatal += "NewApi"
        checkDependencies = true
    }

    testOptions {
        unitTests {
            // Robolectric reads the real string resources: the report tests assert localized section headers.
            isIncludeAndroidResources = true
        }
    }
}

androidComponents {
    // A restricted release variant is never created: S0008 decided Google Play only and no sideload channel, so
    // `bundleRelease`, `assembleRelease` and every other release task cover `store` alone, and a restricted
    // package cannot be signed, stamped from the clock or uploaded by the documented release command.
    beforeVariants { variant ->
        if (variant.buildType == "release" && variant.productFlavors.any { it.second == "restricted" }) {
            variant.enable = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
        // The ported classes annotate constructor properties (`@ApplicationContext private val`) and are written
        // for this target; FastMediaSorter builds with the same flag, so the annotations land on the same elements.
        freeCompilerArgs.add("-Xannotation-default-target=param-property")
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.swiperefreshlayout)
    implementation(libs.google.material)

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
