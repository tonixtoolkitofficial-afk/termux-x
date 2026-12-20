package com.tonix.termuxx

import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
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

fun listRel(dir: File): List<String> =
    dir.walkTopDown().maxDepth(4).filter { it.isFile && !it.name.startsWith(".") }
        .map { it.relativeTo(dir).path }.sorted().toList()

fun safeFile(dir: File, rel: String): File? {
    val f = File(dir, rel)
    return if (f.canonicalPath.startsWith(dir.canonicalPath + File.separator)) f else null
}

fun extOf(p: String?): String = p?.substringAfterLast('.', "")?.lowercase() ?: ""

fun createFile(dir: File, name: String): String? {
    val rel = name.trim()
    if (rel.isEmpty() || rel.startsWith(".") || rel.contains("..")) return "Invalid file name"
    val f = safeFile(dir, rel) ?: return "Invalid path"
    if (f.exists()) return "File already exists"
    return try { f.parentFile?.mkdirs(); f.createNewFile(); null } catch (e: Exception) { e.message ?: "Cannot create file" }
}

fun runCmdFor(rel: String): String? = when (extOf(rel)) {
    "py" -> "python '$rel'"
    "sh" -> "sh '$rel'"
    "js" -> "node '$rel'"
    "php" -> "php '$rel'"
    else -> null
}

fun currentHtml(state: AppState, dir: File): String {
    if (extOf(state.editorPath) in listOf("html", "htm")) return state.editorText
    val idx = File(dir, "index.html")
    return if (idx.exists()) idx.readText() else "<p style='font-family:sans-serif'>Open an .html file to preview it.</p>"
}

const val HOT_SCRIPT = "<script>(function(){var v=null;function c(){fetch('/__txx_ver',{cache:'no-store'}).then(function(r){return r.text();}).then(function(t){if(v===null){v=t;}else if(v!==t){location.reload();}}).catch(function(){});}setInterval(c,700);c();})();</script>"

class StaticServer(private val hot: Boolean) {
    private var ss: ServerSocket? = null
    var url by mutableStateOf("")
    var root: File? = null

    fun start(root: File, lan: Boolean, ip: String, port: Int = 8080): String? {
        stop()
        return try {
            val sock = ServerSocket(port, 20, if (lan) null else InetAddress.getByName("127.0.0.1"))
            ss = sock
            this.root = root
            url = "http://" + (if (lan) ip else "127.0.0.1") + ":" + sock.localPort
            Thread {
                while (!sock.isClosed) {
                    try { val c = sock.accept(); Thread { handle(c, root) }.start() } catch (_: Exception) { break }
                }
            }.start()
            null
        } catch (e: Exception) { e.message ?: "Could not start server" }
    }

    fun stop() { try { ss?.close() } catch (_: Exception) {}; ss = null; url = ""; root = null }

    private fun version(root: File): Long {
        var latest = 0L
        var n = 0
        root.walkTopDown().maxDepth(5).forEach { if (it.isFile && !it.name.startsWith(".")) { n++; if (it.lastModified() > latest) latest = it.lastModified() } }
        return latest * 31 + n
    }

    private fun mime(n: String) = when (n.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css"
        "js" -> "application/javascript"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        else -> "text/plain; charset=utf-8"
    }

    private fun handle(c: Socket, root: File) {
        c.use {
            try {
                val r = BufferedReader(InputStreamReader(c.getInputStream()))
                val line = r.readLine() ?: return
                val raw = line.split(" ").getOrNull(1) ?: "/"
                val path = URLDecoder.decode(raw.substringBefore('?'), "UTF-8")
                var f = File(root, path.trimStart('/'))
                if (f.isDirectory) f = File(f, "index.html")
                val out = c.getOutputStream()
                if (path == "/__txx_ver") {
                    val vb = version(root).toString().toByteArray()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/plain\r\nCache-Control: no-store\r\nContent-Length: ${vb.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(vb); out.flush()
                    return
                }
                val ok = f.isFile && !f.name.startsWith(".") &&
                    f.canonicalPath.startsWith(root.canonicalPath + File.separator)
                if (!ok) {
                    val body = "404 Not Found".toByteArray()
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(body)
                } else if (hot && (f.extension.lowercase() == "html" || f.extension.lowercase() == "htm")) {
                    var html = f.readText()
                    html = if (html.contains("</body>", true)) html.replaceFirst(Regex("</body>", RegexOption.IGNORE_CASE), Regex.escapeReplacement(HOT_SCRIPT + "</body>")) else html + HOT_SCRIPT
                    val hb = html.toByteArray()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Length: ${hb.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(hb)
                } else {
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: ${mime(f.name)}\r\nContent-Length: ${f.length()}\r\nConnection: close\r\n\r\n".toByteArray())
                    f.inputStream().use { it.copyTo(out) }
                }
                out.flush()
            } catch (_: Exception) {}
        }
    }
}

val LocalServer = StaticServer(false)
val PreviewServer = StaticServer(true)

class Highlighter(private val ext: String, private val base: Color, private val p: Palette) : VisualTransformation {
    companion object {
        val kw = Regex("\\b(function|const|let|var|return|if|else|elif|for|while|do|class|new|import|from|def|in|and|or|not|True|False|None|null|true|false|echo|fi|then|done|case|esac|export|async|await|try|catch|except|finally|print|public|private|use|require)\\b")
        val num = Regex("\\b\\d+(\\.\\d+)?\\b")
        val str = Regex("\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])*'")
        val tag = Regex("</?[a-zA-Z][\\w-]*|/?>")
        val cLine = Regex("//[^\\n]*")
        val cBlock = Regex("/\\*[\\s\\S]*?\\*/")
        val hashLine = Regex("#[^\\n]*")
        val htmlC = Regex("<!--[\\s\\S]*?-->")
    }

    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        val b = AnnotatedString.Builder(src)
        b.addStyle(SpanStyle(color = base), 0, src.length)
        fun mark(r: Regex, c: Color) { r.findAll(src).forEach { b.addStyle(SpanStyle(color = c), it.range.first, it.range.last + 1) } }
        if (src.length < 60_000) {
            when (ext) {
                "html", "htm" -> { mark(num, p.num); mark(tag, p.tag); mark(str, p.str); mark(htmlC, p.com) }
                "css" -> { mark(num, p.num); mark(str, p.str); mark(cBlock, p.com) }
                "js", "ts", "json" -> { mark(kw, p.kw); mark(num, p.num); mark(str, p.str); mark(cLine, p.com); mark(cBlock, p.com) }
                "py", "sh", "rb", "yml", "yaml" -> { mark(kw, p.kw); mark(num, p.num); mark(str, p.str); mark(hashLine, p.com) }
                "php" -> { mark(kw, p.kw); mark(num, p.num); mark(str, p.str); mark(cLine, p.com); mark(hashLine, p.com); mark(cBlock, p.com) }
            }
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}

fun previewRel(state: AppState, dir: File): String {
    val p = state.editorPath
    if (p != null && extOf(p) in listOf("html", "htm")) return p
    return if (File(dir, "index.html").exists()) "index.html" else ""
}

@Composable
fun PreviewPane(dir: File, rel: String, fallbackHtml: String) {
    var base by remember(dir.absolutePath) { mutableStateOf("") }
    LaunchedEffect(dir.absolutePath) {
        if (PreviewServer.root?.absolutePath != dir.absolutePath || PreviewServer.url.isEmpty()) {
            val err = withContext(Dispatchers.IO) { PreviewServer.start(dir, false, "", 0) }
            base = if (err == null) PreviewServer.url else ""
        } else base = PreviewServer.url
    }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.allowFileAccess = true
                settings.domStorageEnabled = true
                setBackgroundColor(android.graphics.Color.WHITE)
                webViewClient = WebViewClient()
            }
        },
        update = { w ->
            if (base.isNotEmpty() && rel.isNotEmpty()) {
                val target = "$base/$rel"
                if (w.tag != target) { w.tag = target; w.loadUrl(target) }
            } else if (rel.isEmpty() && w.tag != fallbackHtml) {
                w.tag = fallbackHtml
                w.loadDataWithBaseURL("file://" + dir.absolutePath + "/", fallbackHtml, "text/html", "utf-8", null)
            }
        }
    )
}

@Composable
fun EditorField(state: AppState, tfv: TextFieldValue, onChange: (TextFieldValue) -> Unit) {
    val s = state.settings
    val col = textColorOf(s.textColor.value)
    val vt = remember(state.editorPath, s.textColor.value, s.syntax.value, C.accentName) {
        Highlighter(extOf(state.editorPath), col, paletteOf(s.syntax.value))
    }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp)) {
        BasicTextField(
            value = tfv, onValueChange = onChange,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 500.dp),
            textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = s.fontSize.value.sp, color = col),
            cursorBrush = SolidColor(C.red), visualTransformation = vt,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false)
        )
    }
}

@Composable
fun EditorScreen(state: AppState) {
    val proj = state.activeProject
    val dir = proj?.let { File(state.projectsDir, it) }
    if (dir == null || !dir.isDirectory) {
        LaunchedEffect(Unit) {
            val existing = state.projectsDir.listFiles()?.filter { it.isDirectory }?.minByOrNull { it.name.lowercase() }
            val name = existing?.name ?: if (createProject(state.projectsDir, "my-site", "web") == null) "my-site" else null
            if (name != null) { state.activeProject = name; state.editorPath = null; state.editorText = ""; state.dirty = false }
        }
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No project open", color = C.white, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            HudButton("Open projects", icon = Icons.Filled.Folder, filled = true) { state.go(Screen.Projects) }
        }
    } else EditorBody(state, dir)
}

@Composable
fun EditorBody(state: AppState, dir: File) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var files by remember(dir.name) { mutableStateOf(listRel(dir)) }
    var preview by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var dlg by remember { mutableStateOf("") }
    var tfv by remember { mutableStateOf(TextFieldValue(state.editorText)) }
    var previewHtml by remember { mutableStateOf("") }

    fun save() {
        val p = state.editorPath ?: return
        if (!state.dirty) return
        try { safeFile(dir, p)?.writeText(state.editorText); state.dirty = false }
        catch (e: Exception) { toast(ctx, "Save failed: ${e.message}") }
    }
    fun open(rel: String) {
        save()
        val f = safeFile(dir, rel) ?: return
        val t = try { if (f.length() > 2_000_000) "File too large to edit here" else f.readText() } catch (e: Exception) { "" }
        state.editorPath = rel; state.editorText = t; state.dirty = false
        tfv = TextFieldValue(t)
    }
    LaunchedEffect(dir.name) {
        if (state.editorPath == null) {
            val first = files.firstOrNull { it == "index.html" || it == "main.py" || it == "run.sh" } ?: files.firstOrNull()
            if (first != null) open(first)
        } else tfv = TextFieldValue(state.editorText)
    }
    DisposableEffect(Unit) { onDispose { save() } }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 640.dp
        LaunchedEffect(state.editorText, preview, wide) {
            if (preview || wide) { delay(400); save(); previewHtml = currentHtml(state, dir) }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(dir.name, color = C.white, fontWeight = FontWeight.Bold)
                    Text((state.editorPath ?: "no file") + (if (state.dirty) " *" else ""), color = C.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
                IconButton(onClick = { save(); toast(ctx, "Saved") }) {
                    Icon(Icons.Filled.Save, "Save", tint = if (state.dirty) C.amber else C.white)
                }
                if (!wide) {
                    IconButton(onClick = { save(); previewHtml = currentHtml(state, dir); preview = !preview }) {
                        Icon(if (preview) Icons.Filled.Code else Icons.Filled.PlayArrow, "Preview", tint = C.red)
                    }
                }
                Box {
                    IconButton(onClick = { more = true }) { Icon(Icons.Filled.MoreVert, "More", tint = C.white) }
                    DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                        DropdownMenuItem(text = { Text("Copy all") }, onClick = { more = false; clip.setText(AnnotatedString(state.editorText)); toast(ctx, "Copied") })
                        DropdownMenuItem(text = { Text("Paste") }, onClick = {
                            more = false
                            val t = clip.getText()?.text
                            if (t != null) {
                                val sel = tfv.selection
                                val n = tfv.text.replaceRange(sel.min, sel.max, t)
                                tfv = TextFieldValue(n, TextRange(sel.min + t.length))
                                state.editorText = n; state.dirty = true
                            }
                        })
                        DropdownMenuItem(text = { Text("New file") }, onClick = { more = false; dlg = "new" })
                        DropdownMenuItem(text = { Text("Rename file") }, onClick = { more = false; if (state.editorPath != null) dlg = "rename" })
                        DropdownMenuItem(text = { Text("Delete file") }, onClick = { more = false; if (state.editorPath != null) dlg = "delete" })
                        DropdownMenuItem(text = { Text("Run in terminal") }, onClick = {
                            more = false; save()
                            val c = state.editorPath?.let { runCmdFor(it) }
                            if (c == null) toast(ctx, "No runner for this file type")
                            else state.runInTerminal("cd '${dir.absolutePath}' && $c")
                        })
                        DropdownMenuItem(text = { Text("Serve on this phone (:8080)") }, onClick = {
                            more = false; save()
                            val e = LocalServer.start(dir, false, "")
                            toast(ctx, e ?: "Serving at ${LocalServer.url}")
                        })
                        DropdownMenuItem(text = { Text("Serve on LAN (:8080)") }, onClick = {
                            more = false; save()
                            val e = LocalServer.start(dir, true, readNet(ctx).ip)
                            toast(ctx, e ?: "Serving at ${LocalServer.url} (visible to your network)")
                        })
                        DropdownMenuItem(text = { Text("Stop server") }, onClick = { more = false; LocalServer.stop(); toast(ctx, "Server stopped") })
                    }
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                items(files.size) { i ->
                    val f = files[i]
                    val sel = f == state.editorPath
                    val shape = RoundedCornerShape(8.dp)
                    Box(
                        Modifier.clip(shape).background(if (sel) C.redDim.copy(alpha = .5f) else C.panel2)
                            .border(1.dp, if (sel) C.red else C.redDim.copy(alpha = .4f), shape)
                            .clickable { open(f) }.padding(horizontal = 10.dp, vertical = 8.dp)
                    ) { Text(f, color = C.white, fontSize = 12.sp, fontFamily = FontFamily.Monospace) }
                }
                item { IconButton(onClick = { dlg = "new" }) { Icon(Icons.Filled.NoteAdd, "New file", tint = C.red) } }
            }
            if (LocalServer.url.isNotEmpty()) {
                Text("Serving: ${LocalServer.url}", color = C.green, fontSize = 11.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(horizontal = 10.dp))
            }
            val onChange: (TextFieldValue) -> Unit = { n ->
                tfv = n
                if (n.text != state.editorText) { state.editorText = n.text; state.dirty = true }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (wide) {
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxHeight()) { EditorField(state, tfv, onChange) }
                        Box(Modifier.weight(1f).fillMaxHeight()) { PreviewPane(dir, previewRel(state, dir), previewHtml) }
                    }
                } else if (preview) PreviewPane(dir, previewRel(state, dir), previewHtml) else EditorField(state, tfv, onChange)
            }
        }
    }

    if (dlg == "new") {
        NameDialog("New file", "", "e.g. app.js or css/site.css", onOk = { n ->
            val e = createFile(dir, n)
            if (e != null) toast(ctx, e) else { files = listRel(dir); open(n.trim()) }
            dlg = ""
        }, onCancel = { dlg = "" })
    }
    if (dlg == "rename") {
        val old = state.editorPath ?: ""
        NameDialog("Rename file", old, onOk = { n ->
            val src = safeFile(dir, old)
            val dst = safeFile(dir, n.trim())
            if (src == null || dst == null || n.isBlank() || n.trim().startsWith(".")) toast(ctx, "Invalid name")
            else if (dst.exists()) toast(ctx, "A file with that name exists")
            else { save(); dst.parentFile?.mkdirs(); src.renameTo(dst); state.editorPath = n.trim(); files = listRel(dir) }
            dlg = ""
        }, onCancel = { dlg = "" })
    }
    if (dlg == "delete") {
        ConfirmDialog("Delete ${state.editorPath}?", "This cannot be undone.", onYes = {
            state.editorPath?.let { safeFile(dir, it)?.delete() }
            state.editorPath = null; state.editorText = ""; state.dirty = false; tfv = TextFieldValue("")
            files = listRel(dir)
            files.firstOrNull()?.let { open(it) }
            dlg = ""
        }, onNo = { dlg = "" })
    }
}
