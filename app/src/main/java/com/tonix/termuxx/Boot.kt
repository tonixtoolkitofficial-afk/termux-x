package com.tonix.termuxx

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.shape.CutCornerShape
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlin.math.max
import kotlin.math.min
import androidx.compose.ui.geometry.Offset

@Composable
private fun FadeIn(content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(450)) }
    Box(Modifier.graphicsLayer { alpha = a.value }) { content() }
}

@Composable
private fun BootLineText(l: BootLine, col: Color) {
    val base = Modifier
    when (l.kind) {
        1 -> Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = col, fontWeight = FontWeight.Bold)) { append("[  OK  ] ") }
                append(l.text)
            },
            color = Color.White.copy(alpha = .82f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1, modifier = base
        )
        2 -> Text(l.text, color = col, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        3 -> Text(l.text, color = Color.White.copy(alpha = .35f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
        else -> Text(l.text, color = Color.White.copy(alpha = .8f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
    }
}

@Composable
private fun HexStreams(t: () -> Float, col: Color) {
    Canvas(Modifier.fillMaxHeight().width(150.dp)) {
        val tt = t()
        val rowH = 12.sp.toPx()
        drawIntoCanvas { c ->
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            p.typeface = android.graphics.Typeface.MONOSPACE
            p.textSize = 9.sp.toPx()
            for (k in 0 until 3) {
                val offset = tt * (38f + 26f * k)
                val aMin = ((offset - size.height) / rowH).toInt() - 1
                val aMax = (offset / rowH).toInt() + 1
                for (a in aMin..aMax) {
                    val y = size.height - offset + a * rowH
                    if (y < 0f || y > size.height + rowH) continue
                    val h1 = Integer.toHexString(hashRnd(a, k * 7 + 1).toBits()).takeLast(4)
                    val h2 = Integer.toHexString(hashRnd(a, k * 7 + 2).toBits()).takeLast(4)
                    p.color = (col.copy(alpha = if (a % 5 == 0) .55f else .22f)).toArgb()
                    c.nativeCanvas.drawText("$h1$h2", k * 48f, y, p)
                }
            }
        }
    }
}

@Composable
private fun GlitchBrand(plan: BootPlan, t: () -> Float, gA: Color, gB: Color, col: Color) {
    val content: @Composable (Color?) -> Unit = { tint ->
        val m = if (tint != null) Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent { drawContent(); drawRect(tint, blendMode = BlendMode.SrcIn) }
        else Modifier
        Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(120.dp)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.border(2.dp, col).padding(horizontal = 28.dp, vertical = 10.dp)) {
                Text("TERMUX X", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 6.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text("@tonix toolkit", color = Color(0xFF9A9A9A), fontSize = 11.sp, letterSpacing = 3.sp)
        }
    }
    val bands = 7
    Box(contentAlignment = Alignment.Center) {
        Box(Modifier.graphicsLayer {
            val i = max(0.12f, plan.glitchAt(t()))
            translationX = (2f + 16f * i) * density
            alpha = 0.5f + 0.3f * i
        }) { content(gA) }
        Box(Modifier.graphicsLayer {
            val i = max(0.12f, plan.glitchAt(t()))
            translationX = -(2f + 16f * i) * density
            translationY = hashRnd((t() * 28f).toInt(), 9) * 3f * i * density
            alpha = 0.5f + 0.3f * i
        }) { content(gB) }
        for (b in 0 until bands) {
            Box(
                Modifier
                    .graphicsLayer { translationX = hashRnd((t() * 28f).toInt(), b) * 34f * plan.glitchAt(t()) * density }
                    .drawWithContent {
                        clipRect(0f, size.height * b / bands, size.width, size.height * (b + 1) / bands) {
                            this@drawWithContent.drawContent()
                        }
                    }
            ) { content(null) }
        }
    }
}

@Composable
private fun CrtOverlay(plan: BootPlan, t: () -> Float) {
    Canvas(Modifier.fillMaxSize()) {
        val tt = t()
        val step = 3.dp.toPx()
        var y = 0f
        while (y < size.height) {
            drawLine(Color.Black.copy(alpha = .26f), Offset(0f, y), Offset(size.width, y), 1f)
            y += step
        }
        val by = ((tt * 0.35f) % 1f) * size.height
        val half = 40.dp.toPx()
        drawRect(
            Brush.verticalGradient(listOf(Color.Transparent, Color.White.copy(alpha = .05f), Color.Transparent), startY = by - half, endY = by + half),
            topLeft = Offset(0f, by - half), size = androidx.compose.ui.geometry.Size(size.width, half * 2)
        )
        drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = .55f)), center = center, radius = size.maxDimension * 0.75f))
        val g = plan.glitchAt(tt)
        if (g > 0.3f) {
            for (k in 0 until 3) {
                val yy = (hashRnd((tt * 28f).toInt(), k + 20) * .5f + .5f) * size.height
                val hh = (2f + 8f * kotlin.math.abs(hashRnd((tt * 28f).toInt(), k + 30))).dp.toPx()
                drawRect(Color.White.copy(alpha = .12f * g), Offset(0f, yy), androidx.compose.ui.geometry.Size(size.width, hh))
            }
        }
    }
}

@Composable
fun BootScreen(s: AppSettings, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val info = remember { SysInfo.read(ctx) }
    val dur = s.bootDuration.value.coerceIn(5, 120)
    val loop = s.bootLoop.value
    val plan = remember(dur, loop) { BootPlan(dur.toFloat(), loop, info) }
    val col = bootColorOf(s)
    val gc = glitchColors(col)
    var done by remember { mutableStateOf(false) }
    var tSec by remember { mutableFloatStateOf(0f) }
    fun finish() { if (!done) { done = true; onDone() } }
    fun skip() { Sfx.stopBoot(); Sfx.edexReveal(); finish() }
    LaunchedEffect(plan) {
        if (s.sfxBoot.value && s.sfxStyle.value != "edex") Sfx.playBoot(plan, s.sfxVol.value / 100f)
        val t0 = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            tSec = (now - t0) / 1_000_000_000f
            if (tSec >= plan.total) break
        }
        Sfx.edexReveal()
        finish()
    }
    val phase by remember { derivedStateOf { if (tSec < plan.logEnd) 0 else if (tSec < plan.brandEnd) 1 else 2 } }
    val shown by remember { derivedStateOf { plan.countAt(tSec) } }
    val tenth by remember { derivedStateOf { (tSec * 10f).toInt() } }
    val cyc by remember { derivedStateOf { min(plan.cycles, (tSec / plan.cycleLen).toInt() + 1) } }
    LaunchedEffect(shown) { if (phase == 0 && shown > 0) Sfx.edexLine() }
    LaunchedEffect(phase) {
        if (phase == 1) Sfx.edexBrand(plan.brandLen)
        if (phase == 2) Sfx.edexWelcome(plan.welcomeLen)
    }
    val tp: () -> Float = { tSec }
    val density = LocalDensity.current
    val lineH = with(density) { 13.sp.toPx() }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .graphicsLayer {
                val g = if (phase == 1) plan.glitchAt(tSec) else 0f
                translationX = hashRnd((tSec * 28f).toInt(), 3) * g * 8f * density.density
            }
            .clickable { skip() }
    ) {
        when (phase) {
            0 -> {
                val lastT = plan.lines.getOrNull(shown - 1)?.t ?: 0f
                Column(
                    Modifier.fillMaxSize().padding(start = 12.dp, end = 12.dp, top = 28.dp, bottom = 30.dp).clipToBounds()
                        .graphicsLayer { translationY = (1f - ((tSec - lastT) / 0.09f).coerceIn(0f, 1f)) * lineH },
                    verticalArrangement = Arrangement.Bottom
                ) {
                    val from = max(0, shown - 90)
                    for (i in from until shown) BootLineText(plan.lines[i], col)
                }
                Box(Modifier.align(Alignment.CenterEnd)) { HexStreams(tp, col) }
                Text(
                    "T+ %.1fs   CYCLE %d/%d".format(tenth / 10f, cyc, plan.cycles),
                    color = col, fontFamily = FontFamily.Monospace, fontSize = 10.sp,
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 12.dp)
                )
            }
            1 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GlitchBrand(plan, tp, gc.first, gc.second, col)
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                FadeIn {
                    val shape = CutCornerShape(topEnd = 16.dp, bottomStart = 16.dp)
                    Box(
                        Modifier.fillMaxWidth(0.82f).height(150.dp).border(1.dp, col.copy(alpha = .85f), shape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            buildAnnotatedString {
                                append("Welcome back, ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = col)) { append("operator") }
                            },
                            color = Color.White, fontSize = 17.sp, letterSpacing = 1.sp
                        )
                    }
                }
            }
        }
        Box(
            Modifier.align(Alignment.TopStart).fillMaxWidth().height(2.dp)
                .drawBehind { drawRect(col, size = androidx.compose.ui.geometry.Size(size.width * (tSec / plan.total).coerceIn(0f, 1f), size.height)) }
        )
        CrtOverlay(plan, tp)
        Text(
            "tap to skip", color = Color(0xFF9A9A9A), fontSize = 10.sp,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
        )
    }
}

@Composable
fun LockScreen(s: AppSettings, onUnlock: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var err by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Logo(140.dp)
        Text("TERMUX X LOCKED", color = C.red, fontWeight = FontWeight.Bold, letterSpacing = 4.sp)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(
            value = pin, onValueChange = { pin = it.filter(Char::isDigit).take(8); err = false },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            singleLine = true, label = { Text("PIN") }, isError = err
        )
        if (err) Text("Wrong PIN", color = C.amber, fontSize = 12.sp)
        Spacer(Modifier.height(12.dp))
        HudButton("Unlock", filled = true) {
            if (s.hash(pin) == s.pin.value) onUnlock() else { err = true; pin = "" }
        }
    }
}
