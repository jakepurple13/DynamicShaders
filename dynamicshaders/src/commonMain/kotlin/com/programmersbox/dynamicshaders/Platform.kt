package com.programmersbox.dynamicshaders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush

/** A compiled runtime effect (Skia `RuntimeEffect` or Android `RuntimeShader`). */
internal interface RuntimeShaderProgram {
    /** Sets the uniforms for the next [brush]. */
    fun apply(uniforms: List<ResolvedUniform>)

    /** A brush that paints the shader with the uniforms from the last [apply]. */
    fun brush(): Brush
}

/** Compiles [sksl]. Throws with the compiler's message when it does not compile. */
internal expect fun createRuntimeShaderProgram(sksl: String): RuntimeShaderProgram

/** Whether this device can compile runtime effects. False on Android 12 and lower. */
internal expect fun runtimeEffectsSupported(): Boolean

/** Display name of the runtime effect renderer on this platform. */
internal expect val runtimeEffectRendererName: String

/** Whether the Rust OpenGL ES renderer exists on this platform (Android only). */
internal expect val openGlRendererAvailable: Boolean

/** Draws [source] with the Rust OpenGL ES renderer. Only called when [openGlRendererAvailable]. */
@Composable
internal expect fun OpenGlShader(
    source: ShaderSource,
    uniforms: (Size) -> List<ResolvedUniform>,
    time: State<Float>,
    modifier: Modifier,
    onError: (String?) -> Unit,
)
