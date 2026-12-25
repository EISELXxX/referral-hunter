plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "dev.referralhunter.catcher"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.referralhunter.catcher"
        minSdk = 30
        targetSdk = 36
        versionCode = 11
        versionName = "0.9.0"

        // Чтение снимков занимает место для каждого вида процессора, а нужен один: у телефонов он 64-битный.
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        release {
            // Меньше и плавнее отладочной сборки.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Личная установка: ключ тот же, что у 0.1.0, поэтому обновление сохранит записи.
            // Для публикации понадобится отдельный ключ.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
    }

    // Так APK меньше почти вдвое.
    packaging.jniLibs.useLegacyPackaging = true

    // Лицензии шрифта и Tesseract должны лежать и внутри APK.
    sourceSets["main"].assets.directories.add("../licenses")

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxParallelForks = 3
            // Тесты сверяют приложение с ботом. Без этих строк Gradle не заметит, что его файлы изменились.
            it.inputs.files(
                "../../shared/cases.json",
                "../../bot/src/referral_hunter/services.py",
                "../../bot/src/referral_hunter/safety.py",
            ).withPathSensitivity(PathSensitivity.NONE)
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.12.4")
    implementation("androidx.compose.material3:material3")
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")

    testImplementation("junit:junit:4.13.2")
    // Экраны рисуются прямо на ПК, без телефона и эмулятора.
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation(composeBom)
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
