plugins {
    alias(libs.plugins.kotlinJvm)
    alias(libs.plugins.kotlinAllOpen)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinxBenchmark)
}

// JMH needs benchmark classes to be open.
allOpen {
    annotation("org.openjdk.jmh.annotations.State")
}

val generateSampleShaders = tasks.register<GenerateShaderSources>("generateSampleShaders") {
    shaders.from(rootProject.fileTree("shaders"))
    packageName.set("com.programmersbox.dynamicshaders.benchmarks")
    visibility.set("internal")
    outputDir.set(layout.buildDirectory.dir("generated/sampleShaders"))
}

sourceSets.main {
    kotlin.srcDir(generateSampleShaders.map { it.outputDir })
}

dependencies {
    implementation(project(":dynamicshaders"))
    implementation(compose.desktop.currentOs)
    implementation(libs.kotlinx.benchmark.runtime)
}

benchmark {
    targets {
        register("main")
    }
    configurations {
        named("main") {
            warmups = 3
            iterations = 5
            iterationTime = 1
            iterationTimeUnit = "s"
            outputTimeUnit = "us"
            mode = "avgt"
            reportFormat = "json"
        }
        // A fast run for pull requests: proves the benchmarks work, numbers are rough.
        register("smoke") {
            warmups = 1
            iterations = 2
            iterationTime = 300
            iterationTimeUnit = "ms"
            outputTimeUnit = "us"
            mode = "avgt"
            reportFormat = "json"
        }
    }
}
