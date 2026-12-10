import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing: read from keystore.properties (local, gitignored) or environment variables (CI).
// When neither is present, release builds are produced unsigned.
val keystoreProperties = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun signingValue(key: String, env: String): String? =
    keystoreProperties.getProperty(key) ?: providers.environmentVariable(env).orNull

// App version, bumped automatically on pull requests by .github/workflows/version-bump.yml.
val versionProperties = Properties().apply {
    rootProject.file("version.properties").inputStream().use { load(it) }
}

android {
    namespace = "com.zainb.compassplus"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.zainb.compassplus"
        minSdk = 34
        targetSdk = 37
        versionCode = versionProperties.getProperty("versionCode").trim().toInt()
        versionName = versionProperties.getProperty("versionName").trim()
    }

    signingConfigs {
        signingValue("storeFile", "COMPASS_KEYSTORE_PATH")?.let { storePath ->
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = signingValue("storePassword", "COMPASS_KEYSTORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "COMPASS_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "COMPASS_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    useLibrary("wear-sdk")
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.activity.compose)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling)
    implementation(libs.core.ktx)
    implementation(libs.core.splashscreen)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.wear.navigation3)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.proj4j)
    implementation(libs.ui)
    implementation(libs.ui.graphics)
    implementation(libs.ui.tooling.preview)
    implementation(libs.wear.tooling.preview)
    debugImplementation(libs.ui.tooling)
    testImplementation(libs.junit)
}
