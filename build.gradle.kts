// Top-level build file where you can add configuration options common to all sub-projects/modules.

// AGP 9 compiles Kotlin itself ("built-in Kotlin"), so the old Kotlin Android
// plugin is gone. Its bundled Kotlin is older than ours, so the Kotlin Gradle
// plugin version from the catalog goes on the build classpath here (Google's
// documented way to use a newer Kotlin with built-in Kotlin).
buildscript {
    repositories {
        mavenCentral()
    }
    dependencies {
        // Keep this version equal to "kotlin" in gradle/libs.versions.toml
        classpath("org.jetbrains.kotlin:kotlin-gradle-plugin:2.3.20")
    }
}

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.google.services) apply false
}
