package com.programmersbox.dynamicshaders

import android.graphics.RuntimeShader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.viewinterop.AndroidView
import com.programmersbox.dynamicshaders.gl.GlShaderView

/** Android 13+: the platform's `RuntimeShader` compiles the AGSL. */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class AndroidRuntimeShaderProgram(sksl: String) : RuntimeShaderProgram {
    private val shader = RuntimeShader(sksl)
    private val brush = ShaderBrush(shader)

    override fun apply(uniforms: List<ResolvedUniform>) {
        for (u in uniforms) {
            val f = u.floats
            val i = u.ints
            // The shader was validated against its declarations, so these only throw if the
            // platform parses something differently; skip that uniform rather than crash.
            runCatching {
                when {
                    f != null && u.isColor -> shader.setColorUniform(
                        u.name,
                        android.graphics.Color.valueOf(f[0], f[1], f[2], if (f.size == 4) f[3] else 1f),
                    )
                    f != null -> when (f.size) {
                        1 -> shader.setFloatUniform(u.name, f[0])
                        2 -> shader.setFloatUniform(u.name, f[0], f[1])
                        3 -> shader.setFloatUniform(u.name, f[0], f[1], f[2])
                        4 -> shader.setFloatUniform(u.name, f[0], f[1], f[2], f[3])
                    }
                    i != null -> when (i.size) {
                        1 -> shader.setIntUniform(u.name, i[0])
                        2 -> shader.setIntUniform(u.name, i[0], i[1])
                        3 -> shader.setIntUniform(u.name, i[0], i[1], i[2])
                        4 -> shader.setIntUniform(u.name, i[0], i[1], i[2], i[3])
                    }
                }
            }
        }
    }

    override fun brush(): Brush = brush
}

internal actual fun createRuntimeShaderProgram(sksl: String): RuntimeShaderProgram {
    check(Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) { "RuntimeShader needs Android 13" }
    return AndroidRuntimeShaderProgram(sksl)
}

internal actual fun runtimeEffectsSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

internal actual val runtimeEffectRendererName: String = "Android RuntimeShader"

internal actual val openGlRendererAvailable: Boolean = true

/** Android 7-12 (or [ShaderBackend.OpenGL]): the Rust renderer in `dynamicshaders-gl`. */
@Composable
internal actual fun OpenGlShader(
    source: ShaderSource,
    uniforms: (Size) -> List<ResolvedUniform>,
    time: State<Float>,
    modifier: Modifier,
    onError: (String?) -> Unit,
) {
    val currentOnError by rememberUpdatedState(onError)
    var size by remember { mutableStateOf(IntSize.Zero) }

    AndroidView(
        modifier = modifier.onSizeChanged { size = it },
        factory = { context ->
            try {
                GlShaderView(context).apply { onErrorChanged = { currentOnError(it) } }
            } catch (e: Throwable) {
                // libdynamic_shaders.so is missing for this ABI or failed to load.
                currentOnError("OpenGL renderer unavailable: ${e.message ?: e}")
                View(context)
            }
        },
        update = { view ->
            if (view !is GlShaderView) return@AndroidView
            if (view.tag !== source) {
                view.tag = source
                view.renderer.clearUniforms()
                view.renderer.setShader(source.sksl)
            }
            // Reading time and size here re-runs update on every animation frame.
            time.value
            for (u in uniforms(size.toSize())) {
                u.floats?.let { view.renderer.setFloatUniform(u.name, *it) }
                u.ints?.let { view.renderer.setIntUniform(u.name, *it) }
            }
            view.requestRender()
        },
        onRelease = { view -> (view as? GlShaderView)?.release() },
    )
}
