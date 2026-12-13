import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
}

// Signing credentials live in local.properties (git-ignored) so secrets never
// enter version control. Both debug AND release builds sign with the user's
// production keystore so the Firebase-registered SHA-1 always matches.
val keystoreProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.ultrahacker.englishadventure"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ultrahacker.englishadventure"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Web OAuth client (client_type 3) from app/google-services.json; used by Credential Manager Google sign-in.
        buildConfigField(
            "String",
            "SERVER_CLIENT_ID",
            "\"839205332562-9gp65kq5qducpu7athgaks62c5gld3vt.apps.googleusercontent.com\"",
        )
        // SHA-256 of the Ultraloader production keystore (see local.properties);
        // verified at runtime by SecurityGuard.
        buildConfigField(
            "String",
            "EXPECTED_SIGNING_SHA256",
            "\"4a204d2b936592dc1b865591e0b07b19042a418d05d957618b40a1ebc3860911\"",
        )
        // Production: 1200ms. Lowered in debug to make manual/UI-automator
        // testing feasible (8 questions in ~6s is still well above the
        // "human fast" floor; the value is consulted by RewardEngine).
        buildConfigField("long", "MIN_MS_PER_QUESTION", "1200L")
    }

    signingConfigs {
        create("appSign") {
            val ksPath = keystoreProps.getProperty("keystore.path") ?: ""
            if (ksPath.isNotBlank() && file(ksPath).exists()) {
                storeFile = file(ksPath)
                storePassword = keystoreProps.getProperty("keystore.password")
                keyAlias = keystoreProps.getProperty("keystore.alias")
                keyPassword = keystoreProps.getProperty("keystore.password")
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            // Override timing threshold for easier UI-testability.
            buildConfigField("long", "MIN_MS_PER_QUESTION", "800L")
            val appSign = signingConfigs.getByName("appSign")
            if (appSign.storeFile != null) signingConfig = appSign
        }
        release {
            optimization {
                enable = true
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            val appSign = signingConfigs.getByName("appSign")
            if (appSign.storeFile != null) signingConfig = appSign
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.analytics)
    implementation(libs.firebase.appcheck.play.integrity)
    implementation(libs.firebase.appcheck.debug)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.config)
    implementation(libs.firebase.appcheck.core)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.functions)

    implementation(libs.androidx.lifecycle.process)
    implementation("com.google.android.gms:play-services-ads:24.5.0")
    implementation(libs.googleid)
    implementation(libs.play.services.auth)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    // Play Billing Library 9.1.0
    implementation(libs.billing)
    implementation(libs.billing.ktx)

    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}