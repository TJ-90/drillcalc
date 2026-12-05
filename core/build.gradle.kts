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
            // The golden cases: answered by the same code on the JVM (writeGolden) and on the iPhone (GoldenReplayTest).
            kotlin.srcDir("src/golden/kotlin")
            resources.srcDir("src/test/resources")
            dependencies {
                implementation(kotlin("test"))
            }
        }
    }
}

// AbstractTestTask, so the iOS simulator's test task shows its output with -PshowOutput too.
tasks.withType<AbstractTestTask>().configureEach {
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

// The JVM's answers to the golden cases (src/golden), which the iOS test replays and must match exactly.
val goldenDir = layout.buildDirectory.dir("golden")
val writeGolden = tasks.register<JavaExec>("writeGolden") {
    group = "verification"
    description = "Writes the JVM engine's answers to the golden cases into build/golden, for the iOS test to replay."
    val test = kotlin.jvm().compilations.getByName("test")
    classpath(test.output.allOutputs, test.runtimeDependencyFiles)
    mainClass.set("com.drillcalc.core.golden.WriteGoldenKt")
    args(goldenDir.get().asFile.absolutePath)
    outputs.dir(goldenDir)
}

// An iOS test binary reads resources from its own folder (NSBundle.mainBundle), so the engine's resource tree
// goes beside it, as it goes into the app bundle, and so do the golden files.
val iosTestResources = tasks.register<Copy>("copyIosSimulatorArm64TestResources") {
    dependsOn("linkDebugTestIosSimulatorArm64")
    from("src/main/resources", "src/test/resources")
    from(writeGolden) { into("com/drillcalc/core/golden") }
    into(layout.buildDirectory.dir("bin/iosSimulatorArm64/debugTest"))
}

tasks.withType<KotlinNativeSimulatorTest>().configureEach {
    dependsOn(iosTestResources)
    providers.gradleProperty("iosSimulator").orNull?.let { device.set(it) }
}
