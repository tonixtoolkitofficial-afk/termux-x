package com.tonix.termuxx

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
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
val LocalReveal = compositionLocalOf { false }

object Reveal {
    const val TOTAL = 3.7f
    private val starts = floatArrayOf(0.1f, 0.6f, 1.3f, 1.9f, 2.4f, 2.9f)
    private val durs = floatArrayOf(0.9f, 0.8f, 0.6f, 0.6f, 0.6f, 0.6f)

    /** One progress value per stage; elements only redraw while their own stage is animating. */
    val sp = Array(6) { mutableFloatStateOf(0f) }
    var done by mutableStateOf(true)

    private fun stageOf(start: Float): Int {
        var k = 0
        for (i in starts.indices) if (start >= starts[i] - 0.001f) k = i
        return k
    }

    fun p(start: Float, @Suppress("UNUSED_PARAMETER") dur: Float): Float = if (done) 1f else sp[stageOf(start)].floatValue

    fun begin() { for (s in sp) s.floatValue = 0f; done = false }
    fun finish() { for (s in sp) s.floatValue = 1f; done = true }

    /** Always leaves the UI fully visible (finally), even when cancelled by navigation or a new run. */
    suspend fun run(onStart: () -> Unit = {}) {
        begin()
        try {
            repeat(3) { withFrameNanos { } } // let the first composition and layout settle while hidden
            onStart()
            var last = withFrameNanos { it }
            var t = 0f
            while (t < TOTAL) {
                val now = withFrameNanos { it }
                t += ((now - last) / 1_000_000_000f).coerceAtMost(0.05f)
                last = now
                for (i in starts.indices) {
                    val x = ((t - starts[i]) / durs[i]).coerceIn(0f, 1f)
                    sp[i].floatValue = x * x * (3f - 2f * x)
                }
            }
        } finally {
            finish()
        }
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

fun Modifier.revealBorder(shape: Shape, brush: Brush, width: Dp, start: Float, dur: Float, wipe: Boolean = false): Modifier =
    this.drawWithCache {
        val w = width.toPx()
        val inner = Size((size.width - w).coerceAtLeast(1f), (size.height - w).coerceAtLeast(1f))
        val outline = shape.createOutline(inner, layoutDirection, this)
        val path = when (outline) {
            is Outline.Generic -> outline.path
            is Outline.Rectangle -> Path().apply { addRect(outline.rect) }
            is Outline.Rounded -> Path().apply { addRoundRect(outline.roundRect) }
        }
        val pm = if (wipe) PathMeasure().also { it.setPath(path, false) } else null
        val len = pm?.length ?: 0f
        val dst = Path()
        onDrawWithContent {
            drawContent()
            val p = Reveal.p(start, dur)
            if (p > 0f) {
                translate(w / 2f, w / 2f) {
                    if (pm != null && p < 1f) {
                        dst.rewind()
                        pm.getSegment(0f, len * p, dst, true)
                        drawPath(dst, brush, style = Stroke(w))
                    } else drawPath(path, brush, alpha = p, style = Stroke(w))
                }
            }
        }
    }

@Composable
private fun revealOn(): Boolean = LocalReveal.current && !Reveal.done

@Composable
fun Modifier.rAlpha(start: Float, dur: Float = 0.5f): Modifier =
    if (revealOn()) this.revealAlpha(start, dur) else this

@Composable
fun Modifier.rScale(start: Float, dur: Float = 0.6f): Modifier =
    if (revealOn()) this.revealScale(start, dur) else this

@Composable
fun Modifier.rBg(color: Color, start: Float, dur: Float = 0.4f): Modifier =
    if (revealOn()) this.revealBg(color, start, dur) else this.background(color)

@Composable
fun Modifier.rBorder(shape: Shape, brush: Brush, width: Dp, start: Float, dur: Float = 0.5f, wipe: Boolean = false): Modifier =
    if (revealOn()) this.revealBorder(shape, brush, width, start, dur, wipe) else this.border(width, brush, shape)
