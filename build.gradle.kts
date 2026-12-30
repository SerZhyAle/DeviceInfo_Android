// Plugins are put on the root classpath once, with their versions, and applied per module.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

// PACKAGE-VERSIONING rule 6: com.sza.build.android-conventions memoizes one BuildClockValueSource reading on
// rootProject extra property `deviceinfo.buildInstant`, so phone and watch built together never straddle a minute.
