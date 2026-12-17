import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// CI passes the run number so every APK has an increasing version code.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

// CI builds from branches other than main install beside the released app instead of replacing it.
val devBuild = System.getenv("DRILLCALC_DEV") == "true"
val refresh = devBuild && System.getenv("GITHUB_REF") == "refs/heads/ui-refresh"

// CI builds the APK unsigned and signs it in a job of its own, so the code that is built never shares a runner with a
// signing key (see .github/workflows/android.yml).
val unsigned = System.getenv("DRILLCALC_UNSIGNED") == "true"

// The permanent release key (see README → "Release signing"), for a release built on the owner's own machine. Without
// it a build falls back to the debug key.
val keystorePath: String? = System.getenv("DRILLCALC_KEYSTORE")?.takeIf { it.isNotBlank() && file(it).exists() }

android {
    namespace = "com.drillcalc.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.drillcalc.app"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.1.$buildNumber"
        manifestPlaceholders["appLabel"] = when {
            refresh -> "DrillCalc Refresh"
            devBuild -> "DrillCalc β"
            else -> "DrillCalc"
        }
    }

    signingConfigs {
        // Branch builds are signed with a key kept in the repository so each one installs over the last.
        create("dev") {
            storeFile = file("dev.keystore")
            storePassword = "android"
            keyAlias = "drillcalc-dev"
            keyPassword = "android"
        }
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("DRILLCALC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DRILLCALC_KEY_ALIAS")
                keyPassword = System.getenv("DRILLCALC_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".refresh"
            manifestPlaceholders["appLabel"] = "DrillCalc Refresh"
        }
        release {
            if (devBuild) applicationIdSuffix = if (refresh) ".refresh" else ".dev"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (unsigned) null else signingConfigs.getByName(
                when {
                    devBuild -> "dev"
                    keystorePath != null -> "release"
                    else -> "debug"
                },
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            // Screenshot tests (ScreenshotTest) write PNGs to app/build/screenshots
            all { it.systemProperty("roborazzi.test.record", "true") }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":ui"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
