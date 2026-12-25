package com.tonix.termuxx

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import java.io.File
import java.util.concurrent.Executors

/** Files and text received from other apps (Share / Open with). Saved into ~/inbox, never executed. */
object Incoming {
    var saved by mutableStateOf<List<String>>(emptyList())
    private val io = Executors.newSingleThreadExecutor()

    fun handle(activity: android.app.Activity, intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE && action != Intent.ACTION_VIEW) return
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        val app = activity.applicationContext
        val uris = uris(intent)
        val text = if (uris.isEmpty()) intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() else null
        if (uris.isEmpty() && text.isNullOrEmpty()) return
        io.execute {
            val dir = File(Env.home(app), "inbox")
            val names = ArrayList<String>()
            var failed = 0
            for (u in uris) {
                val n = copy(app, u, dir)
                if (n == null) failed++ else names.add(n)
            }
            if (text != null) {
                try {
                    dir.mkdirs()
                    val f = uniqueFile(dir, "shared-text.txt")
                    f.writeText(text)
                    names.add(f.name)
                } catch (_: Exception) { failed++ }
            }
            activity.runOnUiThread {
                if (failed > 0) Toast.makeText(app, "$failed item(s) could not be saved", Toast.LENGTH_LONG).show()
                if (names.isNotEmpty()) {
                    saved = saved + names
                    Holder.state?.let { st ->
                        st.sessions.getOrNull(st.current)?.info("[received in ~/inbox: ${names.joinToString()}]")
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun uris(intent: Intent): List<Uri> {
        val out = LinkedHashSet<Uri>()
        when (intent.action) {
            Intent.ACTION_VIEW -> intent.data?.let { out.add(it) }
            Intent.ACTION_SEND -> (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { out.add(it) }
            Intent.ACTION_SEND_MULTIPLE -> intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)?.forEach { if (it != null) out.add(it) }
        }
        if (out.isEmpty()) intent.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let { out.add(it) } }
        return out.toList()
    }

    private fun copy(ctx: Context, uri: Uri, dir: File): String? {
        var target: File? = null
        return try {
            when (uri.scheme) {
                "content" -> {}
                "file" -> {
                    // Another app must not be able to make us read our own private files.
                    val p = File(uri.path!!).canonicalPath
                    val own = File(ctx.applicationInfo.dataDir).canonicalPath
                    if (p.startsWith("$own/") || p.startsWith("/proc/")) return null
                }
                else -> return null
            }
            dir.mkdirs()
            val input = ctx.contentResolver.openInputStream(uri) ?: return null
            input.use { src ->
                val f = uniqueFile(dir, safeName(displayName(ctx, uri)))
                target = f
                f.outputStream().use { src.copyTo(it) }
                f.name
            }
        } catch (_: Exception) {
            target?.delete()
            null
        }
    }

    private fun displayName(ctx: Context, uri: Uri): String? {
        if (uri.scheme == "content") {
            try {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                    if (it.moveToFirst()) return it.getString(0)
                }
            } catch (_: Exception) {}
        }
        return uri.lastPathSegment
    }

    /** Strips folders, control characters and leading dots or dashes, so a name cannot escape ~/inbox or act as an option. */
    fun safeName(raw: String?): String {
        val n = (raw ?: "").substringAfterLast('/').substringAfterLast('\\')
            .filter { !it.isISOControl() }
            .trim().trimStart('.', '-')
        if (n.isEmpty()) return "shared-file"
        val ext = n.substringAfterLast('.', "").take(10)
        return if (n.length <= 60) n else n.take(45) + if (ext.isEmpty()) "" else ".$ext"
    }

    /** Creates a new empty file; existing files are never overwritten. */
    fun uniqueFile(dir: File, name: String): File {
        val dot = name.lastIndexOf('.')
        val stem = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var f = File(dir, name)
        var i = 1
        while (!f.createNewFile()) f = File(dir, "$stem-${i++}$ext")
        return f
    }
}

@Composable
fun IncomingDialog(state: AppState) {
    val files = Incoming.saved
    if (files.isEmpty()) return
    AlertDialog(
        onDismissRequest = { Incoming.saved = emptyList() },
        containerColor = C.panel,
        title = { Text("Saved to ~/inbox", color = C.white) },
        text = { Text(files.takeLast(8).joinToString("\n") + if (files.size > 8) "\n(+${files.size - 8} more)" else "", color = C.white) },
        confirmButton = {
            TextButton(onClick = {
                Incoming.saved = emptyList()
                // A new tab, so nothing is typed into a program already running in the current one.
                state.newTab("inbox")
                state.runInTerminal("cd ~/inbox && ls -la")
            }) { Text("Open in terminal", color = C.red) }
        },
        dismissButton = { TextButton(onClick = { Incoming.saved = emptyList() }) { Text("Close", color = C.muted) } }
    )
}
