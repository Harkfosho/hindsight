import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sqldelight)
    alias(libs.plugins.skie)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    jvmToolchain(21)
    jvm()

    // Android: the shared core as an Android library for androidApp (Compose UI + Gemini Nano).
    android {
        namespace = "dev.harkirat.hindsight.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

    // Apple targets: the iOS app (device + Apple-silicon simulator) and the macOS eval CLI.
    val xcframework = XCFramework("Shared")
    listOf(iosArm64(), iosSimulatorArm64(), macosArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            // Keep DWARF debug info so App Store uploads get a dSYM for Shared.framework.
            freeCompilerArgs += "-g"
            xcframework.add(this)
        }
    }

    compilerOptions {
        allWarningsAsErrors.set(true)
        optIn.addAll(
            "kotlin.time.ExperimentalTime",
            "kotlin.uuid.ExperimentalUuidApi",
        )
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.sqldelight.coroutines)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmMain.dependencies {
            implementation(libs.sqldelight.sqlite.driver)
        }
        androidMain.dependencies {
            implementation(libs.sqldelight.android.driver)
        }
        appleMain.dependencies {
            implementation(libs.sqldelight.native.driver)
        }
    }
}

sqldelight {
    databases {
        create("HindsightDatabase") {
            packageName.set("dev.harkirat.hindsight.db")
        }
    }
    linkSqlite.set(true)
}

// Command-line evaluation on the JVM with deterministic fakes (what CI runs).
tasks.register<JavaExec>("runEval") {
    group = "verification"
    description = "Runs the evaluation suite with the hashing embedder and the extractive baseline model."
    val jvmCompilation = kotlin.jvm().compilations.getByName("main")
    dependsOn(jvmCompilation.compileTaskProvider)
    classpath(jvmCompilation.output.allOutputs, jvmCompilation.runtimeDependencyFiles)
    mainClass.set("dev.harkirat.hindsight.eval.EvalMainKt")
    workingDir = rootProject.projectDir
    args = listOf("eval/dataset.json", "eval/results/ci-fakes.md")
}
