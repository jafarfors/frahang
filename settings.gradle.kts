pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        // Только для капчи hCaptcha: её SDK публикуется лишь на JitPack, остальное оттуда не берём
        maven("https://jitpack.io") {
            content { includeGroup("com.github.hCaptcha.hcaptcha-android-sdk") }
        }
    }
}

rootProject.name = "My Persian Dict Yak"
include(":app")