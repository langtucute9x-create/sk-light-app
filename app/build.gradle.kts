plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "vn.sklight.app"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    defaultConfig {
        applicationId = "vn.sklight.app"
        minSdk = 26
        targetSdk = 34
        versionCode = providers.gradleProperty("skl.versionCode").get().toInt()          // số phiên bản chung cho Android và iPhone: gradle.properties
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionName = providers.gradleProperty("skl.versionName").get()
        // 1.4.263: mã băm SHA-256 của mật khẩu chế độ nghiên cứu, lấy từ khoá bí mật SK_DEV_HASH của máy dựng; không ghi mật khẩu trong kho
        buildConfigField("String", "DEV_HASH", "\"" + (System.getenv("SK_DEV_HASH") ?: "").filter { it.isLetterOrDigit() } + "\"")
    }

    // Hai bản: "full" = bản tải ngoài (APK, đủ tính năng như trước); "play" = bản lên CH Play: bỏ Hỗ trợ tiếp cận, tự cập nhật,
    // quyền xem mức sử dụng; đọc màn hình app bản đồ và chia đôi màn hình nhờ app SK Light Plus (module plus) nếu máy có cài.
    flavorDimensions += "dist"
    productFlavors {
        create("full") { dimension = "dist"; buildConfigField("boolean", "PLAY", "false") }
        create("play") { dimension = "dist"; buildConfigField("boolean", "PLAY", "true"); targetSdk = 36 }   // CH Play bắt buộc targetSdk mới
    }

    // Co khoa rieng (GitHub Secrets) thi ky bang khoa do, khong thi dung khoa debug.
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
    sourceSets.getByName("androidTest").assets.srcDir("../shared/src/commonTest/resources")      // moc-lenh.txt
    buildFeatures { compose = true; buildConfig = true }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    implementation(project(":shared"))
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.car.app:app:1.4.0")       // Android Auto (CarUi.kt)
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.zxing:core:3.5.3")
    // 1.4.241: dựng xe 3D ở trang Trạng thái xe trực tiếp (Car3D.kt)
    implementation("com.google.android.filament:filament-android:1.56.0")
    implementation("com.google.android.filament:gltfio-android:1.56.0")
    implementation("com.google.android.filament:filament-utils-android:1.56.0")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
}
