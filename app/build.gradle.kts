import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    // Hilt / Room 编译器由 kapt 处理；不再使用 androidx.room Gradle 插件，
    // 避免「插件要求 room { schemaDirectory }」与手动 kapt(room-compiler) 重复配置。
    id("org.jetbrains.kotlin.kapt")
    id("com.google.dagger.hilt.android")
}

// 读取正式签名密钥配置（keystore.properties 与 release.keystore 均不进版本库/源码包）
val keystoreProps = Properties().apply {
    val f = rootProject.file("app/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.example.memonow"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.memonow"
        minSdk = 26
        targetSdk = 35
        // 版本号规则（完整版见项目根目录 PROJECT_RULES.md 第四部分）：
        // 顺序递增，两位小数逢 9 进一：1.09→1.10→1.11…1.19→1.20；打包不覆盖旧包。
        // versionCode 每次 +1；versionName 是唯一事实来源，关于页读 BuildConfig.VERSION_NAME，
        // HTML 原型已于 2026-12-16 弃用，不需要同步；不要在别处硬编码版本号。
        versionCode = 21
        versionName = "1.11"

        // 包体积优化（v1.04）：OCR 引擎（ML Kit）会为 4 种 CPU 架构各打一份 .so，
        // 其中 x86 / x86_64 仅电脑模拟器使用，真机用不到却占约 22MB。
        // 只保留两种 arm 架构：arm64-v8a（绝大多数现代手机）+ armeabi-v7a（少数老机型），
        // 不影响任何功能，APK 体积从约 54MB 降到约 32MB。
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    // 正式发布签名：用开发者专属密钥，替代 debug 公用调试密钥
    signingConfigs {
        create("release") {
            storeFile = rootProject.file("app/${keystoreProps.getProperty("storeFile")}")
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        // 启用 BuildConfig：关于页直接读 VERSION_NAME，版本只改 defaultConfig 一处
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    // 持久化
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    kapt("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.1")

    // 调度（P6 用到）
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // 依赖注入
    implementation("com.google.dagger:hilt-android:2.51.1")
    kapt("com.google.dagger:hilt-compiler:2.51.1")
    implementation("androidx.hilt:hilt-navigation-compose:1.2.0")

    // 协程 & 序列化
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    // 设备端 OCR（P2/P3 用到）
    // 版本已按 Google Maven 实际发布坐标核对：text-recognition 只发布到 16.0.x，
    // 不存在 19.0.0（19.x 是 play-services-mlkit-text-recognition 的版本号，不是这个 artifact）。
    // 两个构件统一 16.0.1，避免混入不同传递依赖版本。
    // TextRecognition / ChineseTextRecognizerOptions / InputImage 均由它们传递引入。
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")
    // 原本还接了 ML Kit Entity Extraction（16.0.0-beta1）做语义双路校验。
    // 该 beta 构件与它的 API 名称在本环境无法联网/编译核对，是首次 Sync 与编译的
    // 最大不确定点，故改为「纯本机语义抽取」（见 intake/EntityExtractor.kt）：
    // 字段覆盖由 extraction/TextParser.kt 全量承担，行为不依赖任何 beta 构件。
    // 真机跑通后如需恢复 ML Kit 语义模型，只需改 EntityExtractor 一个文件并加回此依赖。

    // AndroidX Core（P8 查询通知监听是否已授权）
    implementation("androidx.core:core-ktx:1.13.1")
}

kapt {
    correctErrorTypes = true
}
