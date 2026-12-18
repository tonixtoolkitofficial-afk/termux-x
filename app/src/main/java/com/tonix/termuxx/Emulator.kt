package com.tonix.termuxx

/**
 * Compact VT100/xterm terminal emulator. Pure Kotlin (no Android dependencies) so it can be unit tested.
 * Colors: 0 = default, otherwise 0xFF000000 | rgb.
 */
class Emulator(rows: Int, cols: Int, private val respond: (String) -> Unit = {}) {
    class Line(val cols: Int) {
        val ch = IntArray(cols) { 32 }
        val fg = IntArray(cols)
        val bg = IntArray(cols)
        val at = ByteArray(cols)
        fun clear(from: Int, to: Int, bgc: Int) {
            for (i in from.coerceAtLeast(0) until to.coerceAtMost(cols)) { ch[i] = 32; fg[i] = 0; bg[i] = bgc; at[i] = 0 }
        }
        fun text(): String {
            var end = cols
            while (end > 0 && ch[end - 1] == 32) end--
            val sb = StringBuilder()
            for (i in 0 until end) sb.appendCodePoint(ch[i])
            return sb.toString()
        }
    }

    companion object {
        const val BOLD = 1
        const val DIM = 2
        const val ITALIC = 4
        const val UNDERLINE = 8
        const val INVERSE = 16
        const val INVISIBLE = 32
        const val STRIKE = 64
        const val MAX_SCROLLBACK = 3000

        private val ansi16 = intArrayOf(
            0x000000, 0xcd0000, 0x00cd00, 0xcdcd00, 0x6495ed, 0xcd00cd, 0x00cdcd, 0xe5e5e5,
            0x7f7f7f, 0xff0000, 0x00ff00, 0xffff00, 0x5c5cff, 0xff00ff, 0x00ffff, 0xffffff
        )

        fun palette(i: Int): Int {
            val n = i.coerceIn(0, 255)
            val rgb = when {
                n < 16 -> ansi16[n]
                n < 232 -> {
                    val k = n - 16
                    val lv = intArrayOf(0, 95, 135, 175, 215, 255)
                    (lv[k / 36] shl 16) or (lv[(k / 6) % 6] shl 8) or lv[k % 6]
                }
                else -> { val g = 8 + (n - 232) * 10; (g shl 16) or (g shl 8) or g }
            }
            return (0xFF shl 24) or rgb
        }
    }

    var rows = rows
        private set
    var cols = cols
        private set
    var screen: Array<Line> = Array(rows) { Line(cols) }
        private set
    val scrollback = ArrayDeque<Line>()
    var cx = 0
        private set
    var cy = 0
        private set
    var cursorVisible = true
        private set
    var appCursor = false
        private set
    var bracketedPaste = false
        private set
    var altActive = false
        private set

    private var pendingWrap = false
    private var autowrap = true
    private var curFg = 0
    private var curBg = 0
    private var curAt = 0
    private var top = 0
    private var bot = rows - 1
    private var savedX = 0
    private var savedY = 0
    private var lastCp = 32
    private var mainSaved: Array<Line>? = null
    private var mainSaveX = 0
    private var mainSaveY = 0

    var onOsc: ((String) -> Unit)? = null
    private val osc = StringBuilder()
    private var state = 0 // 0 ground, 1 esc, 2 csi, 3 osc/string, 4 charset, 5 esc-in-string
    private var utfNeed = 0
    private var utfCp = 0
    private val params = IntArray(24)
    private var nParams = 0
    private var curParam = -1
    private var priv = 0
    private var inter = 0

    fun feed(buf: ByteArray, len: Int) { for (i in 0 until len) process(buf[i].toInt() and 0xFF) }
    fun feed(s: String) { val b = s.toByteArray(Charsets.UTF_8); feed(b, b.size) }

    private fun process(b: Int) {
        when (state) {
            0 -> ground(b)
            1 -> escape(b)
            2 -> csi(b)
            3 -> if (b == 7) { finishOsc(); state = 0 } else if (b == 0x1B) state = 5 else if (osc.length < 256) osc.append(b.toChar())
            5 -> { finishOsc(); state = 0 }
            4 -> state = 0
        }
    }

    private fun ground(b: Int) {
        if (utfNeed > 0) {
            if ((b and 0xC0) == 0x80) {
                utfCp = (utfCp shl 6) or (b and 0x3F)
                utfNeed--
                if (utfNeed == 0) put(utfCp)
                return
            }
            utfNeed = 0
        }
        when {
            b == 0x1B -> state = 1
            b == 7 -> {}
            b == 8 -> { if (cx > 0) cx--; pendingWrap = false }
            b == 9 -> { cx = (((cx / 8) + 1) * 8).coerceAtMost(cols - 1); pendingWrap = false }
            b == 10 || b == 11 || b == 12 -> lineFeed()
            b == 13 -> { cx = 0; pendingWrap = false }
            b < 32 || b == 0x7F -> {}
            b < 0x80 -> put(b)
            (b and 0xE0) == 0xC0 -> { utfNeed = 1; utfCp = b and 0x1F }
            (b and 0xF0) == 0xE0 -> { utfNeed = 2; utfCp = b and 0x0F }
            (b and 0xF8) == 0xF0 -> { utfNeed = 3; utfCp = b and 0x07 }
            else -> {}
        }
    }

    private fun finishOsc() { onOsc?.invoke(osc.toString()) }

    private fun escape(b: Int) {
        state = 0
        when (b.toChar()) {
            '[' -> { state = 2; nParams = 0; curParam = -1; priv = 0; inter = 0 }
            ']', 'P', '^', '_', 'X' -> { state = 3; osc.setLength(0) }
            '(', ')', '*', '+' -> state = 4
            '7' -> { savedX = cx; savedY = cy }
            '8' -> { cx = savedX.coerceIn(0, cols - 1); cy = savedY.coerceIn(0, rows - 1); pendingWrap = false }
            'M' -> reverseIndex()
            'D' -> lineFeed()
            'E' -> { cx = 0; lineFeed() }
            'c' -> reset()
            else -> {}
        }
    }

    private fun csi(b: Int) {
        when {
            b in 0x30..0x39 -> { curParam = (if (curParam < 0) 0 else curParam) * 10 + (b - 0x30); if (curParam > 99999) curParam = 99999 }
            b == 0x3B || b == 0x3A -> pushParam()
            b in 0x3C..0x3F -> priv = b
            b in 0x20..0x2F -> inter = b
            b in 0x40..0x7E -> { pushParam(); state = 0; dispatch(b.toChar()) }
            b == 0x1B -> state = 1
            else -> {}
        }
    }

    private fun pushParam() {
        if (nParams < params.size) params[nParams++] = if (curParam < 0) 0 else curParam
        curParam = -1
    }

    private fun p(i: Int, def: Int): Int = if (i < nParams && params[i] > 0) params[i] else def

    private fun dispatch(c: Char) {
        if (inter != 0) return
        when (c) {
            'A' -> { val n = p(0, 1); cy = if (cy >= top) (cy - n).coerceAtLeast(top) else (cy - n).coerceAtLeast(0); pendingWrap = false }
            'B' -> { val n = p(0, 1); cy = if (cy <= bot) (cy + n).coerceAtMost(bot) else (cy + n).coerceAtMost(rows - 1); pendingWrap = false }
            'C' -> { cx = (cx + p(0, 1)).coerceAtMost(cols - 1); pendingWrap = false }
            'D' -> { cx = (cx - p(0, 1)).coerceAtLeast(0); pendingWrap = false }
            'E' -> { cy = (cy + p(0, 1)).coerceAtMost(rows - 1); cx = 0; pendingWrap = false }
            'F' -> { cy = (cy - p(0, 1)).coerceAtLeast(0); cx = 0; pendingWrap = false }
            'G', '`' -> { cx = (p(0, 1) - 1).coerceIn(0, cols - 1); pendingWrap = false }
            'd' -> { cy = (p(0, 1) - 1).coerceIn(0, rows - 1); pendingWrap = false }
            'H', 'f' -> { cy = (p(0, 1) - 1).coerceIn(0, rows - 1); cx = (p(1, 1) - 1).coerceIn(0, cols - 1); pendingWrap = false }
            'J' -> eraseDisplay(if (nParams > 0) params[0] else 0)
            'K' -> eraseLine(if (nParams > 0) params[0] else 0)
            'L' -> insertLines(p(0, 1))
            'M' -> deleteLines(p(0, 1))
            'P' -> deleteChars(p(0, 1))
            '@' -> insertChars(p(0, 1))
            'X' -> screen[cy].clear(cx, cx + p(0, 1), curBg)
            'S' -> repeat(p(0, 1)) { scrollUp() }
            'T' -> repeat(p(0, 1)) { scrollDown() }
            'b' -> repeat(p(0, 1).coerceAtMost(500)) { put(lastCp) }
            'm' -> sgr()
            'r' -> {
                val t = p(0, 1) - 1
                val bt = p(1, rows) - 1
                if (t < bt && bt < rows) { top = t; bot = bt } else { top = 0; bot = rows - 1 }
                cx = 0; cy = 0; pendingWrap = false
            }
            's' -> { savedX = cx; savedY = cy }
            'u' -> { cx = savedX.coerceIn(0, cols - 1); cy = savedY.coerceIn(0, rows - 1); pendingWrap = false }
            'h' -> mode(true)
            'l' -> mode(false)
            'n' -> {
                val a = if (nParams > 0) params[0] else 0
                if (a == 5) respond("\u001b[0n") else if (a == 6) respond("\u001b[${cy + 1};${cx + 1}R")
            }
            'c' -> { if (priv == 0x3E) respond("\u001b[>0;0;0c") else respond("\u001b[?1;2c") }
            else -> {}
        }
    }

    private fun mode(set: Boolean) {
        for (i in 0 until maxOf(nParams, 1)) {
            val v = if (i < nParams) params[i] else 0
            if (priv == 0x3F) {
                when (v) {
                    1 -> appCursor = set
                    7 -> autowrap = set
                    25 -> cursorVisible = set
                    47, 1047 -> if (set) enterAlt(false) else leaveAlt(false)
                    1049 -> if (set) enterAlt(true) else leaveAlt(true)
                    2004 -> bracketedPaste = set
                }
            }
        }
    }

    private fun enterAlt(save: Boolean) {
        if (altActive) return
        mainSaved = screen
        mainSaveX = cx; mainSaveY = cy
        screen = Array(rows) { Line(cols) }
        altActive = true
        if (save) { cx = 0; cy = 0 }
        top = 0; bot = rows - 1
    }

    private fun leaveAlt(restore: Boolean) {
        if (!altActive) return
        val m = mainSaved
        if (m != null && m.size == rows && (m.firstOrNull()?.cols ?: 0) == cols) screen = m
        else screen = Array(rows) { Line(cols) }
        mainSaved = null
        altActive = false
        if (restore) { cx = mainSaveX.coerceIn(0, cols - 1); cy = mainSaveY.coerceIn(0, rows - 1) }
        top = 0; bot = rows - 1
    }

    private fun sgr() {
        if (nParams == 0) { curFg = 0; curBg = 0; curAt = 0; return }
        var i = 0
        while (i < nParams) {
            val v = params[i]
            when {
                v == 0 -> { curFg = 0; curBg = 0; curAt = 0 }
                v == 1 -> curAt = curAt or BOLD
                v == 2 -> curAt = curAt or DIM
                v == 3 -> curAt = curAt or ITALIC
                v == 4 -> curAt = curAt or UNDERLINE
                v == 7 -> curAt = curAt or INVERSE
                v == 8 -> curAt = curAt or INVISIBLE
                v == 9 -> curAt = curAt or STRIKE
                v == 22 -> curAt = curAt and (BOLD or DIM).inv()
                v == 23 -> curAt = curAt and ITALIC.inv()
                v == 24 -> curAt = curAt and UNDERLINE.inv()
                v == 27 -> curAt = curAt and INVERSE.inv()
                v == 28 -> curAt = curAt and INVISIBLE.inv()
                v == 29 -> curAt = curAt and STRIKE.inv()
                v in 30..37 -> curFg = palette(v - 30)
                v in 40..47 -> curBg = palette(v - 40)
                v in 90..97 -> curFg = palette(v - 90 + 8)
                v in 100..107 -> curBg = palette(v - 100 + 8)
                v == 39 -> curFg = 0
                v == 49 -> curBg = 0
                v == 38 || v == 48 -> {
                    val isFg = v == 38
                    if (i + 1 < nParams && params[i + 1] == 5 && i + 2 < nParams) {
                        val c = palette(params[i + 2]); if (isFg) curFg = c else curBg = c; i += 2
                    } else if (i + 1 < nParams && params[i + 1] == 2 && i + 4 < nParams) {
                        val c = (0xFF shl 24) or ((params[i + 2] and 255) shl 16) or ((params[i + 3] and 255) shl 8) or (params[i + 4] and 255)
                        if (isFg) curFg = c else curBg = c; i += 4
                    }
                }
            }
            i++
        }
    }

    private fun put(cp: Int) {
        if (pendingWrap && autowrap) { cx = 0; lineFeed(); pendingWrap = false }
        val l = screen[cy]
        l.ch[cx] = cp; l.fg[cx] = curFg; l.bg[cx] = curBg; l.at[cx] = curAt.toByte()
        lastCp = cp
        if (cx >= cols - 1) { if (autowrap) pendingWrap = true } else cx++
    }

    private fun lineFeed() {
        if (cy == bot) scrollUp() else if (cy < rows - 1) cy++
    }

    private fun reverseIndex() {
        if (cy == top) scrollDown() else if (cy > 0) cy--
    }

    private fun scrollUp() {
        val removed = screen[top]
        if (!altActive && top == 0) {
            scrollback.addLast(removed)
            if (scrollback.size > MAX_SCROLLBACK) scrollback.removeFirst()
        }
        for (r in top until bot) screen[r] = screen[r + 1]
        screen[bot] = Line(cols).also { it.clear(0, cols, curBg) }
    }

    private fun scrollDown() {
        for (r in bot downTo top + 1) screen[r] = screen[r - 1]
        screen[top] = Line(cols).also { it.clear(0, cols, curBg) }
    }

    private fun insertLines(n: Int) {
        if (cy < top || cy > bot) return
        repeat(n.coerceAtMost(bot - cy + 1)) {
            for (r in bot downTo cy + 1) screen[r] = screen[r - 1]
            screen[cy] = Line(cols).also { it.clear(0, cols, curBg) }
        }
        cx = 0
    }

    private fun deleteLines(n: Int) {
        if (cy < top || cy > bot) return
        repeat(n.coerceAtMost(bot - cy + 1)) {
            for (r in cy until bot) screen[r] = screen[r + 1]
            screen[bot] = Line(cols).also { it.clear(0, cols, curBg) }
        }
        cx = 0
    }

    private fun deleteChars(n: Int) {
        val l = screen[cy]
        val k = n.coerceAtMost(cols - cx)
        for (i in cx until cols - k) { l.ch[i] = l.ch[i + k]; l.fg[i] = l.fg[i + k]; l.bg[i] = l.bg[i + k]; l.at[i] = l.at[i + k] }
        l.clear(cols - k, cols, curBg)
    }

    private fun insertChars(n: Int) {
        val l = screen[cy]
        val k = n.coerceAtMost(cols - cx)
        for (i in cols - 1 downTo cx + k) { l.ch[i] = l.ch[i - k]; l.fg[i] = l.fg[i - k]; l.bg[i] = l.bg[i - k]; l.at[i] = l.at[i - k] }
        l.clear(cx, cx + k, curBg)
    }

    private fun eraseLine(m: Int) {
        val l = screen[cy]
        when (m) { 0 -> l.clear(cx, cols, curBg); 1 -> l.clear(0, cx + 1, curBg); else -> l.clear(0, cols, curBg) }
    }

    private fun eraseDisplay(m: Int) {
        when (m) {
            0 -> { screen[cy].clear(cx, cols, curBg); for (r in cy + 1 until rows) screen[r].clear(0, cols, curBg) }
            1 -> { for (r in 0 until cy) screen[r].clear(0, cols, curBg); screen[cy].clear(0, cx + 1, curBg) }
            2 -> for (r in 0 until rows) screen[r].clear(0, cols, curBg)
            3 -> scrollback.clear()
        }
    }

    fun reset() {
        curFg = 0; curBg = 0; curAt = 0; top = 0; bot = rows - 1
        cx = 0; cy = 0; pendingWrap = false; autowrap = true; cursorVisible = true; appCursor = false
        if (altActive) leaveAlt(false)
        for (r in 0 until rows) screen[r].clear(0, cols, 0)
    }

    fun clearAll() {
        scrollback.clear()
        for (r in 0 until rows) screen[r].clear(0, cols, 0)
        cx = 0; cy = 0; pendingWrap = false
    }

    fun resize(newRows: Int, newCols: Int) {
        if (newRows < 2 || newCols < 2 || (newRows == rows && newCols == cols)) return
        val old = screen
        val shift = if (altActive) 0 else maxOf(0, cy - (newRows - 1))
        if (!altActive) {
            for (r in 0 until shift) {
                scrollback.addLast(old[r])
                if (scrollback.size > MAX_SCROLLBACK) scrollback.removeFirst()
            }
        }
        val fresh = Array(newRows) { Line(newCols) }
        for (r in 0 until newRows) {
            val src = r + shift
            if (src < old.size) {
                val s = old[src]
                for (c in 0 until minOf(cols, newCols)) {
                    fresh[r].ch[c] = s.ch[c]; fresh[r].fg[c] = s.fg[c]; fresh[r].bg[c] = s.bg[c]; fresh[r].at[c] = s.at[c]
                }
            }
        }
        screen = fresh
        cy = (cy - shift).coerceIn(0, newRows - 1)
        cx = cx.coerceIn(0, newCols - 1)
        rows = newRows; cols = newCols
        top = 0; bot = newRows - 1
        pendingWrap = false
        mainSaved = null
    }

    // ---- reading helpers (renderer / copy) ----
    fun totalLines(): Int = scrollback.size + rows

    fun lineAt(abs: Int): Line = if (abs < scrollback.size) scrollback.elementAt(abs) else screen[(abs - scrollback.size).coerceIn(0, rows - 1)]

    fun cursorLineText(): String = screen[cy].text()

    fun fullText(): String {
        val sb = StringBuilder()
        for (l in scrollback) sb.append(l.text()).append('\n')
        for (r in 0 until rows) { sb.append(screen[r].text()); if (r < rows - 1) sb.append('\n') }
        return sb.toString().trimEnd()
    }

    fun tailText(n: Int): String = fullText().lines().takeLast(n).joinToString("\n")
}
