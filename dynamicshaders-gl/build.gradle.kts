import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject

plugins {
    alias(libs.plugins.androidLibrary)
    alias(libs.plugins.dokka)
    alias(libs.plugins.mavenPublish)
}

android {
    namespace = "com.programmersbox.dynamicshaders.gl"
    compileSdk = libs.versions.android.compileSdk.get().toInt()
    ndkVersion = libs.versions.android.ndk.get()

    defaultConfig {
        minSdk = libs.versions.android.minSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Keeps NativeBridge and its native methods in apps that use R8.
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlin.test)
}

/**
 * Builds the Rust crate in `rust/` for every Android ABI and lays the `.so` files out the way
 * `jniLibs` expects. People who use the library get these prebuilt inside the AAR; only
 * building this module needs Rust (`rustup target add` for the four targets below) and the NDK.
 */
abstract class CargoBuildTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val crateDir: DirectoryProperty

    @get:Input
    abstract val ndkDir: Property<String>

    @get:Input
    abstract val minSdk: Property<Int>

    @get:Input
    abstract val cargo: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @get:Inject
    abstract val exec: ExecOperations

    private data class Abi(val name: String, val triple: String, val clangPrefix: String)

    private val abis = listOf(
        Abi("arm64-v8a", "aarch64-linux-android", "aarch64-linux-android"),
        Abi("armeabi-v7a", "armv7-linux-androideabi", "armv7a-linux-androideabi"),
        Abi("x86", "i686-linux-android", "i686-linux-android"),
        Abi("x86_64", "x86_64-linux-android", "x86_64-linux-android"),
    )

    @TaskAction
    fun build() {
        val os = System.getProperty("os.name").lowercase()
        val host = when {
            "mac" in os -> "darwin-x86_64"
            "windows" in os -> "windows-x86_64"
            else -> "linux-x86_64"
        }
        val exe = if ("windows" in os) ".cmd" else ""
        val toolchain = File(ndkDir.get(), "toolchains/llvm/prebuilt/$host/bin")
        require(toolchain.isDirectory) { "NDK toolchain not found at $toolchain. Install NDK ${ndkDir.get()}." }

        val crate = crateDir.get().asFile
        val out = outputDir.get().asFile.apply { deleteRecursively(); mkdirs() }
        for (abi in abis) {
            val envKey = abi.triple.uppercase().replace('-', '_')
            val stderr = ByteArrayOutputStream()
            val result = exec.exec {
                workingDir = crate
                commandLine(cargo.get(), "build", "--release", "--lib", "--target", abi.triple)
                // IDEs often start Gradle without ~/.cargo/bin on PATH; cargo needs rustc next to it.
                File(cargo.get()).parentFile?.let { bin ->
                    environment("PATH", bin.path + File.pathSeparator + System.getenv("PATH").orEmpty())
                }
                environment("CARGO_TARGET_${envKey}_LINKER", File(toolchain, "${abi.clangPrefix}${minSdk.get()}-clang$exe").path)
                environment("CARGO_TARGET_${envKey}_AR", File(toolchain, "llvm-ar$exe").path)
                // 16 KB page alignment, required by Google Play for apps targeting Android 15+.
                environment("CARGO_TARGET_${envKey}_RUSTFLAGS", "-C link-arg=-Wl,-z,max-page-size=16384")
                errorOutput = stderr
                isIgnoreExitValue = true
            }
            if (result.exitValue != 0) {
                throw GradleException(
                    "cargo build failed for ${abi.triple}. If the target is missing, run:\n" +
                        "  rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android\n\n" +
                        stderr.toString(),
                )
            }
            val so = File(crate, "target/${abi.triple}/release/libdynamic_shaders.so")
            so.copyTo(File(out, "${abi.name}/libdynamic_shaders.so"), overwrite = true)
        }
    }
}

fun findCargo(): String {
    providers.gradleProperty("dynamicshaders.cargo").orNull?.let { return it }
    val localProps = rootProject.file("local.properties")
    if (localProps.exists()) {
        val props = Properties().apply { localProps.inputStream().use { load(it) } }
        props.getProperty("rust.cargo")?.let { return it }
    }
    val home = File(System.getProperty("user.home"), ".cargo/bin/cargo")
    return if (home.exists()) home.path else "cargo"
}

val cargoBuild = tasks.register<CargoBuildTask>("cargoBuild") {
    group = "build"
    description = "Builds libdynamic_shaders.so for all Android ABIs"
    crateDir.set(layout.projectDirectory.dir("rust"))
    ndkDir.set(androidComponents.sdkComponents.ndkDirectory.map { it.asFile.path })
    minSdk.set(libs.versions.android.minSdk.get().toInt())
    cargo.set(findCargo())
    outputDir.set(layout.buildDirectory.dir("rustJniLibs"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(cargoBuild, CargoBuildTask::outputDir)
        // Instrumented tests compile every sample shader on the device's real GL driver.
        variant.androidTest?.sources?.assets?.addStaticSourceDirectory(rootProject.file("shaders").path)
    }
}

dokka {
    moduleName.set("dynamicshaders-gl")
}

mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent) signAllPublications()
    coordinates(artifactId = "dynamicshaders-gl")
    pom {
        name.set("DynamicShaders GL")
        description.set("OpenGL ES 2.0 fallback renderer for DynamicShaders on Android 7-12, written in Rust.")
    }
}
