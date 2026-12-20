import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.google.services)
    alias(libs.plugins.firebase.crashlytics)
}

// Local release configuration stays in ignored local.properties; never commit keys.
val releaseProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { input -> load(input) }
}

private const val TEST_ADMOB_APP_ID = "ca-app-pub-3940256099942544~3347511713"
private const val TEST_ADMOB_BANNER_ID = "ca-app-pub-3940256099942544/6300978111"
private const val TEST_ADMOB_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
private const val TEST_ADMOB_APP_OPEN_ID = "ca-app-pub-3940256099942544/9257395921"
private const val TEST_ADMOB_REWARDED_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/5354046379"

fun buildConfigString(value: String): String =
    "\"${value.replace("\\", "\\\\").replace("\"", "\\\"")}\""

val releaseAdMobAppId = releaseProps.getProperty("admob.appId")?.trim().orEmpty()
val releaseAdMobUnitIds = listOf(
    releaseProps.getProperty("admob.bannerUnitId")?.trim().orEmpty(),
    releaseProps.getProperty("admob.interstitialUnitId")?.trim().orEmpty(),
    releaseProps.getProperty("admob.appOpenUnitId")?.trim().orEmpty(),
    releaseProps.getProperty("admob.rewardedInterstitialUnitId")?.trim().orEmpty(),
)
val releasePrimaryAdUnitIds = releaseAdMobUnitIds.take(3)
val releaseAdMobConfigured =
    Regex("^ca-app-pub-\\d{16}~\\d+$").matches(releaseAdMobAppId) &&
        !releaseAdMobAppId.startsWith("ca-app-pub-3940256099942544") &&
        releasePrimaryAdUnitIds.all { id ->
            Regex("^ca-app-pub-\\d{16}/\\d+$").matches(id) &&
                !id.startsWith("ca-app-pub-3940256099942544")
        } && releasePrimaryAdUnitIds.toSet().size == releasePrimaryAdUnitIds.size
val releaseRewardedAdUnitId = releaseAdMobUnitIds[3].takeIf { id ->
    Regex("^ca-app-pub-\\d{16}/\\d+$").matches(id) &&
        !id.startsWith("ca-app-pub-3940256099942544") && id !in releasePrimaryAdUnitIds
}.orEmpty()
val releaseRewardedRequested = releaseProps.getProperty("admob.rewardedEnabled")
    ?.trim()?.equals("true", ignoreCase = true) == true
val releaseRewardedConfigured = releaseAdMobConfigured && releaseRewardedAdUnitId.isNotBlank()
val releaseRewardedEnabled = releaseRewardedRequested && releaseRewardedConfigured

val releaseKeystorePath = releaseProps.getProperty("keystore.path")?.trim().orEmpty()
val releaseKeystoreFile = releaseKeystorePath.takeIf { it.isNotBlank() }
    ?.let { rootProject.file(it) }
val releaseStorePassword = releaseProps.getProperty("keystore.password")?.takeIf { it.isNotBlank() }
val releaseKeyAlias = releaseProps.getProperty("keystore.alias")?.takeIf { it.isNotBlank() }
val releaseKeyPassword = releaseProps.getProperty("keystore.keyPassword")
    ?.takeIf { it.isNotBlank() } ?: releaseStorePassword
val releaseSigningConfigured = releaseKeystoreFile?.isFile == true &&
    releaseStorePassword != null && releaseKeyAlias != null && releaseKeyPassword != null
val expectedSigningSha256 = releaseProps.getProperty("signing.expectedSha256")?.trim().orEmpty()
val releasePrivacyPolicyUrl = releaseProps.getProperty("privacy.policyUrl")?.trim().orEmpty()
val releaseAccountDeletionUrl = releaseProps.getProperty("accountDeletion.url")?.trim().orEmpty()

fun isPublicHttpsUrl(value: String): Boolean = try {
    val uri = java.net.URI(value)
    uri.scheme.equals("https", ignoreCase = true) && !uri.host.isNullOrBlank()
} catch (_: Exception) {
    false
}

val releasePublicUrlsConfigured =
    isPublicHttpsUrl(releasePrivacyPolicyUrl) && isPublicHttpsUrl(releaseAccountDeletionUrl)

if (!releaseAdMobConfigured) {
    logger.lifecycle("Release AdMob IDs are missing or incomplete; ads will be disabled in the release variant.")
}
if (releaseRewardedRequested && !releaseRewardedConfigured) {
    logger.lifecycle("Rewarded ads were requested, but required production AdMob unit IDs are incomplete; rewarded ads will remain off.")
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
        manifestPlaceholders["admobApplicationId"] = TEST_ADMOB_APP_ID

        buildConfigField("boolean", "ADMOB_ENABLED", "true")
        buildConfigField("boolean", "ADMOB_REWARDED_ENABLED", "false")
        buildConfigField("String", "PRIVACY_POLICY_URL", buildConfigString(""))
        buildConfigField("String", "ACCOUNT_DELETION_URL", buildConfigString(""))
        buildConfigField("String", "ADMOB_BANNER_ID", buildConfigString(TEST_ADMOB_BANNER_ID))
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", buildConfigString(TEST_ADMOB_INTERSTITIAL_ID))
        buildConfigField("String", "ADMOB_APP_OPEN_ID", buildConfigString(TEST_ADMOB_APP_OPEN_ID))
        buildConfigField(
            "String",
            "ADMOB_REWARDED_INTERSTITIAL_ID",
            buildConfigString(TEST_ADMOB_REWARDED_INTERSTITIAL_ID),
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables {
            useSupportLibrary = true
        }

        // Web OAuth client from app/google-services.json, used by Credential Manager Google sign-in.
        buildConfigField(
            "String",
            "SERVER_CLIENT_ID",
            "\"839205332562-9gp65kq5qducpu7athgaks62c5gld3vt.apps.googleusercontent.com\"",
        )
        // Optional certificate pin; set only after confirming the Play App Signing certificate.
        buildConfigField("String", "EXPECTED_SIGNING_SHA256", buildConfigString(expectedSigningSha256))
        // Production anti-cheat threshold; debug uses a lower value for testability.
        buildConfigField("long", "MIN_MS_PER_QUESTION", "1200L")
    }

    signingConfigs {
        create("appUpload") {
            if (releaseSigningConfigured) {
                storeFile = requireNotNull(releaseKeystoreFile)
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            buildConfigField("long", "MIN_MS_PER_QUESTION", "800L")
        }
        release {
            optimization {
                enable = true
            }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            manifestPlaceholders["admobApplicationId"] =
                if (releaseAdMobConfigured) releaseAdMobAppId else ""
            buildConfigField("boolean", "ADMOB_ENABLED", releaseAdMobConfigured.toString())
            buildConfigField("boolean", "ADMOB_REWARDED_ENABLED", releaseRewardedEnabled.toString())
            buildConfigField("String", "PRIVACY_POLICY_URL", buildConfigString(releasePrivacyPolicyUrl))
            buildConfigField("String", "ACCOUNT_DELETION_URL", buildConfigString(releaseAccountDeletionUrl))
            val releaseAdIds = if (releaseAdMobConfigured) {
                releasePrimaryAdUnitIds + releaseRewardedAdUnitId
            } else {
                List(4) { "" }
            }
            buildConfigField("String", "ADMOB_BANNER_ID", buildConfigString(releaseAdIds[0]))
            buildConfigField("String", "ADMOB_INTERSTITIAL_ID", buildConfigString(releaseAdIds[1]))
            buildConfigField("String", "ADMOB_APP_OPEN_ID", buildConfigString(releaseAdIds[2]))
            buildConfigField(
                "String",
                "ADMOB_REWARDED_INTERSTITIAL_ID",
                buildConfigString(releaseAdIds[3]),
            )
            if (releaseSigningConfigured) signingConfig = signingConfigs.getByName("appUpload")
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

    implementation("com.google.android.gms:play-services-ads:24.5.0")
    implementation(libs.googleid)
    implementation(libs.play.services.auth)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)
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

val verifyReleaseConfiguration by tasks.registering {
    group = "verification"
    description = "Checks upload signing and public privacy/deletion URLs before release packaging."
    doLast {
        if (!releaseSigningConfigured) {
            throw GradleException(
                "Upload signing is not configured. Set keystore.path, keystore.password and keystore.alias in the ignored local.properties file; see RELEASE_BUILD_CONFIG.md.",
            )
        }
        if (!releasePublicUrlsConfigured) {
            throw GradleException(
                "Public HTTPS privacy.policyUrl and accountDeletion.url are required. Publish both pages and set their URLs in local.properties; see RELEASE_BUILD_CONFIG.md.",
            )
        }
        if (releaseRewardedRequested && !releaseRewardedConfigured) {
            throw GradleException(
                "admob.rewardedEnabled=true requires a distinct production rewardedInterstitialUnitId and all required AdMob IDs; see RELEASE_BUILD_CONFIG.md.",
            )
        }
    }
}

tasks.configureEach {
    if (name == "bundleRelease" || name == "assembleRelease") {
        dependsOn(verifyReleaseConfiguration)
    }
}
