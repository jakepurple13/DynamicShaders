package com.programmersbox.dynamicshaders

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShaderSourceTest {
    @Test
    fun parsesScalarAndVectorUniforms() {
        val source = ShaderSource(
            """
            uniform float uTime;
            uniform float2 uResolution;
            uniform half3 uTint;
            uniform int uCount;
            uniform int4 uFlags;
            half4 main(float2 p) { return half4(1.0); }
            """.trimIndent(),
        )
        assertEquals(
            listOf(
                UniformDeclaration("uTime", UniformType.Float),
                UniformDeclaration("uResolution", UniformType.Float2),
                UniformDeclaration("uTint", UniformType.Float3),
                UniformDeclaration("uCount", UniformType.Int),
                UniformDeclaration("uFlags", UniformType.Int4),
            ),
            source.uniforms,
        )
    }

    @Test
    fun parsesLayoutColorArraysAndLists() {
        val source = ShaderSource(
            """
            layout(color) uniform half4 uColor;
            uniform float a, b[3], c;
            uniform shader image;
            uniform mediump float2 q;
            """.trimIndent(),
        )
        assertEquals(UniformDeclaration("uColor", UniformType.Float4, isColor = true), source.uniform("uColor"))
        assertEquals(UniformDeclaration("b", UniformType.Float, arraySize = 3), source.uniform("b"))
        assertEquals(UniformType.Float, source.uniform("c")?.type)
        assertEquals(UniformType.Child, source.uniform("image")?.type)
        assertEquals(UniformType.Float2, source.uniform("q")?.type)
    }

    @Test
    fun ignoresCommentedOutUniforms() {
        val source = ShaderSource(
            """
            // uniform float uHidden;
            /* uniform float uAlsoHidden;
               uniform float uStillHidden; */
            uniform float uVisible;
            """.trimIndent(),
        )
        assertEquals(listOf("uVisible"), source.uniforms.map { it.name })
    }

    @Test
    fun unknownUniformIsNull() {
        assertNull(ShaderSource("uniform float a;").uniform("b"))
    }

    @Test
    fun matrixTypes() {
        val source = ShaderSource("uniform float3x3 m; uniform half2x2 n; uniform mat4 o;")
        assertEquals(listOf(UniformType.Float3x3, UniformType.Float2x2, UniformType.Float4x4), source.uniforms.map { it.type })
    }

    @Test
    fun equalityIsBySource() {
        assertEquals(ShaderSource("uniform float a;"), ShaderSource("uniform float a;"))
        assertTrue(ShaderSource("a").hashCode() == ShaderSource("a").hashCode())
    }

    @Test
    fun sampleShadersParse() {
        for ((name, sksl) in SampleShaders.all) {
            val names = ShaderSource(sksl).uniforms.map { it.name }
            assertTrue(BuiltInUniforms.TIME in names, "$name declares uTime")
            assertTrue(BuiltInUniforms.RESOLUTION in names, "$name declares uResolution")
        }
    }
}
