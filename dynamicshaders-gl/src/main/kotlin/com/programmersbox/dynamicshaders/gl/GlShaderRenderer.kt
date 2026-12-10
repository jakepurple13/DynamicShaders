package com.programmersbox.dynamicshaders.gl

import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Draws an AGSL shader with OpenGL ES 2.0 through the Rust renderer in `libdynamic_shaders.so`.
 *
 * The AGSL source is translated to GLSL ES 1.00 (see [translate]), so the same shader works on
 * every API level, including the Android 7-12 devices that have no `RuntimeShader`.
 *
 * Thread safety: setters may be called from any thread. The surface callbacks and
 * [drawFrame] must run on the thread that owns the GL context. [close] may run on any thread;
 * after it, every call is a no-op.
 *
 * Use it through [GlShaderView], or directly as a [GLSurfaceView.Renderer].
 */
public class GlShaderRenderer : GLSurfaceView.Renderer, AutoCloseable {
    private val lock = Any()
    private var handle: Long = NativeBridge.nativeCreate()

    /** Called on the GL thread when the compile error changes. `null` means the shader compiled. */
    @Volatile
    public var onErrorChanged: ((String?) -> Unit)? = null

    private inline fun <T> withHandle(default: T, block: (Long) -> T): T = synchronized(lock) {
        if (handle == 0L) default else block(handle)
    }

    /** Sets the AGSL source. It is translated now and compiled on the next frame. */
    public fun setShader(agsl: String): Unit = withHandle(Unit) { NativeBridge.nativeSetShader(it, agsl) }

    /** Sets a `float`, `float2`, `float3` or `float4` uniform. */
    public fun setFloatUniform(name: String, vararg values: Float) {
        require(values.size in 1..4) { "A float uniform takes 1 to 4 values, got ${values.size}" }
        withHandle(Unit) { NativeBridge.nativeSetFloatUniform(it, name, values) }
    }

    /** Sets an `int`, `int2`, `int3` or `int4` uniform. */
    public fun setIntUniform(name: String, vararg values: Int) {
        require(values.size in 1..4) { "An int uniform takes 1 to 4 values, got ${values.size}" }
        withHandle(Unit) { NativeBridge.nativeSetIntUniform(it, name, values) }
    }

    public fun removeUniform(name: String): Unit = withHandle(Unit) { NativeBridge.nativeRemoveUniform(it, name) }

    public fun clearUniforms(): Unit = withHandle(Unit) { NativeBridge.nativeClearUniforms(it) }

    /** The current translation or compile error, or `null`. */
    public val error: String? get() = withHandle(null) { NativeBridge.nativeGetError(it) }

    /** A new GL context is current on this thread. */
    public fun surfaceCreated(): Unit = withHandle(Unit) { NativeBridge.nativeOnSurfaceCreated(it) }

    public fun surfaceChanged(width: Int, height: Int): Unit =
        withHandle(Unit) { NativeBridge.nativeOnSurfaceChanged(it, width, height) }

    /** Draws one frame into the current GL surface. */
    public fun drawFrame() {
        val errorChanged = withHandle(false) { NativeBridge.nativeDraw(it) }
        if (errorChanged) onErrorChanged?.invoke(error)
    }

    /** Deletes the GL program and buffer. Call on the GL thread before its context goes away. */
    public fun releaseGl(): Unit = withHandle(Unit) { NativeBridge.nativeReleaseGl(it) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?): Unit = surfaceCreated()

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int): Unit = surfaceChanged(width, height)

    override fun onDrawFrame(gl: GL10?): Unit = drawFrame()

    /** Frees the native renderer. GL objects die with their context; see [releaseGl]. */
    override fun close(): Unit = synchronized(lock) {
        if (handle != 0L) {
            NativeBridge.nativeDestroy(handle)
            handle = 0L
        }
    }

    public companion object {
        /**
         * Translates AGSL to the GLSL ES 1.00 fragment shader the renderer compiles.
         *
         * @throws IllegalArgumentException when the source cannot be translated, for example
         *   when it uses `uniform shader` or has no `half4 main(float2)` entry point.
         */
        @JvmStatic
        public fun translate(agsl: String): String = NativeBridge.nativeTranslate(agsl)
    }
}
