package com.tonix.termuxx

import android.content.Context
import android.util.Xml
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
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

data class Port(val num: Int, val proto: String, val state: String, val service: String)
data class Host(val ip: String, val mac: String?, val vendor: String?, val name: String?, val ports: List<Port>, val latencyMs: Float? = null)

object NmapParser {
    fun parse(text: String): List<Host> =
        try { if (text.trimStart().startsWith("<")) parseXml(text) else parseText(text) } catch (e: Exception) { emptyList() }

    private fun parseXml(text: String): List<Host> {
        val p = Xml.newPullParser()
        p.setInput(StringReader(text))
        val hosts = ArrayList<Host>()
        var inHost = false
        var ip: String? = null; var mac: String? = null; var vendor: String? = null; var name: String? = null
        var ports = ArrayList<Port>()
        var pn = 0; var proto = "tcp"; var pstate = ""; var psvc = ""
        var lat: Float? = null
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "host" -> { inHost = true; ip = null; mac = null; vendor = null; name = null; ports = ArrayList(); lat = null }
                    "times" -> if (inHost) lat = p.getAttributeValue(null, "srtt")?.toFloatOrNull()?.div(1000f)
                    "address" -> if (inHost) {
                        val t = p.getAttributeValue(null, "addrtype"); val a = p.getAttributeValue(null, "addr")
                        if (t == "mac") { mac = a; vendor = p.getAttributeValue(null, "vendor") }
                        else if (ip == null && a != null) ip = a
                    }
                    "hostname" -> if (inHost && name == null) name = p.getAttributeValue(null, "name")
                    "port" -> { pn = p.getAttributeValue(null, "portid")?.toIntOrNull() ?: 0; proto = p.getAttributeValue(null, "protocol") ?: "tcp"; pstate = ""; psvc = "" }
                    "state" -> pstate = p.getAttributeValue(null, "state") ?: ""
                    "service" -> psvc = listOfNotNull(
                        p.getAttributeValue(null, "name"), p.getAttributeValue(null, "product"), p.getAttributeValue(null, "version")
                    ).joinToString(" ")
                }
            } else if (ev == XmlPullParser.END_TAG) {
                when (p.name) {
                    "port" -> if (pstate == "open") ports.add(Port(pn, proto, pstate, psvc))
                    "host" -> { val cur = ip; if (cur != null) hosts.add(Host(cur, mac, vendor, name, ports.toList(), lat)); inHost = false }
                }
            }
            ev = p.next()
        }
        return hosts
    }

    private fun parseText(t: String): List<Host> {
        val hosts = ArrayList<Host>()
        var ip: String? = null; var name: String? = null; var mac: String? = null; var vendor: String? = null
        var ports = ArrayList<Port>()
        var lat: Float? = null
        fun flush() {
            val cur = ip ?: return
            hosts.add(Host(cur, mac, vendor, name, ports.toList(), lat))
            ip = null; name = null; mac = null; vendor = null; ports = ArrayList(); lat = null
        }
        val rep = Regex("^Nmap scan report for (?:(\\S+) \\()?([0-9a-fA-F:.]+)\\)?$")
        val portRe = Regex("^(\\d+)/(tcp|udp)\\s+(\\S+)\\s+(\\S+)(?:\\s+(.*))?$")
        val macRe = Regex("^MAC Address: ([0-9A-Fa-f:]{17})(?: \\((.*)\\))?")
        for (raw in t.lines()) {
            val l = raw.trim()
            val m1 = rep.find(l)
            if (m1 != null) { flush(); name = m1.groupValues[1].ifEmpty { null }; ip = m1.groupValues[2]; continue }
            val ml = Regex("^Host is up \\(([0-9.]+)s latency\\)").find(l)
            if (ml != null && ip != null) { lat = ml.groupValues[1].toFloatOrNull()?.times(1000f); continue }
            val m2 = portRe.find(l)
            if (m2 != null && ip != null) {
                if (m2.groupValues[3].startsWith("open")) {
                    ports.add(Port(m2.groupValues[1].toInt(), m2.groupValues[2], "open", (m2.groupValues[4] + " " + m2.groupValues[5]).trim()))
                }
                continue
            }
            val m3 = macRe.find(l)
            if (m3 != null && ip != null) { mac = m3.groupValues[1]; vendor = m3.groupValues[2].ifEmpty { null } }
        }
        flush()
        return hosts
    }
}

private class GNode(val host: Host?, val label: String, val pos: Offset, val kind: Int)

private val risky = setOf(21, 23, 445, 3389, 5900, 139, 135, 1433, 3306)

private fun layoutGraph(hosts: List<Host>, gw: String): List<GNode> {
    val nodes = ArrayList<GNode>()
    nodes.add(GNode(null, "THIS DEVICE", Offset.Zero, 0))
    val gwHost = hosts.firstOrNull { it.ip == gw } ?: hosts.firstOrNull { it.ip.endsWith(".1") }
    if (gwHost != null) nodes.add(GNode(gwHost, gwHost.ip, Offset(0f, -170f), 1))
    val rest = hosts.filter { it != gwHost }
    var idx = 0
    var ring = 1
    while (idx < rest.size) {
        val n = min(8 * ring, rest.size - idx)
        val r = 170f + ring * 150f
        for (k in 0 until n) {
            val ang = 2 * PI * k / n + ring * 0.4 - PI / 2
            nodes.add(GNode(rest[idx + k], rest[idx + k].ip, Offset((cos(ang) * r).toFloat(), (sin(ang) * r).toFloat()), 2))
        }
        idx += n; ring++
    }
    return nodes
}

@Composable
fun GraphScreen(state: AppState) {
    val ctx = LocalContext.current
    val tm = rememberTextMeasurer()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var selected by remember { mutableStateOf<Host?>(null) }
    var confirmScan by remember { mutableStateOf(false) }
    var scanning by remember { mutableIntStateOf(-1) }
    val gw = remember { readNet(ctx).gw }
    val nodes = remember(state.hosts) { layoutGraph(state.hosts, gw) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val t = try { ctx.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: "" } catch (e: Exception) { "" }
            val h = NmapParser.parse(t)
            if (h.isEmpty()) toast(ctx, "No hosts found in that file") else { state.hosts = h; selected = null }
        }
    }
    val clip = LocalClipboardManager.current

    fun load(t: String, src: String) {
        val h = NmapParser.parse(t)
        if (h.isEmpty()) toast(ctx, "No hosts found in $src") else { state.hosts = h; selected = null; scale = 1f; offset = Offset.Zero }
    }

    if (confirmScan) {
        val base = subnetOf(readNet(ctx).ip).substringBeforeLast('.')
        ConfirmDialog("Scan $base.0/24?", "Only scan networks you own or have permission to test. This sends TCP connection attempts to every address.", onYes = {
            confirmScan = false
            scanning = 0
            val main = android.os.Handler(android.os.Looper.getMainLooper())
            Thread {
                val hs = NetScan.scan(base) { n -> if (n % 8 == 0) main.post { scanning = n } }
                main.post {
                    scanning = -1
                    if (hs.isEmpty()) toast(ctx, "No hosts answered. Check that you are on Wi-Fi.") else { state.hosts = hs; selected = null; scale = 1f; offset = Offset.Zero }
                }
            }.start()
        }, onNo = { confirmScan = false })
    }
    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (scanning >= 0) {
            LinearProgressIndicator(progress = { scanning / 254f }, modifier = Modifier.fillMaxWidth().height(3.dp), color = C.red, trackColor = C.panel2)
            Text("Scanning... $scanning / 254", color = C.muted, fontSize = 11.sp)
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Scan network", filled = true) { confirmScan = true }
            HudButton("From terminal") { load(state.sessions.getOrNull(state.current)?.text() ?: "", "terminal output") }
            HudButton("Clipboard") { load(clip.getText()?.text ?: "", "clipboard") }
            HudButton("File") { picker.launch(arrayOf("*/*")) }
            HudButton("Scan LAN") { state.runInTerminal("nmap -sV --top-ports 20 ${subnetOf(readNet(ctx).ip)}") }
        }
        val shape = RoundedCornerShape(14.dp)
        Box(Modifier.weight(1f).fillMaxWidth().clip(shape).border(1.dp, C.redDim, shape).background(C.panel)) {
            if (state.hosts.isEmpty()) {
                Text(
                    "Run nmap in a terminal tab, then tap From terminal. Or load nmap -oX XML / plain output. Tap Sample to preview.",
                    color = C.muted, modifier = Modifier.align(Alignment.Center).padding(24.dp), textAlign = TextAlign.Center
                )
            } else {
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) { detectTransformGestures { _, pan, zoom, _ -> scale = (scale * zoom).coerceIn(0.3f, 4f); offset += pan } }
                        .pointerInput(nodes) {
                            detectTapGestures { tap ->
                                val c = Offset(size.width / 2f + offset.x, size.height / 2f + offset.y)
                                val best = nodes.filter { it.host != null }.minByOrNull { (c + it.pos * scale - tap).getDistance() }
                                selected = if (best != null && (c + best.pos * scale - tap).getDistance() < 70f) best.host else null
                            }
                        }
                ) {
                    val c = Offset(size.width / 2f + offset.x, size.height / 2f + offset.y)
                    fun at(n: GNode) = c + n.pos * scale
                    val center = nodes[0]
                    val gwNode = nodes.firstOrNull { it.kind == 1 }
                    nodes.filter { it.kind != 0 }.forEach { n ->
                        val to = if (n.kind == 2 && gwNode != null) gwNode else center
                        drawLine(C.redDim, at(n), at(to), strokeWidth = 2f)
                    }
                    nodes.forEach { n ->
                        val h = n.host
                        val isRisky = h != null && h.ports.any { it.num in risky }
                        val col = when {
                            n.kind == 0 || n.kind == 1 -> C.red
                            h != null && h.ports.isNotEmpty() -> C.red
                            else -> C.muted
                        }
                        val rad = (if (n.kind == 2) 16f else 22f) * scale.coerceIn(0.7f, 2f)
                        drawCircle(col.copy(alpha = .18f), rad * 1.7f, at(n))
                        drawCircle(col, rad, at(n))
                        if (isRisky) drawCircle(C.white, rad + 9f, at(n), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
                        if (h != null && h == selected) drawCircle(C.white, rad + 5f, at(n), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
                        val m = tm.measure(n.label, TextStyle(color = C.white, fontSize = 10.sp))
                        drawText(m, topLeft = Offset(at(n).x - m.size.width / 2f, at(n).y + rad + 6f))
                    }
                }
            }
        }
        val sel = selected
        if (sel != null) {
            HudCard(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(sel.ip + (sel.name?.let { "  ($it)" } ?: ""), color = C.white, fontWeight = FontWeight.Bold)
                    Text("MAC ${sel.mac ?: "-"}  ${sel.vendor ?: ""}  latency ${sel.latencyMs?.let { "%.1f ms".format(it) } ?: "-"}", color = C.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(6.dp))
                    if (sel.ports.isEmpty()) Text("no open ports found", color = C.muted, fontSize = 12.sp)
                    sel.ports.forEach {
                        Text((if (it.num in risky) "! " else "  ") + "${it.num}/${it.proto}  ${it.service}", color = if (it.num in risky) C.amber else C.green, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton("Deep scan") { state.runInTerminal("nmap -sV -O ${sel.ip}") }
                        HudButton("Ping") { state.runInTerminal("ping -c 4 ${sel.ip}") }
                        HudButton("Ask AI") {
                            state.aiPrompt = "Explain what these open ports on ${sel.ip} mean and how to secure them: " +
                                sel.ports.joinToString { "${it.num}/${it.proto} ${it.service}" }
                            state.go(Screen.Ai)
                        }
                    }
                }
            }
        }
        Text("pinch to zoom, drag to pan, tap a node. Filled: open ports. Ring: risky ports. Bright: gateway.", color = C.muted, fontSize = 10.sp)
    }
}
