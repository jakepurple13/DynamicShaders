package com.programmersbox.dynamicshaders.gl

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.TextureView

/**
 * A [TextureView] that draws an AGSL shader with [GlShaderRenderer].
 *
 * Unlike a `GLSurfaceView`, a TextureView composites like any other view: it respects z-order,
 * clipping, alpha and translucency, so the shader can sit between other Compose content.
 *
 * The view renders on demand. Call [requestRender] after changing uniforms; the Compose
 * integration does this once per frame while animating.
 */
public class GlShaderView(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    /** The renderer. Configure the shader and uniforms through it. */
    public val renderer: GlShaderRenderer = GlShaderRenderer()

    /** Called on the main thread when the compile error changes. `null` means no error. */
    public var onErrorChanged: ((String?) -> Unit)? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private var thread: RenderThread? = null

    init {
        isOpaque = false
        surfaceTextureListener = this
        renderer.onErrorChanged = { error -> mainHandler.post { onErrorChanged?.invoke(error) } }
    }

    /** Schedules a frame. Calls made before the previous frame is drawn are merged. */
    public fun requestRender() {
        thread?.requestRender()
    }

    /** Frees the native renderer. The view cannot draw afterwards. */
    public fun release() {
        thread?.quitAndWait()
        thread = null
        renderer.close()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        thread = RenderThread(surface, width, height).also { it.start() }
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        thread?.resize(width, height)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        thread?.quitAndWait()
        thread = null
        return true
    }

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture): Unit = Unit

    private inner class RenderThread(
        private val texture: SurfaceTexture,
        private var width: Int,
        private var height: Int,
    ) : HandlerThread("DynamicShadersGL") {
        private lateinit var handler: Handler
        private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
        private var context: EGLContext = EGL14.EGL_NO_CONTEXT
        private var surface: EGLSurface = EGL14.EGL_NO_SURFACE

        @Volatile
        private var frameQueued = false

        override fun onLooperPrepared() {
            handler = Handler(looper)
            if (!setUpEgl()) return
            renderer.surfaceCreated()
            renderer.surfaceChanged(width, height)
            draw()
        }

        fun requestRender() {
            if (frameQueued || !::handler.isInitialized) return
            frameQueued = true
            handler.post { draw() }
        }

        fun resize(w: Int, h: Int) {
            if (!::handler.isInitialized) return
            handler.post {
                width = w
                height = h
                renderer.surfaceChanged(w, h)
                draw()
            }
        }

        fun quitAndWait() {
            if (::handler.isInitialized) handler.post { tearDownEgl() }
            quitSafely()
            join()
        }

        private fun draw() {
            frameQueued = false
            if (surface == EGL14.EGL_NO_SURFACE) return
            renderer.drawFrame()
            EGL14.eglSwapBuffers(display, surface)
        }

        private fun setUpEgl(): Boolean {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            val version = IntArray(2)
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return fail("eglInitialize")

            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            if (!EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, count, 0) || count[0] == 0) {
                return fail("eglChooseConfig")
            }
            val contextAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttribs, 0)
            if (context == EGL14.EGL_NO_CONTEXT) return fail("eglCreateContext")

            surface = EGL14.eglCreateWindowSurface(display, configs[0], texture, intArrayOf(EGL14.EGL_NONE), 0)
            if (surface == EGL14.EGL_NO_SURFACE) return fail("eglCreateWindowSurface")
            if (!EGL14.eglMakeCurrent(display, surface, surface, context)) return fail("eglMakeCurrent")
            return true
        }

        private fun fail(call: String): Boolean {
            val message = "$call failed: EGL error 0x${Integer.toHexString(EGL14.eglGetError())}"
            mainHandler.post { onErrorChanged?.invoke(message) }
            tearDownEgl()
            return false
        }

        private fun tearDownEgl() {
            if (display == EGL14.EGL_NO_DISPLAY) return
            if (context != EGL14.EGL_NO_CONTEXT && surface != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(display, surface, surface, context)
                renderer.releaseGl()
            }
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglTerminate(display)
            surface = EGL14.EGL_NO_SURFACE
            context = EGL14.EGL_NO_CONTEXT
            display = EGL14.EGL_NO_DISPLAY
        }
    }
}
