package com.tonix.termuxx

/** Pure helpers for terminal text selection (kept free of Android / Compose so they can be unit tested). */
fun selectionText(emu: Emulator, a: Pair<Int, Int>, b: Pair<Int, Int>): String {
    val fwd = a.first < b.first || (a.first == b.first && a.second <= b.second)
    val s = if (fwd) a else b
    val e = if (fwd) b else a
    val sb = StringBuilder()
    for (r in s.first..e.first) {
        if (r < 0 || r >= emu.totalLines()) continue
        val t = emu.lineAt(r).text()
        val from = (if (r == s.first) s.second else 0).coerceAtLeast(0)
        val to = (if (r == e.first) e.second + 1 else t.length).coerceIn(from, t.length)
        if (from < t.length) sb.append(t.substring(from, to))
        if (r != e.first) sb.append('\n')
    }
    return sb.toString()
}

/** Word (run of non-space cells) under the given (absolute row, column), or null on blank space. */
fun wordAt(emu: Emulator, a: Pair<Int, Int>): Pair<Pair<Int, Int>, Pair<Int, Int>>? {
    if (a.first < 0 || a.first >= emu.totalLines()) return null
    val l = emu.lineAt(a.first)
    val c = a.second.coerceIn(0, l.cols - 1)
    if (l.ch[c] == 32) return null
    var s = c
    while (s > 0 && l.ch[s - 1] != 32) s--
    var e = c
    while (e < l.cols - 1 && l.ch[e + 1] != 32) e++
    return (a.first to s) to (a.first to e)
}
