plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
}

// Phần dùng chung cho app Android và iPhone. Không dùng gì của riêng Android ở commonMain.
kotlin {
    android {
        namespace = "vn.sklight.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
        compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
    }
    jvm()                                   // để chạy kiểm thử phần chung ngay trên máy tính Windows
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework { baseName = "Shared"; isStatic = true }
    }
    sourceSets {
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
