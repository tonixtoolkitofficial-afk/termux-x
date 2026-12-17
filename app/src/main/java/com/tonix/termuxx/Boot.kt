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

private fun buildLog(): List<String> = listOf(
    "TERMUX X v1.0.0  (c) @tonix toolkit",
    "boot: device " + Build.MANUFACTURER + " " + Build.MODEL,
    "boot: android " + Build.VERSION.RELEASE + "  api " + Build.VERSION.SDK_INT,
    "boot: abi " + (Build.SUPPORTED_ABIS.firstOrNull() ?: "?"),
    "[  OK  ] mounting workspace",
    "[  OK  ] loading terminal engine",
    "[  OK  ] spawning shell bridge",
    "[  OK  ] linking storage shortcuts",
    "[  OK  ] starting background automation",
    "[  OK  ] network interface monitor",
    "[  OK  ] usb adapter scanner",
    "[  OK  ] telemetry sampler",
    "[  OK  ] sealing security vault",
    "[  OK  ] ai subsystem standby",
    "[  OK  ] developer modules loaded",
    "[  OK  ] cyber security modules loaded",
    "[  OK  ] globe renderer online",
    "[  OK  ] hud layout ready",
    "boot: all systems nominal",
    "boot: handing control to user"
)

@Composable
private fun FadeIn(content: @Composable () -> Unit) {
    val a = remember { Animatable(0f) }
    LaunchedEffect(Unit) { a.animateTo(1f, tween(450)) }
    Box(Modifier.graphicsLayer { alpha = a.value }) { content() }
}

@Composable
fun BootScreen(s: AppSettings, onDone: () -> Unit) {
    var phase by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    var shown by remember { mutableIntStateOf(0) }
    val log = remember { buildLog() }
    val ls = rememberLazyListState()
    fun finish() { if (!done) { done = true; onDone() } }
    val k = when (s.bootSpeed.value) { 1 -> 2f; 3 -> 0.35f; else -> 1f }
    LaunchedEffect(Unit) {
        for (i in 1..log.size) { delay((70 * k).toLong()); shown = i }
        delay((250 * k).toLong())
        phase = 1; delay((1200 * k).toLong())
        phase = 2; delay((1400 * k).toLong())
        finish()
    }
    LaunchedEffect(shown) { if (shown > 0) ls.scrollToItem(shown - 1) }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { finish() }) {
        when (phase) {
            0 -> LazyColumn(state = ls, userScrollEnabled = false, modifier = Modifier.fillMaxSize().padding(12.dp)) {
                items(shown) { i ->
                    Text(log[i], color = C.white.copy(alpha = .8f), fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
                }
            }
            1 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                FadeIn {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Logo(120.dp)
                        Spacer(Modifier.height(16.dp))
                        Box(Modifier.border(2.dp, C.red).padding(horizontal = 28.dp, vertical = 10.dp)) {
                            Text("TERMUX X", color = C.white, fontSize = 26.sp, fontWeight = FontWeight.Medium, letterSpacing = 6.sp)
                        }
                        Spacer(Modifier.height(8.dp))
                        Text("@tonix toolkit", color = C.muted, fontSize = 11.sp, letterSpacing = 3.sp)
                    }
                }
            }
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                FadeIn {
                    val shape = CutCornerShape(topEnd = 16.dp, bottomStart = 16.dp)
                    Box(
                        Modifier.fillMaxWidth(0.82f).height(150.dp).border(1.dp, C.red.copy(alpha = .8f), shape),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            buildAnnotatedString {
                                append("Welcome back, ")
                                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append("operator") }
                            },
                            color = C.white, fontSize = 17.sp, letterSpacing = 1.sp
                        )
                    }
                }
            }
        }
        Text(
            "tap to skip", color = C.muted, fontSize = 10.sp,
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
