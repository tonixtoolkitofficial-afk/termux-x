package com.tonix.termuxx

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.Dp

/**
 * eDEX-UI style staggered load of the Home Terminal: black, then borders draw in, then panels,
 * then globe and icons, then buttons, and finally all text. Elements read [time] only inside
 * draw / layer lambdas so the animation never recomposes the screen.
 */
object Reveal {
    const val TOTAL = 3.7f
    var time by mutableFloatStateOf(100f)
    var done by mutableStateOf(true)

    fun p(start: Float, dur: Float): Float {
        val x = ((time - start) / dur).coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    fun begin() { time = 0f; done = false }

    suspend fun run() {
        val t0 = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            time = (now - t0) / 1_000_000_000f
            if (time >= TOTAL) break
        }
        time = 100f
        done = true
    }
}

fun Modifier.revealAlpha(start: Float, dur: Float): Modifier =
    this.graphicsLayer { alpha = if (Reveal.done) 1f else Reveal.p(start, dur) }

fun Modifier.revealScale(start: Float, dur: Float): Modifier =
    this.graphicsLayer {
        val p = if (Reveal.done) 1f else Reveal.p(start, dur)
        alpha = p
        scaleX = 0.85f + 0.15f * p
        scaleY = 0.85f + 0.15f * p
    }

fun Modifier.revealBg(color: Color, start: Float, dur: Float): Modifier =
    this.drawBehind {
        if (color.alpha > 0f) {
            val p = if (Reveal.done) 1f else Reveal.p(start, dur)
            if (p > 0f) drawRect(color.copy(alpha = color.alpha * p))
        }
    }

fun Modifier.revealBorder(shape: Shape, brush: Brush, width: Dp, start: Float, dur: Float): Modifier =
    this.drawWithContent {
        drawContent()
        val p = if (Reveal.done) 1f else Reveal.p(start, dur)
        if (p > 0f) {
            val w = width.toPx()
            val inner = Size((size.width - w).coerceAtLeast(1f), (size.height - w).coerceAtLeast(1f))
            val outline = shape.createOutline(inner, layoutDirection, this)
            val path = when (outline) {
                is Outline.Generic -> outline.path
                is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
                is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
            }
            translate(w / 2f, w / 2f) {
                if (p >= 1f) drawPath(path, brush, style = Stroke(w))
                else {
                    val pm = PathMeasure()
                    pm.setPath(path, false)
                    val dst = Path()
                    pm.getSegment(0f, pm.length * p, dst, true)
                    drawPath(dst, brush, style = Stroke(w))
                }
            }
        }
    }

@Composable
fun Modifier.rAlpha(start: Float, dur: Float = 0.5f): Modifier =
    if (Reveal.done) this else this.revealAlpha(start, dur)

@Composable
fun Modifier.rScale(start: Float, dur: Float = 0.6f): Modifier =
    if (Reveal.done) this else this.revealScale(start, dur)

@Composable
fun Modifier.rBg(color: Color, start: Float, dur: Float = 0.4f): Modifier =
    if (Reveal.done) this.background(color) else this.revealBg(color, start, dur)

@Composable
fun Modifier.rBorder(shape: Shape, brush: Brush, width: Dp, start: Float, dur: Float = 0.5f): Modifier =
    if (Reveal.done) this.border(width, brush, shape) else this.revealBorder(shape, brush, width, start, dur)
