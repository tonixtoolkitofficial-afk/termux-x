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
private fun BootLineText(l: BootLine, col: Color) {
    when (l.kind) {
        1 -> Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = col, fontWeight = FontWeight.Bold)) { append("[  OK  ] ") }
                append(l.text)
            },
            color = col.copy(alpha = .85f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1
        )
        2 -> Text(l.text, color = col, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        else -> Text(l.text, color = col.copy(alpha = .85f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp, maxLines = 1)
    }
}

/** Final logo. Only this gets the RGB / CRT glitch, and only while [active]. */
@Composable
private fun GlitchBrand(plan: BootPlan, t: () -> Float, gA: Color, gB: Color, col: Color, active: Boolean) {
    val content: @Composable (Color?) -> Unit = { tint ->
        val m = if (tint != null) Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent { drawContent(); drawRect(tint, blendMode = BlendMode.SrcIn) }
        else Modifier
        Column(m, horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(120.dp)
            Spacer(Modifier.height(16.dp))
            Box(Modifier.border(2.dp, col).padding(horizontal = 28.dp, vertical = 10.dp)) {
                Text("TERMUX X", color = col, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 6.sp)
            }
            Spacer(Modifier.height(8.dp))
            Text("@tonix toolkit", color = col.copy(alpha = .6f), fontSize = 11.sp, letterSpacing = 3.sp)
        }
    }
    if (!active) {
        content(null)
        return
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
        val t0 = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            tSec = (now - t0) / 1_000_000_000f
            if (tSec >= plan.total) break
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
    val density = LocalDensity.current
    val lineH = with(density) { 13.sp.toPx() }

    // Pure black background. Only the rising terminal log lines, then the final logo.
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { skip() }) {
        if (phase == 0) {
            val lastT = plan.lines.getOrNull(shown - 1)?.t ?: 0f
            Column(
                Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 12.dp).clipToBounds()
                    .graphicsLayer { translationY = (1f - ((tSec - lastT) / 0.09f).coerceIn(0f, 1f)) * lineH },
                verticalArrangement = Arrangement.Bottom
            ) {
                val from = max(0, shown - 90)
                for (i in from until shown) BootLineText(plan.lines[i], col)
            }
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                GlitchBrand(plan, tp, gc.first, gc.second, col, phase == 1)
            }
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
