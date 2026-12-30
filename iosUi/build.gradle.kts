plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

// Giao diện iPhone. Tạm để riêng để app Android chưa phải đổi phiên bản Compose; giai đoạn 2 gộp vào shared.
kotlin {
    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework { baseName = "SKLightUi"; isStatic = true; binaryOption("bundleId", "vn.sklight.ui") }
    }
    sourceSets {
        iosMain.dependencies {
            implementation(project(":shared"))
            implementation("org.jetbrains.compose.runtime:runtime:1.13.0")
            implementation("org.jetbrains.compose.foundation:foundation:1.13.0")
            implementation("org.jetbrains.compose.ui:ui:1.13.0")
            implementation("org.jetbrains.compose.material3:material3:1.13.0")
            implementation("org.jetbrains.compose.material:material-icons-extended:1.7.3")
        }
    }
}
