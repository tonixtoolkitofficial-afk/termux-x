package com.tonix.termuxx

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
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

fun lineColor(l: String, base: Color): Color = when {
    l.startsWith(ECHO) -> C.white
    l.startsWith("[TERMUX X]") || l.startsWith("[process") -> C.muted
    l.contains("error", true) || l.contains("denied", true) || l.contains("not found", true) || l.contains("failed", true) -> C.amber
    else -> base
}

@Composable
fun TerminalOutput(session: TerminalSession, s: AppSettings, onTap: () -> Unit) {
    val list = rememberLazyListState()
    val fs = s.fontSize.value
    val base = textColorOf(s.textColor.value)
    val total = session.lines.size + 1
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val atBottom = remember {
        derivedStateOf {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= list.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(total, session.tail) { if (atBottom.value) list.scrollToItem(total - 1) }
    LaunchedEffect(imeBottom) { list.scrollToItem(total - 1) }
    Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onTap() } }) {
        SelectionContainer {
            LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(8.dp)) {
                items(total) { i ->
                    val line = if (i < session.lines.size) session.lines[i] else session.tail
                    val echo = line.startsWith(ECHO)
                    Text(
                        line.removePrefix(ECHO), color = lineColor(line, base), fontFamily = FontFamily.Monospace,
                        fontWeight = if (echo) FontWeight.Bold else FontWeight.Normal,
                        fontSize = fs.sp, lineHeight = (fs * 1.35f).sp
                    )
                }
            }
        }
    }
}

@Composable
fun Key(label: String, active: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 40.dp).clip(KeyShape)
            .background(if (active) C.red else Color.Transparent)
            .border(1.dp, C.red.copy(alpha = .8f), KeyShape)
            .clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (active) Color.Black else C.white, fontFamily = FontFamily.Monospace, fontSize = 13.sp) }
}

@Composable
fun CommandBar(state: AppState, session: TerminalSession, focus: FocusRequester) {
    val s = state.settings
    val clip = LocalClipboardManager.current
    var tfv by remember { mutableStateOf(TextFieldValue("")) }
    var ctrl by remember { mutableStateOf(false) }
    var hIdx by remember { mutableIntStateOf(-1) }
    val base = textColorOf(s.textColor.value)
    LaunchedEffect(session.id) { try { focus.requestFocus() } catch (_: Exception) {} }

    fun insert(t: String) {
        val sel = tfv.selection
        val txt = tfv.text.replaceRange(sel.min, sel.max, t)
        tfv = TextFieldValue(txt, TextRange(sel.min + t.length))
    }
    fun move(d: Int) { tfv = tfv.copy(selection = TextRange((tfv.selection.min + d).coerceIn(0, tfv.text.length))) }
    fun hist(d: Int) {
        val h = session.history
        if (h.isEmpty()) return
        if (d > 0 && (hIdx == -1 || hIdx >= h.size - 1)) { hIdx = -1; tfv = TextFieldValue(""); return }
        hIdx = ((if (hIdx == -1) h.size else hIdx) + d).coerceIn(0, h.size - 1)
        tfv = TextFieldValue(h[hIdx], TextRange(h[hIdx].length))
    }
    fun submit() {
        val c = tfv.text.trim()
        if (c.isEmpty()) return
        tfv = TextFieldValue(""); hIdx = -1
        when {
            c == "clear" -> session.clear()
            c == "termux-setup-storage" -> {
                session.info("[TERMUX X] requesting storage access, allow it in the screen that opens")
                Holder.requestStorage?.invoke()
            }
            c.startsWith("ai ") -> { state.aiPrompt = c.removePrefix("ai ").trim(); state.go(Screen.Ai) }
            else -> session.send(c)
        }
    }

    Column(Modifier.fillMaxWidth().background(C.bg).padding(horizontal = 6.dp, vertical = 4.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (ctrl) {
                Key("^C") { session.interrupt(); ctrl = false }
                Key("^D") { session.eof(); ctrl = false }
                Key("^L") { session.clear(); ctrl = false }
                Key("^U") { tfv = TextFieldValue(""); ctrl = false }
                Key("BACK") { ctrl = false }
            } else {
                Key("ESC") { tfv = TextFieldValue("") }
                Key("TAB") { insert("\t") }
                Key("CTRL") { ctrl = true }
                Key("\u2190") { move(-1) }
                Key("\u2193") { hist(1) }
                Key("\u2191") { hist(-1) }
                Key("\u2192") { move(1) }
                Key("ENTER", active = true) { submit() }
                listOf("|", "/", "-", "~", ".", "*", ">", "<", "&", ";", "$", "\"", "'", "=", "_", "\\").forEach { k ->
                    Key(k) { insert(k) }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Key("ls") { session.send("ls -la") }
            Key("cd ..") { session.send("cd ..") }
            Key("cd ~") { session.send("cd ~") }
            Key("pwd") { session.send("pwd") }
            Key("storage") { session.send("cd ~/storage/shared") }
            Key("clear") { session.clear() }
            Key("paste") { clip.getText()?.text?.let { insert(it) } }
            Key("copy") { clip.setText(AnnotatedString(session.text())) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                session.prompt() + " ", color = base, fontFamily = FontFamily.Monospace, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 150.dp)
            )
            BasicTextField(
                value = tfv, onValueChange = { tfv = it },
                modifier = Modifier.weight(1f).padding(vertical = 10.dp).focusRequester(focus),
                textStyle = TextStyle(color = C.white, fontFamily = FontFamily.Monospace, fontSize = 15.sp),
                cursorBrush = SolidColor(C.red), singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() })
            )
            IconButton(onClick = { submit() }) { Icon(Icons.Filled.Send, "Run", tint = C.red) }
        }
    }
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
                            .background(if (sel) C.red else Color.Transparent)
                            .border(1.dp, C.red.copy(alpha = if (sel) 1f else .5f), shape)
                            .clickable { if (sel) menuFor = i else state.current = i }
                            .padding(start = 12.dp, end = if (edex) 24.dp else 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(if (t.running) C.green else C.muted))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            t.name.uppercase(), color = if (sel) Color.Black else C.white.copy(alpha = .8f),
                            fontSize = 11.sp, fontWeight = FontWeight.Medium, letterSpacing = 1.sp, maxLines = 1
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
    Box(Modifier.fillMaxSize().clip(shape).background(C.bg).border(1.dp, C.red, shape), content = content)
}

@Composable
fun TrafficLight(color: Color, onClick: () -> Unit) {
    Box(Modifier.size(32.dp).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Box(Modifier.size(14.dp).clip(CircleShape).background(color))
    }
}

@Composable
fun MacWindow(state: AppState, session: TerminalSession, content: @Composable BoxScope.() -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxSize().clip(shape).background(Color.Black).border(1.dp, Color.White, shape)) {
        Box(Modifier.fillMaxWidth().height(40.dp).background(Color(0xFF0D0D0D)).padding(horizontal = 6.dp)) {
            Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                TrafficLight(Color(0xFFFF5F57)) { state.closeTab(state.current) }
                TrafficLight(Color(0xFFFEBC2E)) { session.clear() }
                TrafficLight(Color(0xFF28C840)) { state.zen = !state.zen }
            }
            Text(
                session.name + " - sh - " + session.cwd, color = Color.White.copy(alpha = .8f), fontSize = 12.sp,
                fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 104.dp)
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = .35f)))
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
    Column(modifier) {
        if (!storageOk) StorageBanner()
        if (!state.zen) TabBar(state)
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
            if (session != null) {
                if (s.edex.value) EdexFrame { TerminalOutput(session, s, tap) }
                else MacWindow(state, session) { TerminalOutput(session, s, tap) }
            }
        }
        if (session != null) CommandBar(state, session, focus)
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
        Modifier.fillMaxWidth().height(28.dp).clickable { s.hudOpen.set(!s.hudOpen.value) }.padding(horizontal = 12.dp),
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
    val panelOn = edex && !state.zen && s.hudOpen.value
    val stats by rememberStats(panelOn && (s.telemetry.value || s.wNet.value))
    val imeBottom = WindowInsets.ime.getBottom(LocalDensity.current)
    val storageOk by produceState(Storage.granted(ctx)) {
        while (true) { value = Storage.granted(ctx); delay(2000) }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val sideW = maxWidth * 0.36f
        val showPanel = edex && !state.zen && imeBottom == 0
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
