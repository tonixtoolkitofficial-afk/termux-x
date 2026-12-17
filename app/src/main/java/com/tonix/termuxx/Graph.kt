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
data class Host(val ip: String, val mac: String?, val vendor: String?, val name: String?, val ports: List<Port>)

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
        var ev = p.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                when (p.name) {
                    "host" -> { inHost = true; ip = null; mac = null; vendor = null; name = null; ports = ArrayList() }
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
                    "host" -> { val cur = ip; if (cur != null) hosts.add(Host(cur, mac, vendor, name, ports.toList())); inHost = false }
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
        fun flush() {
            val cur = ip ?: return
            hosts.add(Host(cur, mac, vendor, name, ports.toList()))
            ip = null; name = null; mac = null; vendor = null; ports = ArrayList()
        }
        val rep = Regex("^Nmap scan report for (?:(\\S+) \\()?([0-9a-fA-F:.]+)\\)?$")
        val portRe = Regex("^(\\d+)/(tcp|udp)\\s+(\\S+)\\s+(\\S+)(?:\\s+(.*))?$")
        val macRe = Regex("^MAC Address: ([0-9A-Fa-f:]{17})(?: \\((.*)\\))?")
        for (raw in t.lines()) {
            val l = raw.trim()
            val m1 = rep.find(l)
            if (m1 != null) { flush(); name = m1.groupValues[1].ifEmpty { null }; ip = m1.groupValues[2]; continue }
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

const val SAMPLE_SCAN = """Nmap scan report for router.lan (192.168.1.1)
Host is up (0.0021s latency).
PORT    STATE SERVICE
53/tcp  open  domain
80/tcp  open  http
443/tcp open  https
MAC Address: AA:BB:CC:11:22:33 (TP-Link)

Nmap scan report for laptop.lan (192.168.1.23)
PORT   STATE SERVICE
22/tcp open  ssh
MAC Address: AA:BB:CC:44:55:66 (Intel)

Nmap scan report for nas.lan (192.168.1.40)
PORT    STATE SERVICE
80/tcp  open  http
445/tcp open  microsoft-ds
2049/tcp open nfs
MAC Address: AA:BB:CC:77:88:99 (Synology)

Nmap scan report for 192.168.1.55
PORT    STATE SERVICE
23/tcp  open  telnet
554/tcp open  rtsp
MAC Address: AA:BB:CC:10:20:30 (Hikvision)

Nmap scan report for 192.168.1.61
MAC Address: AA:BB:CC:AA:BB:CC (Samsung)

Nmap scan report for 192.168.1.77
MAC Address: AA:BB:CC:DD:EE:FF (Apple)
"""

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

    Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HudButton("Sample", filled = true) { load(SAMPLE_SCAN, "sample") }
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
                        val col = when {
                            n.kind == 0 -> C.purple
                            n.kind == 1 -> C.red
                            h != null && h.ports.any { it.num in risky } -> C.amber
                            h != null && h.ports.isNotEmpty() -> C.green
                            else -> C.muted
                        }
                        val rad = (if (n.kind == 2) 16f else 22f) * scale.coerceIn(0.7f, 2f)
                        drawCircle(col.copy(alpha = .18f), rad * 1.7f, at(n))
                        drawCircle(col, rad, at(n))
                        if (h != null && h == selected) drawCircle(Color.White, rad + 5f, at(n), style = androidx.compose.ui.graphics.drawscope.Stroke(3f))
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
                    Text("MAC ${sel.mac ?: "-"}  ${sel.vendor ?: ""}", color = C.muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(6.dp))
                    if (sel.ports.isEmpty()) Text("no open ports found", color = C.muted, fontSize = 12.sp)
                    sel.ports.forEach {
                        Text("${it.num}/${it.proto}  ${it.service}", color = if (it.num in risky) C.amber else C.green, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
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
        Text("pinch to zoom, drag to pan, tap a node. Green: open ports, amber: risky ports, red: gateway.", color = C.muted, fontSize = 10.sp)
    }
}
