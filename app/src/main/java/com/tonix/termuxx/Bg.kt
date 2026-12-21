package com.tonix.termuxx

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private fun decodeBg(ctx: android.content.Context, uri: String): ImageBitmap? = try {
    val u = Uri.parse(uri)
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o) }
    var sample = 1
    while (o.outWidth / sample > 1800 || o.outHeight / sample > 1800) sample *= 2
    val o2 = BitmapFactory.Options().apply { inSampleSize = sample }
    ctx.contentResolver.openInputStream(u)?.use { BitmapFactory.decodeStream(it, null, o2) }?.asImageBitmap()
} catch (e: Exception) { null }

/** Layer 1 of the HUD stack: user chosen background image (cover / contain / stretch, dim, opacity, blur). */
@Composable
fun BackgroundLayer(s: AppSettings) {
    val ctx = LocalContext.current
    val uri = s.bgUri.value
    if (uri.isEmpty()) return
    val bmp by produceState<ImageBitmap?>(null, uri) { value = withContext(Dispatchers.IO) { decodeBg(ctx, uri) } }
    val b = bmp ?: return
    Box(Modifier.fillMaxSize()) {
        Image(
            bitmap = b, contentDescription = null,
            modifier = Modifier.fillMaxSize().blur(s.bgBlur.value.dp).alpha(s.bgAlpha.value / 100f),
            contentScale = when (s.bgFit.value) { "contain" -> ContentScale.Fit; "stretch" -> ContentScale.FillBounds; else -> ContentScale.Crop }
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = s.bgDim.value / 100f)))
    }
}

/** Layer 2: double layered orthogonal + perspective grid. */
@Composable
fun DualGrid(opacity: Float, animated: Boolean) {
    var phase by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(animated) {
        if (!animated) return@LaunchedEffect
        var last = withFrameNanos { it }
        var acc = 0f
        while (true) {
            val now = withFrameNanos { it }
            acc += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
            last = now
            if (acc >= 0.033f) { phase = (phase + acc / 7f) % 1f; acc = 0f } // 30 fps is plenty for a faint grid
        }
    }
    val col = C.red
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val ph = if (animated) phase else 0f
        val step = 40.dp.toPx()
        var x = -ph * step
        while (x < w) { drawLine(col.copy(alpha = 0.10f * opacity), Offset(x, 0f), Offset(x, h), 1f); x += step }
        var y = -ph * step
        while (y < h) { drawLine(col.copy(alpha = 0.10f * opacity), Offset(0f, y), Offset(w, y), 1f); y += step }
        val vy = h * 0.42f
        val n = 14
        for (i in 0 until n) {
            val f = (i + ph) / n
            val yy = vy + (h - vy) * f * f
            drawLine(col.copy(alpha = 0.32f * f * opacity), Offset(0f, yy), Offset(w, yy), 1.2f)
        }
        for (k in -9..9) {
            val xb = w / 2f + k * (w / 7f)
            drawLine(col.copy(alpha = 0.22f * opacity), Offset(w / 2f + k * (w / 90f), vy), Offset(xb, h), 1.2f)
        }
    }
}
