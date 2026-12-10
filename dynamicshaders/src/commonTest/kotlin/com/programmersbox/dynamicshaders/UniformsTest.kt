package com.programmersbox.dynamicshaders

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UniformsTest {
    private val source = ShaderSource(
        """
        uniform float uTime;
        uniform float3 uResolution;
        uniform float2 uTouch;
        uniform int uCount;
        layout(color) uniform half4 uColor;
        uniform float uArr[2];
        half4 main(float2 p) { return half4(1.0); }
        """.trimIndent(),
    )

    @Test
    fun resolvesBuiltIns() {
        val resolved = resolveUniforms(source, emptyMap(), timeSeconds = 2.5f, size = Size(100f, 50f))
        assertContentEquals(floatArrayOf(2.5f), resolved.single { it.name == "uTime" }.floats)
        assertContentEquals(floatArrayOf(100f, 50f, 1f), resolved.single { it.name == "uResolution" }.floats)
    }

    @Test
    fun skipsBuiltInsTheShaderDoesNotDeclare() {
        val resolved = resolveUniforms(ShaderSource("uniform float x;"), emptyMap(), 1f, Size(1f, 1f))
        assertTrue(resolved.isEmpty())
    }

    @Test
    fun userValueOverridesBuiltIn() {
        val resolved = resolveUniforms(source, mapOf("uTime" to 9f.asUniform()), 1f, Size(1f, 1f))
        assertContentEquals(floatArrayOf(9f), resolved.single { it.name == "uTime" }.floats)
    }

    @Test
    fun resolvesMatchingValuesAndMarksColors() {
        val resolved = resolveUniforms(
            source,
            mapOf(
                "uTouch" to ShaderUniform.Vec2(0.25f, 0.75f),
                "uCount" to 3.asUniform(),
                "uColor" to Color.Red.asUniform(),
                "uUndeclared" to 1f.asUniform(),
            ),
            0f,
            Size(1f, 1f),
        ).associateBy { it.name }
        assertContentEquals(floatArrayOf(0.25f, 0.75f), resolved.getValue("uTouch").floats)
        assertContentEquals(intArrayOf(3), resolved.getValue("uCount").ints)
        assertTrue(resolved.getValue("uColor").isColor)
        assertContentEquals(floatArrayOf(1f, 0f, 0f, 1f), resolved.getValue("uColor").floats)
        assertNull(resolved["uUndeclared"])
    }

    @Test
    fun mismatchedValuesAreSkippedAndReported() {
        val values = mapOf(
            "uTouch" to ShaderUniform.Vec3(1f, 2f, 3f),
            "uCount" to 1f.asUniform(),
            "uArr" to 1f.asUniform(),
        )
        val resolved = resolveUniforms(source, values, 0f, Size(1f, 1f)).map { it.name }
        assertTrue("uTouch" !in resolved && "uCount" !in resolved && "uArr" !in resolved)

        val error = assertNotNull(validateUniforms(source, values))
        assertContains(error, "uTouch is declared as float2")
        assertContains(error, "uCount is declared as int")
        assertContains(error, "uArr is declared as float[2]")
    }

    @Test
    fun validValuesProduceNoError() {
        assertNull(validateUniforms(source, mapOf("uTouch" to Offset(1f, 2f).asUniform())))
    }

    @Test
    fun childEffectsAreReported() {
        val error = validateUniforms(ShaderSource("uniform shader image;"), emptyMap())
        assertContains(assertNotNull(error), "child effects")
    }

    @Test
    fun normalizedTouchIsClampedWithTopLeftOrigin() {
        assertEquals(ShaderUniform.Vec2(0.5f, 0.25f), ShaderUniform.normalized(Offset(50f, 25f), Size(100f, 100f)))
        assertEquals(ShaderUniform.Vec2(1f, 0f), ShaderUniform.normalized(Offset(500f, -5f), Size(100f, 100f)))
        assertEquals(ShaderUniform.Vec2(0f, 0f), ShaderUniform.normalized(Offset(5f, 5f), Size.Zero))
    }

    @Test
    fun colorHelpers() {
        assertEquals(ShaderUniform.Vec3(0f, 0f, 1f), ShaderUniform.rgb(Color.Blue))
        assertEquals(ShaderUniform.Vec4(0f, 1f, 0f, 1f), ShaderUniform.color(Color.Green))
        assertEquals(ShaderUniform.Vec2(3f, 4f), ShaderUniform.size(Size(3f, 4f)))
    }
}
