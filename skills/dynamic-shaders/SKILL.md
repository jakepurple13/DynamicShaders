---
name: dynamic-shaders
description: Use when adding, writing, or debugging GPU shaders in a Compose Multiplatform or Jetpack Compose app with the DynamicShaders library (io.github.jakepurple13:dynamicshaders), including the DynamicShader composable, ShaderUniform values, AGSL/SkSL shader code, touch-reactive or animated backgrounds, and shader errors on Android 7-12, Android 13+, iOS, desktop or web.
---

# DynamicShaders

`io.github.jakepurple13:dynamicshaders` draws one AGSL/SkSL fragment shader on Android, iOS, desktop (JVM) and web (JS and Wasm) with Compose Multiplatform. No extra setup: no Rust toolchain, NDK or ProGuard rules for the app.

| Platform | Renderer |
|---|---|
| Android 13+ | `android.graphics.RuntimeShader` |
| Android 7-12 | Rust OpenGL ES 2.0 renderer; the shader is translated to GLSL ES 1.00 |
| iOS, desktop, web | Skia `RuntimeEffect` |

## Install

```kotlin
// build.gradle.kts of the module with Compose code (commonMain for multiplatform)
dependencies {
    implementation("io.github.jakepurple13:dynamicshaders:<version>")
}
```

Find the version on Maven Central or the GitHub releases page. Android `minSdk` must be 24 or higher. The Android artifact pulls in `dynamicshaders-gl`, which ships the native libraries and its own R8 keep rules.

## Minimal use

```kotlin
import com.programmersbox.dynamicshaders.DynamicShader
import com.programmersbox.dynamicshaders.ShaderUniform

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
    onError = { error -> if (error != null) println(error) },
)
```

`DynamicShader` fills its modifier's bounds. Put it first in a `Box` to use it as a background.

## Signature

```kotlin
@Composable
fun DynamicShader(
    shader: String,                                   // or a ShaderSource
    modifier: Modifier = Modifier,
    uniforms: Map<String, ShaderUniform> = emptyMap(),
    animate: Boolean = true,                          // advance uTime every frame
    timeWrapSeconds: Float = 3600f,                   // uTime wraps to 0 here (<= 0: never)
    backend: ShaderBackend = ShaderBackend.Auto,      // Auto, RuntimeEffect, OpenGL
    onError: ((String?) -> Unit)? = null,             // message, or null once valid
)

fun shaderRendererName(backend: ShaderBackend = ShaderBackend.Auto): String
```

## Writing shaders: rules that matter

1. **Language is AGSL/SkSL, not GLSL.** The entry point is `half4 main(float2 fragCoord)`. Use `float2/3/4` or `half2/3/4`, not `vec2`. Do not write `void main()`, `gl_FragColor`, `gl_FragCoord`, `precision` or `#version`.
2. **`fragCoord` is in pixels with the origin at the top-left**, on every platform. Normalize with `fragCoord / uResolution`.
3. **Return a premultiplied color.** For alpha `a`, return `half4(rgb * a, a)`, not `half4(rgb, a)`.
4. **Write float literals with a decimal point** (`1.0`, not `1`) in float expressions. Skia accepts `1`, but the GLSL ES 1.00 fallback on Android 7-12 does not. This is the most common cause of a shader that works on new devices and fails on old ones.
5. **No child effects.** `uniform shader`, `colorFilter` and `blender` are not supported, so the library cannot sample images or composable content. It draws generated graphics only.
6. **Loops need constant bounds** (`for (int i = 0; i < 8; i++)`). GLSL ES 1.00 requires this.
7. `saturate`, `mix`, `smoothstep`, `fract`, `mod`, `sin`, `pow` and the other common intrinsics work everywhere. `unpremul` also works.

## Built-in uniforms

Declare them and the library sets them. Do not pass them in `uniforms` unless you want to override them.

| Declaration | Value |
|---|---|
| `uniform float uTime;` | seconds since start, wrapped at `timeWrapSeconds`. Driven by the Compose frame clock. Frozen while `animate = false`. |
| `uniform float2 uResolution;` | drawing size in pixels (`float3` also works, z = 1) |

## Uniform values

Match the Kotlin type to the declaration:

| Shader | Kotlin |
|---|---|
| `float` | `ShaderUniform.FloatValue(x)` or `x.asUniform()` |
| `float2` | `ShaderUniform.Vec2(x, y)`, `offset.asUniform()`, `ShaderUniform.size(size)`, `ShaderUniform.normalized(point, bounds)` |
| `float3` | `ShaderUniform.Vec3(x, y, z)`, `ShaderUniform.rgb(color)` |
| `float4`, `layout(color) half4` | `ShaderUniform.Vec4(...)`, `ShaderUniform.color(color)`, `color.asUniform()` |
| `int` .. `int4` | `ShaderUniform.IntValue(n)` / `n.asUniform()`, `IntVec2`, `IntVec3`, `IntVec4` |

- Names the shader does not declare are ignored, so one map can feed several shaders.
- A value whose type does not match its declaration is skipped and reported through `onError`.
- Arrays and matrices cannot be set.
- `layout(color)` uniforms are handled for you, including Android's separate color API.

## Touch-reactive pattern

```kotlin
var touch by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
Box(Modifier.fillMaxSize()) {
    DynamicShader(shader, Modifier.fillMaxSize(), uniforms = mapOf("uTouch" to touch.asUniform()))
    // A sibling on top receives taps the same way on every renderer, including the Android
    // OpenGL view.
    Box(Modifier.fillMaxSize().pointerInput(Unit) {
        detectTapGestures { p ->
            touch = Offset(p.x / size.width, p.y / size.height) // 0..1, top-left origin
        }
    })
}
```

The shader then reads `uniform float2 uTouch;` and compares it with `fragCoord / uResolution`.

## Performance

- Uniform changes do not recompile the shader. Changing the `shader` string does.
- Keep `shader` stable: a constant, `remember`, or a `ShaderSource`. Do not build the string inside composition each frame.
- `animate = false` stops per-frame redraws. Use it for static shaders.
- Cost grows with pixel count. Size the composable to what you need.

## Testing and debugging

- Show `shaderRendererName()` in a debug overlay to see which renderer is active.
- Pass `backend = ShaderBackend.OpenGL` on a new Android device to see what Android 7-12 users get. Do this before you ship a shader.
- Report errors with `onError`. Typical messages:
  - `GLSL compile failed: ...` with an int/float conversion error (the wording depends on the GPU driver): write `1.0` instead of `1` (rule 4).
  - `AGSL translation failed: line N: main must take one float2 coordinate parameter`: fix the signature to `half4 main(float2 fragCoord)`.
  - `uniform X is declared as float2 but was given FloatValue(...)`: fix the Kotlin type.
  - `child effects ... are not supported`: remove `uniform shader`.
- In Compose UI tests, pass `animate = false` unless the test controls `mainClock`. An endless animation keeps the test from going idle.

## Do not

- Do not add Rust, the NDK, CMake or ProGuard rules to the app. The library ships them.
- Do not wrap `DynamicShader` in `AndroidView` or `GLSurfaceView`. It already picks the platform renderer.
- Do not port Shadertoy code without converting it: `mainImage(out vec4, in vec2)` becomes `half4 main(float2)`, `iTime` becomes `uTime`, `iResolution` becomes `uResolution`, the y axis is flipped (top-left origin), and `vec` types become `float` types.

## Reference

- API docs: https://jakepurple13.github.io/DynamicShaders/api/dynamicshaders/
- Live demo: https://jakepurple13.github.io/DynamicShaders/demo/
- Sample shaders: https://github.com/jakepurple13/DynamicShaders/tree/main/shaders
