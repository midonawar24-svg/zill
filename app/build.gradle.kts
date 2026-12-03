plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
val runNo: Int? = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull()
val vcode: Int = (runNo?.plus(1000)) ?: 9

android {
    namespace = "app.zill"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.zill"
        minSdk = 26
        targetSdk = 35
        versionCode = vcode
        versionName = "0.9.$vcode"
        buildConfigField("String", "GH_REPO", "\"${System.getenv("GITHUB_REPOSITORY") ?: ""}\"")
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
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation("com.google.mediapipe:tasks-genai:0.10.27")
}
