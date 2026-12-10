package com.programmersbox.dynamicshaders.sample

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.dynamicshaders.DynamicShader
import com.programmersbox.dynamicshaders.ShaderBackend
import com.programmersbox.dynamicshaders.ShaderUniform
import com.programmersbox.dynamicshaders.asUniform
import com.programmersbox.dynamicshaders.shaderRendererName
import kotlinx.coroutines.launch

data class Palette(val name: String, val primary: Color, val accent: Color, val base: Color)

val palettes = listOf(
    Palette("Cyber", Color(0xFF00D9FF), Color(0xFFF20DA6), Color(0xFF1F0540)),
    Palette("Emerald", Color(0xFF26F7B2), Color(0xFFFFB703), Color(0xFF06283D)),
    Palette("Sunset", Color(0xFFFF7A59), Color(0xFFFFD166), Color(0xFF2B0F3A)),
)

private const val EDITOR = "editor"

/** The DynamicShaders demo: a gallery of shaders, live uniforms and a live shader editor. */
@Composable
fun App(initialBackend: ShaderBackend = ShaderBackend.Auto) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        var selected by remember { mutableStateOf(SampleShaders.all.keys.first { it == "caustics" }) }
        var editorSource by remember { mutableStateOf(SampleShaders.plasma) }
        var backend by remember { mutableStateOf(initialBackend) }
        var animate by remember { mutableStateOf(true) }
        var speed by remember { mutableFloatStateOf(1f) }
        var rings by remember { mutableFloatStateOf(6f) }
        var palette by remember { mutableStateOf(palettes.first()) }
        var touch by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
        var error by remember { mutableStateOf<String?>(null) }
        val intensity = remember { Animatable(0.3f) }
        val scope = rememberCoroutineScope()

        val shader = if (selected == EDITOR) editorSource else SampleShaders.all.getValue(selected)
        val uniforms = mapOf(
            "uTouch" to touch.asUniform(),
            "uIntensity" to intensity.value.asUniform(),
            "uSpeed" to speed.asUniform(),
            "uPrimaryColor" to ShaderUniform.rgb(palette.primary),
            "uAccentColor" to ShaderUniform.rgb(palette.accent),
            "uBaseColor" to ShaderUniform.rgb(palette.base),
            "uRings" to rings.toInt().asUniform(),
            "uColor" to palette.primary.asUniform(),
        )

        Box(Modifier.fillMaxSize().background(Color(0xFF0A0F1E))) {
            DynamicShader(
                shader = shader,
                modifier = Modifier.fillMaxSize().testTag("shader"),
                uniforms = uniforms,
                animate = animate,
                backend = backend,
                onError = { error = it },
            )
            // A sibling on top takes the taps, so it works the same over every renderer.
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectTapGestures { point ->
                        touch = (ShaderUniform.normalized(point, size.toSizeF()) as ShaderUniform.Vec2).let {
                            Offset(it.x, it.y)
                        }
                        scope.launch {
                            intensity.snapTo(2f)
                            intensity.animateTo(0.3f, tween(1500))
                        }
                    }
                },
            )

            Column(
                Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp)
                    .widthIn(max = 560.dp).fillMaxWidth(),
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ) {
                    Column(
                        Modifier.padding(16.dp).heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("DynamicShaders", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            "Renderer: ${shaderRendererName(backend)} · tap anywhere for a ripple",
                            style = MaterialTheme.typography.bodySmall,
                        )

                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (SampleShaders.all.keys + EDITOR).forEach { name ->
                                FilterChip(
                                    selected = selected == name,
                                    onClick = { selected = name },
                                    label = { Text(name.replaceFirstChar { it.uppercase() }) },
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            palettes.forEach { p ->
                                FilterChip(
                                    selected = palette == p,
                                    onClick = { palette = p },
                                    label = { Text(p.name) },
                                    leadingIcon = { Box(Modifier.size(12.dp).clip(CircleShape).background(p.primary)) },
                                )
                            }
                        }

                        LabeledSlider("Speed ${speed.format1()}x", speed, 0.2f..4f) { speed = it }
                        if (selected == "rings") LabeledSlider("Rings ${rings.toInt()}", rings, 1f..20f) { rings = it }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Animate", Modifier.weight(1f))
                            Switch(checked = animate, onCheckedChange = { animate = it })
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ShaderBackend.entries.forEach { b ->
                                FilterChip(selected = backend == b, onClick = { backend = b }, label = { Text(b.name) })
                            }
                        }

                        if (selected == EDITOR) {
                            OutlinedTextField(
                                value = editorSource,
                                onValueChange = { editorSource = it },
                                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
                                label = { Text("AGSL / SkSL") },
                            )
                        }

                        error?.let {
                            Text(
                                it,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            )
                        }
                        Spacer(Modifier.size(2.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge)
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

private fun Float.format1(): String {
    val tenths = kotlin.math.round(this * 10).toInt()
    return "${tenths / 10}.${tenths % 10}"
}

private fun androidx.compose.ui.unit.IntSize.toSizeF() =
    androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat())
