import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    // Kotlin itself is built into AGP 9. This adds only the kotlinx.serialization compiler plugin.
    alias(libs.plugins.kotlin.serialization)
}

// URLs and signing secrets live in secret.properties at the project root (not committed).
// See secret.properties.example. Missing values fall back to safe defaults.
val secrets = Properties().apply {
    val f = rootProject.file("secret.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(key: String, default: String = ""): String = secrets.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: default

val debugApiUrl = secret("eventflow.apiUrl.debug", "http://10.0.2.2:8001/api/v1/")
val releaseApiUrl = secret("eventflow.apiUrl.release", "https://api.eventflow.loopax.online/api/v1/")
val signingStoreFile = secret("eventflow.signing.storeFile")

// Certificate pinning (release only): SHA-256 of the public keys of the certificate authorities the API's
// HTTPS certificate is allowed to chain to. Roots, not the server certificate, so normal renewals keep
// working. Defaults: Let's Encrypt (ISRG Root X1, X2) and Google Trust Services (GTS Root R1-R4, used by
// Cloudflare). Override with eventflow.certPins in secret.properties (comma separated). An empty value
// turns pinning off. See README → Certificate pinning before changing the API's certificate provider.
val defaultPins = listOf(
    "C5+lpZ7tcVwmwQIMcRtPbsQtWLABXhQzejna0wHFr8M=", // ISRG Root X1
    "diGVwiVYbubAI3RW4hB9xU8e/CH2GnkuvVFZE8zmgzI=", // ISRG Root X2
    "hxqRlPTu1bMS/0DITB1SSu0vd4u/8l8TjPgfaAp63Gc=", // GTS Root R1
    "Vfd95BwDeSQo+NUYxVEEIlvkOlWY2SalKK1lPhzOx78=", // GTS Root R2
    "QXnt2YHvdHR3tJYmQIr0Paosp6t/nggsEGD4QJZ3Q0g=", // GTS Root R3
    "mEflZT5enoR1FuXLgYYGqnVEoZvmf9c2bVBpiOjYQ0c=", // GTS Root R4
).joinToString(",")
val certPins = secrets.getProperty("eventflow.certPins")?.trim() ?: defaultPins

android {
    namespace = "in.loopax.ramiz.eventflow"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "in.loopax.ramiz.eventflow"
        minSdk = 24
        targetSdk = 37
        // Raise both for every Play Store upload (gradle.properties: eventflow.versionCode / eventflow.versionName).
        versionCode = (findProperty("eventflow.versionCode") as String?)?.toIntOrNull() ?: 1
        versionName = (findProperty("eventflow.versionName") as String?) ?: "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (signingStoreFile.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(signingStoreFile)
                storePassword = secret("eventflow.signing.storePassword")
                keyAlias = secret("eventflow.signing.keyAlias")
                keyPassword = secret("eventflow.signing.keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            buildConfigField("String", "API_BASE_URL", "\"$debugApiUrl\"")
            buildConfigField("String", "CERT_PINS", "\"\"")
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
            buildConfigField("String", "CERT_PINS", "\"$certPins\"")
            if (signingStoreFile.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    buildFeatures {
        viewBinding = true
        buildConfig = true
    }
    androidResources {
        // English + Hindi. Builds res/xml/locales_config for the system per-app language setting.
        generateLocaleConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // java.time on Android 7 (minSdk 24)
        isCoreLibraryDesugaringEnabled = true
    }
}

dependencies {
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.core.ktx)
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.fragment.ktx)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    implementation(libs.recyclerview)
    implementation(libs.swiperefreshlayout)
    implementation(libs.biometric)

    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.process)
    implementation(libs.navigation.fragment.ktx)
    implementation(libs.navigation.ui.ktx)

    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.coil)
    implementation(libs.exifinterface)

    // W03 live photo
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)

    testImplementation(libs.junit)
    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
}
