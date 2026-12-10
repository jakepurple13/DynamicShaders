package com.programmersbox.dynamicshaders.sample

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import com.programmersbox.dynamicshaders.DynamicShader
import com.programmersbox.dynamicshaders.ShaderSource
import com.programmersbox.dynamicshaders.ShaderUniform
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Runs the editor's starting points through Skia, with the uniforms the editor would make. */
class EditorRenderTest {
    private fun errorFor(code: String): String? {
        val source = ShaderSource(code)
        val controls = controlsFor(source)
        val uniforms = uniformsFor(controls, valuesFor(controls, emptyMap()), ShaderUniform.Vec2(0.5f, 0.5f))
        var error: String? = "not reported"
        val scene = ImageComposeScene(64, 64) {
            DynamicShader(source, Modifier.fillMaxSize(), uniforms, animate = false, onError = { error = it })
        }
        try {
            repeat(3) { scene.render(it * 16_000_000L) }
        } finally {
            scene.close()
        }
        return error
    }

    @Test
    fun everyStartingPointButTheErrorExampleCompiles() {
        val all = mapOf("bands" to EditorSamples.bands) + SampleShaders.all
        for ((name, code) in all) assertNull(errorFor(code), "$name should compile with the editor's uniforms")
    }

    @Test
    fun theErrorExamplePointsAtLineEight() {
        val error = assertNotNull(errorFor(EditorSamples.broken))
        val problem = parseCompileError(error)
        assertEquals(8, problem.line, error)
        assertNotNull(problem.hint, error)
    }
}
