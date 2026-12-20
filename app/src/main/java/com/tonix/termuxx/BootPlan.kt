package com.tonix.termuxx

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.compose.ui.graphics.Color
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/** Real device facts used in the boot log. */
class SysInfo(
    val device: String, val android: String, val abi: String, val cores: Int,
    val ramTotalMb: Long, val ramFreeMb: Long, val battery: Int, val tempC: Float
) {
    companion object {
        fun read(ctx: Context): SysInfo {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            val bi = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val lvl = bi?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val sc = bi?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val temp = (bi?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f
            return SysInfo(
                Build.MANUFACTURER + " " + Build.MODEL,
                "android " + Build.VERSION.RELEASE + " (api " + Build.VERSION.SDK_INT + ")",
                Build.SUPPORTED_ABIS.firstOrNull() ?: "?",
                Runtime.getRuntime().availableProcessors(),
                mi.totalMem shr 20, mi.availMem shr 20, lvl * 100 / max(1, sc), temp
            )
        }
    }
}

/** kind: 0 normal, 1 ok (prefix highlighted), 2 header (highlighted), 3 hex data stream. */
class BootLine(val t: Float, val text: String, val kind: Int)

fun hashRnd(a: Int, b: Int): Float {
    var h = a * 374761393 + b * 668265263
    h = (h xor (h ushr 13)) * 1274126177
    h = h xor (h ushr 16)
    return (h and 0xFFFF) / 32768f - 1f
}

fun bootColorOf(s: AppSettings): Color = when (s.bootColor.value) {
    "white" -> Color(0xFFFFFFFF)
    "red" -> Color(0xFFFF2A2A)
    "cyan" -> Color(0xFF00E5FF)
    "green" -> Color(0xFF39FF14)
    "purple" -> Color(0xFFB66DFF)
    "amber" -> Color(0xFFFFB020)
    else -> textColorOf(s.textColor.value)
}

fun glitchColors(c: Color): Pair<Color, Color> {
    val lowSat = kotlin.math.abs(c.red - c.green) < 0.12f && kotlin.math.abs(c.green - c.blue) < 0.12f
    return if (lowSat) Color(0xFFFF2A2A) to Color(0xFF00E5FF)
    else c to Color(1f - c.red, 1f - c.green, 1f - c.blue)
}

/**
 * Timeline shared by the boot visuals and the boot soundtrack so both stay in sync.
 * Phase 0: log cycles rising bottom to top. Phase 1: glitchy brand. Phase 2: welcome.
 */
class BootPlan(val duration: Float, val loop: Boolean, info: SysInfo) {
    val brandLen = duration * 0.24f
    val welcomeLen = duration * 0.14f
    val cycles: Int
    val cycleLen: Float
    val logEnd: Float
    val brandEnd: Float
    val total: Float
    val lines = ArrayList<BootLine>()
    val bursts = ArrayList<FloatArray>() // start, length, intensity

    init {
        val logTarget = (duration - brandLen - welcomeLen).coerceAtLeast(1.5f)
        if (loop) {
            val cl = (logTarget / 3f).coerceIn(1.6f, 4.5f)
            cycleLen = cl
            cycles = max(2, (logTarget / cl).roundToInt())
        } else {
            cycles = if (duration >= 14f) 3 else 2
            cycleLen = logTarget / cycles
        }
        logEnd = cycles * cycleLen
        brandEnd = logEnd + brandLen
        total = brandEnd + welcomeLen
        buildLines(info)
        buildBursts()
    }

    private fun hex(r: Random, w: Int) = Integer.toHexString(r.nextInt()).padStart(8, '0').takeLast(w)
    private fun bytes(r: Random, n: Int) = (0 until n).joinToString(" ") { hex(r, 2).uppercase() }

    private fun buildLines(info: SysInfo) {
        val names = listOf("KERNEL LINK", "SUBSYSTEMS", "NETWORK AND TELEMETRY")
        for (c in 0 until cycles) {
            val r = Random(1000 + c * 17)
            val n = (cycleLen * 9f).toInt().coerceIn(28, 180)
            val texts = ArrayList<Pair<String, Int>>()
            texts.add("== CYCLE ${c + 1}/$cycles :: ${names[c % 3]} ==" to 2)
            val fixed: List<Pair<String, Int>> = when (c % 3) {
                0 -> listOf(
                    "TERMUX X v2.0.0  (c) @tonix toolkit" to 0,
                    "boot: device ${info.device}" to 0,
                    info.android.let { "boot: $it" } to 0,
                    "boot: abi ${info.abi}  cores ${info.cores}" to 0,
                    "boot: memory ${info.ramFreeMb}/${info.ramTotalMb} MB free" to 0,
                    "boot: battery ${info.battery}%  ${"%.1f".format(info.tempC)}C" to 0,
                    "mounting workspace" to 1, "loading terminal engine" to 1, "spawning pty bridge" to 1,
                    "linking storage shortcuts" to 1, "starting foreground service" to 1,
                    "arming package automation" to 1, "network interface monitor" to 1,
                    "usb adapter scanner" to 1, "telemetry sampler" to 1, "sealing security vault" to 1
                )
                1 -> listOf(
                    "mod developer.web ........ loaded" to 1, "mod developer.editor ...... loaded" to 1,
                    "mod cyber.recon .......... loaded" to 1, "mod cyber.graph .......... loaded" to 1,
                    "mod hud.globe ............ loaded" to 1, "mod hud.network ......... loaded" to 1,
                    "crypto self-test aes-256-gcm  pass" to 1, "pty /dev/ptmx ready" to 1,
                    "env PATH verified" to 1, "ai subsystem standby" to 1, "gemini client idle" to 1,
                    "sound engine online" to 1, "render pipeline armed" to 1
                )
                else -> listOf(
                    "net probing interfaces" to 1, "net dns resolver ready" to 1, "net tls ca store loaded" to 1,
                    "telemetry ram ${info.ramFreeMb}/${info.ramTotalMb} MB" to 0,
                    "telemetry battery ${info.battery}%" to 0,
                    "stream rx open" to 1, "stream tx open" to 1, "hud layout ready" to 1, "globe renderer online" to 1
                )
            }
            var fi = 0
            while (texts.size < n - 2) {
                if (fi < fixed.size) { texts.add(fixed[fi]); fi++; continue }
                when (r.nextInt(4)) {
                    0 -> texts.add("[${"%d.%06d".format(c, r.nextInt(999999))}] heap 0x${hex(r, 8)}-0x${hex(r, 8)}" to 0)
                    1 -> texts.add("checksum ${hex(r, 8)} verified" to 0)
                    2 -> texts.add("pid ${1000 + r.nextInt(8000)} thread ${r.nextInt(64)} sync ok" to 0)
                    else -> texts.add("seg ${hex(r, 4)} crc ${hex(r, 8)} verified" to 1)
                }
            }
            if (c == cycles - 1) {
                texts.add("boot: all systems nominal" to 2)
                texts.add("boot: handing control to user" to 2)
            } else {
                texts.add("== CYCLE ${c + 1}/$cycles COMPLETE ==" to 2)
                texts.add("next: ${names[(c + 1) % 3]}" to 0)
            }
            val step = cycleLen * 0.94f / texts.size
            for ((i, p) in texts.withIndex()) lines.add(BootLine(c * cycleLen + (i + 1) * step, p.first, p.second))
        }
    }

    private fun buildBursts() {
        val r = Random(99)
        bursts.add(floatArrayOf(logEnd, 0.28f, 1f))
        var t = logEnd + 0.45f
        while (t < brandEnd - 0.5f) {
            val len = 0.06f + r.nextFloat() * 0.16f
            bursts.add(floatArrayOf(t, len, 0.45f + r.nextFloat() * 0.55f))
            t += len + 0.25f + r.nextFloat() * 0.8f
        }
        bursts.add(floatArrayOf(brandEnd - 0.35f, 0.3f, 1f))
    }

    fun glitchAt(t: Float): Float {
        for (b in bursts) if (t >= b[0] && t <= b[0] + b[1]) return b[2]
        return 0f
    }

    fun countAt(t: Float): Int {
        var lo = 0
        var hi = lines.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].t <= t) lo = mid + 1 else hi = mid
        }
        return lo
    }
}
