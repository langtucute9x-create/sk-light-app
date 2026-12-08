plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "vn.sklight.mic"
    compileSdk = 34

    defaultConfig {
        applicationId = "vn.sklight.mic"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0.0"
    }

    // Cùng khóa ký với SK Light (bắt buộc: quyền mở mic là quyền chữ ký).
    val ksPath = System.getenv("SKL_KEYSTORE")
    val ksPass = System.getenv("SKL_PASS")
    signingConfigs {
        if (ksPath != null && ksPass != null && file(ksPath).exists()) {
            create("fixed") {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = "sklink"
                keyPassword = ksPass
            }
        }
    }
    buildTypes {
        release {
            signingConfigs.findByName("fixed")?.let { signingConfig = it }
                ?: run { signingConfig = signingConfigs.getByName("debug") }
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}
