package com.tonix.termuxx

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.documentfile.provider.DocumentFile
import org.json.JSONObject
import java.io.File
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

data class Proj(val dir: File, val type: String, val files: Int)

fun validName(n: String) =
    n.isNotBlank() && n.length <= 60 && !n.contains('/') && !n.contains('\\') && !n.startsWith(".")

fun loadProjects(root: File): List<Proj> =
    (root.listFiles() ?: emptyArray()).filter { it.isDirectory }.sortedBy { it.name.lowercase() }.map { d ->
        var type = "web"
        try {
            val m = File(d, ".project.json")
            if (m.exists()) type = JSONObject(m.readText()).optString("type", "web")
        } catch (_: Exception) {}
        Proj(d, type, d.walkTopDown().count { it.isFile && !it.name.startsWith(".") })
    }

private const val WEB_HTML = """<!DOCTYPE html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>__NAME__</title>
<link rel="stylesheet" href="style.css">
</head>
<body>
<main class="card">
<h1>__NAME__</h1>
<p>Built with TERMUX X</p>
<button id="btn">Tap me</button>
</main>
<script src="script.js"></script>
</body>
</html>
"""

private const val WEB_CSS = """body { margin: 0; min-height: 100vh; display: grid; place-items: center; background: #000; color: #f2f2f2; font-family: sans-serif; }
.card { padding: 32px; border: 1px solid #ff2a2a; border-radius: 16px; text-align: center; box-shadow: 0 0 24px #ff2a2a55; }
h1 { color: #ff2a2a; }
button { background: #ff2a2a; color: #fff; border: 0; border-radius: 10px; padding: 12px 20px; font-size: 16px; }
"""

private const val WEB_JS = """document.getElementById('btn').addEventListener('click', function () {
  alert('Hello from TERMUX X');
});
"""

fun createProject(root: File, name: String, type: String): String? {
    val n = name.trim()
    if (!validName(n)) return "Invalid name (no slashes, no leading dot, max 60 chars)"
    val d = File(root, n)
    if (d.exists()) return "A project named '$n' already exists"
    if (!d.mkdirs()) return "Could not create the project folder"
    try {
        when (type) {
            "web" -> {
                File(d, "index.html").writeText(WEB_HTML.replace("__NAME__", n))
                File(d, "style.css").writeText(WEB_CSS)
                File(d, "script.js").writeText(WEB_JS)
            }
            "python" -> File(d, "main.py").writeText("print(\"Hello from TERMUX X\")\n")
            else -> File(d, "run.sh").writeText("#!/bin/sh\necho \"Hello from TERMUX X\"\n")
        }
        File(d, ".project.json").writeText(
            JSONObject().put("name", n).put("type", type).put("created", System.currentTimeMillis()).toString()
        )
    } catch (e: Exception) { return "Write failed: ${e.message}" }
    return null
}

fun renameProject(root: File, old: String, newName: String): String? {
    val n = newName.trim()
    if (!validName(n)) return "Invalid name"
    val src = File(root, old)
    val dst = File(root, n)
    if (dst.exists()) return "A project named '$n' already exists"
    if (!src.renameTo(dst)) return "Rename failed"
    try {
        val m = File(dst, ".project.json")
        if (m.exists()) { val j = JSONObject(m.readText()); j.put("name", n); m.writeText(j.toString()) }
    } catch (_: Exception) {}
    return null
}

private fun mimeFor(name: String): String =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "text/plain"

private fun copyRec(ctx: Context, src: File, dir: DocumentFile): Int {
    var n = 0
    src.listFiles()?.forEach { f ->
        if (f.isDirectory) {
            dir.createDirectory(f.name)?.let { n += copyRec(ctx, f, it) }
        } else {
            val d = dir.createFile(mimeFor(f.name), f.name)
            if (d != null) {
                ctx.contentResolver.openOutputStream(d.uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
                n++
            }
        }
    }
    return n
}

fun exportProject(ctx: Context, src: File, tree: Uri): String {
    val root = DocumentFile.fromTreeUri(ctx, tree) ?: return "Cannot open that folder"
    if (!root.canWrite()) return "No write permission for that folder"
    var name = src.name
    var k = 1
    while (root.findFile(name) != null) { name = "${src.name}_$k"; k++ }
    val dir = root.createDirectory(name) ?: return "Could not create '$name' in that folder"
    return try { "Exported ${copyRec(ctx, src, dir)} files to $name" } catch (e: Exception) { "Export failed: ${e.message}" }
}

@Composable
fun ProjectsScreen(state: AppState) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val items = remember(tick) { loadProjects(state.projectsDir) }
    var showCreate by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Proj?>(null) }
    var deleting by remember { mutableStateOf<Proj?>(null) }
    var exporting by remember { mutableStateOf<Proj?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val p = exporting
        exporting = null
        if (uri != null && p != null) toast(ctx, exportProject(ctx, p.dir, uri))
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sect("Workspace projects")
            Spacer(Modifier.weight(1f))
            HudButton("New", icon = Icons.Filled.Add, filled = true) { showCreate = true }
        }
        Text("Projects live inside the app and survive restarts. Export copies one to any folder on your phone.", color = C.muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        if (items.isEmpty()) Text("No projects yet. Tap New.", color = C.muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(items.size) { i ->
                val p = items[i]
                HudCard(Modifier.fillMaxWidth()) {
                    Text(p.dir.name, color = C.white, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("${p.type} - ${p.files} files" + if (state.activeProject == p.dir.name) "  (open)" else "", color = C.muted, fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HudButton("Open", filled = true) {
                            state.activeProject = p.dir.name
                            state.editorPath = null; state.editorText = ""; state.dirty = false
                            state.go(Screen.Editor)
                        }
                        HudButton("Rename") { renaming = p }
                        HudButton("Export") { exporting = p; picker.launch(null) }
                        HudButton("Delete", accent = C.amber) { deleting = p }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf("web") }
        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = C.panel, titleContentColor = C.white, textContentColor = C.white,
            title = { Text("New project") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, placeholder = { Text("project name") })
                    ChoiceRow(listOf("web" to "Web", "python" to "Python", "shell" to "Shell"), type) { type = it }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val e = createProject(state.projectsDir, name, type)
                    if (e != null) toast(ctx, e) else { tick++; showCreate = false; toast(ctx, "Project created") }
                }) { Text("Create", color = C.red) }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel", color = C.muted) } }
        )
    }
    renaming?.let { p ->
        NameDialog("Rename project", p.dir.name, onOk = { n ->
            val e = renameProject(state.projectsDir, p.dir.name, n)
            if (e != null) toast(ctx, e) else {
                if (state.activeProject == p.dir.name) { state.activeProject = n.trim(); state.editorPath = null; state.editorText = "" }
                tick++; renaming = null; toast(ctx, "Renamed")
            }
        }, onCancel = { renaming = null })
    }
    deleting?.let { p ->
        ConfirmDialog("Delete '${p.dir.name}'?", "All files inside this project will be removed.", onYes = {
            p.dir.deleteRecursively()
            if (state.activeProject == p.dir.name) { state.activeProject = null; state.editorPath = null; state.editorText = "" }
            tick++; deleting = null
        }, onNo = { deleting = null })
    }
}
