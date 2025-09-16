// Module-level Gradle build file (app module)
// - Kotlin DSL syntax (build.gradle.kts)
// - Uses version catalogs (libs.*) for dependency and plugin coordinates
import java.util.Properties

plugins {
    // Android application plugin (from version catalog)
    alias(libs.plugins.android.application)
    // Kotlin Android plugin
    alias(libs.plugins.kotlin.android)
    // Google services plugin (needed for Firebase features)
    id("com.google.gms.google-services")
}

android {
    // App namespace (package for generated R and manifest merging)
    namespace = "com.example.fixstreet"

    // Compile against Android 14 (API 34)
    compileSdk = 34

    defaultConfig {
        // Application ID (package name on device / Play Store)
        applicationId = "com.example.fixstreet"

        // Minimum and target SDK levels
        minSdk = 24
        targetSdk = 34

        // App versioning
        versionCode = 1
        versionName = "1.0"

        // Instrumentation test runner
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Φόρτωσε το MAPS_API_KEY από το local.properties
        val props = Properties()
        val lp = rootProject.file("local.properties")
        if (lp.exists()) {
            lp.inputStream().use { props.load(it) }
        }
        val mapsKey = props.getProperty("MAPS_API_KEY", "")

        // Πέρασέ το ως manifest placeholder
        manifestPlaceholders["MAPS_API_KEY"] = mapsKey
    }

    buildTypes {
        release {
            // Code shrinking/obfuscation disabled for release (kept as-is)
            isMinifyEnabled = false
            // ProGuard / R8 configuration files
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Java compatibility options for source/target
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    // Kotlin JVM target
    kotlinOptions {
        jvmTarget = "1.8"
    }
}

dependencies {
    // Google Maps SDK for Android
    implementation(libs.playservicesmaps)

    // AndroidX core utilities with Kotlin extensions
    implementation(libs.androidx.core.ktx)
    // AppCompat (backwards-compatible UI components)
    implementation(libs.androidx.appcompat)
    // Material Components for Android
    implementation(libs.material)
    // Activity KTX
    implementation(libs.androidx.activity)
    // ConstraintLayout
    implementation(libs.androidx.constraintlayout)

    // Unit testing
    testImplementation(libs.junit)
    // Android instrumentation testing
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)

    // Glide (image loading)
    implementation(libs.glide)

    // Jetpack DataStore (Preferences)
    implementation(libs.datastore.preferences)

    // Kotlin Coroutines (Android dispatcher)
    implementation(libs.kotlinx.coroutines.android)

    // Firebase Authentication
    implementation(libs.firebase.auth)

    // Firebase Firestore + Firebase Storage
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)

    // Google Sign-In / Auth services (as referenced)
    implementation(libs.google.auth)

    // Google Play Services Location (FusedLocationProviderClient)
    implementation(libs.play.services.location)
}
