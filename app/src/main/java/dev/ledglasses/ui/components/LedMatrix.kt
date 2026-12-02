package dev.ledglasses.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import dev.ledglasses.protocol.Sprite
import dev.ledglasses.ui.theme.LedBlue
import dev.ledglasses.ui.theme.LedOff
import kotlinx.coroutines.delay

private val levelColors = listOf(LedOff, LedBlue.copy(alpha = 0.38f), LedBlue.copy(alpha = 0.70f), Color(0xFF7FA6FF))

private data class Geometry(val cell: Float, val left: Float, val top: Float)

private fun geometry(width: Float, height: Float): Geometry {
    val cell = minOf(width / Sprite.WIDTH, height / Sprite.HEIGHT)
    return Geometry(cell, (width - cell * Sprite.WIDTH) / 2, (height - cell * Sprite.HEIGHT) / 2)
}

/**
 * Matriz de 24 × 9 LEDs. Con [onPaint] se convierte en lienzo: se pinta tocando o arrastrando.
 */
@Composable
fun LedMatrix(
    sprite: Sprite?,
    modifier: Modifier = Modifier,
    glow: Boolean = true,
    onPaint: ((x: Int, y: Int) -> Unit)? = null,
) {
    val paint by rememberUpdatedState(onPaint)
    val input = if (onPaint == null) Modifier else Modifier.pointerInput(Unit) {
        fun hit(o: Offset) {
            val g = geometry(size.width.toFloat(), size.height.toFloat())
            val x = ((o.x - g.left) / g.cell).toInt()
            val y = ((o.y - g.top) / g.cell).toInt()
            if (o.x >= g.left && o.y >= g.top && x in 0 until Sprite.WIDTH && y in 0 until Sprite.HEIGHT) paint?.invoke(x, y)
        }
        awaitEachGesture {
            val down = awaitFirstDown()
            hit(down.position)
            down.consume()
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) break
                hit(change.position)
                change.consume()
            }
        }
    }
    Canvas(modifier.aspectRatio(Sprite.WIDTH / Sprite.HEIGHT.toFloat()).then(input)) {
        val g = geometry(size.width, size.height)
        val dot = g.cell * 0.82f
        val inset = (g.cell - dot) / 2
        for (y in 0 until Sprite.HEIGHT) for (x in 0 until Sprite.WIDTH) {
            val level = sprite?.get(x, y) ?: 0
            val tl = Offset(g.left + x * g.cell + inset, g.top + y * g.cell + inset)
            if (glow && level > 0) {
                drawCircle(LedBlue.copy(alpha = 0.10f * level), radius = g.cell * 0.85f, center = tl + Offset(dot / 2, dot / 2))
            }
            drawRoundRect(levelColors[level], topLeft = tl, size = Size(dot, dot), cornerRadius = CornerRadius(dot * 0.28f))
        }
    }
}

/** Reproduce localmente una animación (lista de sprite + duración). */
@Composable
fun AnimatedMatrix(
    frames: List<Pair<Sprite, Int>>,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    glow: Boolean = true,
    /** false → se para en el último fotograma; en las vistas previas se repite tras una pausa. */
    loop: Boolean = true,
    onFrame: (Int) -> Unit = {},
) {
    var index by remember { mutableIntStateOf(0) }
    val frameCallback by rememberUpdatedState(onFrame)
    LaunchedEffect(frames, playing, loop) {
        if (index >= frames.size) index = 0
        while (playing && frames.size > 1) {
            if (!loop && index == frames.lastIndex) {
                delay(3_000)
                index = 0
                frameCallback(0)
                continue
            }
            delay(frames[index].second.toLong().coerceAtLeast(16))
            index = (index + 1) % frames.size
            frameCallback(index)
        }
    }
    LedMatrix(frames.getOrNull(index)?.first, modifier, glow)
}
