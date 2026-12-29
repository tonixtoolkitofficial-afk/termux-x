package com.tonix.termuxx

import android.content.Context
import org.json.JSONArray
import java.io.File
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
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
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.input.*
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay

// ---------------- Storage model ----------------
// Notes live under filesDir/notepad. One optional level of folders, exactly like Projects.
// Every note is a plain .txt file; its full on-disk text is also its tab content, so
// nothing about tab count or text length is capped anywhere in this file.

fun notepadRoot(ctx: Context): File = File(ctx.filesDir, "notepad").also { it.mkdirs() }

data class NoteFolder(val dir: File)
data class Note(val file: File, val rel: String)

sealed class NoteResult
data class NoteOk(val rel: String) : NoteResult()
data class NoteErr(val msg: String) : NoteResult()

fun validNoteName(n: String) =
    n.isNotBlank() && n.length <= 80 && !n.contains('/') && !n.contains('\\') && !n.startsWith(".")

fun listNoteFolders(root: File): List<NoteFolder> =
    (root.listFiles() ?: emptyArray()).filter { it.isDirectory }
        .sortedBy { it.name.lowercase() }.map { NoteFolder(it) }

fun createNoteFolder(root: File, name: String): String? {
    val n = name.trim()
    if (!validName(n)) return "Invalid folder name"
    val d = File(root, n)
    if (d.exists()) return "A folder named '$n' already exists"
    return if (d.mkdirs()) null else "Could not create the folder"
}

fun renameNoteFolder(root: File, old: String, newName: String): String? {
    val n = newName.trim()
    if (!validName(n)) return "Invalid folder name"
    val src = File(root, old)
    val dst = File(root, n)
    if (dst.exists()) return "A folder named '$n' already exists"
    return if (src.renameTo(dst)) null else "Rename failed"
}

fun relFor(folder: String?, fileName: String): String = if (folder == null) fileName else "$folder/$fileName"

fun listNotes(root: File, folder: String?): List<Note> {
    val dir = if (folder == null) root else File(root, folder)
    if (!dir.isDirectory) return emptyList()
    return (dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") } ?: emptyArray())
        .sortedByDescending { it.lastModified() }
        .map { Note(it, relFor(folder, it.name)) }
}

fun notePreview(f: File): String = try {
    f.readText().lineSequence().firstOrNull { it.isNotBlank() }?.trim()?.take(60) ?: "Empty note"
} catch (_: Exception) { "" }

fun createNote(root: File, folder: String?, title: String): NoteResult {
    val t = title.trim().ifEmpty { "Untitled" }
    if (!validNoteName(t)) return NoteErr("Invalid name")
    val dir = if (folder == null) root else File(root, folder).also { it.mkdirs() }
    var fname = "$t.txt"
    var f = File(dir, fname)
    var k = 1
    while (f.exists()) { fname = "$t ($k).txt"; k++; f = File(dir, fname) }
    return try {
        f.createNewFile()
        NoteOk(relFor(folder, fname))
    } catch (e: Exception) { NoteErr(e.message ?: "Could not create note") }
}

fun renameNote(root: File, rel: String, newTitle: String): NoteResult {
    val t = newTitle.trim()
    if (!validNoteName(t)) return NoteErr("Invalid name")
    val src = File(root, rel)
    if (!src.isFile) return NoteErr("Note not found")
    val dir = src.parentFile ?: root
    val dst = File(dir, "$t.txt")
    if (dst.exists() && dst.canonicalPath != src.canonicalPath) return NoteErr("A note named '$t' already exists")
    if (!src.renameTo(dst)) return NoteErr("Rename failed")
    val folder = dst.parentFile?.takeIf { it != root }?.name
    return NoteOk(relFor(folder, dst.name))
}

// ---------------- Persistence: which tabs are open survives app restarts ----------------

class NotepadStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("notepad_state", Context.MODE_PRIVATE)

    fun openTabs(): List<String> {
        val raw = sp.getString("open_tabs", "[]") ?: "[]"
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.getString(it) }
        } catch (_: Exception) { emptyList() }
    }

    fun saveOpenTabs(tabs: List<String>) {
        val a = JSONArray()
        tabs.forEach { a.put(it) }
        sp.edit().putString("open_tabs", a.toString()).apply()
    }

    fun activeTab(): Int = sp.getInt("active_tab", 0)
    fun saveActiveTab(i: Int) { sp.edit().putInt("active_tab", i).apply() }
    fun currentFolder(): String = sp.getString("current_folder", "") ?: ""
    fun saveCurrentFolder(f: String) { sp.edit().putString("current_folder", f).apply() }
}

// ---------------- In-memory view model (tabs + unsaved text live here) ----------------

class NotepadVM(private val root: File, private val store: NotepadStore) {
    val tabs = mutableStateListOf<String>()
    var active by mutableIntStateOf(0)
    val texts = mutableStateMapOf<String, TextFieldValue>()
    val dirty = mutableStateMapOf<String, Boolean>()
    var folder: String? by mutableStateOf(null)

    init {
        folder = store.currentFolder().ifEmpty { null }
        store.openTabs().filter { File(root, it).isFile }.forEach { rel ->
            tabs.add(rel)
            loadText(rel)
        }
        active = if (tabs.isEmpty()) 0 else store.activeTab().coerceIn(0, tabs.lastIndex)
    }

    private fun loadText(rel: String) {
        val f = File(root, rel)
        texts[rel] = TextFieldValue(try { f.readText() } catch (_: Exception) { "" })
        dirty[rel] = false
    }

    private fun persistTabs() { store.saveOpenTabs(tabs.toList()); store.saveActiveTab(active) }

    fun pickFolder(f: String?) { folder = f; store.saveCurrentFolder(f ?: "") }

    /** No cap here: a note already open is just reselected, any other note becomes a new tab. */
    fun openNote(rel: String) {
        if (!tabs.contains(rel)) { tabs.add(rel); loadText(rel) }
        active = tabs.indexOf(rel)
        persistTabs()
    }

    fun selectTab(i: Int) { active = i; persistTabs() }

    fun closeTab(rel: String) {
        save(rel)
        val i = tabs.indexOf(rel)
        if (i < 0) return
        tabs.removeAt(i)
        texts.remove(rel); dirty.remove(rel)
        active = if (tabs.isEmpty()) 0 else active.coerceIn(0, tabs.lastIndex)
        persistTabs()
    }

    fun save(rel: String) {
        if (dirty[rel] != true) return
        val t = texts[rel]?.text ?: return
        try { File(root, rel).writeText(t); dirty[rel] = false } catch (_: Exception) {}
    }

    fun saveAll() { tabs.toList().forEach { save(it) } }

    fun onChange(rel: String, n: TextFieldValue) {
        val old = texts[rel]
        texts[rel] = n
        if (old == null || old.text != n.text) dirty[rel] = true
    }

    /** Keeps a tab's place and unsaved text when its underlying note is renamed or its folder is renamed. */
    fun renameTab(oldRel: String, newRel: String) {
        val i = tabs.indexOf(oldRel)
        if (i >= 0) tabs[i] = newRel
        texts[newRel] = texts.remove(oldRel) ?: TextFieldValue("")
        dirty[newRel] = dirty.remove(oldRel) ?: false
        persistTabs()
    }

    fun closeAllIn(folderName: String) {
        tabs.toList().forEach { rel -> if (rel.startsWith("$folderName/")) closeTab(rel) }
    }

    fun renameFolderInTabs(oldFolder: String, newFolder: String) {
        tabs.toList().forEach { rel ->
            if (rel.startsWith("$oldFolder/")) renameTab(rel, newFolder + rel.removePrefix(oldFolder))
        }
    }
}

// ---------------- UI ----------------

@Composable
fun NotepadScreen(state: AppState) {
    val ctx = LocalContext.current
    val root = remember { notepadRoot(ctx) }
    val store = remember { NotepadStore(ctx) }
    val vm = remember { NotepadVM(root, store) }
    var tick by remember { mutableIntStateOf(0) }
    val folders = remember(tick) { listNoteFolders(root) }
    val notes = remember(vm.folder, tick) { listNotes(root, vm.folder) }
    var mode by remember { mutableStateOf(if (vm.tabs.isEmpty()) "browse" else "write") }

    var showNewFolder by remember { mutableStateOf(false) }
    var renamingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var deletingFolder by remember { mutableStateOf<NoteFolder?>(null) }
    var showNewNote by remember { mutableStateOf(false) }
    var renamingNote by remember { mutableStateOf<Note?>(null) }
    var deletingNote by remember { mutableStateOf<Note?>(null) }

    DisposableEffect(Unit) { onDispose { vm.saveAll() } }

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Sect("Notepad")
            Spacer(Modifier.weight(1f))
            HudButton("Notes", filled = mode == "browse") { vm.saveAll(); mode = "browse" }
            Spacer(Modifier.width(8.dp))
            HudButton("Write", filled = mode == "write", accent = if (vm.tabs.isEmpty()) C.muted else C.red) {
                if (vm.tabs.isNotEmpty()) mode = "write"
            }
        }
        Spacer(Modifier.height(10.dp))

        if (mode == "browse") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HudButton("All notes", filled = vm.folder == null) { vm.pickFolder(null) }
                folders.forEach { f ->
                    HudButton(f.dir.name, filled = vm.folder == f.dir.name) { vm.pickFolder(f.dir.name) }
                }
                HudButton("New folder", icon = Icons.Filled.CreateNewFolder) { showNewFolder = true }
            }
            vm.folder?.let { fname ->
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HudButton("Rename folder", icon = Icons.Filled.DriveFileRenameOutline) {
                        renamingFolder = folders.firstOrNull { it.dir.name == fname }
                    }
                    HudButton("Delete folder", icon = Icons.Filled.Delete, accent = C.amber) {
                        deletingFolder = folders.firstOrNull { it.dir.name == fname }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (notes.isEmpty()) "No notes yet" else "${notes.size} note(s)", color = C.muted, fontSize = 12.sp)
                Spacer(Modifier.weight(1f))
                HudButton("New note", icon = Icons.Filled.NoteAdd, filled = true) { showNewNote = true }
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notes.size) { i ->
                    val n = notes[i]
                    val isOpen = vm.tabs.contains(n.rel)
                    HudCard(Modifier.fillMaxWidth()) {
                        Text(n.file.nameWithoutExtension, color = C.white, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text(
                            notePreview(n.file) + if (isOpen) "  ·  open" else "",
                            color = C.muted, fontSize = 12.sp, maxLines = 1
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            HudButton(if (isOpen) "Switch to it" else "Open", filled = true) {
                                vm.openNote(n.rel); mode = "write"
                            }
                            HudButton("Rename", icon = Icons.Filled.DriveFileRenameOutline) { renamingNote = n }
                            HudButton("Delete", icon = Icons.Filled.Delete, accent = C.amber) { deletingNote = n }
                        }
                    }
                }
            }
        } else {
            NotepadWriteArea(vm)
        }
    }

    if (showNewFolder) {
        NameDialog("New folder", "", "folder name", onOk = { n ->
            val e = createNoteFolder(root, n)
            if (e != null) toast(ctx, e) else { tick++; showNewFolder = false }
        }, onCancel = { showNewFolder = false })
    }
    renamingFolder?.let { f ->
        NameDialog("Rename folder", f.dir.name, onOk = { n ->
            val newName = n.trim()
            val e = renameNoteFolder(root, f.dir.name, newName)
            if (e != null) toast(ctx, e) else {
                vm.renameFolderInTabs(f.dir.name, newName)
                vm.pickFolder(newName)
                tick++; renamingFolder = null
            }
        }, onCancel = { renamingFolder = null })
    }
    deletingFolder?.let { f ->
        ConfirmDialog("Delete folder '${f.dir.name}'?", "All notes inside it will be removed too.", onYes = {
            vm.closeAllIn(f.dir.name)
            f.dir.deleteRecursively()
            vm.pickFolder(null)
            tick++; deletingFolder = null
        }, onNo = { deletingFolder = null })
    }
    if (showNewNote) {
        NameDialog("New note", "", "note title", onOk = { n ->
            when (val r = createNote(root, vm.folder, n)) {
                is NoteErr -> toast(ctx, r.msg)
                is NoteOk -> { tick++; vm.openNote(r.rel); mode = "write"; showNewNote = false }
            }
        }, onCancel = { showNewNote = false })
    }
    renamingNote?.let { n ->
        NameDialog("Rename note", n.file.nameWithoutExtension, onOk = { t ->
            when (val r = renameNote(root, n.rel, t)) {
                is NoteErr -> toast(ctx, r.msg)
                is NoteOk -> {
                    if (vm.tabs.contains(n.rel)) vm.renameTab(n.rel, r.rel)
                    tick++; renamingNote = null
                }
            }
        }, onCancel = { renamingNote = null })
    }
    deletingNote?.let { n ->
        ConfirmDialog("Delete '${n.file.nameWithoutExtension}'?", "This cannot be undone.", onYes = {
            if (vm.tabs.contains(n.rel)) vm.closeTab(n.rel)
            n.file.delete()
            tick++; deletingNote = null
        }, onNo = { deletingNote = null })
    }
}

@Composable
fun NotepadWriteArea(vm: NotepadVM) {
    if (vm.tabs.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No notes open yet. Open one from \"Notes\".", color = C.muted, fontSize = 14.sp)
        }
        return
    }
    val ctx = LocalContext.current
    val activeRel = vm.tabs.getOrElse(vm.active) { vm.tabs.first() }
    val tfv = vm.texts[activeRel] ?: TextFieldValue("")

    // Debounced autosave: every keystroke restarts this delay, so writes settle ~0.5s after typing stops.
    LaunchedEffect(activeRel, tfv.text) {
        delay(500)
        vm.save(activeRel)
    }

    Column(Modifier.fillMaxSize()) {
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(vm.tabs.size) { i ->
                val rel = vm.tabs[i]
                val sel = i == vm.active
                val shape = RoundedCornerShape(8.dp)
                Row(
                    Modifier
                        .clip(shape)
                        .background(if (sel) C.redDim.copy(alpha = .5f) else C.panel2)
                        .border(1.dp, if (sel) C.red else C.redDim.copy(alpha = .4f), shape)
                        .clickable { vm.selectTab(i) }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(File(rel).nameWithoutExtension, color = C.white, fontSize = 12.sp, maxLines = 1)
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Filled.Close, "Close tab", tint = C.muted,
                        modifier = Modifier.size(14.dp).clickable { vm.closeTab(rel) }
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                activeRel + if (vm.dirty[activeRel] == true) "  ·  unsaved" else "  ·  saved",
                color = C.muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace, maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { vm.save(activeRel); toast(ctx, "Saved") }) {
                Icon(Icons.Filled.Save, "Save now", tint = if (vm.dirty[activeRel] == true) C.amber else C.muted)
            }
        }
        // No maxLines, no length check: as much text as the person wants to type or paste goes straight in.
        Box(
            Modifier.weight(1f).fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .background(C.panel2)
                .verticalScroll(rememberScrollState())
                .padding(10.dp)
        ) {
            BasicTextField(
                value = tfv,
                onValueChange = { vm.onChange(activeRel, it) },
                modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 400.dp),
                textStyle = TextStyle(fontSize = 15.sp, color = C.white, lineHeight = 21.sp),
                cursorBrush = SolidColor(C.red)
            )
        }
    }
}
