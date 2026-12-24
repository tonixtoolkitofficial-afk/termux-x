package com.tonix.termuxx

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.Typeface
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.ceil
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

private val SECRET = Regex("(?i)((pass(word|wd)?|token|secret|api[_-]?key|authorization)\\s*[=:]\\s*)\\S+|ghp_[A-Za-z0-9]{20,}|AIza[0-9A-Za-z_-]{20,}|sk-[A-Za-z0-9]{20,}")

private fun isInv(l: Emulator.Line, i: Int) = (l.at[i].toInt() and Emulator.INVERSE) != 0
private fun effBg(l: Emulator.Line, i: Int, base: Int): Int =
    if (isInv(l, i)) (if (l.fg[i] != 0) l.fg[i] else base) else l.bg[i]
private fun effFg(l: Emulator.Line, i: Int, base: Int): Int =
    if (isInv(l, i)) (if (l.bg[i] != 0) l.bg[i] else 0xFF000000.toInt()) else (if (l.fg[i] != 0) l.fg[i] else base)

@Composable
fun TerminalView(state: AppState, session: TerminalSession, modifier: Modifier, onTap: () -> Unit) {
    val s = state.settings
    val density = LocalDensity.current
    val clip = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val ctx = LocalContext.current
    val fontPx = with(density) { s.fontSize.value.sp.toPx() }
    val textPaint = remember(fontPx) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE; textSize = fontPx }
    }
    val boldPaint = remember(fontPx) {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD); textSize = fontPx }
    }
    val bgPaint = remember { android.graphics.Paint().apply { style = android.graphics.Paint.Style.FILL } }
    val cellW = remember(fontPx) { textPaint.measureText("M") }
    val fm = remember(fontPx) { textPaint.fontMetrics }
    val cellH = remember(fontPx) { ceil(fm.descent - fm.ascent) + 2f }
    val baseY = -fm.ascent + 1f
    val baseArgb = textColorOf(s.textColor.value).toArgb()
    val accentArgb = C.red.toArgb()
    val mask = s.maskSecrets.value
    // Stepped blink (2 redraws per second) instead of a 60 fps animation that repainted all the text.
    var cursorOn by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { while (true) { delay(530); cursorOn = !cursorOn } }
    var sel by remember { mutableStateOf<Pair<Pair<Int, Int>, Pair<Int, Int>>?>(null) }
    // While pinching, only the picture is scaled (GPU); the real font size is applied once, on release.
    var pinchScale by remember { mutableFloatStateOf(1f) }
    val scope = rememberCoroutineScope()
    val curW by rememberUpdatedState(cellW)
    val curH by rememberUpdatedState(cellH)
    var box by remember { mutableStateOf(IntSize.Zero) }
    BackHandler(enabled = sel != null) { sel = null }

    LaunchedEffect(box, cellW, cellH) {
        if (box.width > 0 && box.height > 0) {
            val c = (box.width / cellW).toInt().coerceAtLeast(10)
            val r = (box.height / cellH).toInt().coerceAtLeast(4)
            session.resize(r, c)
        }
    }
    LaunchedEffect(session.id) { while (true) { delay(1500); session.refreshCwd() } }

    fun firstRow(): Int {
        val e = session.emu
        return e.totalLines() - e.rows - session.scrollOffset.coerceIn(0, e.scrollback.size)
    }

    Box(modifier.padding(horizontal = 6.dp).onSizeChanged { box = it }) {
        Canvas(
            Modifier.fillMaxSize().systemGestureExclusion().pointerInput(session.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (pinchScale != 1f) pinchScale = 1f
                    val slop = viewConfiguration.touchSlop
                    var result = ""
                    withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                        while (result.isEmpty()) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.size > 1) result = "pinch"
                            else if (ev.changes.isEmpty() || !ev.changes[0].pressed) result = "up"
                            else if ((ev.changes[0].position - down.position).getDistance() > slop) result = "move"
                        }
                    }
                    val emu = session.emu
                    fun cellAt(p: Offset): Pair<Int, Int> {
                        val row = (p.y / curH).toInt().coerceIn(0, emu.rows - 1)
                        val col = (p.x / curW).toInt().coerceIn(0, emu.cols - 1)
                        return (firstRow() + row) to col
                    }
                    when (result) {
                        "" -> {
                            // Long press: select the word under the finger, drag to extend, then offer COPY.
                            // Guarded: an edge swipe (system back gesture) or any error here must never navigate or crash.
                            state.guardBack = true
                            try {
                                if (s.haptic.value) try { haptic.performHapticFeedback(HapticFeedbackType.LongPress) } catch (_: Throwable) {}
                                val a = cellAt(down.position)
                                val w = wordAt(emu, a)
                                val anchor = w?.first ?: a
                                sel = anchor to (w?.second ?: a)
                                var go = true
                                while (go) {
                                    val ev = awaitPointerEvent()
                                    val ch = ev.changes.firstOrNull()
                                    if (ch == null || !ch.pressed) { go = false; continue }
                                    ch.consume()
                                    sel = anchor to cellAt(ch.position)
                                }
                                val cur = sel
                                if (cur == null || selectionText(emu, cur.first, cur.second).isBlank()) {
                                    sel = null
                                    toast(ctx, "Nothing to select here")
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                sel = null
                            } finally {
                                scope.launch { delay(900); state.guardBack = false }
                            }
                        }
                        "up" -> {
                            if (sel != null) sel = null else onTap()
                        }
                        else -> {
                            // Scroll / pinch zoom / swipe between tabs.
                            var acc = 0f
                            var totalDx = 0f
                            var totalDy = 0f
                            var zoomAcc = 1f
                            var pinching = false
                            var go = true
                            while (go) {
                                val ev = awaitPointerEvent()
                                if (ev.changes.isEmpty() || ev.changes.none { it.pressed }) { go = false; continue }
                                if (ev.changes.size > 1) {
                                    val z = ev.calculateZoom()
                                    if (z.isFinite() && z > 0f) zoomAcc *= z
                                    val fs0 = s.fontSize.value.coerceAtLeast(1)
                                    pinchScale = (fs0 * zoomAcc).coerceIn(8f, 30f) / fs0
                                    pinching = true
                                    ev.changes.forEach { it.consume() }
                                } else {
                                    val ch = ev.changes[0]
                                    val dy = ch.position.y - ch.previousPosition.y
                                    val dx = ch.position.x - ch.previousPosition.x
                                    totalDx += dx; totalDy += dy
                                    acc += dy
                                    val n = (acc / curH).toInt()
                                    if (n != 0) {
                                        acc -= n * curH
                                        if (emu.altActive) {
                                            repeat(abs(n).coerceAtMost(5)) { session.arrow(if (n > 0) 'A' else 'B') }
                                        } else {
                                            session.scrollOffset = (session.scrollOffset + n).coerceIn(0, emu.scrollback.size)
                                        }
                                    }
                                    ch.consume()
                                }
                            }
                            if (pinching) {
                                val f = (s.fontSize.value * pinchScale).roundToInt().coerceIn(8, 30)
                                pinchScale = 1f
                                sel = null
                                if (f != s.fontSize.value) s.fontSize.set(f)
                            }
                            if (s.swipeTabs.value && abs(totalDx) > 220f && abs(totalDx) > abs(totalDy) * 2.5f && state.sessions.size > 1) {
                                val next = if (totalDx < 0) state.current + 1 else state.current - 1
                                state.current = next.coerceIn(0, state.sessions.lastIndex)
                            }
                        }
                    }
                }
            }.graphicsLayer {
                scaleX = pinchScale
                scaleY = pinchScale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        ) {
            @Suppress("UNUSED_VARIABLE") val v = session.version
            val emu = session.emu
            val cursorAlpha = if (cursorOn) 1f else 0.25f
            drawIntoCanvas { canvas ->
                val nc = canvas.nativeCanvas
                val rows = emu.rows
                val cols = emu.cols
                val total = emu.totalLines()
                val off = session.scrollOffset.coerceIn(0, emu.scrollback.size)
                val first = total - rows - off
                val sb = StringBuilder()
                val selA = sel
                for (vr in 0 until rows) {
                    val abs = first + vr
                    if (abs < 0 || abs >= total) continue
                    val line = emu.lineAt(abs)
                    val cols = minOf(emu.cols, line.cols) // old scrollback lines can be narrower or wider than the screen
                    val y = vr * cellH
                    var chars = line.ch
                    if (mask) {
                        chars = line.ch.copyOf()
                        sb.setLength(0)
                        for (i in 0 until cols) sb.appendCodePoint(chars[i])
                        if (sb.length == cols) {
                            for (m in SECRET.findAll(sb.toString())) {
                                val g = m.groups[1]
                                val from = if (g != null) g.range.last + 1 else m.range.first
                                for (i in from..m.range.last) if (i < cols) chars[i] = 0x2022
                            }
                        }
                    }
                    var c = 0
                    while (c < cols) {
                        val bgc = effBg(line, c, baseArgb)
                        if (bgc == 0) { c++; continue }
                        var e = c + 1
                        while (e < cols && effBg(line, e, baseArgb) == bgc) e++
                        bgPaint.color = bgc
                        nc.drawRect(c * cellW, y, e * cellW, y + cellH, bgPaint)
                        c = e
                    }
                    c = 0
                    while (c < cols) {
                        val at = line.at[c].toInt()
                        if ((at and Emulator.INVISIBLE) != 0 || chars[c] == 32) { c++; continue }
                        val fgc = effFg(line, c, baseArgb)
                        val bold = (at and Emulator.BOLD) != 0
                        var e = c + 1
                        while (e < cols) {
                            val a2 = line.at[e].toInt()
                            if ((a2 and Emulator.INVISIBLE) != 0) break
                            if (effFg(line, e, baseArgb) != fgc || ((a2 and Emulator.BOLD) != 0) != bold) break
                            e++
                        }
                        sb.setLength(0)
                        for (k in c until e) sb.appendCodePoint(chars[k])
                        val p = if (bold) boldPaint else textPaint
                        p.color = if ((at and Emulator.DIM) != 0) (fgc and 0x00FFFFFF) or (0x99 shl 24) else fgc
                        nc.drawText(sb.toString(), c * cellW, y + baseY, p)
                        if ((at and Emulator.UNDERLINE) != 0) nc.drawRect(c * cellW, y + cellH - 2f, e * cellW, y + cellH - 1f, p)
                        c = e
                    }
                    if (selA != null) {
                        val fwd = selA.first.first < selA.second.first || (selA.first.first == selA.second.first && selA.first.second <= selA.second.second)
                        val s0 = if (fwd) selA.first else selA.second
                        val e0 = if (fwd) selA.second else selA.first
                        if (abs >= s0.first && abs <= e0.first) {
                            val cs = if (abs == s0.first) s0.second else 0
                            val ce = if (abs == e0.first) e0.second + 1 else cols
                            bgPaint.color = (accentArgb and 0x00FFFFFF) or (0x59 shl 24)
                            nc.drawRect(cs * cellW, y, ce * cellW, y + cellH, bgPaint)
                        }
                    }
                }
                if (off == 0 && emu.cursorVisible) {
                    val cx = emu.cx * cellW
                    val cy = emu.cy * cellH
                    bgPaint.color = (accentArgb and 0x00FFFFFF) or ((cursorAlpha * 220).toInt() shl 24)
                    nc.drawRect(cx, cy, cx + cellW, cy + cellH, bgPaint)
                    val cl = emu.screen[emu.cy]
                    val cp = cl.ch[emu.cx.coerceIn(0, emu.cols - 1)]
                    if (cp != 32) {
                        textPaint.color = 0xFF000000.toInt()
                        nc.drawText(String(Character.toChars(cp)), cx, cy + baseY, textPaint)
                    }
                }
                if (off > 0) {
                    bgPaint.color = 0xAA000000.toInt()
                    nc.drawRect(0f, 0f, 150f, 34f, bgPaint)
                    textPaint.color = accentArgb
                    nc.drawText("SCROLL $off", 8f, 24f, textPaint)
                }
            }
        }
        val cur = sel
        if (cur != null) {
            // Our own action bar: the terminal is a canvas, so the system text toolbar cannot attach to it.
            Row(
                Modifier.align(Alignment.TopEnd).padding(6.dp).clip(KeyShape)
                    .background(Color(0xE6000000)).border(1.dp, C.red, KeyShape).padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                KeyBtn("COPY", true) {
                    val t = selectionText(session.emu, cur.first, cur.second)
                    if (t.isNotEmpty()) { clip.setText(AnnotatedString(t)); toast(ctx, "Copied") } else toast(ctx, "Nothing to copy")
                    sel = null
                }
                KeyBtn("ALL") {
                    val f = firstRow()
                    sel = (f to 0) to ((f + session.emu.rows - 1) to (session.emu.cols - 1))
                }
                KeyBtn("CLOSE") { sel = null }
            }
        }
    }
}

@Composable
fun InputSink(session: TerminalSession, focus: FocusRequester) {
    val sent = " "
    var tfv by remember { mutableStateOf(TextFieldValue(sent, TextRange(1))) }
    val onKey: (KeyEvent) -> Boolean = { ev ->
        if (ev.type == KeyEventType.KeyDown) {
            when (ev.key) {
                Key.Enter, Key.NumPadEnter -> { Sfx.key("enter"); session.enter(); true }
                Key.Backspace -> { Sfx.key("back"); session.backspace(); true }
                Key.Tab -> { session.sendRaw("\t"); true }
                Key.Escape -> { session.sendRaw("\u001b"); true }
                Key.DirectionUp -> { session.arrow('A'); true }
                Key.DirectionDown -> { session.arrow('B'); true }
                Key.DirectionRight -> { session.arrow('C'); true }
                Key.DirectionLeft -> { session.arrow('D'); true }
                Key.MoveHome -> { session.sendRaw("\u001b[H"); true }
                Key.MoveEnd -> { session.sendRaw("\u001b[F"); true }
                Key.PageUp -> { session.sendRaw("\u001b[5~"); true }
                Key.PageDown -> { session.sendRaw("\u001b[6~"); true }
                Key.Delete -> { session.sendRaw("\u001b[3~"); true }
                else -> {
                    val cp = ev.utf16CodePoint
                    if (ev.isCtrlPressed && cp > 0) { session.ctrlChar(cp.toChar()); true } else false
                }
            }
        } else false
    }
    BasicTextField(
        value = tfv,
        onValueChange = { n ->
            val t = n.text
            if (t.isEmpty()) { Sfx.key("back"); session.backspace() }
            else if (t != sent) {
                val added = if (t.startsWith(sent)) t.substring(1) else t
                if (added.isNotEmpty()) { Sfx.key(if (added == " ") "space" else "key"); session.typed(added) }
            }
            tfv = TextFieldValue(sent, TextRange(1))
        },
        modifier = Modifier.size(1.dp).alpha(0f).focusRequester(focus).onPreviewKeyEvent(onKey),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.None, autoCorrect = false,
            keyboardType = KeyboardType.Password, imeAction = ImeAction.Send
        ),
        keyboardActions = KeyboardActions(onSend = { Sfx.key("enter"); session.enter() })
    )
}

@Composable
fun KeyBtn(label: String, active: Boolean = false, idx: Int = 0, onClick: () -> Unit) {
    Box(
        Modifier.defaultMinSize(minWidth = 44.dp, minHeight = 40.dp).clip(KeyShape)
            .rBg(if (active) C.red else Color.Transparent, 2.4f)
            .rBorder(KeyShape, SolidColor(C.red.copy(alpha = .8f)), 1.dp, 0.55f + idx * 0.03f, 0.4f)
            .clickable { Sfx.key(if (label == "ENTER") "enter" else if (label == " ") "space" else "key"); onClick() }.padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) { Text(label, color = if (active) Color.Black else C.white, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.rAlpha(2.9f, 0.6f)) }
}

@Composable
@OptIn(ExperimentalFoundationApi::class)
fun KeyBar(state: AppState, session: TerminalSession, focus: FocusRequester) {
    val clip = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val hap = state.settings.haptic.value
    val usePager = state.settings.composerPage.value
    val pager = rememberPagerState(pageCount = { if (usePager) 2 else 1 })
    val composerFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(session.id) { try { focus.requestFocus() } catch (_: Exception) {} }
    // Typing page: the composer takes the keyboard (normal text input, so mic + suggestions are live).
    // Back on the keys page: the terminal gets the keyboard again (password-style input, mic muted).
    LaunchedEffect(pager.settledPage, usePager) {
        if (!usePager) return@LaunchedEffect
        if (pager.settledPage == 1) { delay(80); try { composerFocus.requestFocus() } catch (_: Exception) {} }
        else { try { focus.requestFocus() } catch (_: Exception) {} }
    }
    var n = 0
    fun tick() { if (hap) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    val keyRows: @Composable () -> Unit = {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeyBtn("ESC", idx = n++) { tick(); session.sendRaw("\u001b") }
            KeyBtn("TAB", idx = n++) { tick(); session.sendRaw("\t") }
            KeyBtn("CTRL", session.ctrlOn, idx = n++) { tick(); session.ctrlOn = !session.ctrlOn }
            KeyBtn("ALT", session.altOn, idx = n++) { tick(); session.altOn = !session.altOn }
            KeyBtn("\u2190", idx = n++) { tick(); session.arrow('D') }
            KeyBtn("\u2193", idx = n++) { tick(); session.arrow('B') }
            KeyBtn("\u2191", idx = n++) { tick(); session.arrow('A') }
            KeyBtn("\u2192", idx = n++) { tick(); session.arrow('C') }
            KeyBtn("ENTER", true, idx = n++) { tick(); session.enter() }
            KeyBtn("^C", idx = n++) { tick(); session.interrupt() }
            KeyBtn("HOME", idx = n++) { tick(); session.sendRaw("\u001b[H") }
            KeyBtn("END", idx = n++) { tick(); session.sendRaw("\u001b[F") }
            KeyBtn("PGUP", idx = n++) { tick(); session.sendRaw("\u001b[5~") }
            KeyBtn("PGDN", idx = n++) { tick(); session.sendRaw("\u001b[6~") }
            listOf("|", "/", "-", "~", ".", "*", ">", "<", "&", ";", "$", "\"", "'", "=", "_", "\\").forEach { k ->
                KeyBtn(k, idx = n++) { tick(); session.typed(k) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KeyBtn("ls", idx = n++) { session.send("ls -la") }
            KeyBtn("cd ..", idx = n++) { session.send("cd ..") }
            KeyBtn("cd ~", idx = n++) { session.send("cd ~") }
            KeyBtn("pwd", idx = n++) { session.send("pwd") }
            KeyBtn("storage", idx = n++) { session.send("cd ~/storage/shared") }
            KeyBtn("downloads", idx = n++) { session.send("cd /sdcard/Download") }
            KeyBtn("pkg up", idx = n++) { session.send("pkg update") }
            KeyBtn("clear", idx = n++) { session.clear() }
            KeyBtn("^D", idx = n++) { session.eof() }
            KeyBtn("^Z", idx = n++) { session.sendRaw("\u001a") }
            KeyBtn("^L", idx = n++) { session.sendRaw("\u000c") }
            KeyBtn("paste", idx = n++) { clip.getText()?.text?.let { session.paste(it) } }
            KeyBtn("copy", idx = n++) { clip.setText(AnnotatedString(session.text())) }
        }
    }
    Column(Modifier.fillMaxWidth().background(C.bg).padding(horizontal = 6.dp, vertical = 4.dp)) {
        InputSink(session, focus)
        if (usePager) {
            HorizontalPager(
                state = pager, beyondBoundsPageCount = 1,
                modifier = Modifier.fillMaxWidth().height(86.dp)
            ) { page ->
                if (page == 0) Column { keyRows() } else ComposerPage(session, composerFocus)
            }
            Row(Modifier.fillMaxWidth().height(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                for (p in 0 until 2) {
                    Box(Modifier.padding(horizontal = 3.dp).size(6.dp).clip(CircleShape).background(if (pager.currentPage == p) C.red else C.muted.copy(alpha = .4f)))
                }
                Spacer(Modifier.weight(1f))
                Icon(
                    if (pager.currentPage == 1) Icons.Filled.Mic else Icons.Filled.MicOff, "Voice input",
                    tint = if (pager.currentPage == 1) C.red else C.muted.copy(alpha = .6f),
                    modifier = Modifier.size(14.dp).clickable(enabled = pager.currentPage == 0) { scope.launch { pager.animateScrollToPage(1) } }
                )
                Spacer(Modifier.width(6.dp))
            }
        } else {
            keyRows()
        }
    }
}

@Composable
private fun SugChip(g: Sug, onClick: () -> Unit) {
    Box(
        Modifier.height(34.dp).clip(KeyShape).border(1.dp, C.red.copy(alpha = if (g.kind == 'h' || g.kind == 'j') .9f else .55f), KeyShape)
            .clickable { Sfx.key("key"); onClick() }.padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            g.label, color = if (g.kind == 'f') C.amber else C.white, fontFamily = FontFamily.Monospace, fontSize = 13.sp,
            maxLines = 1
        )
    }
}

/** Second toolbar page: compose a command, pick suggestions, speak it. Nothing runs until SEND. */
@Composable
private fun ComposerPage(session: TerminalSession, composerFocus: FocusRequester) {
    val ctx = LocalContext.current
    var tfv by remember(session.id) { mutableStateOf(TextFieldValue(session.composer, TextRange(session.composer.length))) }
    fun setText(t: String) { tfv = TextFieldValue(t, TextRange(t.length)); session.composer = t }
    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val said = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (r.resultCode == Activity.RESULT_OK && !said.isNullOrBlank()) setText((tfv.text.trimEnd() + " " + said).trim())
    }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { Suggest.refreshCommandsIfStale(ctx) } }
    val sugs by produceState(emptyList<Sug>(), tfv.text, session.cwdAbs) {
        delay(60)
        val cwd = if (session.cwdAbs.isNotEmpty()) File(session.cwdAbs) else null
        val hist = CmdHistory.list.toList()
        value = withContext(Dispatchers.Default) { Suggest.suggest(tfv.text, hist, cwd, Env.home(ctx)) }
    }
    Column(Modifier.fillMaxWidth()) {
        LazyRow(
            Modifier.fillMaxWidth().height(40.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            if (sugs.isEmpty()) item { Text("Type a command or a word. Suggestions appear here.", color = C.muted, fontSize = 12.sp) }
            items(sugs.size) { i -> val g = sugs[i]; SugChip(g) { setText(Suggest.apply(tfv.text, g)) } }
        }
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(42.dp).clip(KeyShape).border(1.dp, C.red.copy(alpha = .8f), KeyShape)
                    .clickable {
                        Sfx.key("key")
                        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your command")
                        try { voice.launch(i) } catch (e: Exception) { toast(ctx, "Voice input is not available on this device") }
                    },
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Mic, "Voice input", tint = C.red, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(6.dp))
            BasicTextField(
                value = tfv,
                onValueChange = { tfv = it; session.composer = it.text },
                modifier = Modifier.weight(1f).height(42.dp).clip(KeyShape).border(1.dp, C.red.copy(alpha = .6f), KeyShape)
                    .padding(horizontal = 10.dp).focusRequester(composerFocus),
                textStyle = TextStyle(color = C.white, fontFamily = FontFamily.Monospace, fontSize = 14.sp),
                cursorBrush = SolidColor(C.red), singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None, autoCorrect = true,
                    keyboardType = KeyboardType.Text, imeAction = ImeAction.Done
                ),
                // Enter / confirm only accepts the top suggestion into the composer. It never sends.
                keyboardActions = KeyboardActions(onDone = { sugs.firstOrNull()?.let { setText(Suggest.apply(tfv.text, it)) } }),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                        if (tfv.text.isEmpty()) Text("Compose a command. Nothing runs until SEND.", color = C.muted, fontSize = 12.sp, maxLines = 1)
                        inner()
                    }
                }
            )
            Spacer(Modifier.width(6.dp))
            KeyBtn("SEND", true) {
                val t = tfv.text.trim()
                if (t.isNotEmpty()) { CmdHistory.add(t); session.send(t); setText("") }
            }
        }
    }
}
