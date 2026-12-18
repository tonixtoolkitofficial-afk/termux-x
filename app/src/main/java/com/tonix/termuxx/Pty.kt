package com.tonix.termuxx

/** Thin JNI bridge: real pseudo-terminal + fork/exec (see src/main/cpp). */
object Pty {
    init { System.loadLibrary("txpty") }

    @JvmStatic external fun openPty(
        cmd: String, cwd: String, args: Array<String>, env: Array<String>,
        pidOut: IntArray, rows: Int, cols: Int
    ): Int

    @JvmStatic external fun setSize(fd: Int, rows: Int, cols: Int)
    @JvmStatic external fun waitFor(pid: Int): Int
    @JvmStatic external fun sendSignal(pid: Int, sig: Int)
}
