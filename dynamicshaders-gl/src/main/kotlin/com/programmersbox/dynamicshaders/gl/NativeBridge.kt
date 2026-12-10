package com.programmersbox.dynamicshaders.gl

/**
 * The JNI surface of `libdynamic_shaders.so`. The Rust side binds these methods with
 * `RegisterNatives` in `JNI_OnLoad`, so their names and signatures must match
 * `rust/src/bridge.rs`. `consumer-rules.pro` keeps them through R8.
 *
 * Handles are owned by [GlShaderRenderer]; nothing else should call these.
 */
internal object NativeBridge {
    init {
        System.loadLibrary("dynamic_shaders")
    }

    @JvmStatic external fun nativeCreate(): Long

    @JvmStatic external fun nativeDestroy(handle: Long)

    @JvmStatic external fun nativeOnSurfaceCreated(handle: Long)

    @JvmStatic external fun nativeOnSurfaceChanged(handle: Long, width: Int, height: Int)

    /** Draws a frame. Returns true when the error state changed. */
    @JvmStatic external fun nativeDraw(handle: Long): Boolean

    @JvmStatic external fun nativeReleaseGl(handle: Long)

    @JvmStatic external fun nativeSetShader(handle: Long, agsl: String)

    @JvmStatic external fun nativeSetFloatUniform(handle: Long, name: String, values: FloatArray)

    @JvmStatic external fun nativeSetIntUniform(handle: Long, name: String, values: IntArray)

    @JvmStatic external fun nativeRemoveUniform(handle: Long, name: String)

    @JvmStatic external fun nativeClearUniforms(handle: Long)

    @JvmStatic external fun nativeGetError(handle: Long): String?

    /** Throws [IllegalArgumentException] when the source cannot be translated. */
    @JvmStatic external fun nativeTranslate(agsl: String): String
}
