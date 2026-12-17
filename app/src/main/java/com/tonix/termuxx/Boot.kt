package com.tonix.termuxx

import androidx.compose.animation.core.*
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

@Composable
fun BootScreen(s: AppSettings, onDone: () -> Unit) {
    val steps = listOf(
        "KERNEL LINK .............. OK",
        "TERMINAL ENGINE .......... ONLINE",
        "BACKGROUND AUTOMATION .... ARMED",
        "AI SUBSYSTEM ............. STANDBY",
        "SECURITY VAULT ........... SEALED",
        "CYBER MODULES ............ LOADED",
        "DEVELOPER MODULES ........ LOADED",
        "WORKSPACE ................ READY"
    )
    var shown by remember { mutableIntStateOf(0) }
    var done by remember { mutableStateOf(false) }
    fun finish() { if (!done) { done = true; onDone() } }
    val d = when (s.bootSpeed.value) { 1 -> 380L; 3 -> 90L; else -> 200L }
    LaunchedEffect(Unit) {
        for (i in 1..steps.size) { delay(d); shown = i }
        delay(d * 2)
        finish()
    }
    val inf = rememberInfiniteTransition(label = "pulse")
    val glow by inf.animateFloat(
        initialValue = 0.55f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow"
    )
    Box(Modifier.fillMaxSize().background(Color.Black).clickable { finish() }, contentAlignment = Alignment.Center) {
        Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.logo), null, Modifier.size(190.dp).alpha(glow))
            Spacer(Modifier.height(8.dp))
            Text("TERMUX X", color = C.red, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = 8.sp)
            Text("by @tonix toolkit", color = C.muted, fontSize = 12.sp, letterSpacing = 2.sp)
            Spacer(Modifier.height(20.dp))
            Column(Modifier.widthIn(max = 360.dp).fillMaxWidth().heightIn(min = 190.dp)) {
                steps.take(shown).forEach {
                    Text("> $it", color = if (it.endsWith("READY")) C.green else C.redText, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { shown / steps.size.toFloat() },
                modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth().height(3.dp),
                color = C.red, trackColor = C.panel2
            )
            Spacer(Modifier.height(8.dp))
            Text("tap to skip", color = C.muted, fontSize = 10.sp)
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
        Image(painterResource(R.drawable.logo), null, Modifier.size(140.dp))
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
