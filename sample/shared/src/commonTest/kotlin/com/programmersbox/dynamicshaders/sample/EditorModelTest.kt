package com.programmersbox.dynamicshaders.sample

import androidx.compose.ui.graphics.Color
import com.programmersbox.dynamicshaders.ShaderSource
import com.programmersbox.dynamicshaders.ShaderUniform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EditorModelTest {
    @Test
    fun findsTheLineInEveryRenderersErrors() {
        assertEquals(8, parseCompileError("error: 8: unknown identifier 'uGlow'").line)
        assertEquals(8, parseCompileError("GLSL compile failed: ERROR: 0:8: '=' : cannot convert from 'const int' to 'highp float'").line)
        assertEquals(3, parseCompileError("AGSL translation failed: line 3: uniform shader is not supported").line)
        assertEquals(
            "unknown identifier 'uGlow'",
            parseCompileError("error: 8: unknown identifier 'uGlow'\n1 error").message,
        )
    }

    @Test
    fun errorsWithoutALineKeepTheWholeMessage() {
        val problem = parseCompileError("uniform uTouch is declared as float2 but was given float")
        assertNull(problem.line)
        assertEquals("uniform uTouch is declared as float2 but was given float", problem.message)
    }

    @Test
    fun hintsForCommonMistakes() {
        val intLiteral = parseCompileError("ERROR: 0:8: '=' : cannot convert from 'const int' to 'highp float'")
        assertTrue(intLiteral.hint.orEmpty().contains("1.0"))
        assertNotNull(parseCompileError("error: 8: unknown identifier 'uGlow'").hint)
        assertNull(parseCompileError("error: 2: expected ';'").hint)
    }

    @Test
    fun makesAControlForEachDeclaredUniform() {
        val controls = controlsFor(ShaderSource(EditorSamples.bands)).associateBy { it.name }
        assertIs<UniformControl.Automatic>(controls.getValue("uTime"))
        assertIs<UniformControl.Automatic>(controls.getValue("uResolution"))
        assertIs<UniformControl.Automatic>(controls.getValue("uTouch"))
        assertEquals(UniformControl.Sliders("uSpeed", "float", 1, isInt = false, range = 0f..2f), controls["uSpeed"])
        assertEquals(UniformControl.Sliders("uBands", "int", 1, isInt = true, range = 1f..20f), controls["uBands"])
        assertEquals(UniformControl.ColorPicker("uGlow", "layout(color) float4", hasAlpha = true), controls["uGlow"])
    }

    @Test
    fun namesColorsAndOddTypes() {
        val source = ShaderSource(
            """
            uniform float3 uTint;
            uniform float3 uOffset;
            uniform float uWeights[4];
            uniform shader uImage;
            uniform float2x2 uMatrix;
            half4 main(float2 p) { return half4(1.0); }
            """.trimIndent(),
        )
        val controls = controlsFor(source).associateBy { it.name }
        assertIs<UniformControl.Sliders>(controls.getValue("uTint")) // "tint" is not "color"
        assertEquals(3, (controls.getValue("uOffset") as UniformControl.Sliders).count)
        assertIs<UniformControl.Unsupported>(controls.getValue("uWeights"))
        assertIs<UniformControl.Unsupported>(controls.getValue("uImage"))
        assertIs<UniformControl.Unsupported>(controls.getValue("uMatrix"))
        assertIs<UniformControl.ColorPicker>(controlsFor(ShaderSource("uniform half3 uBaseColor;")).single())
    }

    @Test
    fun valuesStartFromDefaultsAndSurviveEdits() {
        val controls = controlsFor(ShaderSource(EditorSamples.bands))
        val start = valuesFor(controls, emptyMap())
        assertEquals(ControlValue.Numbers(listOf(1f)), start["uSpeed"])
        assertEquals(ControlValue.Numbers(listOf(6f)), start["uBands"])
        assertEquals(ControlValue.Colour(editorSwatches[0]), start["uGlow"])
        assertEquals(ControlValue.Colour(editorSwatches[1]), start["uDeep"])
        assertNull(start["uTime"])

        val edited = start + ("uSpeed" to ControlValue.Numbers(listOf(1.7f)))
        // The same uniform, now a float2: the old value no longer fits, so it resets.
        val retyped = controlsFor(ShaderSource("uniform float2 uSpeed;"))
        assertEquals(ControlValue.Numbers(listOf(1.7f)), valuesFor(controls, edited)["uSpeed"])
        assertEquals(ControlValue.Numbers(listOf(0.5f, 0.5f)), valuesFor(retyped, edited)["uSpeed"])
    }

    @Test
    fun uniformsMatchTheDeclaredTypes() {
        val source = ShaderSource(EditorSamples.bands)
        val controls = controlsFor(source)
        val values = valuesFor(controls, mapOf("uDeep" to ControlValue.Colour(Color.Red)))
        val uniforms = uniformsFor(controls, values, ShaderUniform.Vec2(0.25f, 0.75f))
        assertEquals(ShaderUniform.Vec2(0.25f, 0.75f), uniforms["uTouch"])
        assertEquals(ShaderUniform.IntValue(6), uniforms["uBands"])
        assertEquals(ShaderUniform.color(Color.Red), uniforms["uDeep"])
        assertNull(uniforms["uTime"], "built-ins are left to DynamicShader")
    }

    @Test
    fun shareLinksRoundTrip() {
        val code = EditorSamples.bands + "// ünïcode + & = #\n"
        val fragment = encodeShaderFragment(code)
        assertTrue(fragment.startsWith("shader="))
        assertTrue(fragment.none { it in "+/ #&" }, fragment)
        assertEquals(code, decodeShaderFragment("#$fragment"))
        assertEquals(code, decodeShaderFragment("#other=1&$fragment"))
        assertEquals(code, decodeShaderFragment(fragment.trimEnd('=')))
        assertNull(decodeShaderFragment(""))
        assertNull(decodeShaderFragment("#shader=%%%"))
    }
}
