package com.tonix.termuxx

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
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

val SlantTab = GenericShape { size, _ ->
    moveTo(0f, 0f)
    lineTo(size.width, 0f)
    lineTo(size.width - size.height * 0.5f, size.height)
    lineTo(0f, size.height)
    close()
}

@Composable
fun TabBar(state: AppState) {
    val edex = state.settings.edex.value
    var menuFor by remember { mutableIntStateOf(-1) }
    var renameFor by remember { mutableIntStateOf(-1) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(if (edex) 2.dp else 6.dp)) {
            itemsIndexed(state.sessions) { i, t ->
                val sel = i == state.current
                val shape: Shape = if (edex) SlantTab else RoundedCornerShape(8.dp)
                Box {
                    Row(
                        Modifier.height(34.dp).clip(shape)
                            .rBg(if (sel) C.red else Color.Transparent, 2.4f)
                            .rBorder(shape, SolidColor(C.red.copy(alpha = if (sel) 1f else .5f)), 1.dp, 1.3f, 0.5f)
                            .clickable { if (sel) menuFor = i else state.current = i }
                            .padding(start = 12.dp, end = if (edex) 24.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (t.running) C.green else C.muted))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            t.name.uppercase(), color = if (sel) Color.Black else C.white.copy(alpha = .8f),
                            fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, maxLines = 1,
                            modifier = Modifier.rAlpha(2.9f, 0.6f)
                        )
                    }
                    DropdownMenu(expanded = menuFor == i, onDismissRequest = { menuFor = -1 }) {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = { renameFor = i; menuFor = -1 })
                        DropdownMenuItem(text = { Text("Duplicate") }, onClick = { state.duplicate(i); menuFor = -1 })
                        DropdownMenuItem(text = { Text("Close") }, onClick = { menuFor = -1; state.closeTab(i) })
                    }
                }
            }
        }
        IconButton(onClick = { state.newTab() }) { Icon(Icons.Filled.Add, "New tab", tint = C.red) }
    }
    val rf = renameFor
    if (rf >= 0 && rf < state.sessions.size) {
        NameDialog("Rename tab", state.sessions[rf].name, onOk = { n ->
            if (n.isNotBlank()) state.sessions[rf].name = n.trim()
            renameFor = -1
        }, onCancel = { renameFor = -1 })
    }
}

@Composable
fun EdexFrame(content: @Composable BoxScope.() -> Unit) {
    val shape = CutCornerShape(topStart = 0.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 14.dp)
    Box(Modifier.fillMaxSize().clip(shape).background(C.bg).rBorder(shape, SolidColor(C.red), 1.dp, 0.1f, 0.9f, true), content = content)
}

@Composable
fun TrafficLight(color: Color, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).rAlpha(2.4f, 0.5f).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(color))
    }
}

@Composable
fun MacWindow(state: AppState, session: TerminalSession, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxSize().clip(shape).background(Color.Black).rBorder(shape, SolidColor(C.red), 1.dp, 0.1f, 0.9f, true)) {
        Box(Modifier.fillMaxWidth().height(40.dp).background(Color(0xFF0D0D0D)).padding(horizontal = 6.dp)) {
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                TrafficLight(Color(0xFFFF5F57)) { state.closeTab(state.current) }
                TrafficLight(Color(0xFFFEBC2E)) { session.clear() }
                TrafficLight(Color(0xFF28C840)) { state.zen = !state.zen }
            }
            Text(
                session.name + " - sh - " + session.cwd, color = C.white.copy(alpha = .8f), fontSize = 12.sp,
                fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 104.dp).rAlpha(2.9f, 0.6f)
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.red.copy(alpha = .35f)))
        Box(Modifier.weight(1f).fillMaxWidth(), content = content)
    }
}

@Composable
fun StorageBanner() {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).clip(KeyShape)
            .border(1.dp, C.amber, KeyShape).clickable { Holder.requestStorage?.invoke() }.padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Folder, null, tint = C.amber, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("STORAGE ACCESS OFF  -  tap to allow (cd storage, /sdcard)", color = C.amber, fontSize = 11.sp, letterSpacing = 1.sp)
    }
}

@Composable
fun TermPane(state: AppState, session: TerminalSession?, storageOk: Boolean, modifier: Modifier) {
    val s = state.settings
    val focus = remember { FocusRequester() }
    val kb = LocalSoftwareKeyboardController.current
    val tap: () -> Unit = {
        try { focus.requestFocus() } catch (_: Exception) {}
        kb?.show()
    }
    val fs = state.fullscreen
    Column(modifier) {
        if (!storageOk && !fs) StorageBanner()
        if (!state.zen && !fs) TabBar(state)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = if (fs) 0.dp else 8.dp, vertical = if (fs) 0.dp else 4.dp)) {
            if (session != null) {
                if (fs) TerminalView(state, session, Modifier.fillMaxSize(), tap)
                else if (s.edex.value) EdexFrame { TerminalView(state, session, Modifier.fillMaxSize().rAlpha(2.9f, 0.7f), tap) }
                else MacWindow(state, session) { TerminalView(state, session, Modifier.fillMaxSize().rAlpha(2.9f, 0.7f), tap) }
            }
        }
        if (session != null) KeyBar(state, session, focus)
    }
}

@Composable
fun Widgets(state: AppState, st: Stats, side: Boolean) {
    val s = state.settings
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (s.wClock.value || s.wGlobe.value) {
            if (side) {
                if (s.wClock.value) ClockWidget()
                if (s.wGlobe.value) Globe(Modifier.size(140.dp).align(Alignment.CenterHorizontally))
            } else {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (s.wClock.value) Box(Modifier.weight(1f)) { ClockWidget() }
                    if (s.wGlobe.value) Globe(Modifier.size(128.dp))
                }
            }
        }
        if (s.telemetry.value) TelemetryStrip(st)
        if (s.wNet.value) NetPanel(st)
        ModePanel(state)
    }
}

@Composable
fun ToggleBar(s: AppSettings) {
    Row(
        Modifier.fillMaxWidth().height(28.dp).clickable { s.hudOpen.set(!s.hudOpen.value) }.padding(horizontal = 12.dp).rAlpha(2.9f, 0.6f),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(if (s.hudOpen.value) "\u25B2 HIDE WIDGETS" else "\u25BC SHOW WIDGETS", color = C.muted, fontSize = 10.sp, letterSpacing = 2.sp)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f).height(1.dp).background(C.red.copy(alpha = .3f)))
    }
}

@Composable
fun TerminalScreen(state: AppState) {
    val ctx = LocalContext.current
    val s = state.settings
    val edex = s.edex.value
    val session = state.sessions.getOrNull(state.current)
    val panelOn = edex && !state.zen && !state.fullscreen && s.hudOpen.value
    val stats by rememberStats(panelOn && (s.telemetry.value || s.wNet.value))
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val storageOk by produceState(Storage.granted(ctx)) {
        while (true) { value = Storage.granted(ctx); delay(2000) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val sideW = maxWidth * 0.36f
        val showPanel = edex && !state.zen && !state.fullscreen && imeBottom == 0
        if (landscape && showPanel && s.hudOpen.value) {
            Row(Modifier.fillMaxSize()) {
                Column(Modifier.width(sideW).fillMaxHeight().verticalScroll(rememberScrollState())) {
                    Widgets(state, stats, true)
                }
                TermPane(state, session, storageOk, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                if (showPanel) {
                    if (s.hudOpen.value) {
                        Column(Modifier.fillMaxWidth().heightIn(max = 270.dp).verticalScroll(rememberScrollState())) {
                            Widgets(state, stats, false)
                        }
                    }
                    ToggleBar(s)
                }
                TermPane(state, session, storageOk, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}
