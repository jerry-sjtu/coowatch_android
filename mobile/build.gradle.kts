import java.io.File
import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.coowatch.push.mobile"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.coowatch.push"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Overridable via gradle property or env var for local / staging / production builds.
        val apiBaseUrl = (project.findProperty("COOWATCH_API_BASE_URL") as String?)
            ?: System.getenv("COOWATCH_API_BASE_URL")
            ?: "http://10.0.2.2:8000"
        val googleWebClientId = (project.findProperty("COOWATCH_GOOGLE_WEB_CLIENT_ID") as String?)
            ?: System.getenv("COOWATCH_GOOGLE_WEB_CLIENT_ID")
            ?: ""

        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"$googleWebClientId\"")
    }

    // Host companion app store signing config.
    // MUST use the store host keystore (WEAROS_STORE_KEYSTORE_*), which is strictly
    // SEPARATE from the Watch Face Push watch face signing key (WEAROS_PUSH_WF_KEYSTORE_*).
    val storeKeystorePath = System.getenv("WEAROS_STORE_KEYSTORE_PATH")
        ?.takeIf { it.isNotBlank() && File(it).exists() }
        ?: run {
            val b64 = System.getenv("WEAROS_STORE_KEYSTORE_B64")
            if (!b64.isNullOrBlank()) {
                val decoded = layout.buildDirectory.file("signing/mobile-host-release.jks").get().asFile
                decoded.parentFile.mkdirs()
                decoded.writeBytes(Base64.getDecoder().decode(b64))
                decoded.absolutePath
            } else {
                null
            }
        }
    val storeKeystorePassword = System.getenv("WEAROS_STORE_KEYSTORE_PASS")
        ?.takeIf { it.isNotBlank() }
        ?: System.getenv("WEAROS_STORE_KEYSTORE_PASSWORD")
    val storeKeyAlias = System.getenv("WEAROS_STORE_KEY_ALIAS")
    val storeKeyPassword = System.getenv("WEAROS_STORE_KEY_PASS")
        ?.takeIf { it.isNotBlank() }
        ?: System.getenv("WEAROS_STORE_KEY_PASSWORD")
    val hasReleaseSigning = storeKeystorePath != null &&
        !storeKeystorePassword.isNullOrBlank() &&
        !storeKeyAlias.isNullOrBlank() &&
        !storeKeyPassword.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = File(storeKeystorePath!!)
                storePassword = storeKeystorePassword
                keyAlias = storeKeyAlias
                keyPassword = storeKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("Boolean", "ENABLE_DEMO_LOGIN", "true")
            isMinifyEnabled = false
        }
        release {
            buildConfigField("Boolean", "ENABLE_DEMO_LOGIN", "false")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core"))

    // Kotlin & Coroutines
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    // Networking (for OkHttp logging gated on BuildConfig.DEBUG / shared client customization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)

    // AndroidX Core & Lifecycle
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.security.crypto)

    // Jetpack Compose (Material 3)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.coil.compose)

    // Google Sign-In via Credential Manager
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.google.identity.googleid)

    // Google Play Billing v7+ & Wearable Data Layer
    implementation(libs.play.billing.ktx)
    implementation(libs.play.services.wearable)

    // Debug tooling
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    // Unit Tests
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)

    // Instrumented Tests
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
}
