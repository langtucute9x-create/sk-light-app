plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

// Phần dùng chung cho app Android và iPhone. Không dùng gì của riêng Android ở commonMain.
kotlin {
    android {
        namespace = "vn.sklight.shared"
        compileSdk { version = release(37) { minorApiLevel = 1 } }
        minSdk = 26
        androidResources { enable = true }
        compilerOptions { jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17 }
    }
    jvm()                                   // để chạy kiểm thử phần chung ngay trên máy tính Windows
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework { baseName = "SKLightUi"; isStatic = true; binaryOption("bundleId", "vn.sklight.ui") }
    }
    sourceSets {
        commonMain.dependencies {
            api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
            api("org.jetbrains.compose.runtime:runtime:1.13.0")
            api("org.jetbrains.compose.foundation:foundation:1.13.0")
            api("org.jetbrains.compose.ui:ui:1.13.0")
            api("org.jetbrains.compose.material3:material3:1.13.0")
            api("org.jetbrains.compose.material:material-icons-extended:1.7.3")
            api("org.jetbrains.compose.components:components-resources:1.13.0")
        }
        commonTest.dependencies { implementation(kotlin("test")); implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2") }
    }
}

compose.resources { publicResClass = true; packageOfResClass = "vn.sklight.app.res"; generateResClass = always }
