plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.averythin.world"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.averythin.world"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0-stage1"
    }

    signingConfigs {
        getByName("debug") {
            // The original key, which is public. Published builds are re-signed with the private one by tools/sign-apk.sh.
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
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
}
