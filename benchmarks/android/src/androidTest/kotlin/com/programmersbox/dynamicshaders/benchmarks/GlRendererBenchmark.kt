package com.programmersbox.dynamicshaders.benchmarks

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import androidx.benchmark.junit4.BenchmarkRule
import androidx.benchmark.junit4.measureRepeated
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.programmersbox.dynamicshaders.gl.GlShaderRenderer
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The Rust OpenGL ES renderer used on Android 7-12, measured in an offscreen pbuffer. */
@RunWith(AndroidJUnit4::class)
class GlRendererBenchmark {
    @get:Rule
    val benchmark = BenchmarkRule()

    private val size = 512
    private var display = EGL14.EGL_NO_DISPLAY
    private var context = EGL14.EGL_NO_CONTEXT
    private var surface = EGL14.EGL_NO_SURFACE
    private lateinit var renderer: GlShaderRenderer

    @Before
    fun setUp() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        EGL14.eglInitialize(display, v, 0, v, 1)
        val configs = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(
            display,
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_NONE,
            ),
            0, configs, 0, 1, IntArray(1), 0,
        )
        context = EGL14.eglCreateContext(
            display, configs[0], EGL14.EGL_NO_CONTEXT,
            intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0,
        )
        surface = EGL14.eglCreatePbufferSurface(
            display, configs[0], intArrayOf(EGL14.EGL_WIDTH, size, EGL14.EGL_HEIGHT, size, EGL14.EGL_NONE), 0,
        )
        EGL14.eglMakeCurrent(display, surface, surface, context)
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

    /** AGSL to GLSL translation in Rust, including the JNI round trip. */
    @Test
    fun translateCaustics() {
        val src = SampleShaders.caustics
        benchmark.measureRepeated { GlShaderRenderer.translate(src) }
    }

    /** Translate, compile and link a new shader: the cost of changing shaders. */
    @Test
    fun compileCaustics() {
        val src = SampleShaders.caustics
        benchmark.measureRepeated {
            renderer.setShader(src)
            renderer.drawFrame()
            GLES20.glFinish()
        }
    }

    /** One 512x512 animated frame: uniform updates, draw, and waiting for the GPU. */
    @Test
    fun drawCausticsFrame() {
        renderer.setShader(SampleShaders.caustics)
        renderer.setFloatUniform("uResolution", size.toFloat(), size.toFloat())
        renderer.setFloatUniform("uSpeed", 1f)
        renderer.setFloatUniform("uIntensity", 1f)
        renderer.setFloatUniform("uPrimaryColor", 0f, 0.85f, 1f)
        renderer.setFloatUniform("uAccentColor", 0.95f, 0.05f, 0.65f)
        renderer.setFloatUniform("uBaseColor", 0.12f, 0.02f, 0.25f)
        renderer.drawFrame()
        var t = 0f
        benchmark.measureRepeated {
            t += 0.016f
            renderer.setFloatUniform("uTime", t)
            renderer.drawFrame()
            GLES20.glFinish()
        }
    }
}
