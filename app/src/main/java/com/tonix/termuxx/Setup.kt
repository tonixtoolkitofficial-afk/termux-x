package com.tonix.termuxx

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
private fun StepDot(n: Int, label: String, cur: Int) {
    val on = cur >= n
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(18.dp).clip(CircleShape).background(if (on) C.red else Color.Transparent)
                .border(1.dp, C.red.copy(alpha = if (on) 1f else .5f), CircleShape),
            contentAlignment = Alignment.Center
        ) { Text("$n", color = if (on) Color.Black else C.white, fontSize = 10.sp, fontWeight = FontWeight.Bold) }
        Spacer(Modifier.width(6.dp))
        Text(label, color = if (on) C.white else C.muted, fontSize = 11.sp)
    }
}

@Composable
fun SetupScreen(state: AppState, onReady: () -> Unit) {
    val ctx = LocalContext.current
    Column(
        Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Logo(110.dp)
        Spacer(Modifier.height(10.dp))
        Text("SETTING UP TERMUX ENVIRONMENT", color = C.white, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, fontSize = 14.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "Downloads the official Termux packages (about 35 MB) plus git, nmap, curl and openssh so pkg, apt and your tools work right away. Wi-Fi is recommended. The app opens by itself when everything is ready.",
            color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            StepDot(1, "Download", Bootstrap.step)
            StepDot(2, "Extract", Bootstrap.step)
            StepDot(3, "Tools", Bootstrap.step)
        }
        Spacer(Modifier.height(14.dp))
        if (Bootstrap.busy) {
            LinearProgressIndicator(progress = { Bootstrap.progress }, modifier = Modifier.fillMaxWidth().height(4.dp), color = C.red, trackColor = C.panel2)
            Spacer(Modifier.height(8.dp))
            Text(Bootstrap.status, color = C.white, fontSize = 11.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
            if (Bootstrap.step == 3) {
                Spacer(Modifier.height(12.dp))
                Text("If this takes too long you can skip the tools and install them later with: pkg install git nmap", color = C.muted, fontSize = 11.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                HudButton("Skip tools and continue") { Bootstrap.skipTools() }
            }
        } else {
            if (Bootstrap.error.isNotEmpty()) {
                Text(Bootstrap.error, color = C.amber, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
            }
            when {
                Bootstrap.baseOk && Bootstrap.toolsFailed -> {
                    HudButton("Retry tools", filled = true, icon = Icons.Filled.Refresh) {
                        Bootstrap.retryTools(ctx) { ok -> if (ok) onReady() }
                    }
                    Spacer(Modifier.height(8.dp))
                    HudButton("Continue without tools") { onReady() }
                }
                else -> {
                    HudButton(if (Bootstrap.error.isEmpty()) "Install now" else "Retry install", filled = true, icon = Icons.Filled.Download) {
                        Bootstrap.install(ctx, true) { ok -> if (ok) onReady() }
                    }
                    Spacer(Modifier.height(8.dp))
                    HudButton("Skip (Android sh only)") { state.settings.skipSetup.set(true); onReady() }
                }
            }
        }
    }
}
