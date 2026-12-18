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
            "Downloads the official Termux packages (about 35 MB) plus git, nmap, curl and openssh so pkg, apt and your tools work right away. Wi-Fi is recommended.",
            color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        if (Bootstrap.busy) {
            LinearProgressIndicator(progress = { Bootstrap.progress }, modifier = Modifier.fillMaxWidth().height(4.dp), color = C.red, trackColor = C.panel2)
            Spacer(Modifier.height(8.dp))
            Text(Bootstrap.status, color = C.white, fontSize = 11.sp, fontFamily = FontFamily.Monospace, textAlign = TextAlign.Center)
        } else {
            if (Bootstrap.error.isNotEmpty()) {
                Text(Bootstrap.error, color = C.amber, fontSize = 12.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
            }
            HudButton("Install now", filled = true, icon = Icons.Filled.Download) {
                Bootstrap.install(ctx, true) { ok -> if (ok) onReady() }
            }
            Spacer(Modifier.height(8.dp))
            HudButton("Skip (Android sh only)") { state.settings.skipSetup.set(true); onReady() }
        }
    }
}
