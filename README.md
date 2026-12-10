# DynamicShaders

[![CI](https://github.com/jakepurple13/DynamicShaders/actions/workflows/ci.yml/badge.svg)](https://github.com/jakepurple13/DynamicShaders/actions/workflows/ci.yml)
[![Maven Central](https://img.shields.io/maven-central/v/io.github.jakepurple13/dynamicshaders)](https://central.sonatype.com/artifact/io.github.jakepurple13/dynamicshaders)
[![Demo](https://img.shields.io/badge/demo-live-7c5cff)](https://jakepurple13.github.io/DynamicShaders/demo/)

Write one AGSL/SkSL shader and draw it on **Android, iOS, desktop and web** with Compose Multiplatform. You add one dependency and nothing else: no Rust, NDK or ProGuard rules.

| Platform | Renderer |
|---|---|
| Android 13+ | `RuntimeShader` |
| Android 7-12 | Rust OpenGL ES 2.0 renderer; the shader is translated to GLSL ES 1.00 |
| iOS, desktop (JVM), web (JS, Wasm) | Skia `RuntimeEffect` |

**[Live demo](https://jakepurple13.github.io/DynamicShaders/demo/)** · **[Docs](https://jakepurple13.github.io/DynamicShaders/)** · **[API](https://jakepurple13.github.io/DynamicShaders/api/dynamicshaders/)**

To try your own shader, open the demo's **Editor** and paste it in. It makes a control for each uniform the shader declares, points errors to their line, and gives you a link to share the shader.

## Install

```kotlin
// commonMain (or an Android module)
implementation("io.github.jakepurple13:dynamicshaders:<version>")
```

## Use

```kotlin
DynamicShader(
    shader = """
        uniform float uTime;
        uniform float2 uResolution;
        uniform float3 uTint;

        half4 main(float2 fragCoord) {
            float2 uv = fragCoord / uResolution;
            float wave = 0.5 + 0.5 * sin(uTime * 2.0 + uv.x * 10.0);
            return half4(half3(uTint * wave), 1.0);
        }
    """,
    uniforms = mapOf("uTint" to ShaderUniform.rgb(Color.Cyan)),
    modifier = Modifier.fillMaxSize(),
    onError = { println(it) },
)
```

- `uTime` and `uResolution` are set for you when the shader declares them.
- `fragCoord` is in pixels from the top-left corner on every platform.
- Return premultiplied color.
- Write float literals as `1.0`, not `1`. The Android 7-12 renderer needs this.
- `backend = ShaderBackend.OpenGL` shows on any Android device what Android 7-12 users will see.

The [docs](https://jakepurple13.github.io/DynamicShaders/) cover the shader rules, uniforms and how the renderers work.

## For AI coding agents

The repository includes material that helps agents use the library correctly:

- [`skills/dynamic-shaders/SKILL.md`](skills/dynamic-shaders/SKILL.md): an agent skill with the API, shader rules, error messages and their fixes.
- Claude Code plugin: `/plugin marketplace add jakepurple13/DynamicShaders`, then `/plugin install dynamic-shaders@dynamic-shaders`.
- [`llms.txt`](https://jakepurple13.github.io/DynamicShaders/llms.txt) and [`llms-full.txt`](https://jakepurple13.github.io/DynamicShaders/llms-full.txt) on the docs site.
- [`AGENTS.md`](AGENTS.md) for agents working on this repository.

## Building from source

You need JDK 21, Rust with the Android targets, and the NDK version in `gradle/libs.versions.toml`.

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi i686-linux-android x86_64-linux-android
./gradlew :dynamicshaders:jvmTest
./gradlew :sample:desktopApp:run
```

See [`AGENTS.md`](AGENTS.md) for every test and benchmark command.

## License

Apache 2.0. See [LICENSE](LICENSE).
