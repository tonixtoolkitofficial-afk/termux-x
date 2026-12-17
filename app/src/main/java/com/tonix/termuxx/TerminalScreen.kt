package com.tonix.termuxx

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.TrafficStats
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import kotlin.math.max
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.*
import androidx.compose.foundation.text.selection.SelectionContainer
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

data class Stats(
    val cpu: Int = 0, val ram: Int = 0, val ramText: String = "-", val storage: Int = 0, val storageText: String = "-",
    val batt: Int = 0, val temp: Float = 0f, val charging: Boolean = false, val rx: Long = 0, val tx: Long = 0
)

@Composable
fun rememberStats(active: Boolean): State<Stats> {
    val ctx = LocalContext.current
    val st = remember { mutableStateOf(Stats()) }
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        var lastCpu = android.os.Process.getElapsedCpuTime()
        var lastWall = SystemClock.elapsedRealtime()
        var lastRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0)
        var lastTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0)
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        while (true) {
            delay(2000)
            val cpu = android.os.Process.getElapsedCpuTime()
            val wall = SystemClock.elapsedRealtime()
            val dw = max(1L, wall - lastWall)
            val cpuPct = ((cpu - lastCpu) * 100 / dw).toInt().coerceIn(0, 100)
            val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0)
            val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0)
            val rxRate = (rx - lastRx) * 1000 / dw
            val txRate = (tx - lastTx) * 1000 / dw
            lastCpu = cpu; lastWall = wall; lastRx = rx; lastTx = tx
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val ramPct = (100 - mi.availMem * 100 / max(1L, mi.totalMem)).toInt()
            val ramText = "${(mi.totalMem - mi.availMem) shr 20}/${mi.totalMem shr 20} MB"
            val sf = StatFs(Environment.getDataDirectory().path)
            val stPct = (100 - sf.availableBytes * 100 / max(1L, sf.totalBytes)).toInt()
            val bi = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = bi?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val temp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            st.value = Stats(
                cpuPct, ramPct, ramText, stPct, "${sf.availableBytes shr 30} GB free",
                lvl * 100 / max(1, scale), temp,
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
                rxRate, txRate
            )
        }
    }
    return st
}

private fun fmtRate(b: Long): String = if (b > 1_000_000) "%.1fMB/s".format(b / 1_000_000f) else "${b / 1000}KB/s"

@Composable
fun Gauge(label: String, value: String, progress: Float?) {
    HudCard(Modifier.width(112.dp), pad = 8.dp) {
        Text(label, color = C.muted, fontSize = 10.sp, letterSpacing = 1.sp)
        Text(value, color = C.white, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(4.dp))
        if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp), color = C.red, trackColor = C.panel
            )
        } else Spacer(Modifier.height(3.dp))
    }
}

@Composable
fun TelemetryStrip(st: Stats) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Gauge("APP CPU", "${st.cpu}%", st.cpu / 100f)
        Gauge("RAM", st.ramText, st.ram / 100f)
        Gauge("STORAGE", st.storageText, st.storage / 100f)
        Gauge("BATTERY", "${st.batt}%" + (if (st.charging) " CHG " else " ") + "%.0fC".format(st.temp), st.batt / 100f)
        Gauge("NET DOWN/UP", fmtRate(st.rx) + " " + fmtRate(st.tx), null)
    }
}

@Composable
fun ModePanel(state: AppState) {
    val accent = if (state.mode == Mode.CYBER) C.red else C.purple
    HudCard(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), accent = accent, pad = 10.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (state.mode == Mode.CYBER) "CYBER SECURITY" else "DEVELOPER",
                color = accent, fontWeight = FontWeight.Bold, fontSize = 12.sp, letterSpacing = 2.sp
            )
            Spacer(Modifier.weight(1f))
            Text(state.maintenance, color = C.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.mode == Mode.DEV) {
                HudButton("Projects", accent = accent, icon = Icons.Filled.Folder) { state.go(Screen.Projects) }
                HudButton("Editor", accent = accent, icon = Icons.Filled.Edit) { state.go(Screen.Editor) }
            } else {
                HudButton("Wi-Fi / USB", accent = accent, icon = Icons.Filled.Wifi) { state.go(Screen.Wifi) }
                HudButton("Graph", accent = accent, icon = Icons.Filled.Hub) { state.go(Screen.Graph) }
                HudButton("Update pkgs", accent = accent, icon = Icons.Filled.Download) { Maintenance.run(state, force = true) }
            }
            HudButton("AI", accent = accent, icon = Icons.Filled.SmartToy) { state.go(Screen.Ai) }
        }
    }
}

fun lineColor(l: String, base: Color): Color = when {
    l.startsWith("$ ") -> C.white
    l.startsWith("[TERMUX X]") || l.startsWith("[process") -> C.muted
    l.contains("error", true) || l.contains("denied", true) || l.contains("not found", true) || l.contains("failed", true) -> C.amber
    else -> base
}

@Composable
fun TerminalOutput(session: TerminalSession, s: AppSettings) {
    val list = rememberLazyListState()
    val fs = s.fontSize.value
    val base = textColorOf(s.textColor.value)
    val total = session.lines.size + 1
    val atBottom = remember {
        derivedStateOf {
            val last = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= list.layoutInfo.totalItemsCount - 3
        }
    }
    LaunchedEffect(total, session.tail) { if (atBottom.value) list.scrollToItem(total - 1) }
    SelectionContainer {
        LazyColumn(state = list, modifier = Modifier.fillMaxSize().padding(8.dp)) {
            items(total) { i ->
                val line = if (i < session.lines.size) session.lines[i] else session.tail
                Text(
                    line, color = lineColor(line, base), fontFamily = FontFamily.Monospace,
                    fontSize = fs.sp, lineHeight = (fs * 1.35f).sp
                )
            }
        }
    }
}

@Composable
fun Key(label: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 40.dp).clip(shape).background(C.panel2)
            .border(1.dp, C.redDim, shape).clickable(onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = C.white, fontFamily = FontFamily.Monospace, fontSize = 14.sp) }
}

@Composable
fun CommandBar(state: AppState, session: TerminalSession) {
    val s = state.settings
    val clip = LocalClipboardManager.current
    var tfv by remember { mutableStateOf(TextFieldValue("")) }
    var ctrl by remember { mutableStateOf(false) }
    var hIdx by remember { mutableIntStateOf(-1) }
    val base = textColorOf(s.textColor.value)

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
            c.startsWith("ai ") -> { state.aiPrompt = c.removePrefix("ai ").trim(); state.go(Screen.Ai) }
            else -> session.send(c)
        }
    }

    Column(Modifier.fillMaxWidth().background(C.panel).padding(horizontal = 6.dp, vertical = 4.dp)) {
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
                Key("\u2191") { hist(-1) }
                Key("\u2193") { hist(1) }
                Key("\u2190") { move(-1) }
                Key("\u2192") { move(1) }
                listOf("|", "/", "-", "~", ".", "*", ">", "<", "&", ";", "$", "\"", "'", "=", "_", "\\").forEach { k ->
                    Key(k) { insert(k) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("$ ", color = base, fontFamily = FontFamily.Monospace, fontSize = 15.sp)
            BasicTextField(
                value = tfv, onValueChange = { tfv = it },
                modifier = Modifier.weight(1f).padding(vertical = 10.dp),
                textStyle = TextStyle(color = C.white, fontFamily = FontFamily.Monospace, fontSize = 15.sp),
                cursorBrush = SolidColor(C.red), singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false, imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { submit() })
            )
            IconButton(onClick = { clip.getText()?.text?.let { insert(it) } }) { Icon(Icons.Filled.ContentPaste, "Paste", tint = C.muted) }
            IconButton(onClick = { clip.setText(AnnotatedString(session.text())) }) { Icon(Icons.Filled.ContentCopy, "Copy output", tint = C.muted) }
            IconButton(onClick = { submit() }) { Icon(Icons.Filled.Send, "Run", tint = C.red) }
        }
    }
}

@Composable
fun TabBar(state: AppState) {
    var menuFor by remember { mutableIntStateOf(-1) }
    var renameFor by remember { mutableIntStateOf(-1) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(state.sessions) { i, t ->
                val sel = i == state.current
                val shape = RoundedCornerShape(10.dp)
                Box {
                    Row(
                        Modifier.heightIn(min = 40.dp).clip(shape)
                            .background(if (sel) C.redDim.copy(alpha = .5f) else C.panel2)
                            .border(1.dp, if (sel) C.red else C.redDim.copy(alpha = .4f), shape)
                            .clickable { if (sel) menuFor = i else state.current = i }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (t.running) C.green else C.muted))
                        Spacer(Modifier.width(6.dp))
                        Text(t.name, color = C.white, fontSize = 13.sp, maxLines = 1)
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
fun TerminalScreen(state: AppState) {
    val s = state.settings
    val edex = s.edex.value
    val stats by rememberStats(edex && s.telemetry.value)
    val session = state.sessions.getOrNull(state.current)
    Column(Modifier.fillMaxSize()) {
        if (edex) {
            if (s.telemetry.value) TelemetryStrip(stats)
            ModePanel(state)
        }
        TabBar(state)
        val shape = RoundedCornerShape(if (edex) 14.dp else 0.dp)
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .padding(horizontal = if (edex) 8.dp else 0.dp, vertical = 4.dp)
                .clip(shape)
                .then(
                    if (edex) Modifier
                        .border(1.dp, Brush.verticalGradient(listOf(C.red.copy(alpha = .8f), C.redDim.copy(alpha = .2f))), shape)
                        .drawBehind {
                            var y = 0f
                            val step = 6.dp.toPx()
                            while (y < size.height) {
                                drawLine(Color(0x0DFF2A2A), Offset(0f, y), Offset(size.width, y), 1f)
                                y += step
                            }
                        }
                    else Modifier
                )
        ) {
            if (session != null) TerminalOutput(session, s)
        }
        if (session != null) CommandBar(state, session)
    }
}
