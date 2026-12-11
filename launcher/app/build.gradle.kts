plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Every GitHub Actions run gets a higher number, so each build is a proper upgrade.
// (+100 keeps GitHub builds newer than the first hand-built ones.)
val runNumber = System.getenv("ASCEND_BUILD")?.toIntOrNull()
    ?: ((System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt() + 100)
// "owner/repo" whose GitHub Releases the in-app update checker reads.
val updateRepo = project.findProperty("updateRepo") as String? ?: ""
val keystorePath: String? = System.getenv("ASCEND_KEYSTORE_PATH")

android {
    namespace = "com.dele.ascend"
    compileSdk = 35

    defaultConfig {
        applicationId = "org.aevora.home"
        minSdk = 29
        targetSdk = 35
        versionCode = runNumber
        versionName = "1.0.$runNumber"
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("ASCEND_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ASCEND_KEY_ALIAS") ?: "ascend"
                keyPassword = System.getenv("ASCEND_KEY_PASSWORD") ?: System.getenv("ASCEND_KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (keystorePath != null) signingConfigs.getByName("release")
            else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    // QR and barcode scanner (Google's code scanner: no camera permission, uses Play services)
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // The scanner brings an old Fragment; 1.3.0+ is needed for registerForActivityResult.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
}
