package com.tonix.termuxx

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import compose.icons.FontAwesomeIcons
import compose.icons.fontawesomeicons.Brands
import compose.icons.fontawesomeicons.brands.Github
import compose.icons.fontawesomeicons.brands.Instagram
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

private const val GITHUB_URL = "https://github.com/tonixtoolkitofficial-afk"
private const val INSTAGRAM_URL = "https://www.instagram.com/farispachu10._?bqrl=dDFpczdibndreXg5"
private const val BUG_EMAIL = "tonixtoolkitofficial@gmail.com"
private const val BUG_SUBJECT = "Termux X Bug Report"

private fun open(ctx: Context, intent: Intent, failure: String): Boolean =
    try { ctx.startActivity(intent); true }
    catch (_: Exception) { Toast.makeText(ctx, failure, Toast.LENGTH_LONG).show(); false }

private fun openLink(ctx: Context, url: String) {
    open(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No app can open this link")
}

/** Opens the email app with everything filled in; the user reviews and sends it there. */
private fun sendBugReport(ctx: Context, body: String): Boolean {
    val uri = Uri.parse("mailto:$BUG_EMAIL?subject=${Uri.encode(BUG_SUBJECT)}&body=${Uri.encode(body)}")
    val intent = Intent(Intent.ACTION_SENDTO, uri)
        .putExtra(Intent.EXTRA_SUBJECT, BUG_SUBJECT)
        .putExtra(Intent.EXTRA_TEXT, body)
    return open(ctx, intent, "No email app found")
}

@Composable
private fun LinksAndBugReport() {
    val ctx = LocalContext.current
    var bug by remember { mutableStateOf("") }
    HudCard(Modifier.fillMaxWidth()) {
        Sect("Follow")
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("GitHub", Modifier.weight(1f), icon = FontAwesomeIcons.Brands.Github) { openLink(ctx, GITHUB_URL) }
            HudButton("Instagram", Modifier.weight(1f), icon = FontAwesomeIcons.Brands.Instagram) { openLink(ctx, INSTAGRAM_URL) }
        }
    }
    HudCard(Modifier.fillMaxWidth()) {
        Sect("Report a bug")
        OutlinedTextField(
            value = bug, onValueChange = { bug = it },
            modifier = Modifier.fillMaxWidth(), minLines = 4, maxLines = 10,
            placeholder = { Text("Describe the problem...", color = C.muted) },
            textStyle = TextStyle(color = C.white, fontSize = 13.sp)
        )
        Spacer(Modifier.height(8.dp))
        HudButton("Send report", Modifier.fillMaxWidth()) {
            if (bug.isBlank()) Toast.makeText(ctx, "Type the bug first", Toast.LENGTH_SHORT).show()
            else if (sendBugReport(ctx, bug)) {
                bug = ""
                Toast.makeText(ctx, "bug report send successfully", Toast.LENGTH_SHORT).show()
            }
        }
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
        LinksAndBugReport()
    }
}
