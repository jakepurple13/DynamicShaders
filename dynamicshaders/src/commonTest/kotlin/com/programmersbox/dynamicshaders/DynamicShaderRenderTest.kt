package com.programmersbox.dynamicshaders

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Renders [DynamicShader] and checks real pixels. Runs on desktop, iOS, web and, as device
 * tests, on Android, where it covers RuntimeShader (13+) and the Rust OpenGL renderer.
 */
@OptIn(ExperimentalTestApi::class)
class DynamicShaderRenderTest {
    private val tag = "shader"

    private fun renderTest(block: ComposeUiTest.(ShaderBackend) -> Unit) {
        if (!canRenderInTests) return
        for (backend in ShaderBackend.entries) {
            runComposeUiTest { block(backend) }
        }
    }

    private fun ComposeUiTest.show(content: @Composable () -> Unit) = setContent(content)

    /**
     * Waits until the pixel at fraction ([fx], [fy]) of the shader's bounds is close to
     * [expected]. The OpenGL renderer draws on its own thread, so frames can land late.
     */
    private fun ComposeUiTest.assertPixel(fx: Float, fy: Float, expected: Color, backend: ShaderBackend) {
        var last: Color? = null
        val matched = runCatching {
            waitUntil(timeoutMillis = 5_000) {
                val image = onNodeWithTag(tag).captureToImage()
                val px = image.toPixelMap()[
                    (fx * (image.width - 1)).toInt(),
                    (fy * (image.height - 1)).toInt(),
                ]
                last = px
                px.near(expected)
            }
        }.isSuccess
        assertTrue(matched, "[$backend] pixel at ($fx, $fy) was $last, expected $expected")
    }

    private fun Color.near(other: Color, tolerance: Float = 0.04f) =
        abs(red - other.red) <= tolerance && abs(green - other.green) <= tolerance &&
            abs(blue - other.blue) <= tolerance && abs(alpha - other.alpha) <= tolerance

    private fun shaderModifier() = Modifier.size(40.dp).testTag(tag)

    // Tests pass animate = false unless they control the clock: an endless frame loop never lets
    // the test framework go idle, so captureToImage would wait forever.

    @Test
    fun drawsSolidColor() = renderTest { backend ->
        show {
            DynamicShader(
                shader = "half4 main(float2 p) { return half4(1.0, 0.0, 0.0, 1.0); }",
                modifier = shaderModifier(),
                animate = false,
                backend = backend,
            )
        }
        assertPixel(0.5f, 0.5f, Color.Red, backend)
    }

    @Test
    fun fragCoordHasTopLeftOriginAndResolutionIsSet() = renderTest { backend ->
        show {
            DynamicShader(
                shader = """
                    uniform float2 uResolution;
                    half4 main(float2 p) {
                        float2 uv = p / uResolution;
                        if (uv.y < 0.5) return half4(1.0, 0.0, 0.0, 1.0);
                        return uv.x < 0.5 ? half4(0.0, 0.0, 1.0, 1.0) : half4(0.0, 1.0, 0.0, 1.0);
                    }
                """.trimIndent(),
                modifier = shaderModifier(),
                animate = false,
                backend = backend,
            )
        }
        assertPixel(0.5f, 0.1f, Color.Red, backend)
        assertPixel(0.1f, 0.9f, Color.Blue, backend)
        assertPixel(0.9f, 0.9f, Color.Green, backend)
    }

    @Test
    fun appliesUniformsAndReactsToChanges() = renderTest { backend ->
        var color by mutableStateOf(Color.Green)
        show {
            DynamicShader(
                shader = """
                    uniform float4 uColor;
                    uniform int uMode;
                    half4 main(float2 p) { return uMode == 1 ? half4(uColor) : half4(0.0, 0.0, 0.0, 1.0); }
                """.trimIndent(),
                modifier = shaderModifier(),
                uniforms = mapOf("uColor" to color.asUniform(), "uMode" to 1.asUniform()),
                animate = false,
                backend = backend,
            )
        }
        assertPixel(0.5f, 0.5f, Color.Green, backend)
        color = Color.Blue
        assertPixel(0.5f, 0.5f, Color.Blue, backend)
    }

    @Test
    fun advancesTimeWithTheFrameClock() = renderTest { backend ->
        mainClock.autoAdvance = false
        show {
            DynamicShader(
                shader = """
                    uniform float uTime;
                    half4 main(float2 p) { return uTime > 1.0 ? half4(1.0, 0.0, 0.0, 1.0) : half4(0.0, 0.0, 1.0, 1.0); }
                """.trimIndent(),
                modifier = shaderModifier(),
                backend = backend,
            )
        }
        mainClock.advanceTimeByFrame()
        assertPixel(0.5f, 0.5f, Color.Blue, backend)
        mainClock.advanceTimeBy(2_000)
        assertPixel(0.5f, 0.5f, Color.Red, backend)
    }

    @Test
    fun reportsCompileErrorsAndRecovers() = renderTest { backend ->
        var shader by mutableStateOf("half4 main(float2 p) { return notDeclared; }")
        var error: String? = "unset"
        show {
            DynamicShader(shader = shader, modifier = shaderModifier(), animate = false, backend = backend, onError = { error = it })
        }
        waitUntil(timeoutMillis = 5_000) { error != null && error != "unset" }
        assertNotNull(error, "[$backend] expected a compile error")

        shader = "half4 main(float2 p) { return half4(0.0, 1.0, 0.0, 1.0); }"
        waitUntil(timeoutMillis = 5_000) { error == null }
        assertPixel(0.5f, 0.5f, Color.Green, backend)
    }

    @Test
    fun reportsMismatchedUniforms() = renderTest { backend ->
        if (backend != ShaderBackend.Auto) return@renderTest
        var error: String? = null
        setContent {
            DynamicShader(
                shader = "uniform float2 uTouch; half4 main(float2 p) { return half4(1.0); }",
                modifier = shaderModifier(),
                uniforms = mapOf("uTouch" to 1f.asUniform()),
                animate = false,
                onError = { error = it },
            )
        }
        waitUntil(timeoutMillis = 5_000) { error != null }
        assertContains(error.orEmpty(), "uTouch is declared as float2")
    }

    @Test
    fun everySampleShaderCompiles() = renderTest { backend ->
        val errors = mutableMapOf<String, String?>()
        var current by mutableStateOf(SampleShaders.all.keys.first())
        show {
            DynamicShader(
                shader = SampleShaders.all.getValue(current),
                modifier = shaderModifier(),
                animate = false,
                backend = backend,
                onError = { errors[current] = it },
            )
        }
        for (name in SampleShaders.all.keys) {
            current = name
            waitForIdle()
            // The OpenGL renderer reports from its render thread; give it a frame.
            mainClock.advanceTimeBy(100)
            waitForIdle()
            assertNull(errors[name], "[$backend] $name: ${errors[name]}")
        }
    }
}
