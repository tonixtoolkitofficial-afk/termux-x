package com.tonix.termuxx

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest

class BoolPref(private val sp: SharedPreferences, private val key: String, def: Boolean) {
    var value by mutableStateOf(sp.getBoolean(key, def))
        private set
    fun set(v: Boolean) { value = v; sp.edit().putBoolean(key, v).apply() }
}

class StrPref(private val sp: SharedPreferences, private val key: String, def: String) {
    var value by mutableStateOf(sp.getString(key, def) ?: def)
        private set
    fun set(v: String) { value = v; sp.edit().putString(key, v).apply() }
}

class IntPref(private val sp: SharedPreferences, private val key: String, def: Int) {
    var value by mutableStateOf(sp.getInt(key, def))
        private set
    fun set(v: Int) { value = v; sp.edit().putInt(key, v).apply() }
}

class LongPref(private val sp: SharedPreferences, private val key: String, def: Long) {
    var value by mutableStateOf(sp.getLong(key, def))
        private set
    fun set(v: Long) { value = v; sp.edit().putLong(key, v).apply() }
}

class AppSettings(ctx: Context) {
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val secure: SharedPreferences = try {
        val mk = MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            ctx, "secure_store", mk,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        ctx.getSharedPreferences("secure_fallback", Context.MODE_PRIVATE)
    }

    val edex = BoolPref(sp, "edex", true)
    val wPublicIp = BoolPref(sp, "w_public_ip", true)
    val sfx = BoolPref(sp, "sfx", true)
    val sfxVol = IntPref(sp, "sfx_vol", 70)
    val sfxBoot = BoolPref(sp, "sfx_boot", true)
    val sfxKeys = BoolPref(sp, "sfx_keys", false)
    val sfxStyle = StrPref(sp, "sfx_style2", "edex")
    val bgUri = StrPref(sp, "bg_uri", "")
    val bgFit = StrPref(sp, "bg_fit", "cover")
    val bgAlpha = IntPref(sp, "bg_alpha", 100)
    val bgDim = IntPref(sp, "bg_dim", 35)
    val bgBlur = IntPref(sp, "bg_blur", 0)
    val termAlpha = IntPref(sp, "term_alpha", 80)
    val gridOpacity = IntPref(sp, "grid_opacity", 60)
    val gridAnim = BoolPref(sp, "grid_anim", true)
    val clock24 = BoolPref(sp, "clock24", true)
    val autoLearn = BoolPref(sp, "auto_learn", false)
    val modelsCache = StrPref(sp, "models_cache", "gemini-2.5-flash,gemini-2.5-pro,gemini-2.0-flash")
    val keepAwake = BoolPref(sp, "keep_awake", true)
    val skipSetup = BoolPref(sp, "skip_setup", false)
    val staggerLoad = BoolPref(sp, "stagger_load", true)
    val composerPage = BoolPref(sp, "composer_page", true)
    val aiFast = BoolPref(sp, "ai_fast", true)
    val maskSecrets = BoolPref(sp, "mask_secrets", false)
    val haptic = BoolPref(sp, "haptic", true)
    val swipeTabs = BoolPref(sp, "swipe_tabs", true)
    val confirmDanger = BoolPref(sp, "confirm_danger", true)
    val logSessions = BoolPref(sp, "log_sessions", false)
    val accent = StrPref(sp, "accent2", "mono")
    val wClock = BoolPref(sp, "w_clock", true)
    val wGlobe = BoolPref(sp, "w_globe", true)
    val wNet = BoolPref(sp, "w_net", true)
    val hudOpen = BoolPref(sp, "hud_open", true)
    val grid = BoolPref(sp, "grid", true)
    val textColor = StrPref(sp, "text_color2", "white")
    val syntax = StrPref(sp, "syntax2", "mono")
    val fontSize = IntPref(sp, "font_size", 13)
    val telemetry = BoolPref(sp, "telemetry", true)
    val boot = BoolPref(sp, "boot", true)
    val bootSpeed = IntPref(sp, "boot_speed", 2)
    val bootDuration = IntPref(sp, "boot_duration", when (sp.getInt("boot_speed", 2)) { 1 -> 20; 3 -> 5; else -> 10 })
    val bootLoop = BoolPref(sp, "boot_loop", false)
    val bootColor = StrPref(sp, "boot_color", "linked")
    val autoUpdate = BoolPref(sp, "auto_update", true)
    val meteredOk = BoolPref(sp, "metered_ok", false)
    val usbMode = BoolPref(sp, "usb_mode", false)
    val lastUpdate = LongPref(sp, "last_update", 0L)
    val mode = StrPref(sp, "mode", "dev")
    val model = StrPref(sp, "gemini_model", "gemini-2.5-flash")
    val secureScreen = BoolPref(sp, "secure_screen", false)
    val apiKey = StrPref(secure, "gemini_key", "")
    val pin = StrPref(secure, "pin_hash", "")

    fun hash(p: String): String =
        MessageDigest.getInstance("SHA-256").digest(("txx:$p").toByteArray()).joinToString("") { "%02x".format(it) }
}

fun textColorOf(name: String): Color = when (name) {
    "red" -> Color(0xFFFF4D4D)
    "purple" -> Color(0xFFB66DFF)
    "cyan" -> Color(0xFF00E5FF)
    "green" -> Color(0xFF39FF14)
    else -> Color(0xFFFFFFFF)
}

class Palette(val kw: Color, val str: Color, val num: Color, val com: Color, val tag: Color)

fun paletteOf(name: String): Palette = when (name) {
    "mono" -> Palette(Color(0xFFFFFFFF), Color(0xFFBBBBBB), Color(0xFFDDDDDD), Color(0xFF666666), Color(0xFFFFFFFF))
    "ocean" -> Palette(C.red, Color(0xFFFFFFFF), C.red.copy(alpha = .7f), C.muted, C.red)
    else -> Palette(C.red, C.red.copy(alpha = .8f), C.red.copy(alpha = .6f), C.muted, C.red)
}
