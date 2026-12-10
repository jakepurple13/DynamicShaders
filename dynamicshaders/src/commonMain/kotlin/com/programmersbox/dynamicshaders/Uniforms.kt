package com.programmersbox.dynamicshaders

import androidx.compose.ui.geometry.Size

/** Names of the uniforms [DynamicShader] sets for you when the shader declares them. */
public object BuiltInUniforms {
    /**
     * `uniform float uTime;` seconds since the shader started animating, wrapped at
     * `timeWrapSeconds` to keep float precision.
     */
    public const val TIME: String = "uTime"

    /** `uniform float2 uResolution;` (or `float3`, with z = 1) the drawing size in pixels. */
    public const val RESOLUTION: String = "uResolution"
}

/** A uniform value ready for a renderer: exactly one of [floats] and [ints] is set. */
internal class ResolvedUniform(
    val name: String,
    val floats: FloatArray?,
    val ints: IntArray?,
    val isColor: Boolean,
)

/**
 * Checks [values] against the uniforms [source] declares. Returns a message describing every
 * mismatch, or `null` when all values fit. Values for undeclared names are not an error.
 */
internal fun validateUniforms(source: ShaderSource, values: Map<String, ShaderUniform>): String? {
    val problems = buildList {
        source.uniforms.filter { it.type == UniformType.Child }.forEach {
            add("uniform ${it.name}: child effects (uniform shader / colorFilter / blender) are not supported")
        }
        for ((name, value) in values) {
            val decl = source.uniform(name) ?: continue
            if (!fits(decl, value)) {
                add("uniform $name is declared as ${describe(decl)} but was given $value")
            }
        }
    }
    return problems.takeIf { it.isNotEmpty() }?.joinToString("\n")
}

private fun describe(decl: UniformDeclaration): String =
    decl.type.name.lowercase() + (decl.arraySize?.let { "[$it]" } ?: "")

private fun fits(decl: UniformDeclaration, value: ShaderUniform): Boolean =
    decl.arraySize == null &&
        decl.type.componentCount in 1..4 &&
        decl.type.isInt == value.isInt &&
        decl.type.componentCount == value.componentCount &&
        !(decl.isColor && decl.type.componentCount < 3)

/**
 * The uniforms to set for one frame: the built-ins the shader declares, then every value from
 * [values] that matches its declaration. A value in [values] overrides a built-in of the same name.
 */
internal fun resolveUniforms(
    source: ShaderSource,
    values: Map<String, ShaderUniform>,
    timeSeconds: Float,
    size: Size,
): List<ResolvedUniform> {
    val result = ArrayList<ResolvedUniform>(values.size + 2)
    source.uniform(BuiltInUniforms.TIME)?.let {
        if (BuiltInUniforms.TIME !in values && it.type == UniformType.Float && it.arraySize == null) {
            result += ResolvedUniform(it.name, floatArrayOf(timeSeconds), null, it.isColor)
        }
    }
    source.uniform(BuiltInUniforms.RESOLUTION)?.let {
        if (BuiltInUniforms.RESOLUTION !in values && it.arraySize == null) {
            when (it.type) {
                UniformType.Float2 -> result += ResolvedUniform(it.name, floatArrayOf(size.width, size.height), null, false)
                UniformType.Float3 -> result += ResolvedUniform(it.name, floatArrayOf(size.width, size.height, 1f), null, false)
                else -> Unit
            }
        }
    }
    for ((name, value) in values) {
        val decl = source.uniform(name) ?: continue
        if (!fits(decl, value)) continue
        result += if (value.isInt) {
            ResolvedUniform(name, null, value.ints(), decl.isColor)
        } else {
            ResolvedUniform(name, value.floats(), null, decl.isColor)
        }
    }
    return result
}
