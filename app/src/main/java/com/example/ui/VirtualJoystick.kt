package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.hypot

/**
 * Clean, lightweight multi-touch analog virtual joystick without extra text clutter.
 */
@Composable
fun VirtualJoystick(
    label: String,
    accentColor: Color,
    tag: String,
    modifier: Modifier = Modifier,
    size: Dp = 118.dp,
    onMove: (x: Float, z: Float) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var isPressed by remember { mutableStateOf(false) }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .testTag(tag)
            .semantics { contentDescription = label }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    isPressed = true
                    val center = Offset(this.size.width / 2f, this.size.height / 2f)
                    val maxRadius = this.size.width * 0.36f

                    fun updateFrom(pos: Offset) {
                        val dx = pos.x - center.x
                        val dy = pos.y - center.y
                        val dist = hypot(dx, dy)
                        val clamped = if (dist > maxRadius && dist > 0.001f) {
                            Offset((dx / dist) * maxRadius, (dy / dist) * maxRadius)
                        } else {
                            Offset(dx, dy)
                        }
                        knobOffset = clamped
                        onMove(
                            (clamped.x / maxRadius).coerceIn(-1f, 1f),
                            (clamped.y / maxRadius).coerceIn(-1f, 1f)
                        )
                    }

                    updateFrom(down.position)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        updateFrom(change.position)
                        change.consume()
                    }

                    isPressed = false
                    knobOffset = Offset.Zero
                    onMove(0f, 0f)
                }
            }
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val outerR = this.size.width * 0.45f
            val knobR = this.size.width * 0.20f

            // Subtle translucent dark base disc so controls stay crisp in bright sunlight
            drawCircle(
                color = Color(if (isPressed) 0x5A16110C else 0x4216110C),
                radius = outerR,
                center = center
            )

            // Clean thin outer ring (muted at rest, crisp accent when active)
            drawCircle(
                color = if (isPressed) accentColor.copy(alpha = 0.90f) else Color.White.copy(alpha = 0.34f),
                radius = outerR,
                center = center,
                style = Stroke(width = if (isPressed) 2.5.dp.toPx() else 1.4.dp.toPx())
            )

            val knobCenter = center + knobOffset

            // High-contrast dark rim + thumbstick knob
            drawCircle(
                color = Color(0x88140E08),
                radius = knobR + 1.8.dp.toPx(),
                center = knobCenter
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = if (isPressed) 0.96f else 0.72f),
                        accentColor.copy(alpha = if (isPressed) 0.74f else 0.48f)
                    ),
                    center = knobCenter - Offset(knobR * 0.2f, knobR * 0.2f),
                    radius = knobR * 1.4f
                ),
                radius = knobR,
                center = knobCenter
            )
            drawCircle(
                color = Color.White.copy(alpha = if (isPressed) 0.85f else 0.48f),
                radius = knobR,
                center = knobCenter,
                style = Stroke(width = 1.6.dp.toPx())
            )
        }
    }
}
