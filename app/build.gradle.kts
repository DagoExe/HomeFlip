import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Firma della release: le chiavi stanno in keystore.properties (non pubblicato, vedi
// keystore.properties.example) o nelle variabili d'ambiente HOMEFILP_* (GitHub Actions).
// Senza, assembleRelease produce un APK non firmato.
val keystoreProps = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun signingValue(key: String, env: String): String? =
    keystoreProps.getProperty(key) ?: System.getenv(env)?.takeIf { it.isNotBlank() }
val releaseStoreFile = signingValue("storeFile", "HOMEFILP_STORE_FILE")

android {
    namespace = "com.homefilp"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.homefilp"
        minSdk = 36
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    signingConfigs {
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingValue("storePassword", "HOMEFILP_STORE_PASSWORD")
                keyAlias = signingValue("keyAlias", "HOMEFILP_KEY_ALIAS")
                keyPassword = signingValue("keyPassword", "HOMEFILP_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            // R8: toglie il codice non usato (soprattutto material-icons-extended) e le risorse orfane.
            // La reflection dell'app tocca solo classi del sistema (AdaptiveColor, BlurProbe): nessuna regola keep.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Per le misure di prestazioni: come la release (non debuggable), ma firmata con la chiave
        // di debug, così si installa sopra la build di debug e conserva permessi e impostazioni.
        create("benchmark") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += listOf("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.08.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.2")
    implementation("androidx.savedstate:savedstate-ktx:1.3.1")
}
