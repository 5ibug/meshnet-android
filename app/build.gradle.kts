plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "net.ibug.meshnet"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "net.ibug.meshnet"
        minSdk = 26 // 与 gomobile bind -androidapi 26 一致
        targetSdk = 36
        // versionName 跟 MeshNet 主版本一致（meshnet:VERSION）；CI 在版本号没有对应 tag 时自动打 v<versionName>
        // CI 传 -PversionCode=<提交数>，本地默认 1
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = "0.6.6"
        ndk {
            abiFilters += listOf("arm64-v8a", "x86_64") // mesh.aar 只包含这两种
        }
    }

    // 正式签名：从环境变量读（CI 里来自仓库 secrets）。keystore 和密码不进仓库。
    // 没有配置时 release 用 debug 密钥签名，只能自己装着测，不能当正式包发布。
    val storePath = System.getenv("MESHNET_KEYSTORE")
    val releaseSigning = if (!storePath.isNullOrEmpty() && file(storePath).exists()) {
        signingConfigs.create("release") {
            storeFile = file(storePath)
            storePassword = System.getenv("MESHNET_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("MESHNET_KEY_ALIAS")
            keyPassword = System.getenv("MESHNET_KEY_PASSWORD")
        }
    } else {
        signingConfigs.getByName("debug")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = releaseSigning
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // Go 核心：先运行 scripts/build-core.ps1 生成
    implementation(files("libs/mesh.aar"))

    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.19.1")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")
    implementation("androidx.browser:browser:1.10.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.11.0")
}
