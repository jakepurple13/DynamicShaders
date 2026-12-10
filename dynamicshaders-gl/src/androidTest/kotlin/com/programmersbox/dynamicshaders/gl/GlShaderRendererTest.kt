package com.programmersbox.dynamicshaders.gl

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Draws through the Rust renderer into an offscreen EGL pbuffer and reads the pixels back.
 * Runs on any API level, which is the point: this is the path used on Android 7-12.
 */
@RunWith(AndroidJUnit4::class)
class GlShaderRendererTest {
    private val size = 8
    private var display = EGL14.EGL_NO_DISPLAY
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE
    private lateinit var renderer: GlShaderRenderer

    @Before
    fun setUp() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        assertTrue(EGL14.eglInitialize(display, v, 0, v, 1))
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val attribs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_NONE,
        )
        assertTrue(EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0)
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        surface = EGL14.eglCreatePbufferSurface(
            display, configs[0],
            intArrayOf(EGL14.EGL_WIDTH, size, EGL14.EGL_HEIGHT, size, EGL14.EGL_NONE), 0,
        )
        assertTrue(EGL14.eglMakeCurrent(display, surface, surface, context))
        renderer = GlShaderRenderer()
        renderer.surfaceCreated()
        renderer.surfaceChanged(size, size)
    }

    @After
    fun tearDown() {
        renderer.releaseGl()
        renderer.close()
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, surface)
        EGL14.eglDestroyContext(display, context)
    }

    /** Reads the pixel at ([x], [y]) with a top-left origin, as ARGB. */
    private fun pixel(x: Int, y: Int): Int {
        val buf = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())
        GLES20.glReadPixels(x, size - 1 - y, 1, 1, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, buf)
        val r = buf.get(0).toInt() and 0xFF
        val g = buf.get(1).toInt() and 0xFF
        val b = buf.get(2).toInt() and 0xFF
        val a = buf.get(3).toInt() and 0xFF
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun assertPixel(expected: Long, x: Int, y: Int) =
        assertEquals(expected.toInt(), pixel(x, y), "pixel ($x, $y) was 0x%08X".format(pixel(x, y)))

    @Test
    fun drawsSolidColor() {
        renderer.setShader("half4 main(float2 p) { return half4(1.0, 0.0, 0.0, 1.0); }")
        renderer.drawFrame()
        assertNull(renderer.error)
        assertPixel(0xFFFF0000, 0, 0)
        assertPixel(0xFFFF0000, size - 1, size - 1)
    }

    @Test
    fun coordinatesHaveTopLeftOrigin() {
        renderer.setShader(
            "half4 main(float2 p) { return p.y < 4.0 ? half4(1.0, 0.0, 0.0, 1.0) : half4(0.0, 0.0, 1.0, 1.0); }",
        )
        renderer.drawFrame()
        assertPixel(0xFFFF0000, 0, 0)
        assertPixel(0xFF0000FF, 0, size - 1)
    }

    @Test
    fun appliesFloatAndIntUniforms() {
        renderer.setShader(
            """
            uniform float4 uColor;
            uniform int uMode;
            half4 main(float2 p) { return uMode == 2 ? half4(uColor) : half4(0.0); }
            """.trimIndent(),
        )
        renderer.setFloatUniform("uColor", 0f, 1f, 0f, 1f)
        renderer.setIntUniform("uMode", 2)
        renderer.drawFrame()
        assertPixel(0xFF00FF00, 3, 3)

        renderer.setIntUniform("uMode", 1)
        renderer.drawFrame()
        assertPixel(0x00000000, 3, 3)
    }

    @Test
    fun outputIsTreatedAsPremultiplied() {
        renderer.setShader("half4 main(float2 p) { return half4(0.5, 0.0, 0.0, 0.5); }")
        renderer.drawFrame()
        val px = pixel(0, 0)
        // 0.5 rounds to 127 or 128 depending on the driver.
        assertTrue((px ushr 24 and 0xFF) in 127..128, "alpha of 0x%08X".format(px))
        assertTrue((px shr 16 and 0xFF) in 127..128, "red of 0x%08X".format(px))
    }

    @Test
    fun reportsCompileErrors() {
        var reported: String? = null
        renderer.onErrorChanged = { reported = it }
        renderer.setShader("half4 main(float2 p) { return undefinedThing; }")
        renderer.drawFrame()
        assertNotNull(renderer.error)
        assertContains(reported.orEmpty(), "GLSL compile failed")

        renderer.setShader("half4 main(float2 p) { return half4(1.0); }")
        renderer.drawFrame()
        assertNull(renderer.error)
        assertNull(reported)
    }

    @Test
    fun reportsTranslationErrors() {
        renderer.setShader("uniform shader image;\nhalf4 main(float2 p) { return image.eval(p); }")
        renderer.drawFrame()
        assertContains(renderer.error.orEmpty(), "uniform shader")
    }

    @Test
    fun keepsLastGoodShaderAfterAnError() {
        renderer.setShader("half4 main(float2 p) { return half4(0.0, 0.0, 1.0, 1.0); }")
        renderer.drawFrame()
        renderer.setShader("half4 main(float2 p) { return nope; }")
        renderer.drawFrame()
        assertPixel(0xFF0000FF, 1, 1)
    }

    @Test
    fun everySampleShaderCompiles() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val samples = assets.list("").orEmpty().filter { it.endsWith(".agsl") }
        assertTrue(samples.isNotEmpty(), "sample shaders were not packaged as test assets")
        for (name in samples) {
            renderer.setShader(assets.open(name).bufferedReader().readText())
            renderer.drawFrame()
            assertNull(renderer.error, "$name failed: ${renderer.error}")
        }
    }

    @Test
    fun translateThrowsForInvalidSource() {
        assertFailsWith<IllegalArgumentException> { GlShaderRenderer.translate("float f() { return 1.0; }") }
        assertContains(GlShaderRenderer.translate("half4 main(float2 p) { return half4(1.0); }"), "_ds_main")
    }

    @Test
    fun callsAfterCloseAreIgnored() {
        renderer.close()
        renderer.setShader("half4 main(float2 p) { return half4(1.0); }")
        renderer.drawFrame()
        renderer.close()
        assertNull(renderer.error)
    }
}
