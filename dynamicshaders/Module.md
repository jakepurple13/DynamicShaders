# Module dynamicshaders

Run one AGSL / SkSL shader on Android, iOS, desktop and web with Compose Multiplatform.

Start with [com.programmersbox.dynamicshaders.DynamicShader].

| Platform | Renderer |
|---|---|
| Android 13+ | `android.graphics.RuntimeShader` |
| Android 7-12 | Rust OpenGL ES 2.0 renderer (the `dynamicshaders-gl` artifact), with the shader translated to GLSL ES 1.00 |
| iOS, desktop (JVM), web (JS and Wasm) | Skia `RuntimeEffect` |

# Package com.programmersbox.dynamicshaders

The `DynamicShader` composable, shader sources, and uniform values.
