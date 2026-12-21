package com.tonix.termuxx

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Procedurally synthesised sound: modal / physical models for keys and clicks, plus a
 * cinematic boot soundtrack rendered in real time. No audio assets are bundled.
 */
object Sfx {
    const val SR = 22050
    private var settings: AppSettings? = null
    private var pool: SoundPool? = null
    private val ids = HashMap<String, MutableList<Int>>()
    private val ready = HashSet<Int>()
    private var lastNs = 0L
    private val rnd = Random(System.nanoTime())
    @Volatile private var stopFlag = false
    // ---- original eDEX-UI sound pack (res/raw/edex_*.wav) ----
    private var edex: SoundPool? = null
    private val eIds = HashMap<String, Int>()
    private val eReady = HashSet<Int>()
    private val eStreams = ArrayList<Int>()
    private val hand = Handler(Looper.getMainLooper())
    private var lastLineMs = 0L
    private var lastOutMs = 0L
    private var lastKeyMs = 0L
    private val kinds = listOf("key", "space", "enter", "back", "click", "toggle_on", "toggle_off", "error")

    // ---------------------------------------------------------------- public API
    fun init(ctx: Context, s: AppSettings) { settings = s; rebuild(ctx); initEdex(ctx) }

    fun initEdex(ctx: Context) {
        Thread {
            try {
                val sp = SoundPool.Builder().setMaxStreams(14).setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                ).build()
                sp.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(eReady) { eReady.add(id) } }
                val m = mapOf(
                    "alarm" to R.raw.edex_alarm, "denied" to R.raw.edex_denied, "error" to R.raw.edex_error,
                    "expand" to R.raw.edex_expand, "folder" to R.raw.edex_folder, "granted" to R.raw.edex_granted,
                    "info" to R.raw.edex_info, "keyboard" to R.raw.edex_keyboard, "panels" to R.raw.edex_panels,
                    "stdin" to R.raw.edex_stdin, "stdout" to R.raw.edex_stdout, "theme" to R.raw.edex_theme
                )
                val ids = HashMap<String, Int>()
                for ((k, r) in m) ids[k] = sp.load(ctx, r, 1)
                synchronized(eIds) { eIds.putAll(ids) }
                edex = sp
            } catch (_: Throwable) {}
        }.start()
    }

    private fun isEdex() = settings?.sfxStyle?.value == "edex"
    private fun bootOn() = settings?.sfxBoot?.value == true && isEdex()

    private fun e(name: String, gain: Float = 1f, rate: Float = 1f, track: Boolean = false) {
        val s = settings ?: return
        val id = synchronized(eIds) { eIds[name] } ?: return
        if (!synchronized(eReady) { eReady.contains(id) }) return
        val v = (s.sfxVol.value / 100f * gain).coerceIn(0f, 1f)
        val sid = edex?.play(id, v, v, 1, 0, rate) ?: 0
        if (track && sid != 0) synchronized(eStreams) { eStreams.add(sid) }
    }

    private fun later(ms: Long, r: () -> Unit) { hand.postDelayed({ try { r() } catch (_: Throwable) {} }, ms) }

    /** Boot log line tick (eDEX "stdout"), rate limited. */
    fun edexLine() {
        if (!bootOn()) return
        val now = System.currentTimeMillis()
        if (now - lastLineMs < 70) return
        lastLineMs = now
        e("stdout", 0.7f, 0.96f + rnd.nextFloat() * 0.1f)
    }

    /** Log finished: "granted", then the long "theme" shimmer under the glitchy logo. */
    fun edexBrand(len: Float) {
        if (!bootOn()) return
        e("granted", 0.9f)
        var t = 600L
        val end = (len * 1000).toLong()
        while (t < end - 300 || t == 600L) {
            later(t) { if (bootOn()) e("theme", 0.9f, 1f, true) }
            t += 3000L
        }
    }

    /** Welcome stage: frame "expand", then the "keyboard" build-up. */
    fun edexWelcome(len: Float) {
        if (!bootOn()) return
        e("expand", 0.9f, 1f, true)
        later(max(350L, (len * 450).toLong())) { if (bootOn()) e("keyboard", 0.9f, 1f, true) }
    }

    /** UI reveal after boot: panels, a cascade of folder ticks, panels again. */
    fun edexReveal() {
        if (!bootOn()) return
        e("panels", 0.9f)
        var t = 350L
        for (i in 0 until 7) {
            later(t) { if (bootOn()) e("folder", 0.8f, 0.95f + rnd.nextFloat() * 0.1f) }
            t += 200L + rnd.nextInt(320)
        }
        later(t + 400) { if (bootOn()) e("panels", 0.8f) }
    }

    /** Sounds for the staggered Home Terminal load (keyboard, panels, folder ticks, text). */
    fun edexRevealStages() {
        val s = settings ?: return
        if (!s.sfxBoot.value) return
        if (!isEdex()) {
            for (t in longArrayOf(600, 1400, 1800, 2200, 2600, 2950)) later(t) { playKind("click") }
            return
        }
        later(550) { e("keyboard", 0.9f, 1f, true) }
        later(1350) { e("panels", 0.9f) }
        for (t in longArrayOf(1550, 1750, 2000, 2200, 2450, 2700)) later(t) { e("folder", 0.8f, 0.95f + rnd.nextFloat() * 0.1f) }
        later(1900) { e("panels", 0.8f) }
        later(2300) { e("panels", 0.8f) }
        later(2900) { e("granted", 0.85f) }
        later(3050) { e("stdout", 0.6f) }
        later(3200) { e("stdout", 0.6f) }
    }

    fun edexTestBoot() {
        for (i in 0 until 6) later(i * 110L) { e("stdout", 0.7f) }
        later(800) { e("granted", 0.9f) }
        later(1400) { e("theme", 0.9f, 1f, true) }
        later(4600) { e("expand", 0.9f, 1f, true) }
        later(5600) { e("keyboard", 0.9f, 1f, true) }
        later(6900) { e("panels", 0.9f) }
        for (i in 0 until 5) later(7300L + i * 260L) { e("folder", 0.8f) }
    }

    fun stopEdex() {
        hand.removeCallbacksAndMessages(null)
        val ids = synchronized(eStreams) { val c = ArrayList(eStreams); eStreams.clear(); c }
        for (id in ids) try { edex?.stop(id) } catch (_: Throwable) {}
    }

    /** Terminal output tick (eDEX "stdout"). */
    fun output() {
        if (!master() || !isEdex()) return
        val now = System.currentTimeMillis()
        if (now - lastOutMs < 110 || now - lastKeyMs < 90) return
        lastOutMs = now
        e("stdout", 0.55f, 0.97f + rnd.nextFloat() * 0.06f)
    }

    fun nav() { if (!master()) return; lastNs = System.nanoTime(); if (isEdex()) e("panels", 0.9f) else playKind("click") }
    fun info() { if (!master()) return; lastNs = System.nanoTime(); if (isEdex()) e("info", 0.8f) else playKind("click") }
    fun themeChange() { if (!master()) return; lastNs = System.nanoTime(); if (isEdex()) e("theme", 0.85f, 1f, true) else playKind("toggle_on") }
    fun alarm() { if (!master()) return; if (isEdex()) e("alarm", 0.9f) else playKind("error") }


    fun rebuild(ctx: Context) {
        val s = settings ?: return
        val style = s.sfxStyle.value
        if (style == "edex") return
        Thread {
            try {
                val sp = SoundPool.Builder().setMaxStreams(12).setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                ).build()
                sp.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(ready) { ready.add(id) } }
                val map = HashMap<String, MutableList<Int>>()
                val dir = File(ctx.cacheDir, "sfx").also { it.mkdirs() }
                val r = Random(12345)
                for (k in kinds) for (v in 0 until 3) {
                    val f = File(dir, "$style-$k-$v.wav")
                    writeWav(f, voice(k, style, r))
                    map.getOrPut(k) { ArrayList() }.add(sp.load(f.absolutePath, 1))
                }
                synchronized(ids) { ids.clear(); ids.putAll(map) }
                val old = pool
                pool = sp
                old?.release()
            } catch (_: Throwable) {}
        }.start()
    }

    private fun playKind(kind: String, gain: Float = 1f) {
        val s = settings ?: return
        val list = synchronized(ids) { ids[kind] } ?: return
        if (list.isEmpty()) return
        val id = list[rnd.nextInt(list.size)]
        if (!synchronized(ready) { ready.contains(id) }) return
        val v = (s.sfxVol.value / 100f * gain).coerceIn(0f, 1f)
        val rate = 0.92f + rnd.nextFloat() * 0.16f
        pool?.play(id, v, v, 1, 0, rate)
    }

    private fun master(): Boolean = settings?.sfx?.value == true

    /** Keystroke sound (kinds: key, space, enter, back). */
    fun key(kind: String = "key") {
        if (!master()) return
        lastNs = System.nanoTime()
        lastKeyMs = System.currentTimeMillis()
        if (isEdex()) {
            e("stdin", 0.95f, if (kind == "space") 0.94f else if (kind == "enter") 0.88f else 0.97f + rnd.nextFloat() * 0.06f)
            return
        }
        playKind(kind)
    }

    /** Generic button press (debounced so key / toggle sounds are not doubled). */
    fun click() {
        if (!master()) return
        val now = System.nanoTime()
        if (now - lastNs < 60_000_000L) return
        lastNs = now
        if (isEdex()) e("folder", 0.9f, 0.97f + rnd.nextFloat() * 0.06f) else playKind("click")
    }

    fun toggle(on: Boolean) {
        if (!master()) return
        lastNs = System.nanoTime()
        if (isEdex()) { if (on) e("info", 0.8f) else e("folder", 0.9f, 0.9f) } else playKind(if (on) "toggle_on" else "toggle_off")
    }

    fun error() { if (master()) { if (isEdex()) e("error", 0.9f) else playKind("error") } }

    /** Settings test buttons: ignores the master switch, respects volume. */
    fun preview(kind: String) {
        lastNs = System.nanoTime()
        if (isEdex()) {
            when (kind) {
                "key", "space", "back" -> e("stdin", 0.95f)
                "enter" -> e("stdin", 0.95f, 0.88f)
                "click" -> e("folder", 0.9f)
                "toggle_on" -> e("info", 0.8f)
                "toggle_off" -> e("folder", 0.9f, 0.9f)
                else -> e("error", 0.9f)
            }
        } else playKind(kind)
    }

    // ---------------------------------------------------------------- synthesis primitives
    private fun nz(i: Long): Float {
        var h = i * -7046029254386353131L
        h = h xor (h ushr 32)
        h *= -4658895280553007687L
        h = h xor (h ushr 29)
        return ((h ushr 40) and 0xFFFF).toInt() / 32768f - 1f
    }

    private fun addModal(out: FloatArray, start: Int, f: Float, decay: Float, amp: Float) {
        val w = 2.0 * PI * f / SR
        var i = 0
        while (start + i < out.size) {
            val e = exp(-decay * i / SR)
            if (e < 0.003f) break
            out[start + i] += (sin(w * i) * e * amp).toFloat()
            i++
        }
    }

    private fun addNoise(out: FloatArray, start: Int, lenS: Float, amp: Float, hp: Boolean, r: Random) {
        val n = (lenS * SR).toInt().coerceAtLeast(2)
        var prev = 0f
        var lp = 0f
        for (i in 0 until n) {
            if (start + i >= out.size) break
            val x = r.nextFloat() * 2f - 1f
            val env = exp(-5f * i / n)
            val y = if (hp) (x - prev) * 0.5f else { lp += 0.25f * (x - lp); lp }
            prev = x
            out[start + i] += y * env * amp
        }
    }

    private fun addSquare(out: FloatArray, start: Int, f: Float, lenS: Float, amp: Float) {
        val n = (lenS * SR).toInt()
        for (i in 0 until n) {
            if (start + i >= out.size) break
            val v = if (sin(2.0 * PI * f * i / SR) >= 0) 1f else -1f
            out[start + i] += v * amp * (1f - i.toFloat() / n)
        }
    }

    private fun addChirp(out: FloatArray, start: Int, f0: Float, f1: Float, lenS: Float, amp: Float) {
        val n = (lenS * SR).toInt()
        var ph = 0.0
        for (i in 0 until n) {
            if (start + i >= out.size) break
            val p = i.toFloat() / n
            ph += 2.0 * PI * (f0 + (f1 - f0) * p) / SR
            out[start + i] += (sin(ph) * (1f - p) * amp).toFloat()
        }
    }

    private fun toShorts(f: FloatArray, level: Float): ShortArray {
        var peak = 0.0001f
        for (v in f) if (abs(v) > peak) peak = abs(v)
        val g = level / peak
        return ShortArray(f.size) { (f[it] * g * 32000f).toInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val bb = ByteBuffer.allocate(44 + pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()); bb.putInt(36 + pcm.size * 2); bb.put("WAVE".toByteArray())
        bb.put("fmt ".toByteArray()); bb.putInt(16); bb.putShort(1); bb.putShort(1)
        bb.putInt(SR); bb.putInt(SR * 2); bb.putShort(2); bb.putShort(16)
        bb.put("data".toByteArray()); bb.putInt(pcm.size * 2)
        for (v in pcm) bb.putShort(v)
        FileOutputStream(file).use { it.write(bb.array()) }
    }

    // ---------------------------------------------------------------- key / click voices
    private fun mechKey(out: FloatArray, kind: String, cinematic: Boolean, soft: Boolean, r: Random) {
        val a = if (soft) 0.5f else 1f
        val j = { 1f + (r.nextFloat() - 0.5f) * 0.12f }
        // switch actuation: leaf spring click
        addNoise(out, 0, 0.004f, 0.7f * a, true, r)
        addModal(out, 0, 2600f * j(), 900f, 0.30f * a)
        addModal(out, 0, 4100f * j(), 1300f, 0.18f * a)
        // bottom-out: plate + case resonance
        val d = ((0.007f + r.nextFloat() * 0.006f) * SR).toInt()
        val low = when (kind) {
            "space" -> 105f
            "enter" -> 130f
            "back" -> 140f
            else -> 175f + r.nextFloat() * 40f
        }
        addNoise(out, d, 0.012f, 0.35f * a, false, r)
        addModal(out, d, low * j(), 50f, 0.65f * a)
        addModal(out, d, low * 1.9f * j(), 75f, 0.35f * a)
        addModal(out, d, low * 4.4f * j(), 130f, 0.18f * a)
        if (kind == "space") {
            addNoise(out, d + (0.010f * SR).toInt(), 0.003f, 0.25f * a, true, r)
            addNoise(out, d + (0.017f * SR).toInt(), 0.003f, 0.20f * a, true, r)
        }
        // key release
        val rel = (0.06f * SR).toInt()
        addNoise(out, rel, 0.003f, 0.22f * a, true, r)
        addModal(out, rel, 3200f * j(), 1100f, 0.10f * a)
        if (cinematic) {
            addModal(out, 0, 6800f, 1600f, 0.05f)
            if (kind == "enter") addChirp(out, d, 800f, 1700f, 0.07f, 0.16f)
        }
    }

    private fun uiClick(out: FloatArray, start: Int, scale: Float, cinematic: Boolean, r: Random) {
        val j = { 1f + (r.nextFloat() - 0.5f) * 0.1f }
        addNoise(out, start, 0.003f, 0.6f, true, r)
        addModal(out, start, 1800f * scale * j(), 700f, 0.40f)
        addModal(out, start, 3300f * scale * j(), 900f, 0.25f)
        addModal(out, start, 90f, 110f, 0.28f)
        if (cinematic) addModal(out, start, 6400f * scale, 1500f, 0.07f)
    }

    private fun voice(kind: String, style: String, r: Random): ShortArray {
        val dur = when (kind) {
            "space" -> 0.16f
            "enter" -> 0.22f
            "toggle_on", "toggle_off" -> 0.2f
            "error" -> 0.3f
            else -> 0.14f
        }
        val out = FloatArray((dur * SR).toInt())
        val retro = style == "retro"
        val sci = style == "scifi"
        val soft = style == "minimal"
        val cin = style == "cinematic"
        when (kind) {
            "key", "space", "enter", "back" -> when {
                retro -> addSquare(out, 0, if (kind == "space") 700f else if (kind == "enter") 1100f else 1400f, 0.03f, 0.6f)
                sci -> {
                    addChirp(out, 0, 2400f, 1800f, 0.035f, 0.5f)
                    addModal(out, 0, 3600f, 600f, 0.2f)
                    if (kind == "enter") addChirp(out, 0, 900f, 2200f, 0.08f, 0.3f)
                }
                else -> mechKey(out, kind, cin, soft, r)
            }
            "click" -> when {
                retro -> addSquare(out, 0, 1500f, 0.025f, 0.6f)
                sci -> { addChirp(out, 0, 1800f, 2600f, 0.04f, 0.5f); addModal(out, 0, 4200f, 700f, 0.2f) }
                else -> uiClick(out, 0, 1f, cin, r)
            }
            "toggle_on", "toggle_off" -> {
                val up = kind == "toggle_on"
                when {
                    retro -> { addSquare(out, 0, if (up) 900f else 1200f, 0.03f, 0.5f); addSquare(out, (0.06f * SR).toInt(), if (up) 1400f else 700f, 0.04f, 0.5f) }
                    sci -> {
                        addChirp(out, 0, if (up) 1000f else 2000f, if (up) 2200f else 900f, 0.07f, 0.5f)
                        addChirp(out, (0.07f * SR).toInt(), if (up) 2200f else 900f, if (up) 3200f else 500f, 0.07f, 0.4f)
                    }
                    else -> {
                        uiClick(out, 0, 1f, cin, r)
                        uiClick(out, (0.055f * SR).toInt(), if (up) 1.25f else 0.8f, cin, r)
                    }
                }
            }
            "error" -> {
                addSquare(out, 0, 110f, 0.25f, 0.6f)
                addModal(out, 0, 220f, 12f, 0.4f)
            }
        }
        val level = when (kind) {
            "space" -> 0.7f
            "enter" -> 0.8f
            "back" -> 0.5f
            "key" -> 0.55f
            "error" -> 0.8f
            else -> 0.62f
        } * (if (soft) 0.7f else 1f)
        return toShorts(out, level)
    }

    // ---------------------------------------------------------------- boot soundtrack
    private class Ev(val start: Float, val len: Float, val kind: Int, val a: Float, val b: Float)

    private fun events(plan: BootPlan): List<Ev> {
        val r = Random(4242)
        val ev = ArrayList<Ev>()
        val beat = 60f / 112f
        val blipF = floatArrayOf(1800f, 2400f, 3200f, 4500f, 6000f)
        for (l in plan.lines) if (r.nextFloat() < 0.45f) ev.add(Ev(l.t, 0.08f, 2, 0.10f + 0.06f * r.nextFloat(), blipF[r.nextInt(5)]))
        var t = min(1.0f, plan.logEnd * 0.12f)
        while (t < plan.logEnd) {
            val p = t / plan.logEnd
            ev.add(Ev(t, 0.4f, 0, 0.22f + 0.4f * p, 0f))
            ev.add(Ev(t + beat / 2, 0.05f, 1, 0.12f + 0.10f * p, 0f))
            t += beat
        }
        val notes = floatArrayOf(220f, 261.6f, 329.6f, 392f, 440f, 392f, 329.6f, 261.6f)
        t = plan.logEnd * 0.28f
        var k = 0
        while (t < plan.logEnd) {
            ev.add(Ev(t, 0.7f, 3, 0.07f + 0.09f * (t / plan.logEnd), notes[k % notes.size]))
            t += beat / 2
            k++
        }
        for (c in 1..plan.cycles) {
            val end = c * plan.cycleLen
            ev.add(Ev(max(0f, end - 1.2f), 1.2f, 5, 0.5f, 0f))
            ev.add(Ev(end, 1.8f, 4, if (c == plan.cycles) 0.8f else 0.5f, 0f))
        }
        for ((i, b) in plan.bursts.withIndex()) {
            ev.add(Ev(b[0], b[1] + 0.05f, 6, 0.5f * b[2], (2 + r.nextInt(6)).toFloat()))
            if (i == 0) ev.add(Ev(b[0], 0.5f, 8, 0.45f, 0f))
        }
        val w = plan.brandEnd
        ev.add(Ev(w, 1.8f, 4, 0.9f, 0f))
        ev.add(Ev(w, 3.0f, 7, 0.22f, 0f))
        val chord = floatArrayOf(220f, 330f, 440f, 660f)
        for ((i, f) in chord.withIndex()) ev.add(Ev(w + 0.06f + i * 0.11f, 0.9f, 3, 0.16f, f))
        ev.sortBy { it.start }
        return ev
    }

    private fun evSample(e: Ev, tr: Float, abs: Long): Float {
        val a = e.a
        return when (e.kind) {
            0 -> (sin(2.0 * PI * (45.0 * tr + 2.5 * (1.0 - exp(-18.0 * tr)))) * exp(-9.0 * tr) * a).toFloat()
            1 -> (nz(abs) - nz(abs - 1)) * 0.5f * exp(-70f * tr) * a
            2 -> (sin(2.0 * PI * e.b * tr + 2.0 * sin(PI * e.b * tr)) * exp(-55.0 * tr) * a).toFloat()
            3 -> {
                val f = e.b.toDouble()
                ((sin(2 * PI * f * tr) + 0.5 * sin(2 * PI * 2 * f * tr) * exp(-4.0 * tr) +
                    0.25 * sin(2 * PI * 3 * f * tr) * exp(-8.0 * tr)) * exp(-5.5 * tr) * a).toFloat()
            }
            4 -> ((sin(2 * PI * 38.0 * tr) * exp(-2.6 * tr) + 0.4 * sin(2 * PI * 76.0 * tr) * exp(-4.5 * tr)).toFloat() * a +
                nz(abs) * 0.5f * exp(-9f * tr) * a)
            5 -> {
                val p = (tr / e.len).coerceIn(0f, 1f)
                val f = 200f + 2800f * p * p
                (sin(2.0 * PI * f * tr).toFloat() * p * p * 0.35f + nz(abs) * p * p * p * 0.25f) * a
            }
            6 -> {
                val hold = e.b.toInt().coerceAtLeast(1)
                val gate = if (((tr * 40f).toInt() % 2) == 0) 1f else 0.35f
                nz((abs / hold) * hold) * gate * a * (1f - (tr / e.len).coerceIn(0f, 1f))
            }
            7 -> {
                val fs = doubleArrayOf(440.0, 1180.0, 1900.0, 2760.0, 3590.0)
                val ds = doubleArrayOf(1.4, 1.8, 2.2, 2.6, 3.0)
                val am = doubleArrayOf(0.6, 0.4, 0.3, 0.2, 0.12)
                var s = 0.0
                for (i in fs.indices) s += am[i] * sin(2 * PI * fs[i] * tr) * exp(-ds[i] * tr)
                (s * a).toFloat()
            }
            8 -> (sin(2.0 * PI * (60.0 * tr + 1200.0 * (1.0 - exp(-6.0 * tr)) / 6.0)) * exp(-3.0 * tr) * a).toFloat()
            else -> 0f
        }
    }

    private fun renderChunk(plan: BootPlan, evs: List<Ev>, startS: Long, n: Int, st: DoubleArray): FloatArray {
        val out = FloatArray(n)
        for (i in 0 until n) {
            val abs = startS + i
            val t = abs.toDouble() / SR
            val prog = (t / plan.total).coerceIn(0.0, 1.0)
            val swell = min(1.0, t / 1.6) * (0.55 + 0.45 * prog)
            val drone = (0.28 * sin(2 * PI * 55.0 * t) + 0.12 * sin(2 * PI * 82.41 * t + 0.8 * sin(2 * PI * 0.21 * t)) +
                0.07 * sin(2 * PI * 110.0 * t)) * swell * 0.8
            st[0] += 0.04 * (nz(abs).toDouble() - st[0])
            var v = drone + st[0] * 2.2 * swell * 0.25
            if (t >= plan.logEnd && t <= plan.brandEnd) v += 0.045 * sin(2 * PI * 120.0 * t) + 0.02 * sin(2 * PI * 240.0 * t)
            out[i] = v.toFloat()
        }
        val t0 = startS.toFloat() / SR
        val t1 = (startS + n).toFloat() / SR
        for (e in evs) {
            if (e.start > t1) break
            if (e.start + e.len < t0) continue
            val es = (e.start * SR).toLong()
            val a = max(0L, es - startS).toInt()
            val b = min(n.toLong(), es + (e.len * SR).toLong() - startS).toInt()
            for (i in a until b) {
                val abs = startS + i
                out[i] += evSample(e, (abs - es).toFloat() / SR, abs)
            }
        }
        return out
    }

    fun playBoot(plan: BootPlan, vol: Float) {
        stopBoot()
        stopFlag = false
        Thread {
            var track: AudioTrack? = null
            try {
                val evs = events(plan)
                val totalS = ((plan.total + 2.4f) * SR).toLong()
                val minBuf = AudioTrack.getMinBufferSize(SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val t = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    )
                    .setBufferSizeInBytes(max(minBuf, 16384))
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track = t
                val v = vol.coerceIn(0f, 1f)
                t.setVolume(v)
                t.play()
                val st = DoubleArray(2)
                var pos = 0L
                val chunk = 2048
                val buf = ShortArray(chunk)
                while (pos < totalS && !stopFlag) {
                    val n = min(chunk.toLong(), totalS - pos).toInt()
                    val f = renderChunk(plan, evs, pos, n, st)
                    for (i in 0 until n) {
                        val fade = min(1f, ((totalS - pos - i).toFloat() / SR) / 0.6f)
                        buf[i] = (tanh(f[i] * 1.35f) * 0.85f * fade * 32000f).toInt().coerceIn(-32767, 32767).toShort()
                    }
                    t.write(buf, 0, n)
                    pos += n
                }
                if (stopFlag) { for (k in 10 downTo 0) { t.setVolume(v * k / 10f); Thread.sleep(12) } }
                else Thread.sleep(300)
                t.stop()
            } catch (_: Throwable) {
            } finally {
                try { track?.release() } catch (_: Throwable) {}
            }
        }.start()
    }

    fun stopBoot() { stopFlag = true; stopEdex() }
}
