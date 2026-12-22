import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.time.Duration
import java.time.ZoneOffset
import java.time.ZonedDateTime

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.google.services)
}

android {
    namespace = "com.vlad.basedspendingtracker"
    compileSdk {
        version = release(36)
    }

    defaultConfig {
        applicationId = "com.vlad.basedspendingtracker"
        minSdk = 26
        targetSdk = 36
        // Debug builds keep 1 so local builds stay fast; release builds get an
        // increasing number automatically (see androidComponents below).
        versionCode = 1
        // What users see in Play. Change it yourself for each release you announce.
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            // R8: removes unused code and resources and shortens names, so the
            // download is smaller. Keep rules for what's used by reflection
            // (Firestore models, Credential Manager) are in proguard-rules.pro.
            // Shrinking (R8) is off for now: it made release builds crash at startup.
            // Turn both back to true once that's fixed (smaller download, same app).
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_11)
    }
}

/**
 * Release version code = 261111200 plus one for every 10 minutes since
 * 2026-11-11 10:00 UTC. The first uploads used the date itself (up to
 * 261111103), so this always continues above them.
 *
 * Every build gets a bigger number than the last, with no file to remember to
 * edit, and consecutive releases differ by tens or hundreds, not thousands, so
 * Play no longer warns that the code jumped. It grows about 52,560 a year:
 * nowhere near Play's limit (2,100,000,000).
 *
 * A ValueSource is re-evaluated on every build, even with Gradle's
 * configuration cache, so the number never goes stale.
 */
abstract class BuildTimeVersionCode : ValueSource<Int, ValueSourceParameters.None> {
    override fun obtain(): Int {
        val start = ZonedDateTime.of(2026, 11, 11, 10, 0, 0, 0, ZoneOffset.UTC)
        val tensOfMinutes = Duration.between(start, ZonedDateTime.now(ZoneOffset.UTC)).toMinutes() / 10
        return 261_111_200 + tensOfMinutes.toInt().coerceAtLeast(0)
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val code = providers.of(BuildTimeVersionCode::class.java) {}
        variant.outputs.forEach { it.versionCode.set(code) }
    }
}

// Room writes a JSON snapshot of each database version here. Commit the folder:
// it's what lets you write and test migrations when the schema changes.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Room Database
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // ViewModel
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    // Navigation
    implementation(libs.androidx.navigation.compose)

    // Icons
    implementation(libs.androidx.compose.material.icons.extended)

    // AppCompat for per-app language switching
    implementation("androidx.appcompat:appcompat:1.7.0")

    // --- Household feature: Firebase ---
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.functions)
    // App Check: only the real CSpend app can use the Firebase project.
    // Play Integrity in release builds; a debug token for local builds.
    implementation(libs.firebase.appcheck.playintegrity)
    debugImplementation(libs.firebase.appcheck.debug)

    // Google Sign-In via Credential Manager
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.googleid)

    // Lets us call .await() on Firebase Tasks from coroutines
    implementation(libs.kotlinx.coroutines.play.services)

    // Google Play Billing (CSpend Plus subscription)
    implementation(libs.play.billing)
    // Draws the invite QR code on the phone (no network)
    implementation(libs.zxing.core)
}
