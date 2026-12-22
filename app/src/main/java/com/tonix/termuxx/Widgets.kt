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
import androidx.compose.animation.core.*
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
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

data class Stats(
    val cpu: Int = 0, val ram: Int = 0, val ramText: String = "-", val storage: Int = 0, val storageText: String = "-",
    val batt: Int = 0, val temp: Float = 0f, val charging: Boolean = false, val volt: Int = 0, val thermal: String = "-",
    val rx: Long = 0, val tx: Long = 0,
    val rxHist: List<Float> = List(40) { 0f }, val txHist: List<Float> = List(40) { 0f },
    val cpuHist: List<Float> = List(40) { 0f }, val ramHist: List<Float> = List(40) { 0f },
    val ping: Int = -1, val totalRx: Long = 0, val totalTx: Long = 0, val online: Boolean = true, val ip: String = "-",
    val pubIp: String = "-", val iface: String = "-", val pktRx: Long = 0, val pktTx: Long = 0,
    val procs: Int = 0, val conns: Int = -1
)

/** Background sampler that feeds every dashboard with live system data (runs inside the foreground service process). */
object Telemetry {
    val stats = mutableStateOf(Stats())
    private var started = false

    private fun cpuTimes(): Pair<Long, Long>? = try {
        val l = java.io.File("/proc/stat").bufferedReader().use { it.readLine() }
        val v = l.trim().split(Regex("\\s+")).drop(1).map { it.toLong() }
        v.sum() to (v[3] + v.getOrElse(4) { 0L })
    } catch (e: Exception) { null }

    private fun countConns(): Int = try {
        var n = 0
        for (f in listOf("/proc/net/tcp", "/proc/net/tcp6")) {
            java.io.File(f).bufferedReader().useLines { seq -> seq.drop(1).forEach { if (it.trim().split(Regex("\\s+")).getOrNull(3) == "01") n++ } }
        }
        n
    } catch (e: Exception) { -1 }

    private fun fetchPublicIp(): String = try {
        val c = java.net.URL("https://api.ipify.org").openConnection() as java.net.HttpURLConnection
        c.connectTimeout = 4000; c.readTimeout = 4000
        c.inputStream.bufferedReader().readText().trim().take(45)
    } catch (e: Exception) { "-" }

    fun start(ctx: Context) {
        if (started) return
        started = true
        val app = ctx.applicationContext
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        Thread {
            var lastCpu = android.os.Process.getElapsedCpuTime()
            var lastWall = SystemClock.elapsedRealtime()
            var lastSys = cpuTimes()
            val baseRx = TrafficStats.getTotalRxBytes().coerceAtLeast(0)
            val baseTx = TrafficStats.getTotalTxBytes().coerceAtLeast(0)
            var lastRx = baseRx; var lastTx = baseTx
            var lastPR = TrafficStats.getTotalRxPackets().coerceAtLeast(0)
            var lastPT = TrafficStats.getTotalTxPackets().coerceAtLeast(0)
            var ping = -1; var ip = "-"; var iface = "-"; var online = true; var pub = "-"
            var tick = 0
            var prev = Stats()
            val am = app.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            while (true) {
                try { Thread.sleep(2000) } catch (_: InterruptedException) {}
                val cpu = android.os.Process.getElapsedCpuTime()
                val wall = SystemClock.elapsedRealtime()
                val dw = max(1L, wall - lastWall)
                var cpuPct = ((cpu - lastCpu) * 100 / dw).toInt().coerceIn(0, 100)
                val sys = cpuTimes()
                if (sys != null && lastSys != null) {
                    val dt = sys.first - lastSys.first
                    val di = sys.second - lastSys.second
                    if (dt > 0) cpuPct = ((dt - di) * 100 / dt).toInt().coerceIn(0, 100)
                }
                lastSys = sys
                val rx = TrafficStats.getTotalRxBytes().coerceAtLeast(0)
                val tx = TrafficStats.getTotalTxBytes().coerceAtLeast(0)
                val pr = TrafficStats.getTotalRxPackets().coerceAtLeast(0)
                val pt = TrafficStats.getTotalTxPackets().coerceAtLeast(0)
                val rxRate = (rx - lastRx) * 1000 / dw
                val txRate = (tx - lastTx) * 1000 / dw
                val prRate = (pr - lastPR) * 1000 / dw
                val ptRate = (pt - lastPT) * 1000 / dw
                lastCpu = cpu; lastWall = wall; lastRx = rx; lastTx = tx; lastPR = pr; lastPT = pt
                if (tick % 3 == 0) {
                    try { val i = readNet(app); ip = i.ip; iface = i.iface; online = i.connected } catch (_: Exception) {}
                    ping = try {
                        val t0 = System.nanoTime()
                        Socket().use { it.connect(InetSocketAddress("1.1.1.1", 53), 1200) }
                        ((System.nanoTime() - t0) / 1_000_000).toInt()
                    } catch (e: Exception) { -1 }
                }
                if (tick % 150 == 0 && (Holder.state?.settings?.wPublicIp?.value != false) && online) pub = fetchPublicIp()
                val conns = if (tick % 5 == 0) countConns() else prev.conns
                tick++
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                val ramPct = (100 - mi.availMem * 100 / max(1L, mi.totalMem)).toInt()
                val sf = StatFs(Environment.getDataDirectory().path)
                val bi = app.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val lvl = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
                val scale = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val status = bi?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val temp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
                val volt = bi?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0
                val thermal = if (android.os.Build.VERSION.SDK_INT >= 29) {
                    val pm = app.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
                    listOf("NONE", "LIGHT", "MODERATE", "SEVERE", "CRITICAL", "EMERGENCY", "SHUTDOWN").getOrElse(pm.currentThermalStatus) { "-" }
                } else "-"
                val procs = java.io.File("/proc").list()?.count { n -> n.isNotEmpty() && n.all { it.isDigit() } } ?: 0
                val s = Stats(
                    cpuPct, ramPct, "${(mi.totalMem - mi.availMem) shr 20}/${mi.totalMem shr 20} MB",
                    (100 - sf.availableBytes * 100 / max(1L, sf.totalBytes)).toInt(), "${sf.availableBytes shr 30} GB free",
                    lvl * 100 / max(1, scale), temp,
                    status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL,
                    volt, thermal, rxRate, txRate,
                    (prev.rxHist + rxRate.toFloat()).takeLast(40), (prev.txHist + txRate.toFloat()).takeLast(40),
                    (prev.cpuHist + cpuPct.toFloat()).takeLast(40), (prev.ramHist + ramPct.toFloat()).takeLast(40),
                    ping, rx - baseRx, tx - baseTx, online, ip, pub, iface, prRate, ptRate, procs, conns
                )
                prev = s
                main.post { stats.value = s }
            }
        }.also { it.isDaemon = true }.start()
    }
}

@Composable
fun rememberStats(active: Boolean): State<Stats> = remember(active) { Telemetry.stats }

fun fmtRate(b: Long): String = if (b > 1_000_000) "%.1fMB/s".format(b / 1_000_000f) else "${b / 1000}KB/s"
fun fmtBytes(b: Long): String = when {
    b > 1_000_000_000 -> "%.2fGB".format(b / 1e9)
    b > 1_000_000 -> "%.1fMB".format(b / 1e6)
    else -> "${b / 1000}KB"
}

@Composable
fun PanelHeader(left: String, right: String) {
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().rAlpha(2.9f, 0.6f)) {
            Text(left, color = C.muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
            Spacer(Modifier.weight(1f))
            Text(right, color = C.muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
        }
        Box(
            Modifier.fillMaxWidth().height(1.dp).drawBehind {
                val p = if (Reveal.done) 1f else Reveal.p(1.4f, 0.6f)
                drawRect(C.red.copy(alpha = .45f), size = Size(size.width * p, size.height))
            }
        )
    }
}

@Composable
fun Kv(k: String, v: String) {
    Column {
        Text(k, color = C.muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
        Text(v, color = C.white, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
    }
}

@Composable
fun Gauge(label: String, value: String, progress: Float?, hist: List<Float>? = null) {
    Column(Modifier.width(112.dp).clip(HudShape).rBorder(HudShape, SolidColor(C.red.copy(alpha = .6f)), 1.dp, 1.9f, 0.5f).padding(8.dp).rAlpha(2.9f, 0.6f)) {
        Text(label, color = C.muted, fontSize = 9.sp, letterSpacing = 1.5.sp)
        Text(value, color = C.white, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, fontFamily = FontFamily.Monospace)
        Spacer(Modifier.height(4.dp))
        if (hist != null) {
            Canvas(Modifier.fillMaxWidth().height(16.dp)) {
                val mx = max(1f, hist.maxOrNull() ?: 1f)
                val p = Path()
                hist.forEachIndexed { i, v ->
                    val x = size.width * i / max(1, hist.size - 1)
                    val y = size.height - (v / mx) * size.height
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, C.red, style = Stroke(1.5f))
            }
        } else if (progress != null) {
            LinearProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(3.dp), color = C.red, trackColor = C.panel2
            )
        } else Spacer(Modifier.height(3.dp))
    }
}

@Composable
fun TelemetryStrip(st: Stats) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Gauge("CPU LOAD", "${st.cpu}%", st.cpu / 100f, st.cpuHist)
        Gauge("MEMORY", st.ramText, st.ram / 100f, st.ramHist)
        Gauge("STORAGE", st.storageText, st.storage / 100f)
        Gauge("ENERGY", "${st.batt}%" + (if (st.charging) " CHG" else " BAT"), st.batt / 100f)
        Gauge("VOLT / TEMP", "%.2fV %.0fC".format(st.volt / 1000f, st.temp), null)
        Gauge("THERMAL", st.thermal, null)
        Gauge("PROCESSES", "${st.procs}", null)
    }
}

@Composable
fun ClockWidget() {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val h24 = Holder.state?.settings?.clock24?.value != false
    val time = remember(now / 1000, h24) { SimpleDateFormat(if (h24) "HH:mm:ss" else "hh:mm:ss a", Locale.getDefault()).format(Date(now)) }
    val date = remember(now / 60000) { SimpleDateFormat("EEE dd MMM yyyy zzz", Locale.getDefault()).format(Date(now)).uppercase() }
    val up = SystemClock.elapsedRealtime() / 1000
    Column {
        PanelHeader("PANEL", "SYSTEM")
        Spacer(Modifier.height(4.dp))
        Text(time, color = C.white.copy(alpha = .92f), fontSize = 34.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Light, letterSpacing = 2.sp, modifier = Modifier.rAlpha(2.9f, 0.6f))
        Text(date, color = C.muted, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.rAlpha(2.9f, 0.6f))
        Text("UPTIME %d:%02d:%02d".format(up / 3600, (up / 60) % 60, up % 60), color = C.muted, fontSize = 10.sp, letterSpacing = 2.sp, modifier = Modifier.rAlpha(2.9f, 0.6f))
    }
}

@Composable
fun Globe(modifier: Modifier = Modifier) {
    val col = C.red
    var ang by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        var last = withFrameNanos { it }
        var acc = 0f
        while (true) {
            val now = withFrameNanos { it }
            acc += ((now - last) / 1_000_000_000f).coerceAtMost(0.1f)
            last = now
            if (acc >= 0.033f) { // 30 fps keeps the rotation smooth without hogging the UI thread
                ang = (ang + acc * (2f * PI.toFloat() / 20f)) % (2f * PI.toFloat())
                acc = 0f
            }
        }
    }
    val land = remember {
        val list = ArrayList<FloatArray>()
        val n = 900
        val ga = PI * (3.0 - sqrt(5.0))
        for (i in 0 until n) {
            val y = 1.0 - 2.0 * (i + 0.5) / n
            val rr = sqrt(1.0 - y * y)
            val th = ga * i
            val lat = asin(y)
            val v = sin(th * 2.0 + lat * 3.0) + cos(th * 3.0 - lat * 1.5) + sin(th * 5.0 + 1.0)
            if (v > 0.35) list.add(floatArrayOf((cos(th) * rr).toFloat(), y.toFloat(), (sin(th) * rr).toFloat()))
        }
        list.toTypedArray()
    }
    val cities = remember {
        listOf(40.7 to -74.0, 51.5 to -0.1, 35.7 to 139.7, -33.9 to 151.2, 28.6 to 77.2, 9.9 to 76.3).map { (la, lo) ->
            val lat = la * PI / 180.0
            val lon = lo * PI / 180.0
            floatArrayOf((cos(lat) * sin(lon)).toFloat(), sin(lat).toFloat(), (cos(lat) * cos(lon)).toFloat())
        }
    }
    // Static geometry (rotation is applied per frame); no per-frame allocations.
    val pi = PI.toFloat()
    val gridA = remember {
        val l = ArrayList<FloatArray>()
        for (m in 0 until 12) {
            val lon = m * pi / 6f
            for (k in 0 until 24) {
                val p0 = -pi / 2f + k * pi / 24f
                val p1 = p0 + pi / 24f
                l.add(floatArrayOf(cos(p0) * sin(lon), sin(p0), cos(p0) * cos(lon), cos(p1) * sin(lon), sin(p1), cos(p1) * cos(lon)))
            }
        }
        for (deg in intArrayOf(-60, -30, 0, 30, 60)) {
            val p = deg * pi / 180f
            for (k in 0 until 48) {
                val t0 = k * 2f * pi / 48f
                val t1 = (k + 1) * 2f * pi / 48f
                l.add(floatArrayOf(cos(p) * sin(t0), sin(p), cos(p) * cos(t0), cos(p) * sin(t1), sin(p), cos(p) * cos(t1)))
            }
        }
        l.toTypedArray()
    }
    val front = remember { FloatArray(gridA.size * 4) }
    val back = remember { FloatArray(gridA.size * 4) }
    val fDots = remember { FloatArray(land.size * 2) }
    val bDots = remember { FloatArray(land.size * 2) }
    val line = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeWidth = 1f } }
    val dot = remember { android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND } }
    Canvas(modifier.rScale(2.4f, 0.7f)) {
        val a = ang
        val r = size.minDimension / 2f * 0.92f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val ca = cos(a)
        val sa = sin(a)
        val ct = cos(0.4f)
        val st = sin(0.4f)
        var nf = 0
        var nb = 0
        for (g in gridA) {
            // project both ends of the segment
            val x0 = g[0] * ca + g[2] * sa
            val z0 = -g[0] * sa + g[2] * ca
            val y0 = g[1] * ct - z0 * st
            val d0 = g[1] * st + z0 * ct
            val x1 = g[3] * ca + g[5] * sa
            val z1 = -g[3] * sa + g[5] * ca
            val y1 = g[4] * ct - z1 * st
            val d1 = g[4] * st + z1 * ct
            val arr = if (d0 + d1 > 0f) front else back
            val o = if (d0 + d1 > 0f) nf * 4 else nb * 4
            arr[o] = cx + x0 * r; arr[o + 1] = cy - y0 * r; arr[o + 2] = cx + x1 * r; arr[o + 3] = cy - y1 * r
            if (d0 + d1 > 0f) nf++ else nb++
        }
        var fd = 0
        var bd = 0
        for (d in land) {
            val x1 = d[0] * ca + d[2] * sa
            val z1 = -d[0] * sa + d[2] * ca
            val y2 = d[1] * ct - z1 * st
            val dep = d[1] * st + z1 * ct
            if (dep > 0f) { fDots[fd++] = cx + x1 * r; fDots[fd++] = cy - y2 * r }
            else { bDots[bd++] = cx + x1 * r; bDots[bd++] = cy - y2 * r }
        }
        drawIntoCanvas { c ->
            val nc = c.nativeCanvas
            line.color = col.copy(alpha = .85f).toArgb(); line.strokeWidth = 1.5f
            nc.drawCircle(cx, cy, r, line)
            line.strokeWidth = 1f
            line.color = col.copy(alpha = .10f).toArgb()
            nc.drawLines(back, 0, nb * 4, line)
            line.color = col.copy(alpha = .35f).toArgb()
            nc.drawLines(front, 0, nf * 4, line)
            dot.strokeWidth = 2.2f; dot.color = col.copy(alpha = .14f).toArgb()
            nc.drawPoints(bDots, 0, bd, dot)
            dot.strokeWidth = 3.4f; dot.color = col.copy(alpha = .95f).toArgb()
            nc.drawPoints(fDots, 0, fd, dot)
            val pulse = ((a / (2f * pi)) * 6f) % 1f
            for (ci in cities) {
                val x1 = ci[0] * ca + ci[2] * sa
                val z1 = -ci[0] * sa + ci[2] * ca
                val y2 = ci[1] * ct - z1 * st
                val dep = ci[1] * st + z1 * ct
                if (dep > 0.05f) {
                    val px = cx + x1 * r
                    val py = cy - y2 * r
                    dot.strokeWidth = 5.2f; dot.color = C.white.toArgb()
                    nc.drawPoint(px, py, dot)
                    line.color = col.copy(alpha = 1f - pulse).toArgb(); line.strokeWidth = 1.2f
                    nc.drawCircle(px, py, 3f + pulse * 9f, line)
                }
            }
        }
    }
}

@Composable
fun NetPanel(st: Stats) {
    Column(Modifier.fillMaxWidth().clip(HudShape).rBorder(HudShape, SolidColor(C.red.copy(alpha = .6f)), 1.dp, 2.0f, 0.5f).padding(10.dp).rAlpha(2.9f, 0.6f)) {
        PanelHeader("PANEL", "NETWORK")
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Kv("STATE", if (st.online) "ONLINE" else "OFFLINE")
            Kv("IFACE", st.iface)
            Kv("PING", if (st.ping >= 0) "${st.ping}ms" else "--")
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Kv("LOCAL IP", st.ip)
            Kv("PUBLIC IP", st.pubIp)
            Kv("SOCKETS", if (st.conns >= 0) "${st.conns}" else "n/a")
        }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(60.dp)) {
            val mx = max(1f, max(st.rxHist.maxOrNull() ?: 0f, st.txHist.maxOrNull() ?: 0f))
            for (g in 1..3) {
                val y = size.height * g / 4f
                drawLine(C.red.copy(alpha = .12f), Offset(0f, y), Offset(size.width, y), 1f)
            }
            fun line(h: List<Float>, c: Color, w: Float) {
                val p = Path()
                h.forEachIndexed { i, v ->
                    val x = size.width * i / max(1, h.size - 1)
                    val y = size.height - (v / mx) * size.height * 0.9f - 2f
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                drawPath(p, c, style = Stroke(w))
            }
            line(st.rxHist, C.red, 2.5f)
            line(st.txHist, C.white.copy(alpha = .5f), 1.5f)
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Kv("DOWN", fmtRate(st.rx))
            Kv("UP", fmtRate(st.tx))
            Kv("USED", fmtBytes(st.totalRx + st.totalTx))
        }
        Spacer(Modifier.height(6.dp))
        Text("PACKETS  rx ${st.pktRx}/s   tx ${st.pktTx}/s", color = C.muted, fontSize = 9.sp, letterSpacing = 1.sp)
        LinearProgressIndicator(
            progress = { ((st.pktRx + st.pktTx) / 2000f).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(3.dp), color = C.red, trackColor = C.panel2
        )
    }
}

@Composable
fun ModePanel(state: AppState) {
    val accent = C.red
    HudCard(Modifier.fillMaxWidth(), accent = accent, pad = 10.dp) {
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
