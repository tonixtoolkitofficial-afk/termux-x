package com.tonix.termuxx

import org.json.JSONArray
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

data class Tool(val name: String, val url: String, val path: String, val cmd: String, val added: Long)

object ToolStore {
    private fun file(ctx: android.content.Context) = File(ctx.filesDir, "tools.json")

    fun load(ctx: android.content.Context): List<Tool> = try {
        val a = JSONArray(file(ctx).readText())
        (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Tool(o.getString("name"), o.getString("url"), o.getString("path"), o.optString("cmd"), o.optLong("added"))
        }
    } catch (e: Exception) { emptyList() }

    fun save(ctx: android.content.Context, tools: List<Tool>) {
        val a = JSONArray()
        tools.forEach { a.put(JSONObject().put("name", it.name).put("url", it.url).put("path", it.path).put("cmd", it.cmd).put("added", it.added)) }
        file(ctx).writeText(a.toString())
    }

    fun normalizeUrl(raw: String): String? {
        var u = raw.trim()
        if (u.startsWith("github.com/")) u = "https://$u"
        if (!Regex("^https://[A-Za-z0-9._~%:@/-]+$").matches(u)) return null
        if (u.removePrefix("https://").split('/').size < 3) return null
        return u
    }

    fun nameFromUrl(u: String): String =
        u.trimEnd('/').substringAfterLast('/').removeSuffix(".git").replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "tool" }

    fun sq(s: String) = "'" + s.replace("'", "'\\''") + "'"

    fun runScript(sh: String): String = """#!$sh
url="${'$'}1"; dir="${'$'}2"; cmd="${'$'}3"
need() {
  command -v "${'$'}1" >/dev/null 2>&1 && return 0
  echo "[txx] installing ${'$'}2..."
  apt-get install -y -o Dpkg::Options::=--force-confdef -o Dpkg::Options::=--force-confold "${'$'}2" || pkg install -y "${'$'}2"
}
need git git
if [ ! -d "${'$'}dir/.git" ]; then
  echo "[txx] cloning ${'$'}url"
  mkdir -p "${'$'}(dirname "${'$'}dir")"
  git clone --depth 1 "${'$'}url" "${'$'}dir" || { echo "[txx] clone failed"; exit 1; }
else
  echo "[txx] already cloned: ${'$'}dir"
fi
cd "${'$'}dir" || exit 1
if [ -n "${'$'}cmd" ]; then echo "[txx] running: ${'$'}cmd"; eval "${'$'}cmd"; exit ${'$'}?; fi
name=${'$'}(basename "${'$'}dir")
if [ -f requirements.txt ] && ls *.py >/dev/null 2>&1; then need python python; pip install -r requirements.txt; fi
for f in run.sh start.sh "${'$'}name.sh" install.sh setup.sh; do
  if [ -f "${'$'}f" ]; then echo "[txx] running ${'$'}f"; bash "${'$'}f"; exit ${'$'}?; fi
done
for f in "${'$'}name.py" main.py app.py run.py ${'$'}(ls *.py 2>/dev/null | head -1); do
  if [ -n "${'$'}f" ] && [ -f "${'$'}f" ]; then need python python; echo "[txx] running ${'$'}f"; python "${'$'}f"; exit ${'$'}?; fi
done
if [ -f package.json ]; then need nodejs nodejs; echo "[txx] npm install && npm start"; npm install && npm start; exit ${'$'}?; fi
if [ -f Makefile ]; then echo "[txx] make"; make; exit ${'$'}?; fi
echo "[txx] no entry point found. Opening a shell in ${'$'}dir"
exec bash -l
"""
}

@Composable
fun ToolsScreen(state: AppState) {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var tools by remember { mutableStateOf(ToolStore.load(ctx)) }
    var adding by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Tool?>(null) }
    var removing by remember { mutableStateOf<Tool?>(null) }
    val toolsDir = File(Env.home(ctx), "tools")

    fun open(t: Tool, run: Boolean) {
        val before = state.sessions.size
        state.newTab(t.name)
        val s = state.sessions.getOrNull(state.current)
        if (s != null) {
            if (run) s.send("txx-run-tool ${ToolStore.sq(t.url)} ${ToolStore.sq(t.path)} ${ToolStore.sq(t.cmd)}")
            else s.send("cd ${ToolStore.sq(t.path)} 2>/dev/null || cd ~")
        }
        state.goRoot(Screen.Terminal)
        if (before == state.sessions.size) toast(ctx, "Could not open a terminal tab")
    }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sect("Your tools")
            Spacer(Modifier.weight(1f))
            HudButton("Add Your Tool Link", icon = Icons.Filled.Add, filled = true) { adding = true }
        }
        Text("Paste a GitHub repository link. Open Tool clones it (if needed), enters the folder and runs its entry point for you.", color = C.muted, fontSize = 12.sp)
        Spacer(Modifier.height(10.dp))
        if (tools.isEmpty()) Text("No tools yet.", color = C.muted)
        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tools.size) { i ->
                val t = tools[i]
                HudCard(Modifier.fillMaxWidth().clickable { picked = t }) {
                    Text(t.name, color = C.white, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text(t.url, color = C.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    Text(
                        (if (File(t.path, ".git").exists()) "cloned: " else "not cloned yet: ") + t.path.removePrefix(Env.home(ctx).absolutePath).let { "~$it" },
                        color = if (File(t.path, ".git").exists()) C.green else C.amber, fontSize = 11.sp
                    )
                    if (t.cmd.isNotEmpty()) Text("run: ${t.cmd}", color = C.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }

    if (adding) {
        var url by remember { mutableStateOf("") }
        var cmd by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { adding = false },
            containerColor = C.panel, titleContentColor = C.white, textContentColor = C.white,
            title = { Text("Add Your Tool Link") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = url, onValueChange = { url = it }, singleLine = true, placeholder = { Text("https://github.com/owner/repo") })
                    HudButton("Paste from clipboard") { clip.getText()?.text?.let { url = it.trim() } }
                    OutlinedTextField(value = cmd, onValueChange = { cmd = it }, singleLine = true, placeholder = { Text("run command (optional)") })
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val u = ToolStore.normalizeUrl(url)
                    if (u == null) toast(ctx, "That is not a valid GitHub repository link")
                    else {
                        val name = ToolStore.nameFromUrl(u)
                        if (tools.any { it.url == u }) toast(ctx, "Already added")
                        else {
                            val t = Tool(name, u, File(toolsDir, name).absolutePath, cmd.trim(), System.currentTimeMillis())
                            tools = tools + t
                            ToolStore.save(ctx, tools)
                            adding = false
                        }
                    }
                }) { Text("Save", color = C.red) }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel", color = C.muted) } }
        )
    }
    picked?.let { t ->
        AlertDialog(
            onDismissRequest = { picked = null },
            containerColor = C.panel, titleContentColor = C.white, textContentColor = C.muted,
            title = { Text(t.name) },
            text = { Text(t.url) },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { picked = null; open(t, false) }) { Text("Open Terminal", color = C.white) }
                    TextButton(onClick = { picked = null; open(t, true) }) { Text("Open Tool", color = C.red) }
                }
            },
            dismissButton = { TextButton(onClick = { picked = null; removing = t }) { Text("Remove", color = C.amber) } }
        )
    }
    removing?.let { t ->
        ConfirmDialog("Remove ${t.name}?", "Only the shortcut is removed. Cloned files stay in ~/tools.", onYes = {
            tools = tools.filter { it.url != t.url }
            ToolStore.save(ctx, tools); removing = null
        }, onNo = { removing = null })
    }
}
