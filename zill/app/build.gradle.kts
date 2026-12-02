plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "app.zill"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.zill"
        minSdk = 26
        targetSdk = 35
        versionCode = 8
        versionName = "0.8"
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs {
        create("dbg") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("dbg") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.google.mediapipe:tasks-genai:0.10.27")
}
