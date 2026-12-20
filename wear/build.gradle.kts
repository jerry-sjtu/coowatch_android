import java.util.Base64

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.coowatch.push.wear"
    // Wear OS 6 (API 36) is required for androidx.wear.watchfacepush.
    compileSdk = 36

    defaultConfig {
        // MUST match :mobile applicationId ("com.coowatch.push") so Wearable Data Layer
        // routes DataItems and Messages between the paired phone and watch apps.
        applicationId = "com.coowatch.push"
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    /**
     * Signing key separation policy:
     * - This companion app (:wear) MUST be signed with the HOST app store keystore
     *   (WEAROS_STORE_KEYSTORE_*).
     * - Pushed watch face APKs (com.coowatch.watchface.*) MUST be signed with the
     *   SEPARATE watch face push keystore (WEAROS_PUSH_WF_KEYSTORE_*) on the backend
     *   compiler worker. NEVER configure WEAROS_PUSH_WF_KEYSTORE_* here.
     */
    val storeKeystorePath = System.getenv("WEAROS_STORE_KEYSTORE_PATH")
        ?.takeIf { it.isNotBlank() }
        ?: run {
            val b64 = System.getenv("WEAROS_STORE_KEYSTORE_B64")
            if (!b64.isNullOrBlank()) {
                val decoded = layout.buildDirectory.file("signing/wear-host-release.jks").get().asFile
                decoded.parentFile.mkdirs()
                decoded.writeBytes(Base64.getDecoder().decode(b64))
                decoded.absolutePath
            } else {
                null
            }
        }
    val storeKeystorePassword = System.getenv("WEAROS_STORE_KEYSTORE_PASS")
    val storeKeyAlias = System.getenv("WEAROS_STORE_KEY_ALIAS")
    val storeKeyPassword = System.getenv("WEAROS_STORE_KEY_PASS")
    val hasReleaseSigning = storeKeystorePath != null &&
        !storeKeystorePassword.isNullOrBlank() &&
        !storeKeyAlias.isNullOrBlank() &&
        !storeKeyPassword.isNullOrBlank()

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(storeKeystorePath!!)
                storePassword = storeKeystorePassword
                keyAlias = storeKeyAlias
                keyPassword = storeKeyPassword
            }
        }
    }

    buildTypes {
        release {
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
        debug {
            isMinifyEnabled = false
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

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)

    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)

    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material)
    implementation(libs.androidx.wear.tooling.preview)
    implementation(libs.androidx.wear.watchfacepush)

    implementation(libs.play.services.wearable)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.wear.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
