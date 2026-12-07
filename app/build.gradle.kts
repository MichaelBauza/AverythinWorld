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
        // The build server numbers every build, so each APK counts as newer than the one before. Local builds are 1.
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "0.1.$build"
    }

    sourceSets {
        // Code that only exists on the phone (the PC version doesn't compile this folder).
        getByName("main") { java.srcDir("src/phone/java") }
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
