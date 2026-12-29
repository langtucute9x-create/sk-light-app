plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "vn.sklight.driver"
    compileSdk = 36

    defaultConfig {
        applicationId = "vn.sklight.driver"
        minSdk = 29
        targetSdk = 36
        versionCode = 52
        versionName = "0.9.5-thu"
        // Bản thường chỉ đóng gói cho chip ARM (điện thoại, màn hình xe). Máy ảo thử nghiệm trên GitHub là x86_64: đặt biến EMU=1 để thêm.
        ndk { abiFilters += if (System.getenv("ABI") != null) listOf(System.getenv("ABI")) else if (System.getenv("EMU") != null) listOf("arm64-v8a", "armeabi-v7a", "x86_64") else listOf("arm64-v8a", "armeabi-v7a") }
    }

    // Hai ban: full = APK tai ngoai (co tu cap nhat), play = CH Play (khong tu cap nhat, khong quyen cai APK)
    flavorDimensions += "dist"
    productFlavors {
        create("full") { dimension = "dist"; buildConfigField("boolean", "PLAY", "false") }
        create("play") { dimension = "dist"; buildConfigField("boolean", "PLAY", "true") }
    }
    buildFeatures { buildConfig = true }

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
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += "tflite" }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

// Mô hình nhận diện det.tflite không nằm trong kho (GitHub Actions tải lúc build, xem .github/workflows/build.yml).
// Build trên máy mà thiếu tệp thì APK chạy được nhưng báo "không chạy được bộ nhận diện" (0.7.3 / 0.7.4 build tay 14/12): chặn luôn.
val kiemMoHinh by tasks.registering {
    val f = file("src/main/assets/det.tflite")
    doLast {
        if (!f.exists() || f.length() < 1_000_000L)
            throw GradleException("Thiếu app/src/main/assets/det.tflite (mô hình nhận diện). Tải efficientdet_lite0 int8 theo .github/workflows/build.yml rồi build lại.")
    }
}
tasks.named("preBuild") { dependsOn(kiemMoHinh) }

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.lifecycle:lifecycle-service:2.8.4")
    // Nhan luong RTSP tu camera hanh trinh Wi-Fi (Media3, giay phep Apache-2.0)
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-rtsp:1.4.1")
    // Nhan dien vat the chay tren may (MediaPipe Tasks, giay phep Apache-2.0)
    implementation("com.google.mediapipe:tasks-vision:0.10.29")
    // Chay mo hinh nhan lan (ONNX Runtime, giay phep MIT). Mo hinh lan32.onnx khong nam trong kho; thieu thi app van chay, chi khong co vach lan.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.32.0")
}
