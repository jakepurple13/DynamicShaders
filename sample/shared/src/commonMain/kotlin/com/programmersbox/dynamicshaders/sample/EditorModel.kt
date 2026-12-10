package com.programmersbox.dynamicshaders.sample

import androidx.compose.ui.graphics.Color
import com.programmersbox.dynamicshaders.BuiltInUniforms
import com.programmersbox.dynamicshaders.ShaderSource
import com.programmersbox.dynamicshaders.ShaderUniform
import com.programmersbox.dynamicshaders.UniformDeclaration
import com.programmersbox.dynamicshaders.UniformType
import kotlin.io.encoding.Base64

/** The uniform the demo sets from the last tap on the shader, as a 0-1 position. */
const val TOUCH_UNIFORM: String = "uTouch"

/** A compile or uniform error, split into the line it points at and a hint for common mistakes. */
data class CompileProblem(val line: Int?, val message: String, val hint: String?)

private val errorLinePatterns = listOf(
    // GLSL compiler log from the OpenGL renderer: "ERROR: 0:8: '=' : cannot convert ..."
    Regex("""ERROR:\s*\d+:(\d+):\s*(.*)"""),
    // Skia RuntimeEffect: "error: 8: expected ';'"
    Regex("""error:\s*(\d+):\s*(.*)"""),
    // The Rust AGSL translator: "AGSL translation failed: line 8: ..."
    Regex("""line\s+(\d+):\s*(.*)"""),
)

/** Finds the first line number in [error], from any of the demo's renderers. */
fun parseCompileError(error: String): CompileProblem {
    for (pattern in errorLinePatterns) {
        val match = pattern.find(error) ?: continue
        val message = match.groupValues[2].trim().ifEmpty { error.trim() }
        return CompileProblem(match.groupValues[1].toIntOrNull(), message, hintFor(error))
    }
    return CompileProblem(null, error.trim(), hintFor(error))
}

private fun hintFor(error: String): String? {
    val text = error.lowercase()
    return when {
        "int" in text && "float" in text ->
            "Write float literals with a decimal point (1.0, not 1). Android 7–12 runs your shader as " +
                "GLSL ES 1.00, which needs them."
        "undeclared identifier" in text || "unknown identifier" in text ->
            "Declare it first. uTime and uResolution only exist if your shader declares them as uniforms."
        "main" in text && ("entry" in text || "signature" in text || "missing" in text) ->
            "The shader needs half4 main(float2 fragCoord)."
        "child" in text -> "Child shaders are not supported. Pass colors and numbers as uniforms."
        else -> null
    }
}

/** How the editor shows one uniform the shader declares. */
sealed interface UniformControl {
    val name: String

    /** The type as written in the shader, such as `float2` or `layout(color) half4`. */
    val typeLabel: String

    /** The demo sets it: `uTime`, `uResolution` and a `float2 uTouch`. */
    data class Automatic(override val name: String, override val typeLabel: String, val note: String) : UniformControl

    /** No control, with the reason. */
    data class Unsupported(override val name: String, override val typeLabel: String, val note: String) : UniformControl

    /** Swatches for a `layout(color)` uniform, or a float3/float4 named like a color. */
    data class ColorPicker(override val name: String, override val typeLabel: String, val hasAlpha: Boolean) : UniformControl

    /** One slider per component. */
    data class Sliders(
        override val name: String,
        override val typeLabel: String,
        val count: Int,
        val isInt: Boolean,
        val range: ClosedFloatingPointRange<Float>,
    ) : UniformControl
}

/** The values the editor's controls hold, by uniform name. */
sealed interface ControlValue {
    data class Colour(val color: Color) : ControlValue
    data class Numbers(val values: List<Float>) : ControlValue
}

/** Colors new color uniforms start with, in declaration order, and the swatches offered. */
val editorSwatches: List<Color> = listOf(
    Color(0xFF00D9FF), Color(0xFF1F0540), Color(0xFFF20DA6), Color(0xFF26F7B2),
    Color(0xFFFFB703), Color(0xFFFF7A59), Color(0xFFFFFFFF), Color(0xFF06283D),
)

private val colorName = Regex("colou?r", RegexOption.IGNORE_CASE)

private fun UniformDeclaration.typeLabel(): String {
    val base = when (type) {
        UniformType.Child -> "shader"
        UniformType.Unsupported -> "unsupported"
        else -> type.name.lowercase()
    }
    val array = arraySize?.let { "[$it]" }.orEmpty()
    return (if (isColor) "layout(color) " else "") + base + array
}

/** One control for each uniform [source] declares, in declaration order. */
fun controlsFor(source: ShaderSource): List<UniformControl> = source.uniforms.map { u ->
    val label = u.typeLabel()
    val type = u.type
    when {
        u.name == BuiltInUniforms.TIME && type == UniformType.Float ->
            UniformControl.Automatic(u.name, label, "Seconds since start, set for you")
        u.name == BuiltInUniforms.RESOLUTION && (type == UniformType.Float2 || type == UniformType.Float3) ->
            UniformControl.Automatic(u.name, label, "Size in pixels, set for you")
        u.name == TOUCH_UNIFORM && type == UniformType.Float2 ->
            UniformControl.Automatic(u.name, label, "Your last tap on the shader, from 0 to 1")
        type == UniformType.Child ->
            UniformControl.Unsupported(u.name, label, "Child shaders are not supported")
        u.arraySize != null ->
            UniformControl.Unsupported(u.name, label, "No control for arrays yet")
        (u.isColor || colorName.containsMatchIn(u.name)) &&
            (type == UniformType.Float3 || type == UniformType.Float4) ->
            UniformControl.ColorPicker(u.name, label, hasAlpha = type == UniformType.Float4)
        type == UniformType.Float || type == UniformType.Float2 || type == UniformType.Float3 || type == UniformType.Float4 ->
            UniformControl.Sliders(u.name, label, type.componentCount, isInt = false, range = if (type == UniformType.Float) 0f..2f else 0f..1f)
        type == UniformType.Int || type == UniformType.Int2 || type == UniformType.Int3 || type == UniformType.Int4 ->
            UniformControl.Sliders(u.name, label, type.componentCount, isInt = true, range = 1f..20f)
        else -> UniformControl.Unsupported(u.name, label, "No control for this type yet")
    }
}

/** The value a new control starts with. [colorIndex] counts color pickers before this one. */
fun defaultValue(control: UniformControl, colorIndex: Int): ControlValue? = when (control) {
    is UniformControl.ColorPicker -> ControlValue.Colour(editorSwatches[colorIndex % editorSwatches.size])
    is UniformControl.Sliders -> {
        val start = when {
            control.isInt -> 6f
            control.count > 1 -> 0.5f
            Regex("speed|zoom|scale|intensity", RegexOption.IGNORE_CASE).containsMatchIn(control.name) -> 1f
            Regex("thick|width", RegexOption.IGNORE_CASE).containsMatchIn(control.name) -> 0.35f
            else -> 0.5f
        }
        ControlValue.Numbers(List(control.count) { start })
    }
    else -> null
}

/** Each control's value: the one in [values] if it still fits, else its default. */
fun valuesFor(controls: List<UniformControl>, values: Map<String, ControlValue>): Map<String, ControlValue> {
    var colorIndex = 0
    val out = LinkedHashMap<String, ControlValue>()
    for (control in controls) {
        val index = if (control is UniformControl.ColorPicker) colorIndex++ else 0
        val current = values[control.name]
        val fits = when (control) {
            is UniformControl.ColorPicker -> current is ControlValue.Colour
            is UniformControl.Sliders -> current is ControlValue.Numbers && current.values.size == control.count
            else -> false
        }
        val value = if (fits) current else defaultValue(control, index)
        if (value != null) out[control.name] = value
    }
    return out
}

/** The uniforms to hand to `DynamicShader` for [controls] and their [values], plus the tap position. */
fun uniformsFor(
    controls: List<UniformControl>,
    values: Map<String, ControlValue>,
    touch: ShaderUniform,
): Map<String, ShaderUniform> = buildMap {
    for (control in controls) {
        when (control) {
            is UniformControl.Automatic -> if (control.name == TOUCH_UNIFORM) put(control.name, touch)
            is UniformControl.ColorPicker -> {
                val color = (values[control.name] as? ControlValue.Colour)?.color ?: continue
                put(control.name, if (control.hasAlpha) ShaderUniform.color(color) else ShaderUniform.rgb(color))
            }
            is UniformControl.Sliders -> {
                val v = (values[control.name] as? ControlValue.Numbers)?.values ?: continue
                put(control.name, numbers(v, control.isInt))
            }
            is UniformControl.Unsupported -> Unit
        }
    }
}

private fun numbers(v: List<Float>, isInt: Boolean): ShaderUniform = if (isInt) {
    val i = v.map { it.toInt() }
    when (i.size) {
        1 -> ShaderUniform.IntValue(i[0])
        2 -> ShaderUniform.IntVec2(i[0], i[1])
        3 -> ShaderUniform.IntVec3(i[0], i[1], i[2])
        else -> ShaderUniform.IntVec4(i[0], i[1], i[2], i[3])
    }
} else {
    when (v.size) {
        1 -> ShaderUniform.FloatValue(v[0])
        2 -> ShaderUniform.Vec2(v[0], v[1])
        3 -> ShaderUniform.Vec3(v[0], v[1], v[2])
        else -> ShaderUniform.Vec4(v[0], v[1], v[2], v[3])
    }
}

private const val SHARE_KEY = "shader="

/** The URL fragment that carries [code], such as `shader=dW5pZm9ybS...`. */
fun encodeShaderFragment(code: String): String = SHARE_KEY + Base64.UrlSafe.encode(code.encodeToByteArray())

/** The shader in a URL fragment made by [encodeShaderFragment], or null if there is none or it is damaged. */
fun decodeShaderFragment(fragment: String): String? {
    val encoded = fragment.removePrefix("#").split('&').firstOrNull { it.startsWith(SHARE_KEY) }
        ?.removePrefix(SHARE_KEY) ?: return null
    return runCatching {
        Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(encoded).decodeToString()
    }.getOrNull()?.takeIf { it.isNotBlank() }
}
