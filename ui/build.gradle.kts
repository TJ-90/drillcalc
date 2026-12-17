import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.library)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
    }

    // The iPhone gets one static framework; the Swift entry in iosApp/ hosts MainViewController() from it.
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "DrillCalcUI"
            isStatic = true
        }
    }

    compilerOptions {
        optIn.add("androidx.compose.animation.ExperimentalSharedTransitionApi")
        optIn.add("androidx.compose.material3.ExperimentalMaterial3Api")
        optIn.add("androidx.compose.foundation.layout.ExperimentalLayoutApi")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":core"))
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.animation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(libs.jetbrains.lifecycle.viewmodel)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.core.ktx)
        }
    }
}

android {
    namespace = "com.drillcalc.ui"
    compileSdk = 35
    sourceSets["main"].res.srcDir("fonts/res")

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// An iOS test binary reads resources from its own folder (NSBundle.mainBundle), so the engine's resource tree goes
// beside it, as it goes into the app bundle (see core/build.gradle.kts).
val iosTestResources = tasks.register<Copy>("copyIosSimulatorArm64TestResources") {
    dependsOn("linkDebugTestIosSimulatorArm64")
    from(project(":core").file("src/main/resources"))
    into(layout.buildDirectory.dir("bin/iosSimulatorArm64/debugTest"))
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    dependsOn(iosTestResources)
    providers.gradleProperty("iosSimulator").orNull?.let { device.set(it) }
}
