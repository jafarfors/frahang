import java.util.Properties

val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
}

android {
    // namespace — имя пакета в коде, оно не меняется. applicationId — имя приложения в Google Play (com.example там не принимают)
    namespace = "com.example.mypersiandictyak"
    // Google Play с 31.08.2026 принимает только приложения для Android 16 (API 36)
    compileSdk = 36

    defaultConfig {
        applicationId = "com.frahang.dictionary"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.0.2"

        // Адрес Supabase и ключи берутся из local.properties (в git не попадает), см. local.properties.example.
        // Без них приложение собирается и работает без аккаунтов: только словарь на телефоне
        fun secret(name: String) = (localProps.getProperty(name) ?: System.getenv(name) ?: "").trim()
        buildConfigField("String", "SUPABASE_URL", "\"${secret("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_ANON_KEY", "\"${secret("SUPABASE_ANON_KEY")}\"")
        buildConfigField("String", "HCAPTCHA_SITE_KEY", "\"${secret("HCAPTCHA_SITE_KEY")}\"")
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${secret("GOOGLE_WEB_CLIENT_ID")}\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    // Ключ загрузки для Google Play: файл keystore.properties рядом с проектом (в git не попадает).
    // Пока его нет, release-сборка подписывается отладочным ключом, и в Google Play её загрузить нельзя
    val keystoreFile = rootProject.file("keystore.properties")
    signingConfigs {
        if (keystoreFile.exists()) {
            val p = Properties().apply { keystoreFile.inputStream().use { load(it) } }
            create("upload") {
                storeFile = rootProject.file(p.getProperty("storeFile"))
                storePassword = p.getProperty("storePassword")
                keyAlias = p.getProperty("keyAlias")
                keyPassword = p.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = if (keystoreFile.exists()) signingConfigs.getByName("upload") else signingConfigs.getByName("debug")
            // R8: меньше размер и быстрее запуск
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
        isCoreLibraryDesugaringEnabled = true // java.time на Android 7
    }
    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Две сборки: play — полная (аккаунты, предложения, рейтинг), rustore — без аккаунтов.
    // RuStore (§5.2 правил, 152-ФЗ) запрещает хранить личные данные граждан РФ вне России, а аккаунты лежат в Supabase за её пределами.
    // В rustore-версии: словарь, поиск, справка, настройки и избранное на самом телефоне; личные данные не собираются
    flavorDimensions += "store"
    productFlavors {
        create("play") {
            dimension = "store"
            buildConfigField("boolean", "ACCOUNTS", "true")
        }
        create("rustore") {
            dimension = "store"
            buildConfigField("boolean", "ACCOUNTS", "false")
        }
    }

}

dependencies {
    // Core Android
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation("androidx.appcompat:appcompat:1.7.0") // смена языка интерфейса
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation("androidx.compose.material:material-icons-extended")
    // Капча при регистрации и входе по паролю (Supabase Auth → Bot and Abuse Protection)
    implementation("com.github.hCaptcha.hcaptcha-android-sdk:sdk:5.1.0")

    // Navigation + ViewModel
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    // Supabase Kotlin SDK
    val supabaseVersion = "3.1.4"
    val ktorVersion = "3.1.2"
    implementation(platform("io.github.jan-tennert.supabase:bom:$supabaseVersion"))
    implementation("io.github.jan-tennert.supabase:postgrest-kt")
    implementation("io.github.jan-tennert.supabase:auth-kt")
    implementation("io.github.jan-tennert.supabase:storage-kt")
    implementation("io.ktor:ktor-client-okhttp:$ktorVersion") // свой DNS: IPv4 первым

    // Загрузка аватара по URL
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("dev.chrisbanes.haze:haze:1.6.10")

    // Google Sign-In (Credential Manager)
    implementation("androidx.credentials:credentials:1.3.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.3.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Test dependencies
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
