package com.programmersbox.dynamicshaders

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asComposeShader
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

/** iOS, desktop and web: Skia compiles the SkSL directly. */
private class SkiaRuntimeShaderProgram(sksl: String) : RuntimeShaderProgram {
    private val builder = RuntimeShaderBuilder(RuntimeEffect.makeForShader(sksl))

    override fun apply(uniforms: List<ResolvedUniform>) {
        for (u in uniforms) {
            val f = u.floats
            val i = u.ints
            when {
                f != null -> when (f.size) {
                    1 -> builder.uniform(u.name, f[0])
                    2 -> builder.uniform(u.name, f[0], f[1])
                    3 -> builder.uniform(u.name, f[0], f[1], f[2])
                    4 -> builder.uniform(u.name, f[0], f[1], f[2], f[3])
                }
                i != null -> when (i.size) {
                    1 -> builder.uniform(u.name, i[0])
                    2 -> builder.uniform(u.name, i[0], i[1])
                    3 -> builder.uniform(u.name, i[0], i[1], i[2])
                    4 -> builder.uniform(u.name, i[0], i[1], i[2], i[3])
                }
            }
        }
    }

    override fun brush(): Brush = ShaderBrush(builder.makeShader().asComposeShader())
}

internal actual fun createRuntimeShaderProgram(sksl: String): RuntimeShaderProgram = SkiaRuntimeShaderProgram(sksl)

internal actual fun runtimeEffectsSupported(): Boolean = true

internal actual val runtimeEffectRendererName: String = "Skia RuntimeEffect"

internal actual val openGlRendererAvailable: Boolean = false

@Composable
internal actual fun OpenGlShader(
    source: ShaderSource,
    uniforms: (Size) -> List<ResolvedUniform>,
    time: State<Float>,
    modifier: Modifier,
    onError: (String?) -> Unit,
): Unit = error("The OpenGL renderer is Android only")
