pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "DrillCalc"

// :core  – pure-Kotlin calculation engine (formulas from the INPUT DATA sheet), unit-tested on the JVM
// :ui    – the screens, shared by Android and iPhone (Compose Multiplatform)
// :app   – the Android (Jetpack Compose) application
include(":core")
// -PcoreOnly runs the engine tests on a machine without the Android SDK: ./gradlew -PcoreOnly :core:test
if (providers.gradleProperty("coreOnly").orNull == null) {
    include(":ui")
    include(":app")
}
