package com.example.cardtracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** A small archive box: a lid line, a thin outline and a short slot. Nothing filled. */
@Composable
fun ArchiveIcon(tint: Color, sizeDp: Int = 12) {
    Canvas(Modifier.size(sizeDp.dp)) {
        val w = size.width
        val h = size.height
        val sw = w * 1.5f / 12f
        val top = 0.26f * h
        drawLine(tint, Offset(0.06f * w, top), Offset(0.94f * w, top), strokeWidth = sw)
        drawRoundRect(
            color = tint,
            topLeft = Offset(0.16f * w, top),
            size = Size(0.68f * w, 0.60f * h),
            cornerRadius = CornerRadius(w * 0.10f),
            style = Stroke(width = sw)
        )
        drawLine(tint, Offset(0.38f * w, 0.55f * h), Offset(0.62f * w, 0.55f * h), strokeWidth = sw)
    }
}

/** The one colour sheet: wheel, hex field and three sliders, all in sync both ways. */
@Composable
fun ColourSheet(initial: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val seed = remember(initial) { initial or (0xFF shl 24) }
    val hsv0 = remember(seed) { FloatArray(3).also { android.graphics.Color.colorToHSV(seed, it) } }
    var hue by remember(seed) { mutableStateOf(hsv0[0]) }
    var sat by remember(seed) { mutableStateOf(hsv0[1]) }
    var bright by remember(seed) { mutableStateOf(hsv0[2]) }
    var hex by remember(seed) { mutableStateOf(String.format("%06X", seed and 0xFFFFFF)) }

    fun argb(h: Float, s: Float, v: Float): Int = android.graphics.Color.HSVToColor(floatArrayOf(h, s, v))
    fun toHex(): String = String.format("%06X", argb(hue, sat, bright) and 0xFFFFFF)
    val current = argb(hue, sat, bright)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.width(353.dp), shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Custom colour", fontSize = 20.sp, fontWeight = FontWeight.Bold)

                // Wheel: hue is the angle, saturation the radius, brightness a black overlay.
                Canvas(
                    Modifier.size(190.dp).align(Alignment.CenterHorizontally).pointerInput(Unit) {
                        fun take(p: Offset) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val dx = p.x - cx
                            val dy = p.y - cy
                            sat = (hypot(dx, dy) / (size.width / 2f)).coerceIn(0f, 1f)
                            hue = ((Math.toDegrees(kotlin.math.atan2(dy, dx).toDouble()) + 360.0) % 360.0).toFloat()
                            hex = toHex()
                        }
                        detectDragGestures(
                            onDragStart = { take(it) },
                            onDrag = { change, _ -> change.consume(); take(change.position) }
                        )
                    }
                ) {
                    val rad = size.minDimension / 2f
                    drawCircle(Brush.sweepGradient(MARK_WHEEL_COLORS), radius = rad, center = center)
                    drawCircle(
                        Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center = center, radius = rad),
                        radius = rad, center = center
                    )
                    if (bright < 1f) drawCircle(Color.Black.copy(alpha = 1f - bright), radius = rad, center = center)
                    val a = Math.toRadians(hue.toDouble())
                    val rr = sat * rad
                    drawCircle(
                        Color.White, radius = 12.dp.toPx(),
                        center = Offset(center.x + (cos(a) * rr).toFloat(), center.y + (sin(a) * rr).toFloat()),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color(current)))
                    OutlinedTextField(
                        value = hex,
                        onValueChange = { t ->
                            val h6 = t.uppercase().filter { it in "0123456789ABCDEF" }.take(6)
                            hex = h6
                            if (h6.length == 6) {
                                val c = h6.toInt(16) or (0xFF shl 24)
                                val v = FloatArray(3).also { android.graphics.Color.colorToHSV(c, it) }
                                hue = v[0]; sat = v[1]; bright = v[2]
                            }
                        },
                        label = { Text("Hex") },
                        prefix = { Text("#", color = MaterialTheme.colorScheme.onSurfaceVariant) },
                        singleLine = true,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f).height(56.dp)
                    )
                }

                GradientSlider(
                    label = "Hue", value = hue / 360f,
                    colors = (0..360 step 30).map { Color(argb(it.toFloat(), 1f, 1f)) }
                ) { v ->
                    hue = (v * 360f).coerceIn(0f, 359.9f)
                    hex = toHex()
                }
                GradientSlider(
                    label = "Saturation", value = sat,
                    colors = listOf(Color(argb(hue, 0f, bright)), Color(argb(hue, 1f, bright)))
                ) { v ->
                    sat = v
                    hex = toHex()
                }
                GradientSlider(
                    label = "Brightness", value = bright,
                    colors = listOf(Color(argb(hue, sat, 0f)), Color(argb(hue, sat, 1f)))
                ) { v ->
                    bright = v
                    hex = toHex()
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    TextButton(onClick = { onPick(current) }) { Text("Done") }
                }
            }
        }
    }
}

/** A labelled gradient track with a white round thumb. */
@Composable
private fun GradientSlider(label: String, value: Float, colors: List<Color>, onValue: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Canvas(
            Modifier.fillMaxWidth().height(28.dp).pointerInput(colors) {
                fun take(x: Float) { onValue((x / size.width).coerceIn(0f, 1f)) }
                detectDragGestures(
                    onDragStart = { take(it.x) },
                    onDrag = { change, _ -> change.consume(); take(change.position.x) }
                )
            }
        ) {
            val th = 6.dp.toPx()
            val cy = size.height / 2f
            drawRoundRect(
                brush = Brush.horizontalGradient(colors),
                topLeft = Offset(0f, cy - th / 2f),
                size = Size(size.width, th),
                cornerRadius = CornerRadius(th / 2f)
            )
            val r = 10.dp.toPx()
            val x = (value * size.width).coerceIn(minOf(r, size.width / 2f), maxOf(size.width - r, size.width / 2f))
            drawCircle(Color.White, radius = r, center = Offset(x, cy))
        }
    }
}

/**
 * The one palette dialog. Two rows of four, the seven palette slots and the wheel in the eighth.
 * A short tap picks that colour and closes; a long press edits that slot for the whole app; the
 * wheel opens the sheet and its colour applies to the thing being edited.
 */
@Composable
fun PaletteDialog(current: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val ctx = LocalContext.current
    var slots by remember { mutableStateOf(Prefs.markPalette(ctx)) }
    var editSlot by remember { mutableStateOf<Int?>(null) }
    var wheel by remember { mutableStateOf(false) }
    fun choose(c: Int) {
        onPick(c)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Colour") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    slots.take(4).forEachIndexed { i, c ->
                        MarkSwatch(c, current == c, { choose(c) }, { editSlot = i })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    slots.drop(4).forEachIndexed { j, c ->
                        MarkSwatch(c, current == c, { choose(c) }, { editSlot = j + 4 })
                    }
                    Box(
                        Modifier.size(42.dp).clip(CircleShape)
                            .background(Brush.sweepGradient(MARK_WHEEL_COLORS))
                            .clickable { wheel = true },
                        contentAlignment = Alignment.Center
                    ) {
                        if (!slots.contains(current)) Box(Modifier.size(18.dp).clip(CircleShape).background(Color(current)))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
    val slot = editSlot
    if (slot != null) {
        ColourSheet(
            initial = slots.getOrElse(slot) { MARK_RED },
            onPick = { c ->
                val next = slots.toMutableList()
                if (slot in next.indices) next[slot] = c
                Prefs.setMarkPalette(ctx, next)
                slots = next
                editSlot = null
            },
            onDismiss = { editSlot = null }
        )
    }
    if (wheel) {
        ColourSheet(
            initial = current,
            onPick = { c -> wheel = false; choose(c) },
            onDismiss = { wheel = false }
        )
    }
}

/** The one dot that stands for a colour; tapping it opens the palette dialog. */
@Composable
fun ColourDot(color: Int, sizeDp: Int = 28, onClick: () -> Unit) {
    Box(
        Modifier.size(sizeDp.dp).clip(CircleShape)
            .background(Color(color or (0xFF shl 24)))
            .clickable { onClick() }
    )
}
