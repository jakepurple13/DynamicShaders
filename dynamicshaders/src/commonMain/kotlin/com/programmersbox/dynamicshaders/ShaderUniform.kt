package com.programmersbox.dynamicshaders

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color

/**
 * A value for a shader `uniform`. Pass these to [DynamicShader] in a map keyed by uniform name.
 *
 * Match the declared type: [FloatValue] for `float`, [Vec2] for `float2`, [IntValue] for `int`,
 * and so on. A value whose type does not match its declaration is skipped and reported through
 * `onError`. Values for names the shader does not declare are ignored, so one map can serve
 * several shaders.
 */
@Immutable
public sealed interface ShaderUniform {
    /** `float` / `half` */
    public data class FloatValue(val x: Float) : ShaderUniform

    /** `float2` / `half2` / `vec2` */
    public data class Vec2(val x: Float, val y: Float) : ShaderUniform

    /** `float3` / `half3` / `vec3` */
    public data class Vec3(val x: Float, val y: Float, val z: Float) : ShaderUniform

    /** `float4` / `half4` / `vec4` */
    public data class Vec4(val x: Float, val y: Float, val z: Float, val w: Float) : ShaderUniform

    /** `int` */
    public data class IntValue(val x: Int) : ShaderUniform

    /** `int2` */
    public data class IntVec2(val x: Int, val y: Int) : ShaderUniform

    /** `int3` */
    public data class IntVec3(val x: Int, val y: Int, val z: Int) : ShaderUniform

    /** `int4` */
    public data class IntVec4(val x: Int, val y: Int, val z: Int, val w: Int) : ShaderUniform

    public companion object {
        /** A `float4` (or `layout(color) half4`) holding [color]'s red, green, blue and alpha. */
        public fun color(color: Color): ShaderUniform = Vec4(color.red, color.green, color.blue, color.alpha)

        /** A `float3` (or `layout(color) half3`) holding [color]'s red, green and blue. */
        public fun rgb(color: Color): ShaderUniform = Vec3(color.red, color.green, color.blue)

        /** A `float2` holding [offset]. */
        public fun offset(offset: Offset): ShaderUniform = Vec2(offset.x, offset.y)

        /** A `float2` holding [size]'s width and height. */
        public fun size(size: Size): ShaderUniform = Vec2(size.width, size.height)

        /**
         * A `float2` touch point normalized to 0..1 within [bounds], with a top-left origin, the
         * same orientation as the shader's `fragCoord`.
         */
        public fun normalized(point: Offset, bounds: Size): ShaderUniform = Vec2(
            x = if (bounds.width > 0f) (point.x / bounds.width).coerceIn(0f, 1f) else 0f,
            y = if (bounds.height > 0f) (point.y / bounds.height).coerceIn(0f, 1f) else 0f,
        )
    }
}

/** Shorthand for [ShaderUniform.FloatValue]. */
public fun Float.asUniform(): ShaderUniform = ShaderUniform.FloatValue(this)

/** Shorthand for [ShaderUniform.IntValue]. */
public fun Int.asUniform(): ShaderUniform = ShaderUniform.IntValue(this)

/** Shorthand for [ShaderUniform.color]. */
public fun Color.asUniform(): ShaderUniform = ShaderUniform.color(this)

/** Shorthand for [ShaderUniform.offset]. */
public fun Offset.asUniform(): ShaderUniform = ShaderUniform.offset(this)

internal val ShaderUniform.isInt: Boolean
    get() = this is ShaderUniform.IntValue || this is ShaderUniform.IntVec2 ||
        this is ShaderUniform.IntVec3 || this is ShaderUniform.IntVec4

internal val ShaderUniform.componentCount: Int
    get() = when (this) {
        is ShaderUniform.FloatValue, is ShaderUniform.IntValue -> 1
        is ShaderUniform.Vec2, is ShaderUniform.IntVec2 -> 2
        is ShaderUniform.Vec3, is ShaderUniform.IntVec3 -> 3
        is ShaderUniform.Vec4, is ShaderUniform.IntVec4 -> 4
    }

internal fun ShaderUniform.floats(): FloatArray = when (this) {
    is ShaderUniform.FloatValue -> floatArrayOf(x)
    is ShaderUniform.Vec2 -> floatArrayOf(x, y)
    is ShaderUniform.Vec3 -> floatArrayOf(x, y, z)
    is ShaderUniform.Vec4 -> floatArrayOf(x, y, z, w)
    else -> error("$this is an int uniform")
}

internal fun ShaderUniform.ints(): IntArray = when (this) {
    is ShaderUniform.IntValue -> intArrayOf(x)
    is ShaderUniform.IntVec2 -> intArrayOf(x, y)
    is ShaderUniform.IntVec3 -> intArrayOf(x, y, z)
    is ShaderUniform.IntVec4 -> intArrayOf(x, y, z, w)
    else -> error("$this is a float uniform")
}
