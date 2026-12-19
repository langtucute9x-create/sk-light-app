plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// SK Light Plus: app phụ cài bằng APK (không lên CH Play), không có giao diện.
// Giữ dịch vụ Hỗ trợ tiếp cận để SK Light bản CH Play đọc được app bản đồ (Gofa, Vietmap, Waze) và chia đôi màn hình.
android {
    namespace = "vn.sklight.plus"
    compileSdk = 36

    defaultConfig {
        applicationId = "vn.sklight.plus"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "1.1.0"
    }

    // Ký khóa sklink (như bản APK của SK Light): SK Light kiểm tra chứng chỉ này trước khi nối (Trust.CERTS).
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
