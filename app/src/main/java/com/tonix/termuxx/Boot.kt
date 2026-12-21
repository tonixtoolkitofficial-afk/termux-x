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

/** The rising terminal log, drawn in one native pass: no per-line recomposition, no jank. */
@Composable
private fun BootLog(plan: BootPlan, t: () -> Float, col: Color) {
    val density = LocalDensity.current
    val textPx = with(density) { 10.sp.toPx() }
    val lineH = with(density) { 13.sp.toPx() }
    val regular = remember(textPx) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = android.graphics.Typeface.MONOSPACE; textSize = textPx }
    }
    val bold = remember(textPx) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD); textSize = textPx
        }
    }
    val argb = col.toArgb()
    val dim = (argb and 0x00FFFFFF) or (0xD9 shl 24)
    Canvas(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp).clipToBounds()) {
        val tt = t()
        val shown = plan.countAt(tt)
        if (shown == 0) return@Canvas
        val slide = (1f - ((tt - plan.lines[shown - 1].t) / 0.09f).coerceIn(0f, 1f)) * lineH
        val rows = (size.height / lineH).toInt() + 2
        val from = max(0, shown - rows)
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            var y = size.height - 4f + slide
            for (i in shown - 1 downTo from) {
                val l = plan.lines[i]
                when (l.kind) {
                    1 -> {
                        bold.color = argb
                        nc.drawText("[  OK  ] ", 0f, y, bold)
                        regular.color = dim
                        nc.drawText(l.text, bold.measureText("[  OK  ] "), y, regular)
                    }
                    2 -> { bold.color = argb; nc.drawText(l.text, 0f, y, bold) }
                    else -> { regular.color = dim; nc.drawText(l.text, 0f, y, regular) }
                }
                y -= lineH
            }
        }
    }
}

/** Final logo. Only this gets the RGB / CRT glitch, and only while [active]. */
@Composable
private fun GlitchBrand(plan: BootPlan, t: () -> Float, gA: Color, gB: Color, col: Color, active: Boolean) {
    val content: @Composable (Color?) -> Unit = { tint ->
        val c = tint ?: col
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(120.dp, tint = tint)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.border(2.dp, c).padding(horizontal = 28.dp, vertical = 10.dp)) {
                Text("TERMUX X", color = c, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 6.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text("@tonix toolkit", color = c.copy(alpha = .6f), fontSize = 11.sp, letterSpacing = 3.sp)
        }
    }
    if (!active) {
        content(null)
        return
    }
    val bands = 6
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
    fun skip() { Sfx.stopBoot(); if (!s.staggerLoad.value) Sfx.edexReveal(); finish() }
    LaunchedEffect(plan) {
        if (s.sfxBoot.value && s.sfxStyle.value != "edex") Sfx.playBoot(plan, s.sfxVol.value / 100f)
        var last = withFrameNanos { it }
        var t = 0f
        while (t < plan.total) {
            val now = withFrameNanos { it }
            t += ((now - last) / 1_000_000_000f).coerceAtMost(0.05f) // a slow frame slows the clip, it never skips lines
            last = now
            tSec = t
        }
        if (!s.staggerLoad.value) Sfx.edexReveal()
        finish()
    }
    val phase by remember { derivedStateOf { if (tSec < plan.logEnd) 0 else if (tSec < plan.brandEnd) 1 else 2 } }
    val shown by remember { derivedStateOf { plan.countAt(tSec) } }
    LaunchedEffect(shown) { if (phase == 0 && shown > 0) Sfx.edexLine() }
    LaunchedEffect(phase) {
        if (phase == 1) Sfx.edexBrand(plan.brandLen)
        if (phase == 2) Sfx.edexWelcome(plan.welcomeLen)
    }
    val tp: () -> Float = { tSec }

    // Pure black background. Only the rising terminal log lines, then the final logo.
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { skip() }) {
        if (phase == 0) BootLog(plan, tp, col)
        else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            GlitchBrand(plan, tp, gc.first, gc.second, col, phase == 1)
        }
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
