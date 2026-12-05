import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeSimulatorTest

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    iosArm64()
    iosSimulatorArm64()

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        // The engine keeps the folders AGENTS.md and tools/ name: they are the common source sets.
        commonMain {
            kotlin.srcDir("src/main/kotlin")
            resources.srcDir("src/main/resources")
            dependencies {
                api(libs.kotlinx.serialization.json)
            }
        }
        commonTest {
            kotlin.srcDir("src/test/kotlin")
            resources.srcDir("src/test/resources")
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    testLogging {
        events("passed", "failed")
        showStandardStreams = providers.gradleProperty("showOutput").isPresent
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// CI and AGENTS.md run the engine tests as :core:test.
tasks.register("test") {
    group = "verification"
    description = "Runs the engine tests on the JVM."
    dependsOn("jvmTest")
}

// An iOS test binary reads resources from its own folder (NSBundle.mainBundle), so the engine's resource tree
// goes beside it, as it goes into the app bundle.
val iosTestResources = tasks.register<Copy>("copyIosSimulatorArm64TestResources") {
    dependsOn("linkDebugTestIosSimulatorArm64")
    from("src/main/resources", "src/test/resources")
    into(layout.buildDirectory.dir("bin/iosSimulatorArm64/debugTest"))
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    dependsOn(iosTestResources)
    providers.gradleProperty("iosSimulator").orNull?.let { device.set(it) }
}
