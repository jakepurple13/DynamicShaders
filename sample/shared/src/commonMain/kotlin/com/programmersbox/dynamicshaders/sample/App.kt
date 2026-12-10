package com.programmersbox.dynamicshaders.sample

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.programmersbox.dynamicshaders.DynamicShader
import com.programmersbox.dynamicshaders.ShaderBackend
import com.programmersbox.dynamicshaders.ShaderSource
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

/** Wide windows show the editor as a side panel; narrower ones as a bottom sheet. */
private val SidePanelMinWidth = 840.dp

/**
 * The DynamicShaders demo: a gallery of shaders with live uniforms, and an editor that runs any
 * pasted shader and makes a control for each uniform it declares.
 */
@Composable
fun App(initialBackend: ShaderBackend = ShaderBackend.Auto) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        val sharedShader = remember { sharedShaderFromLink() }
        var selected by remember { mutableStateOf(if (sharedShader != null) EDITOR else "caustics") }
        var editorCode by remember { mutableStateOf(TextFieldValue(sharedShader ?: EditorSamples.bands)) }
        var editorValues by remember { mutableStateOf(emptyMap<String, ControlValue>()) }
        var shareLabel by remember { mutableStateOf("Copy link") }
        var backend by remember { mutableStateOf(initialBackend) }
        var animate by remember { mutableStateOf(true) }
        var speed by remember { mutableFloatStateOf(1f) }
        var rings by remember { mutableFloatStateOf(6f) }
        var palette by remember { mutableStateOf(palettes.first()) }
        var touch by remember { mutableStateOf(Offset(0.5f, 0.5f)) }
        var error by remember { mutableStateOf<String?>(null) }
        val intensity = remember { Animatable(0.3f) }
        val scope = rememberCoroutineScope()

        val inEditor = selected == EDITOR
        val code = if (inEditor) editorCode.text else SampleShaders.all.getValue(selected)
        val source = remember(code) { ShaderSource(code) }
        val controls = remember(source) { controlsFor(source) }
        val controlValues = valuesFor(controls, editorValues)
        LaunchedEffect(editorCode.text) { shareLabel = "Copy link" }

        val uniforms = if (inEditor) {
            uniformsFor(controls, controlValues, touch.asUniform())
        } else {
            mapOf(
                "uTouch" to touch.asUniform(),
                "uIntensity" to intensity.value.asUniform(),
                "uSpeed" to speed.asUniform(),
                "uPrimaryColor" to ShaderUniform.rgb(palette.primary),
                "uAccentColor" to ShaderUniform.rgb(palette.accent),
                "uBaseColor" to ShaderUniform.rgb(palette.base),
                "uRings" to rings.toInt().asUniform(),
                "uColor" to palette.primary.asUniform(),
            )
        }

        BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF0A0F1E))) {
            DynamicShader(
                source = source,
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

            val wide = maxWidth >= SidePanelMinWidth
            val compactEditor = !wide || maxHeight < 700.dp
            val panelModifier = when {
                inEditor && wide -> Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(12.dp)
                    .width(540.dp).fillMaxHeight()
                inEditor -> Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp)
                    .fillMaxWidth().height(maxHeight * 0.85f)
                else -> Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(12.dp)
                    .widthIn(max = 560.dp).fillMaxWidth()
            }

            Surface(
                modifier = panelModifier,
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = if (inEditor) 0.92f else 0.82f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (inEditor) "Shader editor" else "DynamicShaders",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        if (inEditor) CompileStatus(hasError = error != null)
                    }
                    Text(
                        if (inEditor) {
                            "Paste AGSL or SkSL. It recompiles as you type. Renderer: ${shaderRendererName(backend)}"
                        } else {
                            "Renderer: ${shaderRendererName(backend)} · tap anywhere for a ripple"
                        },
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

                    if (inEditor) {
                        ShaderEditor(
                            code = editorCode,
                            onCodeChange = { editorCode = it },
                            startingPoints = startingPoints,
                            controls = controls,
                            values = controlValues,
                            onValueChange = { name, value -> editorValues = controlValues + (name to value) },
                            touchLabel = "${touch.x.format2()}, ${touch.y.format2()}",
                            error = error,
                            shareLabel = if (canShareShaderLinks) shareLabel else null,
                            onShare = {
                                shareLabel = if (shareShaderLink(editorCode.text)) "Link copied" else "Couldn't copy"
                            },
                            modifier = Modifier.weight(1f),
                            compact = compactEditor,
                        )
                        BackendRow(backend, animate, { backend = it }, { animate = it })
                    } else {
                        GalleryControls(
                            selected = selected,
                            palette = palette,
                            onPalette = { palette = it },
                            speed = speed,
                            onSpeed = { speed = it },
                            rings = rings,
                            onRings = { rings = it },
                            error = error,
                        ) {
                            BackendRow(backend, animate, { backend = it }, { animate = it })
                        }
                    }
                }
            }
        }
    }
}

/** The gallery's shaders plus two that show off the editor. */
private val startingPoints: List<StartingPoint> =
    listOf(StartingPoint("Bands", EditorSamples.bands)) +
        SampleShaders.all.map { (name, code) -> StartingPoint(name.replaceFirstChar { it.uppercase() }, code) } +
        StartingPoint("Error example", EditorSamples.broken)

@Composable
private fun GalleryControls(
    selected: String,
    palette: Palette,
    onPalette: (Palette) -> Unit,
    speed: Float,
    onSpeed: (Float) -> Unit,
    rings: Float,
    onRings: (Float) -> Unit,
    error: String?,
    footer: @Composable () -> Unit,
) {
    Column(
        Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            palettes.forEach { p ->
                FilterChip(
                    selected = palette == p,
                    onClick = { onPalette(p) },
                    label = { Text(p.name) },
                    leadingIcon = { Box(Modifier.size(12.dp).clip(CircleShape).background(p.primary)) },
                )
            }
        }

        LabeledSlider("Speed ${speed.format1()}x", speed, 0.2f..4f, onSpeed)
        if (selected == "rings") LabeledSlider("Rings ${rings.toInt()}", rings, 1f..20f, onRings)

        footer()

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

@Composable
private fun BackendRow(
    backend: ShaderBackend,
    animate: Boolean,
    onBackend: (ShaderBackend) -> Unit,
    onAnimate: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ShaderBackend.entries.forEach { b ->
                FilterChip(selected = backend == b, onClick = { onBackend(b) }, label = { Text(b.name) })
            }
        }
        Text("Animate", style = MaterialTheme.typography.labelLarge)
        Switch(checked = animate, onCheckedChange = onAnimate)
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

private fun Float.format2(): String {
    val hundredths = kotlin.math.round(this * 100).toInt()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}

private fun androidx.compose.ui.unit.IntSize.toSizeF() =
    androidx.compose.ui.geometry.Size(width.toFloat(), height.toFloat())
