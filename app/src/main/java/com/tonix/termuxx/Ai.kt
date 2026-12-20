package com.tonix.termuxx

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.*
import androidx.compose.foundation.text.selection.SelectionContainer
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

val MODEL_PRESETS = listOf(
    "gemini-3.5-flash" to "Gemini 3.5",
    "gemini-2.5-flash" to "2.5 Flash",
    "gemini-2.5-pro" to "2.5 Pro",
    "gemini-2.0-flash" to "2.0 Flash"
)

object Gemini {
    const val SYSTEM = "You are the built-in assistant of TERMUX X, a mobile terminal for developers and security students. " +
        "Be concise. Explain commands and errors, suggest fixes, give short snippets. Assume authorized, educational use only."

    private fun thinking(model: String): JSONObject? = when {
        model.startsWith("gemini-3") -> JSONObject().put("thinkingLevel", "minimal")
        model.startsWith("gemini-2.5") && model.contains("flash") -> JSONObject().put("thinkingBudget", 0)
        else -> null
    }

    private fun errorFor(code: Int, txt: String, model: String): String = when {
        code == 400 && txt.contains("API key", true) -> "Invalid API key. Check it in Settings > AI."
        code == 401 || code == 403 -> "Key rejected (HTTP $code). Check the key and that it can use this model."
        code == 404 -> "Model '$model' not found. Pick another model in Settings > AI."
        code == 429 -> "Rate limited (HTTP 429). Wait a moment and try again."
        else -> "HTTP $code: ${txt.take(200)}"
    }

    /** Streams the reply token by token (fast first response). Returns null on success, else an error text. */
    fun stream(key: String, model: String, history: List<Pair<Boolean, String>>, onChunk: (String) -> Unit, fast: Boolean = true): String? {
        if (key.isBlank()) return "No API key yet. Add your Gemini key in Settings > AI."
        try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:streamGenerateContent?alt=sse")
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 60000
            c.useCaches = false
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.setRequestProperty("Accept-Encoding", "identity")
            c.doOutput = true
            val contents = JSONArray()
            for ((mine, t) in history.takeLast(8)) {
                contents.put(JSONObject().put("role", if (mine) "user" else "model").put("parts", JSONArray().put(JSONObject().put("text", t))))
            }
            val gen = JSONObject().put("maxOutputTokens", 1024)
            if (fast) thinking(model)?.let { gen.put("thinkingConfig", it) }
            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
                .put("contents", contents)
                .put("generationConfig", gen)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                val txt = c.errorStream?.bufferedReader()?.readText() ?: ""
                if (code == 400 && fast && txt.contains("think", true)) return stream(key, model, history, onChunk, false)
                return errorFor(code, txt, model)
            }
            var got = false
            c.inputStream.bufferedReader().use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val j = line.removePrefix("data:").trim()
                    if (j.isEmpty() || j == "[DONE]") continue
                    try {
                        val parts = JSONObject(j).optJSONArray("candidates")?.optJSONObject(0)
                            ?.optJSONObject("content")?.optJSONArray("parts") ?: continue
                        for (i in 0 until parts.length()) {
                            val t = parts.getJSONObject(i).optString("text", "")
                            if (t.isNotEmpty()) { got = true; onChunk(t) }
                        }
                    } catch (_: Exception) {}
                }
            }
            return if (got) null else "The model returned no text (the answer may have been blocked)."
        } catch (e: Exception) {
            return "Network error: ${e.message}"
        }
    }

    fun ask(key: String, model: String, prompt: String): Pair<Boolean, String> {
        if (key.isBlank()) return false to "No API key yet. Add your Gemini key in Settings > AI."
        return try {
            val url = URL("https://generativelanguage.googleapis.com/v1beta/models/${model.trim()}:generateContent")
            val c = url.openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 15000
            c.readTimeout = 60000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            c.doOutput = true
            val body = JSONObject()
                .put("system_instruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", SYSTEM))))
                .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
                .put("generationConfig", JSONObject().put("maxOutputTokens", 1024))
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val txt = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: ""
            when {
                code in 200..299 -> try {
                    true to JSONObject(txt).getJSONArray("candidates").getJSONObject(0)
                        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                } catch (e: Exception) { false to "The model returned no text (the answer may have been blocked)." }
                code == 400 && txt.contains("API key", true) -> false to "Invalid API key. Check it in Settings > AI."
                code == 401 || code == 403 -> false to "Key rejected (HTTP $code). Check the key and that it can use this model."
                code == 404 -> false to "Model '$model' not found. Change the model name in Settings > AI."
                code == 429 -> false to "Rate limited (HTTP 429). Wait a moment and try again."
                else -> false to "HTTP $code: ${txt.take(200)}"
            }
        } catch (e: Exception) { false to "Network error: ${e.message}" }
    }
}

class Msg(val mine: Boolean, text: String, error: Boolean = false) {
    var text by mutableStateOf(text)
    var error by mutableStateOf(error)
}

@Composable
fun AiScreen(state: AppState) {
    val s = state.settings
    val scope = rememberCoroutineScope()
    val msgs = remember { mutableStateListOf<Msg>() }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var attach by remember { mutableStateOf(false) }

    val main = remember { Handler(Looper.getMainLooper()) }
    val list = rememberLazyListState()

    fun send(q: String) {
        if (q.isBlank() || busy) return
        var prompt = q
        if (attach) {
            val tail = state.sessions.getOrNull(state.current)?.emu?.tailText(60)?.takeLast(4000) ?: ""
            prompt = "Terminal output (last lines):\n$tail\n\nQuestion: $q"
        }
        msgs.add(Msg(true, q))
        val reply = Msg(false, "")
        msgs.add(reply)
        val hist = ArrayList<Pair<Boolean, String>>()
        for ((i, m) in msgs.withIndex()) {
            if (m === reply || m.error) continue
            hist.add(m.mine to (if (i == msgs.size - 2) prompt else m.text))
        }
        busy = true
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                Gemini.stream(s.apiKey.value, s.model.value, hist, { chunk -> main.post { reply.text += chunk } })
            }
            if (err != null) {
                if (reply.text.isEmpty()) { reply.text = err; reply.error = true } else reply.text += "\n\n[" + err + "]"
            }
            busy = false
        }
    }
    LaunchedEffect(msgs.size, msgs.lastOrNull()?.text?.length) {
        if (msgs.isNotEmpty()) list.scrollToItem(msgs.size - 1)
    }
    LaunchedEffect(Unit) {
        if (state.aiPrompt.isNotBlank()) { val p = state.aiPrompt; state.aiPrompt = ""; send(p) }
    }

    Column(Modifier.fillMaxSize().padding(10.dp)) {
        if (s.apiKey.value.isEmpty()) {
            HudCard(Modifier.fillMaxWidth(), accent = C.amber) {
                Text("No Gemini key set. Open Settings > AI to add one.", color = C.amber, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                HudButton("Open Settings") { state.go(Screen.Settings) }
            }
            Spacer(Modifier.height(8.dp))
        }
        ChoiceRow(MODEL_PRESETS, s.model.value) { s.model.set(it) }
        Spacer(Modifier.height(8.dp))
        LazyColumn(state = list, modifier = Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (msgs.isEmpty()) item { Text("Ask about a command, an error or a security concept. Turn on 'Attach terminal' to include recent output.", color = C.muted, fontSize = 13.sp) }
            items(msgs.size) { i ->
                val m = msgs[i]
                HudCard(Modifier.fillMaxWidth(), accent = if (m.error) C.amber else if (m.mine) C.redDim else C.red, pad = 10.dp) {
                    SelectionContainer {
                        Text(if (m.text.isEmpty()) "..." else m.text, color = if (m.error) C.amber else C.white, fontSize = 14.sp)
                    }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            HudButton("Attach terminal", filled = attach) { attach = !attach }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it }, modifier = Modifier.weight(1f),
                placeholder = { Text("Ask anything...") }, maxLines = 4
            )
            IconButton(onClick = { val q = input; input = ""; send(q) }) { Icon(Icons.Filled.Send, "Send", tint = C.red) }
        }
    }
}
