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
private fun Block(title: String, body: String) {
    HudCard(Modifier.fillMaxWidth()) {
        Sect(title)
        Text(body, color = C.white, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
fun AboutScreen() {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Logo(150.dp)
        Text("TERMUX X", color = C.red, fontSize = 28.sp, fontWeight = FontWeight.Bold, letterSpacing = 6.sp)
        Text("Version 1.0.0", color = C.muted, fontSize = 12.sp)
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Developer")
            Text("@tonix toolkit", color = C.white, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Block("Purpose", "A touch-first mobile terminal workstation for developers, cybersecurity students and researchers. It cuts repetitive setup with background package maintenance and wraps the shell in an eDEX-UI inspired HUD.")
        Block("Capabilities", "Unlimited terminal tabs. Developer mode with persistent projects, editor, live preview and local hosting. Cyber Security mode with Wi-Fi and interface monitor, USB adapter detection and an Nmap topology graph. Gemini AI assistant. Live telemetry. PIN lock and encrypted key storage. On-demand screen recording.")
        Block("Architecture", "Kotlin and Jetpack Compose. Modules: HUD and navigation, app state, terminal session bridge, background maintenance, projects and storage export, editor and local server, network and USB monitor, Nmap parser and graph renderer, Gemini client, settings and security, screen recorder.")
        Block("Intended use", "Education, development and authorized security testing only. Only scan networks and devices you own or have written permission to test.")
        Block("Good to know", "Terminal sessions run a real PTY with the official Termux packages (pkg, apt, git, nmap). Monitor mode and packet injection with external adapters need root and a kernel driver.")
        Block("Credits", "Sound effects: eDEX-UI by GitSquared, composed by IceWolf (GPL-3.0). Terminal environment: Termux packages. See THIRD_PARTY_NOTICES.md.")
    }
}
