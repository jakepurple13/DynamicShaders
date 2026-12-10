package com.programmersbox.dynamicshaders

/** Which renderer [DynamicShader] uses. */
public enum class ShaderBackend {
    /**
     * The best renderer for the platform: Skia runtime effects on iOS, desktop and web,
     * `RuntimeShader` on Android 13+, and the Rust OpenGL ES renderer on Android 7-12.
     */
    Auto,

    /** Skia runtime effects / Android `RuntimeShader`. On Android 12 and lower, same as [Auto]. */
    RuntimeEffect,

    /**
     * The Rust OpenGL ES 2.0 renderer, on any Android version. Useful to test what Android 7-12
     * users see. On other platforms, same as [Auto].
     */
    OpenGL,
}
