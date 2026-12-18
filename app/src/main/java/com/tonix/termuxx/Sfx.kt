package com.tonix.termuxx

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Procedurally synthesised sound effects (no audio assets). */
object Sfx {
    private const val SR = 22050
    private val cache = HashMap<String, ShortArray>()

    fun play(s: AppSettings, cue: String) {
        if (!s.sfx.value) return
        if (cue == "boot" && !s.sfxBoot.value) return
        if ((cue == "click" || cue == "enter" || cue == "tab") && !s.sfxKeys.value) return
        val vol = s.sfxVol.value / 100f
        val style = s.sfxStyle.value
        Thread {
            try {
                val pcm = synchronized(cache) { cache.getOrPut("$style:$cue") { synth(cue, style) } }
                val t = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SR).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build()
                    )
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                t.write(pcm, 0, pcm.size)
                t.setVolume(vol)
                t.play()
                Thread.sleep(pcm.size * 1000L / SR + 200)
                t.release()
            } catch (_: Exception) {}
        }.start()
    }

    private fun env(t: Float, dur: Float, atk: Float = 0.005f): Float {
        val a = min(1f, t / atk)
        val d = exp((-(t / dur) * 4f).toDouble()).toFloat()
        return a * d
    }

    private fun toShorts(f: FloatArray): ShortArray {
        var peak = 0.0001f
        for (v in f) if (kotlin.math.abs(v) > peak) peak = kotlin.math.abs(v)
        val g = 0.9f / peak
        return ShortArray(f.size) { (f[it] * g * 32000f).toInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun echo(f: FloatArray, delayS: Float, fb: Float): FloatArray {
        val d = (SR * delayS).toInt()
        for (i in d until f.size) f[i] += f[i - d] * fb
        return f
    }

    private fun wave(retro: Boolean, ph: Double): Float =
        if (retro) (if (sin(ph) >= 0) 0.5f else -0.5f) else sin(ph).toFloat()

    private fun synth(cue: String, style: String): ShortArray {
        val retro = style == "retro"
        val mini = style == "minimal"
        return when (cue) {
            "boot" -> bootSound(retro, mini)
            "glitch" -> {
                val n = (SR * 0.22f).toInt()
                val f = FloatArray(n)
                var gate = true
                var seg = 0
                for (i in 0 until n) {
                    if (seg-- <= 0) { gate = Random.nextBoolean(); seg = Random.nextInt(80, 260) }
                    val t = i.toFloat() / SR
                    val noise = if (gate) (Random.nextFloat() * 2f - 1f) * 0.5f else 0f
                    f[i] = (noise + 0.3f * wave(true, 2 * PI * (220.0 - 600.0 * t) * t)) * (1f - t / 0.22f)
                }
                toShorts(f)
            }
            "ready" -> {
                val notes = if (retro) listOf(523f, 659f, 784f, 1046f) else listOf(440f, 660f, 880f)
                val step = 0.11f
                val n = (SR * (step * notes.size + 0.5f)).toInt()
                val f = FloatArray(n)
                notes.forEachIndexed { k, fr ->
                    val s0 = (k * step * SR).toInt()
                    for (i in 0 until (SR * 0.5f).toInt()) {
                        if (s0 + i >= n) break
                        val t = i.toFloat() / SR
                        f[s0 + i] += wave(retro, 2 * PI * fr * t) * env(t, 0.35f) * 0.5f
                    }
                }
                toShorts(if (mini) f else echo(f, 0.18f, 0.35f))
            }
            "click" -> tone(if (retro) 1500f else 2000f, 0.03f, retro)
            "enter" -> tone(if (retro) 1100f else 1400f, 0.08f, retro)
            "tab" -> tone(900f, 0.05f, retro)
            "error" -> tone(110f, 0.2f, true)
            else -> tone(800f, 0.05f, retro)
        }
    }

    private fun tone(freq: Float, dur: Float, retro: Boolean): ShortArray {
        val n = (SR * dur).toInt()
        val f = FloatArray(n) { i ->
            val t = i.toFloat() / SR
            wave(retro, 2 * PI * freq * t) * env(t, dur, 0.002f)
        }
        return toShorts(f)
    }

    private fun bootSound(retro: Boolean, mini: Boolean): ShortArray {
        if (mini) {
            val n = (SR * 0.9f).toInt()
            val f = FloatArray(n) { i ->
                val t = i.toFloat() / SR
                (sin(2 * PI * (300 + 500 * t) * t).toFloat() * 0.5f) * env(t, 0.9f, 0.05f)
            }
            return toShorts(echo(f, 0.15f, 0.3f))
        }
        if (retro) {
            val notes = listOf(262f, 330f, 392f, 523f, 659f, 784f)
            val n = (SR * 1.6f).toInt()
            val f = FloatArray(n)
            notes.forEachIndexed { k, fr ->
                val s0 = (k * 0.18f * SR).toInt()
                for (i in 0 until (SR * 0.3f).toInt()) {
                    if (s0 + i >= n) break
                    val t = i.toFloat() / SR
                    f[s0 + i] += wave(true, 2 * PI * fr * t) * env(t, 0.25f)
                }
            }
            return toShorts(f)
        }
        val dur = 3.4f
        val n = (SR * dur).toInt()
        val f = FloatArray(n)
        var phase = 0.0
        var lp = 0f
        for (i in 0 until n) {
            val t = i.toFloat() / SR
            val up = min(1f, t / 1.3f)
            val drone = (sin(2 * PI * 55.0 * t) * 0.3 + sin(2 * PI * 110.5 * t) * 0.15 + sin(2 * PI * 82.4 * t) * 0.1).toFloat() * up
            val fr = 80.0 + 900.0 * (t / 2.6).coerceAtMost(1.0) * (t / 2.6).coerceAtMost(1.0)
            phase += 2 * PI * fr / SR
            val sweep = (sin(phase) * 0.18).toFloat() * up
            lp += 0.08f * ((Random.nextFloat() * 2f - 1f) - lp)
            val whoosh = lp * 1.6f * (t / 2.6f).coerceAtMost(1f) * 0.5f
            var v = drone + sweep + whoosh
            if (t >= 2.6f) {
                val bt = t - 2.6f
                v += (sin(2 * PI * 45.0 * bt) * 0.7 * exp(-bt * 4.5)).toFloat()
                v += (Random.nextFloat() * 2f - 1f) * 0.25f * exp(-bt * 22f)
            }
            val fade = min(1f, (dur - t) / 0.4f)
            f[i] = v * fade
        }
        return toShorts(echo(f, 0.23f, 0.3f))
    }
}
