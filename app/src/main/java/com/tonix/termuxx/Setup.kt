package com.tonix.termuxx

import android.os.Build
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
fun SetupScreen(onReady: () -> Unit) {
    val ctx = LocalContext.current
    val s = Holder.state?.settings
    fun finish() { onReady() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Logo(110.dp)
        Spacer(Modifier.height(12.dp))
        Text("SETTING UP TERMUX ENVIRONMENT", color = C.white, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, fontSize = 15.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "TERMUX X needs the official Termux packages (pkg, apt, bash, coreutils) once. " +
                "About 33 MB for the base system, then git, nmap, curl and wget. Wi-Fi is recommended.",
            color = C.muted, fontSize = 12.sp, textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        if (Bootstrap.busy || Bootstrap.progress > 0f) {
            LinearProgressIndicator(
                progress = { Bootstrap.progress }, modifier = Modifier.fillMaxWidth().height(3.dp),
                color = C.red, trackColor = C.panel2
            )
            Spacer(Modifier.height(8.dp))
            Text(Bootstrap.status, color = C.white, fontSize = 12.sp)
            if (Bootstrap.log.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(Bootstrap.log, color = C.muted, fontSize = 9.sp, fontFamily = FontFamily.Monospace)
            }
        }
        if (Bootstrap.error.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(Bootstrap.error, color = C.amber, fontSize = 12.sp)
        }
        Spacer(Modifier.height(16.dp))
        if (!Bootstrap.busy) {
            HudButton(if (Bootstrap.error.isEmpty()) "Install now" else "Retry", filled = true) {
                if (Env.hasBootstrap(ctx)) Bootstrap.installEssentials(ctx) { finish() }
                else Bootstrap.install(ctx) { ok -> if (ok) Bootstrap.installEssentials(ctx) { finish() } }
            }
            Spacer(Modifier.height(8.dp))
            HudButton("Skip, use Android sh only") { s?.skipSetup?.set(true); finish() }
        }
        Spacer(Modifier.height(12.dp))
        Text(
            "Note: this app uses the id com.termux so the official packages work. Uninstall the original Termux app first if it is installed.",
            color = C.muted, fontSize = 10.sp, textAlign = TextAlign.Center
        )
    }
}
