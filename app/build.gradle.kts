plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.goodgram"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.goodgram"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    // Release signing is read from environment variables (set by CI from GitHub secrets).
    // Without them, release builds fall back to the debug key so local builds still work.
    signingConfigs {
        create("release") {
            val ks = System.getenv("GOODGRAM_KEYSTORE")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("GOODGRAM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("GOODGRAM_KEY_ALIAS")
                keyPassword = System.getenv("GOODGRAM_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("GOODGRAM_KEYSTORE") != null)
                signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
    implementation("androidx.webkit:webkit:1.12.1")
}
