import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.android_tv_pack.aurora"
    compileSdk = 36
    // The release key is not in the repository. Without it a build gets another id, and installs beside a released one.
    val keyFile = file(System.getenv("AURORA_SIGNING") ?: (System.getProperty("user.home") + "/.aurora-signing/signing.properties"))
    defaultConfig {
        applicationId = "io.github.android_tv_pack.aurora"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1-beta"
    }
    if (keyFile.exists()) signingConfigs.create("aurora") {
        val p = Properties().apply { keyFile.inputStream().use { load(it) } }
        storeFile = file(p.getProperty("storeFile")); storePassword = p.getProperty("storePassword")
        keyAlias = p.getProperty("keyAlias"); keyPassword = p.getProperty("keyPassword")
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (keyFile.exists()) signingConfig = signingConfigs.getByName("aurora")
            else { applicationIdSuffix = ".dev"; signingConfig = signingConfigs.getByName("debug") }
        }
    }
    buildFeatures { buildConfig = true }
    dependenciesInfo { includeInApk = false; includeInBundle = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}

dependencies { testImplementation("junit:junit:4.13.2") }
