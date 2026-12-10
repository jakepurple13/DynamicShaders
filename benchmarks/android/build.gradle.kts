plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.androidxBenchmark)
}

android {
    namespace = "com.programmersbox.dynamicshaders.benchmarks"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.benchmark.junit4.AndroidBenchmarkRunner"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    testBuildType = "release"
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

val generateSampleShaders = tasks.register<GenerateShaderSources>("generateSampleShaders") {
    shaders.from(rootProject.fileTree("shaders"))
    packageName.set("com.programmersbox.dynamicshaders.benchmarks")
    visibility.set("internal")
    outputDir.set(layout.buildDirectory.dir("generated/sampleShaders"))
}

androidComponents {
    onVariants { variant ->
        variant.androidTest?.sources?.kotlin?.addGeneratedSourceDirectory(
            generateSampleShaders,
            GenerateShaderSources::outputDir,
        )
    }
}

dependencies {
    androidTestImplementation(project(":dynamicshaders-gl"))
    androidTestImplementation(libs.androidx.benchmark.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
