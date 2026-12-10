package com.programmersbox.dynamicshaders

import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind

/**
 * Draws an AGSL / SkSL shader, filling [modifier]'s bounds.
 *
 * ```
 * DynamicShader(
 *     shader = """
 *         uniform float uTime;
 *         uniform float2 uResolution;
 *         uniform float3 uTint;
 *         half4 main(float2 fragCoord) {
 *             float2 uv = fragCoord / uResolution;
 *             return half4(uTint * (0.5 + 0.5 * sin(uTime + uv.x * 6.0)), 1.0);
 *         }
 *     """,
 *     uniforms = mapOf("uTint" to ShaderUniform.rgb(Color.Cyan)),
 *     modifier = Modifier.fillMaxSize(),
 * )
 * ```
 *
 * The same source runs everywhere: Skia runtime effects on iOS, desktop and web,
 * `RuntimeShader` on Android 13+, and a Rust OpenGL ES 2.0 renderer on Android 7-12 that
 * translates the shader to GLSL. See [ShaderSource] for the language and [BuiltInUniforms] for
 * the uniforms set for you.
 *
 * @param shader AGSL / SkSL source with a `half4 main(float2 fragCoord)` entry point.
 * @param uniforms values for the shader's uniforms, by name. See [ShaderUniform].
 * @param animate advance [BuiltInUniforms.TIME] every frame. When `false`, time stays where it
 *   stopped and the shader only redraws when an input changes.
 * @param timeWrapSeconds wrap time back to 0 after this many seconds to keep float precision.
 *   Zero or less never wraps.
 * @param backend force a renderer; [ShaderBackend.Auto] picks the best one.
 * @param onError called with a compile or uniform error, and with `null` once the shader and
 *   uniforms are valid. While a new shader fails to compile the last working one keeps drawing
 *   on the OpenGL renderer and nothing draws on the others.
 */
@Composable
public fun DynamicShader(
    shader: String,
    modifier: Modifier = Modifier,
    uniforms: Map<String, ShaderUniform> = emptyMap(),
    animate: Boolean = true,
    timeWrapSeconds: Float = 3600f,
    backend: ShaderBackend = ShaderBackend.Auto,
    onError: ((String?) -> Unit)? = null,
) {
    val source = remember(shader) { ShaderSource(shader) }
    DynamicShader(source, modifier, uniforms, animate, timeWrapSeconds, backend, onError)
}

/** [DynamicShader] for an already parsed [ShaderSource]. */
@Composable
public fun DynamicShader(
    source: ShaderSource,
    modifier: Modifier = Modifier,
    uniforms: Map<String, ShaderUniform> = emptyMap(),
    animate: Boolean = true,
    timeWrapSeconds: Float = 3600f,
    backend: ShaderBackend = ShaderBackend.Auto,
    onError: ((String?) -> Unit)? = null,
) {
    val time = rememberShaderTime(animate, timeWrapSeconds)
    val latestUniforms by rememberUpdatedState(uniforms)
    val uniformError = remember(source, uniforms) { validateUniforms(source, uniforms) }
    var rendererError by remember(source) { mutableStateOf<String?>(null) }

    val currentOnError by rememberUpdatedState(onError)
    val error = listOfNotNull(rendererError, uniformError).joinToString("\n").ifEmpty { null }
    LaunchedEffect(error) { currentOnError?.invoke(error) }

    if (usesOpenGl(backend)) {
        OpenGlShader(
            source = source,
            uniforms = { size -> resolveUniforms(source, latestUniforms, time.value, size) },
            time = time,
            modifier = modifier,
            onError = { rendererError = it },
        )
    } else {
        val program = remember(source) {
            if (source.uniforms.any { it.type == UniformType.Child }) {
                Result.failure(IllegalArgumentException("child effects are not supported"))
            } else {
                runCatching { createRuntimeShaderProgram(source.sksl) }
            }
        }
        LaunchedEffect(program) {
            rendererError = program.exceptionOrNull()?.let { it.message ?: it.toString() }
        }
        Spacer(
            modifier.drawBehind {
                val compiled = program.getOrNull() ?: return@drawBehind
                compiled.apply(resolveUniforms(source, latestUniforms, time.value, size))
                drawRect(compiled.brush())
            },
        )
    }
}

internal fun usesOpenGl(backend: ShaderBackend): Boolean =
    openGlRendererAvailable && (backend == ShaderBackend.OpenGL || !runtimeEffectsSupported())

/**
 * The renderer [DynamicShader] uses on this device for [backend]: "Skia RuntimeEffect",
 * "Android RuntimeShader" or "Rust OpenGL ES 2.0". Handy for debug overlays and bug reports.
 */
public fun shaderRendererName(backend: ShaderBackend = ShaderBackend.Auto): String =
    if (usesOpenGl(backend)) "Rust OpenGL ES 2.0" else runtimeEffectRendererName

/**
 * Seconds since the shader started animating. Reading the value in a draw lambda redraws every
 * frame without recomposing.
 */
@Composable
internal fun rememberShaderTime(animate: Boolean, wrapSeconds: Float): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    if (animate) {
        LaunchedEffect(wrapSeconds) {
            // Resume from the current value so pausing and resuming does not jump.
            val resumeFrom = time.floatValue
            val start = withFrameNanos { it }
            while (true) {
                withFrameNanos { now ->
                    val elapsed = resumeFrom + (now - start) / 1_000_000_000.0
                    time.floatValue = (if (wrapSeconds > 0f) elapsed % wrapSeconds else elapsed).toFloat()
                }
            }
        }
    }
    return time
}
