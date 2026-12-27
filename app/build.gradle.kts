import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    // Reads app/google-services.json (Firebase project config).
    id("com.google.gms.google-services")
}

// Signing secrets stay in inspect/keys (never printed, never copied into outputs).
val keysDir = rootProject.file("../inspect/keys")
val keyProps = Properties().apply {
    val f = File(keysDir, "keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(fileName: String, propName: String): String {
    val f = File(keysDir, fileName)
    return if (f.exists()) f.readText().trim() else (keyProps.getProperty(propName) ?: "")
}

android {
    namespace = "com.campuslinx.unofficial"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jeetron1x.campuslinx"
        minSdk = 26
        targetSdk = 35
        versionCode = 15
        versionName = "4.1.0"
        val relay = providers.gradleProperty("gameRelayHost").orElse("campuslinx-qr-relay.jeetron1x.workers.dev").get().trim().lowercase()
        require(relay.isEmpty() || relay.matches(Regex("[a-z0-9.-]{1,253}"))) { "Use a bare game relay hostname" }
        resValue("string", "default_game_relay", relay)
    }

    signingConfigs {
        create("release") {
            storeFile = File(keysDir, "campuslinx-release.jks")
            storePassword = secret("pass.txt", "storePassword")
            keyAlias = "campuslinx"
            keyPassword = secret("keypass.txt", "keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug {
            applicationIdSuffix = ".debug"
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
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    // on-device timetable text recognition (bundled model, no network, no API key).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Co-op friends, parties and weekly raid: Firebase Anonymous Auth + Firestore (Spark plan,
    // no Cloud Functions), QR generation with ZXing core, scanning with Google code scanner
    // (no camera permission needed).
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    testImplementation("junit:junit:4.13.2")
    // real org.json for JVM unit tests (android.jar only has stubs).
    testImplementation("org.json:json:20231013")
}
