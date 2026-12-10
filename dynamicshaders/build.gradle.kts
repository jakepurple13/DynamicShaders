import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.dokka)
    alias(libs.plugins.mavenPublish)
}

val generateSampleShaders = tasks.register<GenerateShaderSources>("generateSampleShaders") {
    shaders.from(rootProject.fileTree("shaders"))
    packageName.set("com.programmersbox.dynamicshaders")
    visibility.set("internal")
    outputDir.set(layout.buildDirectory.dir("generated/sampleShaders"))
}

kotlin {
    explicitApi()

    android {
        namespace = "com.programmersbox.dynamicshaders"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions { jvmTarget = JvmTarget.JVM_11 }
        // commonTest also runs on devices: Android 13+ exercises RuntimeShader and
        // Android 12 and lower exercises the Rust OpenGL renderer.
        withDeviceTestBuilder { sourceSetTreeName = "test" }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }

    jvm()
    iosArm64()
    iosSimulatorArm64()
    // binaries.executable() makes webpack bundle the Skiko runtime for the browser pixel tests
    // (CMP-4906). The published artifacts are still klibs.
    js {
        browser()
        binaries.executable()
    }
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        browser()
        binaries.executable()
    }

    // Everything except Android renders with Skia.
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("skiko") {
                withJvm()
                group("ios") { withIos() }
                group("web") {
                    withJs()
                    withWasmJs()
                }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.ui)
        }
        androidMain.dependencies {
            api(project(":dynamicshaders-gl"))
        }
        commonTest {
            kotlin.srcDir(generateSampleShaders.map { it.outputDir })
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
            implementation(libs.compose.ui.test)
        }
        jvmTest.dependencies {
            implementation(compose.desktop.currentOs)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
            implementation(libs.androidx.test.ext.junit)
            implementation(libs.androidx.compose.ui.test.manifest)
        }
    }
}

dokka {
    moduleName.set("dynamicshaders")
    dokkaSourceSets.configureEach {
        includes.from("Module.md")
    }
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates(artifactId = "dynamicshaders")
    pom {
        name.set("DynamicShaders")
        description.set(
            "Run one AGSL/SkSL shader on Android, iOS, desktop and web with Compose Multiplatform. " +
                "Android 7-12 use a Rust OpenGL ES fallback.",
        )
    }
}

// The library has no Compose resources. The Compose plugin still registers a copy task for the
// Android device tests and leaves its output unset, which fails validation; skip it.
tasks.matching { it.name.endsWith("ComposeResourcesToAndroidAssets") }.configureEach { enabled = false }
