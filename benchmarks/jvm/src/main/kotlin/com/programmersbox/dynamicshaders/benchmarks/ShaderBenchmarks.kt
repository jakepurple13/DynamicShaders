package com.programmersbox.dynamicshaders.benchmarks

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.use
import com.programmersbox.dynamicshaders.DynamicShader
import com.programmersbox.dynamicshaders.ShaderSource
import com.programmersbox.dynamicshaders.ShaderUniform
import com.programmersbox.dynamicshaders.asUniform
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Blackhole
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import org.jetbrains.skia.RuntimeEffect

/** Parsing the uniforms a shader declares; done once per shader change. */
@State(Scope.Benchmark)
class ShaderSourceBenchmark {
    @Param("gradient", "plasma", "caustics", "rings")
    var shader: String = "caustics"

    private lateinit var sksl: String

    @Setup
    fun setUp() {
        sksl = SampleShaders.all.getValue(shader)
    }

    @Benchmark
    fun parseUniforms(bh: Blackhole) = bh.consume(ShaderSource(sksl).uniforms)
}

/** Compiling SkSL with Skia; what a shader change costs on iOS, desktop and web. */
@State(Scope.Benchmark)
class SkiaCompileBenchmark {
    @Param("gradient", "caustics")
    var shader: String = "caustics"

    @Benchmark
    fun compile(bh: Blackhole) = RuntimeEffect.makeForShader(SampleShaders.all.getValue(shader)).use { bh.consume(it) }
}

/**
 * One full Compose frame of [DynamicShader]: uniform resolution, Skia shader build and a
 * 512x512 raster draw. This is the per-frame cost of an animating shader.
 */
@OptIn(ExperimentalComposeUiApi::class)
@State(Scope.Benchmark)
class RenderFrameBenchmark {
    @Param("gradient", "caustics")
    var shader: String = "caustics"

    private lateinit var scene: ImageComposeScene
    private var frame = 0L
    private val intensity = mutableStateOf(1f)

    @Setup
    fun setUp() {
        val source = SampleShaders.all.getValue(shader)
        scene = ImageComposeScene(width = 512, height = 512) {
            DynamicShader(
                shader = source,
                modifier = Modifier.fillMaxSize(),
                uniforms = mapOf(
                    "uTouch" to ShaderUniform.Vec2(0.5f, 0.5f),
                    "uIntensity" to intensity.value.asUniform(),
                    "uSpeed" to 1f.asUniform(),
                    "uPrimaryColor" to ShaderUniform.rgb(Color.Cyan),
                    "uAccentColor" to ShaderUniform.rgb(Color.Magenta),
                    "uBaseColor" to ShaderUniform.rgb(Color.DarkGray),
                ),
            )
        }
        scene.render(0)
    }

    @TearDown
    fun tearDown() = scene.close()

    @Benchmark
    fun renderFrame(bh: Blackhole) {
        frame += 16_666_667L
        bh.consume(scene.render(frame))
    }
}
