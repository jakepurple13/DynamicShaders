package com.programmersbox.dynamicshaders

import androidx.compose.runtime.Immutable

/**
 * The kind of value a uniform holds, as declared in the shader.
 *
 * [componentCount] is 1-4 for scalars and vectors, 4/9/16 for matrices and 0 for child
 * effects ([Child]) and types this library does not set ([Unsupported]).
 */
public enum class UniformType(public val componentCount: Int, public val isInt: Boolean) {
    Float(1, false),
    Float2(2, false),
    Float3(3, false),
    Float4(4, false),
    Int(1, true),
    Int2(2, true),
    Int3(3, true),
    Int4(4, true),
    Float2x2(4, false),
    Float3x3(9, false),
    Float4x4(16, false),

    /** `uniform shader`, `colorFilter` or `blender`. Not supported by [DynamicShader]. */
    Child(0, false),
    Unsupported(0, false),
    ;

    public companion object {
        /** Maps an SkSL / GLSL type name to a [UniformType]. */
        public fun fromTypeName(name: String): UniformType = when (name) {
            "float", "half" -> Float
            "float2", "half2", "vec2" -> Float2
            "float3", "half3", "vec3" -> Float3
            "float4", "half4", "vec4" -> Float4
            "int", "short" -> Int
            "int2", "short2", "ivec2" -> Int2
            "int3", "short3", "ivec3" -> Int3
            "int4", "short4", "ivec4" -> Int4
            "float2x2", "half2x2", "mat2" -> Float2x2
            "float3x3", "half3x3", "mat3" -> Float3x3
            "float4x4", "half4x4", "mat4" -> Float4x4
            "shader", "colorFilter", "blender" -> Child
            else -> Unsupported
        }
    }
}

/**
 * A uniform declared by a shader.
 *
 * @property isColor `true` for `layout(color)` uniforms. Android's `RuntimeShader` needs these
 *   set through its color API, which DynamicShaders does for you.
 * @property arraySize the array length for `uniform float a[4]`, or `null` for a single value.
 */
@Immutable
public data class UniformDeclaration(
    val name: String,
    val type: UniformType,
    val isColor: Boolean = false,
    val arraySize: Int? = null,
)

/**
 * AGSL / SkSL source and the uniforms it declares.
 *
 * DynamicShaders uses one shader language on every platform: the SkSL dialect Android calls
 * AGSL. A shader has an entry point `half4 main(float2 fragCoord)` that returns a
 * premultiplied color for the pixel at `fragCoord`, in pixels from the top-left corner.
 *
 * ```
 * uniform float uTime;
 * uniform float2 uResolution;
 *
 * half4 main(float2 fragCoord) {
 *     float2 uv = fragCoord / uResolution;
 *     return half4(uv, 0.5 + 0.5 * sin(uTime), 1.0);
 * }
 * ```
 */
@Immutable
public class ShaderSource(public val sksl: String) {
    /** The declared uniforms, in source order. */
    public val uniforms: List<UniformDeclaration> = parseUniforms(sksl)

    private val byName = uniforms.associateBy { it.name }

    /** The declaration of the uniform called [name], or `null`. */
    public fun uniform(name: String): UniformDeclaration? = byName[name]

    override fun equals(other: Any?): Boolean = other is ShaderSource && other.sksl == sksl

    override fun hashCode(): Int = sksl.hashCode()

    override fun toString(): String = "ShaderSource(${uniforms.size} uniforms)"

    internal companion object {
        private val blockComment = Regex("""/\*[\s\S]*?\*/""")
        private val lineComment = Regex("""//[^\n]*""")
        private val declaration = Regex(
            """(layout\s*\(([^)]*)\)\s*)?\buniform\s+(?:(?:lowp|mediump|highp)\s+)?(\w+)\s+([^;]+);""",
        )
        // `]` is escaped: an unescaped one is a syntax error in JavaScript unicode regexes.
        private val nameAndArray = Regex("""^\s*(\w+)\s*(?:\[\s*(\d+)\s*\])?\s*$""")

        fun parseUniforms(sksl: String): List<UniformDeclaration> {
            val code = sksl.replace(blockComment, " ").replace(lineComment, "")
            return declaration.findAll(code).flatMap { match ->
                val isColor = match.groupValues[2].split(',').any { it.trim() == "color" }
                val type = UniformType.fromTypeName(match.groupValues[3])
                match.groupValues[4].split(',').mapNotNull { part ->
                    nameAndArray.find(part)?.let {
                        UniformDeclaration(
                            name = it.groupValues[1],
                            type = type,
                            isColor = isColor,
                            arraySize = it.groupValues[2].toIntOrNull(),
                        )
                    }
                }
            }.toList()
        }
    }
}
