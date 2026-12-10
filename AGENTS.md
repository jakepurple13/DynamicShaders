# AGENTS.md

Guidance for AI coding agents working **on this repository**. To *use* the library in an app,
read `skills/dynamic-shaders/SKILL.md` instead.

## What this is

DynamicShaders runs one AGSL/SkSL shader on Android, iOS, desktop and web with Compose
Multiplatform. Android 7-12 have no runtime shader API, so a Rust renderer translates the
shader to GLSL ES 1.00 and draws it with OpenGL ES 2.0.

## Layout

| Path | What |
|---|---|
| `dynamicshaders/` | The KMP library (`io.github.jakepurple13:dynamicshaders`). `commonMain` holds the API (`DynamicShader`, `ShaderUniform`, `ShaderSource`). `skikoMain` (jvm, ios, js, wasmJs) uses Skia `RuntimeEffect`. `androidMain` uses `RuntimeShader` on API 33+ and `dynamicshaders-gl` below that. |
| `dynamicshaders-gl/` | Android library (`io.github.jakepurple13:dynamicshaders-gl`) with `GlShaderRenderer` and `GlShaderView` (TextureView + EGL thread). |
| `dynamicshaders-gl/rust/` | Rust crate: `translate.rs` (AGSL to GLSL, pure, host-testable), `renderer.rs` (GLES2), `bridge.rs` (JNI via `RegisterNatives`). |
| `shaders/*.agsl` | Sample shaders. Single source of truth: Rust tests read them, and `buildSrc/GenerateShaderSources` turns them into a Kotlin `SampleShaders` object for tests, samples and benchmarks. |
| `sample/` | Demo app: `shared` (UI), `androidApp`, `desktopApp`, `webApp`; `iosApp/` is the Xcode project. |
| `benchmarks/jvm`, `benchmarks/android` | kotlinx-benchmark (Skia) and androidx microbenchmark (Rust GL). |
| `site/` | GitHub Pages content; `scripts/build-site.sh` adds the demo, API docs and benchmarks. |
| `skills/dynamic-shaders/SKILL.md` | Agent skill for library users; also served as `llms-full.txt`. |

## Commands

```bash
# Rust: fast and does not need Gradle
(cd dynamicshaders-gl/rust && cargo fmt --check && cargo clippy --all-targets -- -D warnings && cargo test)

# Library tests
./gradlew :dynamicshaders:jvmTest                     # real Skia pixel tests, fastest
./gradlew :dynamicshaders:iosSimulatorArm64Test       # macOS only
./gradlew :dynamicshaders:wasmJsBrowserTest :dynamicshaders:jsBrowserTest
./gradlew :dynamicshaders-gl:connectedDebugAndroidTest :dynamicshaders:connectedAndroidDeviceTest   # device or emulator

# Minified release smoke test (R8 + JNI binding)
./gradlew :sample:androidApp:assembleRelease && scripts/smoke-test-release.sh

# Run the demo
./gradlew :sample:desktopApp:run
./gradlew :sample:webApp:wasmJsBrowserDevelopmentRun
```

Building anything Android compiles the Rust crate. You need `rustup target add
aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android` and the
NDK version in `gradle/libs.versions.toml`. Gradle looks for `cargo` in
`-Pdynamicshaders.cargo`, then `rust.cargo` in `local.properties`, then `~/.cargo/bin`.

## Rules

- **Keep JNI in sync.** A native method changes in three places: `NativeBridge.kt`, the
  `methods()` table in `bridge.rs`, and the JNI signature string there. `consumer-rules.pro` keeps
  every `native` method of `NativeBridge`, so new ones are covered.
- **No panics across JNI.** Every `extern "system"` function in `bridge.rs` runs inside `guard`.
- **Same pixels everywhere.** A behavior change must hold on every renderer.
  `DynamicShaderRenderTest` (commonTest) runs on JVM, iOS, web and Android devices for each
  `ShaderBackend`. Add a case there for any rendering change.
- **Translator changes** need a unit test in `translate.rs`. Every sample shader must still pass
  `tests/samples.rs`, which validates the GLSL with `glslangValidator` when it is installed.
- **New sample shaders** go in `shaders/`. Declare `uTime` and `uResolution`, use float literals,
  and return premultiplied color.
- Compose UI tests must pass `animate = false` unless they drive `mainClock`.
- The public API uses `explicitApi()`. Document every public declaration.
- Keep 16 KB page alignment (`max-page-size=16384` in `dynamicshaders-gl/build.gradle.kts`). CI
  checks it.
