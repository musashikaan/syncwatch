plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Surum numaralari GitHub Actions'tan gelir (etiket v1.2.3 -> versionName 1.2.3)
val appVersionName = (findProperty("appVersionName") as String?) ?: "1.0.0"
val appVersionCode = (findProperty("appVersionCode") as String?)?.toIntOrNull() ?: 1

// Imza anahtari GitHub Secrets'tan ortam degiskeni olarak gelir; yoksa imzasiz (debug) derlenir
val keystorePath: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "com.musashikaan.syncwatch"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.musashikaan.syncwatch"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        create("release") {
            if (keystorePath != null) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }

    // github: kendini GitHub Releases'tan gunceller  ·  play: Google Play icin (Play gunceller)
    flavorDimensions += "store"
    productFlavors {
        create("github") { dimension = "store" }
        create("play") { dimension = "store" }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
