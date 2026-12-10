package com.programmersbox.dynamicshaders.sample

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.programmersbox.dynamicshaders.sample.resources.Res
import com.programmersbox.dynamicshaders.sample.resources.jetbrains_mono_regular
import com.programmersbox.dynamicshaders.sample.resources.jetbrains_mono_semibold
import org.jetbrains.compose.resources.Font
import kotlin.math.roundToInt

private val EditorBackground = Color(0xFF0D1426)
private val EditorBorder = Color(0xFF26324F)
private val Gutter = Color(0xFF7482A3)
private val Muted = Color(0xFF9AA7C2)
private val ErrorText = Color(0xFFFF8A9C)
private val ErrorBand = Color(0x24FF6B81)
private val Compiled = Color(0xFF3DDC97)
private val Accent = Color(0xFF00D9FF)
private val RowBackground = Color(0xFF141D33)

/** JetBrains Mono, bundled so the web demo has a monospace font too. */
@Composable
private fun codeStyle(): TextStyle = TextStyle(
    fontFamily = FontFamily(
        Font(Res.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(Res.font.jetbrains_mono_semibold, FontWeight.SemiBold),
    ),
    fontSize = 13.sp,
    lineHeight = 20.sp,
    color = Color(0xFFE6EBF5),
)

/** A shader to start the editor from. */
data class StartingPoint(val label: String, val code: String)

/** "Compiled" or "Error", as a small pill. */
@Composable
fun CompileStatus(hasError: Boolean) {
    val color = if (hasError) ErrorText else Compiled
    Row(
        Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(if (hasError) "Error" else "Compiled", color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

/**
 * The editor half of the demo panel: starting points, the code, the current error and a control
 * for each uniform the code declares. [compact] suits short screens: everything scrolls together
 * and the code gets a fixed height, instead of the code filling the space left over.
 */
@Composable
fun ShaderEditor(
    code: TextFieldValue,
    onCodeChange: (TextFieldValue) -> Unit,
    startingPoints: List<StartingPoint>,
    controls: List<UniformControl>,
    values: Map<String, ControlValue>,
    onValueChange: (String, ControlValue) -> Unit,
    touchLabel: String,
    error: String?,
    shareLabel: String?,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val problem = error?.let(::parseCompileError)
    val lineCount = code.text.count { it == '\n' } + 1
    val errorLine = problem?.line?.takeIf { it in 1..lineCount }

    Column(
        if (compact) modifier.verticalScroll(rememberScrollState()) else modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Start from", style = MaterialTheme.typography.labelLarge, color = Muted)
            startingPoints.forEach { point ->
                FilterChip(
                    selected = code.text == point.code,
                    onClick = { onCodeChange(TextFieldValue(point.code)) },
                    label = { Text(point.label) },
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Your shader", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            OutlinedButton(onClick = { onCodeChange(TextFieldValue("")) }) { Text("Clear") }
            if (shareLabel != null) {
                OutlinedButton(onClick = onShare, modifier = Modifier.testTag("share")) { Text(shareLabel) }
            }
        }

        CodeEditor(
            value = code,
            onValueChange = onCodeChange,
            errorLine = errorLine,
            hasError = problem != null,
            modifier = (if (compact) Modifier.height(240.dp) else Modifier.weight(1f).heightIn(min = 120.dp)).fillMaxWidth(),
        )

        if (problem != null) ErrorCard(problem, errorLine)

        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Text("Uniforms in your shader", Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            val settable = controls.count { it is UniformControl.ColorPicker || it is UniformControl.Sliders }
            Text(
                "$settable ${if (settable == 1) "control" else "controls"}",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                maxLines = 1,
            )
        }
        Column(
            if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (controls.isEmpty()) {
                Text("This shader declares no uniforms.", style = MaterialTheme.typography.bodySmall, color = Muted)
            }
            controls.forEach { control ->
                UniformRow(control, values[control.name], touchLabel) { onValueChange(control.name, it) }
            }
        }
    }
}

@Composable
private fun ErrorCard(problem: CompileProblem, errorLine: Int?) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0x1AFF6B81))
            .border(1.dp, Color(0x73FF6B81), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 10.dp)
            .testTag("editorError"),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            if (errorLine != null) "Line $errorLine" else "Can't compile",
            style = codeStyle().copy(color = ErrorText, fontWeight = FontWeight.SemiBold),
        )
        Text(problem.message, style = codeStyle().copy(fontSize = 12.sp, lineHeight = 18.sp, color = Color(0xFFFFC2CB)))
        problem.hint?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}

/** A plain code editor: line numbers, no wrapping, Tab indents, and a red band on [errorLine]. */
@Composable
fun CodeEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    errorLine: Int?,
    hasError: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    val lineCount = value.text.count { it == '\n' } + 1
    Box(
        modifier.clip(shape).background(EditorBackground)
            .border(BorderStroke(1.dp, if (hasError) Color(0x8CFF6B81) else EditorBorder), shape),
    ) {
        Row(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            // One Text, not one per line, so its lines are spaced exactly like the editor's.
            Text(
                buildAnnotatedString {
                    for (line in 1..lineCount) {
                        if (line > 1) append('\n')
                        if (line == errorLine) {
                            withStyle(SpanStyle(color = ErrorText, fontWeight = FontWeight.SemiBold)) { append(line.toString()) }
                        } else {
                            append(line.toString())
                        }
                    }
                },
                style = codeStyle().copy(color = Gutter, textAlign = TextAlign.End),
                modifier = Modifier.padding(start = 10.dp, end = 8.dp, top = 12.dp, bottom = 12.dp).widthIn(min = 20.dp),
            )
            BoxWithConstraints(Modifier.weight(1f)) {
                val minWidth = maxWidth
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    BasicTextField(
                        value = value,
                        onValueChange = onValueChange,
                        textStyle = codeStyle(),
                        cursorBrush = SolidColor(Accent),
                        modifier = Modifier
                            .widthIn(min = minWidth)
                            .testTag("shaderCode")
                            .semantics { contentDescription = "Shader source" }
                            .drawBehind {
                                if (errorLine != null) {
                                    val lineHeight = 20.sp.toPx()
                                    val top = 12.dp.toPx() + (errorLine - 1) * lineHeight
                                    drawRect(ErrorBand, Offset(0f, top), Size(size.width, lineHeight))
                                    drawRect(ErrorText, Offset(0f, top), Size(2.dp.toPx(), lineHeight))
                                }
                            }
                            .padding(12.dp)
                            .onPreviewKeyEvent { event ->
                                if (event.type != KeyEventType.KeyDown || event.key != Key.Tab) return@onPreviewKeyEvent false
                                val sel = value.selection
                                val text = value.text.replaceRange(sel.min, sel.max, "    ")
                                onValueChange(TextFieldValue(text, TextRange(sel.min + 4)))
                                true
                            },
                        decorationBox = { inner ->
                            if (value.text.isEmpty()) {
                                Text("Paste a shader with half4 main(float2 fragCoord)", style = codeStyle().copy(color = Gutter))
                            }
                            inner()
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun UniformRow(control: UniformControl, value: ControlValue?, touchLabel: String, onChange: (ControlValue) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp)).background(RowBackground)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(150.dp)) {
            Text(
                control.name,
                style = codeStyle().copy(fontWeight = FontWeight.SemiBold, lineHeight = 18.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(control.typeLabel, style = codeStyle().copy(fontSize = 12.sp, lineHeight = 16.sp, color = Muted))
        }
        Box(Modifier.weight(1f)) {
            when (control) {
                is UniformControl.Automatic -> Text(
                    if (control.name == TOUCH_UNIFORM) "${control.note} ($touchLabel)" else control.note,
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                is UniformControl.Unsupported ->
                    Text(control.note, style = MaterialTheme.typography.bodySmall, color = ErrorText)
                is UniformControl.ColorPicker -> Swatches(control.name, (value as? ControlValue.Colour)?.color) {
                    onChange(ControlValue.Colour(it))
                }
                is UniformControl.Sliders -> {
                    val numbers = (value as? ControlValue.Numbers)?.values ?: return@Box
                    Column {
                        numbers.forEachIndexed { i, v ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (numbers.size > 1) {
                                    Text("xyzw"[i].toString(), style = codeStyle().copy(fontSize = 12.sp, color = Muted))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Slider(
                                    value = v,
                                    onValueChange = { nv ->
                                        val next = numbers.toMutableList().also { it[i] = if (control.isInt) nv.roundToInt().toFloat() else nv }
                                        onChange(ControlValue.Numbers(next))
                                    },
                                    valueRange = control.range,
                                    steps = if (control.isInt) (control.range.endInclusive - control.range.start).toInt() - 1 else 0,
                                    modifier = Modifier.weight(1f).semantics {
                                        contentDescription = if (numbers.size > 1) "${control.name}.${"xyzw"[i]}" else control.name
                                    },
                                )
                                Text(
                                    if (control.isInt) v.roundToInt().toString() else v.format2(),
                                    style = codeStyle().copy(fontSize = 12.sp, textAlign = TextAlign.End),
                                    modifier = Modifier.width(40.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Swatches(name: String, selected: Color?, onPick: (Color) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        editorSwatches.forEach { color ->
            val isSelected = color == selected
            Box(
                Modifier.size(32.dp).clip(CircleShape)
                    .clickable(role = Role.RadioButton) { onPick(color) }
                    .semantics { contentDescription = "$name ${color.hex()}" }
                    .border(2.dp, if (isSelected) Color.White else Color.Transparent, CircleShape)
                    .padding(4.dp).clip(CircleShape).background(color)
                    .border(1.dp, Color(0x40FFFFFF), CircleShape),
            )
        }
    }
}

private fun Color.hex(): String {
    fun c(v: Float) = (v * 255).roundToInt().toString(16).padStart(2, '0')
    return "#" + c(red) + c(green) + c(blue)
}

private fun Float.format2(): String {
    val hundredths = (this * 100).roundToInt()
    return "${hundredths / 100}.${(hundredths % 100).toString().padStart(2, '0')}"
}
