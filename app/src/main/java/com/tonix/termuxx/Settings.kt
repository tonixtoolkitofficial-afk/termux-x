package com.tonix.termuxx

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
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
fun SettingsScreen(state: AppState) {
    val s = state.settings
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var keyText by remember { mutableStateOf("") }
    var pinDialog by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var logTick by remember { mutableIntStateOf(0) }
    val recording by ScreenRecordService.recording
    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val d = r.data
        if (r.resultCode == Activity.RESULT_OK && d != null) {
            ctx.startForegroundService(Intent(ctx, ScreenRecordService::class.java).putExtra("code", r.resultCode).putExtra("data", d))
        } else toast(ctx, "Screen recording permission was not granted")
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Appearance")
            SwitchRow("Staggered terminal load animation", "eDEX-UI style opening: borders, panels, globe, icons, buttons, then text (with sound)", s.staggerLoad.value) { s.staggerLoad.set(it) }
            HudButton("Preview load animation", icon = Icons.Filled.PlayArrow) {
                state.previewReveal()
            }
            Spacer(Modifier.height(10.dp))
            SwitchRow("Classic / Normal terminal mode", "Mac-style window with red, yellow and green buttons instead of the eDEX-UI HUD", !s.edex.value) { s.edex.set(!it); Sfx.themeChange() }
            SwitchRow("Swipe toolbar to composer", "Slide the key toolbar past its last key for a composer with suggestions and voice. Nothing runs until you press Send.", s.composerPage.value) { s.composerPage.set(it) }
            Spacer(Modifier.height(6.dp))
            Text("Terminal theme", color = C.white)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(listOf("edex" to "eDEX-UI HUD", "normal" to "Normal Terminal"), if (s.edex.value) "edex" else "normal") {
                s.edex.set(it == "edex"); Sfx.themeChange(); toast(ctx, if (it == "edex") "eDEX-UI HUD on" else "Normal Terminal on")
            }
            Spacer(Modifier.height(12.dp))
            Text("Accent color", color = C.white)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                listOf("mono" to "B&W", "red" to "Red", "purple" to "Purple", "cyan" to "Cyan", "green" to "Green", "amber" to "Amber"),
                s.accent.value
            ) { s.accent.set(it); C.accentName = it; Sfx.themeChange() }
            Spacer(Modifier.height(12.dp))
            Text("Terminal text color", color = C.white)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                listOf("white" to "White", "red" to "Red", "purple" to "Purple", "cyan" to "Cyan", "green" to "Green"),
                s.textColor.value
            ) { s.textColor.set(it) }
            Spacer(Modifier.height(6.dp))
            Text("Sample: ls -la /sdcard", color = textColorOf(s.textColor.value), fontFamily = FontFamily.Monospace, fontSize = s.fontSize.value.sp)
            Spacer(Modifier.height(12.dp))
            Text("Editor syntax colors", color = C.white)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(listOf("mono" to "Mono", "neon" to "Neon", "ocean" to "Ocean"), s.syntax.value) { s.syntax.set(it) }
            Spacer(Modifier.height(12.dp))
            Text("Font size: ${s.fontSize.value}", color = C.white)
            Slider(
                value = s.fontSize.value.toFloat(), onValueChange = { s.fontSize.set(it.toInt()) }, valueRange = 10f..20f, steps = 9,
                colors = SliderDefaults.colors(thumbColor = C.red, activeTrackColor = C.red)
            )
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Widgets (eDEX-UI theme)")
            SwitchRow("Clock", "Large system clock with date and uptime", s.wClock.value) { s.wClock.set(it) }
            SwitchRow("Rotating globe", "Wireframe globe animation", s.wGlobe.value) { s.wGlobe.set(it) }
            SwitchRow("Network monitor", "Speed graph, ping and data used", s.wNet.value) { s.wNet.set(it) }
            SwitchRow("System telemetry", "CPU, memory, storage and power cards", s.telemetry.value) { s.telemetry.set(it) }
            SwitchRow("Widget panel open", "Turn off to give the terminal more room", s.hudOpen.value) { s.hudOpen.set(it) }
            SwitchRow("Dot-grid background", "Subtle eDEX style grid", s.grid.value) { s.grid.set(it) }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Startup / boot animation")
            SwitchRow("Boot animation", "Sci-fi startup sequence (tap the screen to skip)", s.boot.value) { s.boot.set(it) }
            Text("Speed preset", color = C.white)
            Spacer(Modifier.height(6.dp))
            val presetDur = mapOf("1" to 20, "2" to 10, "3" to 5)
            ChoiceRow(
                listOf("1" to "Slow", "2" to "Normal", "3" to "Fast"),
                presetDur.entries.firstOrNull { it.value == s.bootDuration.value }?.key ?: ""
            ) { s.bootSpeed.set(it.toInt()); s.bootDuration.set(presetDur[it] ?: 10) }
            Spacer(Modifier.height(10.dp))
            Text("Duration: ${s.bootDuration.value} s", color = C.white)
            Slider(
                value = s.bootDuration.value.toFloat(), onValueChange = { s.bootDuration.set(it.toInt().coerceIn(5, 120)) },
                valueRange = 5f..120f, colors = SliderDefaults.colors(thumbColor = C.red, activeTrackColor = C.red)
            )
            Text("5 s to 120 s. The log always finishes whole cycles, never cuts off half way.", color = C.muted, fontSize = 11.sp)
            SwitchRow("Continuous / loop mode", "Keep the log cycles running for the whole duration (off = 2 to 3 cycles)", s.bootLoop.value) { s.bootLoop.set(it) }
            Spacer(Modifier.height(6.dp))
            Text("Animation color", color = C.white)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                listOf("linked" to "Linked to text color", "white" to "White", "red" to "Red", "cyan" to "Cyan", "green" to "Green", "purple" to "Purple", "amber" to "Amber"),
                s.bootColor.value
            ) { s.bootColor.set(it) }
            Spacer(Modifier.height(10.dp))
            HudButton("Preview animation", filled = true, icon = Icons.Filled.PlayArrow) { state.bootPreview = true }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Sound effects")
            SwitchRow("Starting animation sound effect", "Cinematic boot soundtrack. Turning this off silences only the startup animation.", s.sfxBoot.value) { s.sfxBoot.set(it) }
            SwitchRow("Terminal sound effects (master)", "Keystrokes and every button / switch click. Off = all of these are silent.", s.sfx.value) { s.sfx.set(it) }
            Text("Volume: ${s.sfxVol.value}%", color = C.white)
            Slider(
                value = s.sfxVol.value.toFloat(), onValueChange = { s.sfxVol.set(it.toInt()) },
                valueRange = 0f..100f, colors = SliderDefaults.colors(thumbColor = C.red, activeTrackColor = C.red)
            )
            Text("Sound style", color = C.white)
            Spacer(Modifier.height(6.dp))
            ChoiceRow(
                listOf("edex" to "eDEX-UI original", "cinematic" to "Cinematic synth", "mech" to "Mechanical", "scifi" to "Sci-fi", "minimal" to "Soft", "retro" to "Retro"),
                s.sfxStyle.value
            ) { s.sfxStyle.set(it); Sfx.rebuild(ctx) }
            Spacer(Modifier.height(10.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("Test key") { Sfx.preview("key") }
                HudButton("Test enter") { Sfx.preview("enter") }
                HudButton("Test click") { Sfx.preview("click") }
                HudButton("Test switch") { Sfx.preview("toggle_on") }
                HudButton("Test eDEX startup") { Sfx.edexTestBoot() }
            }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Automation")
            SwitchRow("Auto pkg update/upgrade", "Runs in the background when a new tab opens (throttled to every 6 hours)", s.autoUpdate.value) { s.autoUpdate.set(it) }
            SwitchRow("Allow on metered networks", "Off keeps mobile data safe", s.meteredOk.value) { s.meteredOk.set(it) }
            SwitchRow("External USB adapter mode", "Adapter detection and hints in the Wi-Fi panel", s.usbMode.value) { s.usbMode.set(it) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("Run now") { Maintenance.run(state, force = true) }
                HudButton("Refresh log") { logTick++ }
            }
            val log = remember(logTick) { File(ctx.filesDir, "logs/maintenance.log").takeIf { it.exists() }?.readText()?.takeLast(500) ?: "no log yet" }
            Spacer(Modifier.height(6.dp))
            Text(log, color = C.muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(10.dp))
            SwitchRow("Keep sessions awake", "Foreground service with wake lock so shells and servers keep running", s.keepAwake.value) { s.keepAwake.set(it); SessionService.start(ctx) }
            Text(if (Bootstrap.busy) Bootstrap.status else if (Env.hasBootstrap(ctx)) "Termux environment: installed" else "Termux environment: not installed", color = C.muted, fontSize = 12.sp)
            Spacer(Modifier.height(6.dp))
            HudButton(if (Env.hasBootstrap(ctx)) "Repair / reinstall environment" else "Install Termux environment", icon = Icons.Filled.Download) {
                Bootstrap.install(ctx, true) { ok -> if (ok) state.restartAll() else toast(ctx, "Install failed: " + Bootstrap.error) }
            }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("AI (Gemini)")
            SwitchRow("AI fast response / streaming", "Streams the answer as it is written, caches repeated prompts and retries network hiccups", s.aiFast.value) { s.aiFast.set(it) }
            HudButton("Clear AI cache") { AiCache.clear(); toast(ctx, "AI cache cleared") }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyText, onValueChange = { keyText = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                visualTransformation = PasswordVisualTransformation(),
                label = { Text(if (s.apiKey.value.isEmpty()) "Gemini API key" else "Saved (ends ${s.apiKey.value.takeLast(4)}). Enter a new key to replace") }
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("Save key", filled = true) {
                    if (keyText.isBlank()) toast(ctx, "Type a key first") else { s.apiKey.set(keyText.trim()); keyText = ""; toast(ctx, "Key stored encrypted on this device") }
                }
                HudButton("Clear key", accent = C.amber) { s.apiKey.set(""); toast(ctx, "Key removed") }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = s.model.value, onValueChange = { s.model.set(it) }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), label = { Text("Model name") }
            )
            Spacer(Modifier.height(6.dp))
            ChoiceRow(MODEL_PRESETS, s.model.value) { s.model.set(it) }
            Spacer(Modifier.height(8.dp))
            HudButton(if (testing) "Testing..." else "Test connection") {
                if (!testing) {
                    testing = true
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { Gemini.ask(s.apiKey.value, s.model.value, "Reply with the single word OK") }
                        toast(ctx, if (r.first) "Key works. Model replied." else r.second)
                        testing = false
                    }
                }
            }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Security and privacy")
            SwitchRow("Hide content in screenshots", "Blocks screenshots and the recent-apps preview", s.secureScreen.value) { s.secureScreen.set(it) }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton(if (s.pin.value.isEmpty()) "Set app PIN" else "Change PIN") { pinDialog = true }
                if (s.pin.value.isNotEmpty()) HudButton("Remove PIN", accent = C.amber) { s.pin.set(""); toast(ctx, "PIN removed") }
                HudButton("Clear terminal history", accent = C.amber) {
                    state.sessions.forEach { it.clear(); it.history.clear() }; CmdHistory.clear(); toast(ctx, "Terminal output and history cleared")
                }
            }
        }
        HudCard(Modifier.fillMaxWidth()) {
            Sect("Screen recording")
            Text(if (recording) "Recording in progress" else "Off. Starts only when you tap Start.", color = if (recording) C.red else C.muted, fontSize = 13.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("Start", filled = !recording, icon = Icons.Filled.Videocam) {
                    if (!recording) projLauncher.launch(ctx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
                }
                HudButton("Stop", filled = recording, icon = Icons.Filled.Stop) {
                    ctx.startService(Intent(ctx, ScreenRecordService::class.java).setAction("STOP"))
                    toast(ctx, if (ScreenRecordService.lastFile.isNotEmpty()) "Saved: ${ScreenRecordService.lastFile}" else "Stopped")
                }
            }
        }
    }
    if (pinDialog) {
        NameDialog("Set PIN (4-8 digits)", "", password = true, onOk = { p ->
            if (p.length in 4..8 && p.all { it.isDigit() }) { s.pin.set(s.hash(p)); toast(ctx, "PIN set"); pinDialog = false }
            else toast(ctx, "PIN must be 4 to 8 digits")
        }, onCancel = { pinDialog = false })
    }
}
