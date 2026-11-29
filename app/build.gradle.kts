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
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiUrl\"")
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
