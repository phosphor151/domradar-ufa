plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Адрес, откуда приложение скачивает свежий список ЖК (JSON, который готовит collector/).
// Пока источник не подключён — пусто, и приложение показывает встроенные данные.
val feedUrl: String = (findProperty("domradar.feedUrl") as String?) ?: ""

android {
    namespace = "ru.domradar.ufa"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "ru.domradar.ufa"
        minSdk = 26
        targetSdk = 37
        versionCode = 8
        versionName = "0.7.0"

        buildConfigField("String", "FEED_URL", "\"$feedUrl\"")
        // Карта (MapLibre) тянет нативные библиотеки: оставляем телефоны (ARM) и эмулятор (x86_64).
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Подписываем тем же ключом, что и прежние APK: новая версия ставится поверх старой без ошибок.
            signingConfig = signingConfigs.getByName("debug")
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

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.maplibre.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
