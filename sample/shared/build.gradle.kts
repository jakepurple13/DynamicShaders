import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

val generateSampleShaders = tasks.register<GenerateShaderSources>("generateSampleShaders") {
    shaders.from(rootProject.fileTree("shaders"))
    packageName.set("com.programmersbox.dynamicshaders.sample")
    visibility.set("public")
    outputDir.set(layout.buildDirectory.dir("generated/sampleShaders"))
}

kotlin {
    android {
        namespace = "com.programmersbox.dynamicshaders.sample.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach {
        it.binaries.framework {
            baseName = "SampleShared"
            isStatic = true
        }
    }

    jvm()
    js { browser() }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs { browser() }

    sourceSets {
        commonMain {
            kotlin.srcDir(generateSampleShaders.map { it.outputDir })
            dependencies {
                api(project(":dynamicshaders"))
                implementation(libs.compose.runtime)
                implementation(libs.compose.foundation)
                implementation(libs.compose.ui)
                implementation(libs.compose.material3)
            }
        }
    }
}
