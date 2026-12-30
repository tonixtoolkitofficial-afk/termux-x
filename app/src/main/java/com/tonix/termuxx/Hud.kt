package com.tonix.termuxx

import android.app.Activity
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowCompat
import android.view.WindowManager
import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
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

private fun titleOf(s: Screen) = when (s) {
    Screen.Terminal -> "Terminal"
    Screen.Projects -> "Projects"
    Screen.Editor -> "Web Development"
    Screen.Notepad -> "Notepad"
    Screen.Graph -> "Network Graph"
    Screen.Wifi -> "Wi-Fi & Interfaces"
    Screen.Ai -> "AI Assistant"
    Screen.Tools -> "GitHub Tools"
    Screen.Settings -> "Settings"
    Screen.About -> "About"
}

@Composable
fun AppRoot(state: AppState) {
    val ctx = LocalContext.current
    var booted by remember { mutableStateOf(!state.settings.boot.value) }
    var unlocked by remember { mutableStateOf(state.settings.pin.value.isEmpty()) }
    var envReady by remember { mutableStateOf(Env.hasBootstrap(ctx) || state.settings.skipSetup.value) }
    LaunchedEffect(state.settings.secureScreen.value) {
        val w = (ctx as? Activity)?.window
        if (state.settings.secureScreen.value) w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    Box(Modifier.fillMaxSize().background(C.bg)) {
        val shellReady = booted && unlocked && envReady
        var revealRan by remember { mutableStateOf(false) }
        val stagger = state.settings.staggerLoad.value
        LaunchedEffect(shellReady) {
            if (shellReady && !revealRan) {
                if (stagger) {
                    Reveal.begin()
                    revealRan = true
                    Reveal.run { Sfx.edexRevealStages() }
                } else revealRan = true
            }
        }
        // "Preview load animation" lives here (app level) so leaving Settings can never cancel it halfway.
        LaunchedEffect(state.revealTrigger) {
            if (state.revealTrigger > 0 && shellReady && revealRan) {
                Sfx.stopEdex()
                Reveal.run { Sfx.edexRevealStages() }
            }
        }
        val hiddenBg = !booted || state.bootPreview || (shellReady && !revealRan && stagger)
        if (!hiddenBg) {
            Box(Modifier.fillMaxSize().rAlpha(0.3f, 0.9f)) {
                BackgroundLayer(state.settings)
                if (state.settings.edex.value && state.settings.grid.value && !state.fullscreen) {
                    DualGrid(state.settings.gridOpacity.value / 100f, state.settings.gridAnim.value)
                }
            }
        }
        Box(
            Modifier.fillMaxSize().systemBarsPadding().imePadding()
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        var travel = 0f
                        var go = true
                        while (go) {
                            val ev = awaitPointerEvent(PointerEventPass.Final)
                            val ch = ev.changes.firstOrNull()
                            if (ch == null) { go = false } else {
                                travel += (ch.position - ch.previousPosition).getDistance()
                                if (ch.changedToUp()) {
                                    go = false
                                    if (ch.isConsumed && travel < viewConfiguration.touchSlop * 2) Sfx.click()
                                } else if (!ch.pressed) go = false
                            }
                        }
                    }
                }
        ) {
        when {
            !booted -> {}
            !unlocked -> LockScreen(state.settings) { unlocked = true }
            !envReady -> SetupScreen(state) { envReady = true; if (state.sessions.isEmpty()) state.newTab() }
            else -> if (revealRan || !stagger) Shell(state)
        }
        }
        if (!booted) BootScreen(state.settings) { booted = true }
        if (state.bootPreview) BootScreen(state.settings) { state.bootPreview = false }
    }
}

@Composable
fun Shell(state: AppState) {
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val screen = state.stack.last()
    val immersive = state.fullscreen && screen == Screen.Terminal
    val hostCtx = LocalContext.current
    LaunchedEffect(drawer.isOpen) { if (drawer.isOpen) Sfx.nav() }
    // True full screen (like Termux): status bar + navigation bar hidden, swipe from the edge shows them briefly.
    LaunchedEffect(immersive) {
        val w = (hostCtx as? Activity)?.window ?: return@LaunchedEffect
        val c = WindowCompat.getInsetsController(w, w.decorView)
        if (immersive) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
        } else c.show(WindowInsetsCompat.Type.systemBars())
    }
    DisposableEffect(Unit) {
        onDispose {
            val w = (hostCtx as? Activity)?.window
            if (w != null) WindowCompat.getInsetsController(w, w.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
    }
    BackHandler(enabled = state.guardBack || immersive || drawer.isOpen || state.stack.size > 1) {
        if (state.guardBack) { /* an edge swipe during a long press must not navigate back or leave the app */ }
        else if (immersive) state.fullscreen = false
        else if (drawer.isOpen) scope.launch { drawer.close() } else state.back()
    }
    val dl = state.dangerLine
    if (dl != null) {
        ConfirmDialog("Dangerous command", "Run this?\n\n$dl", onYes = {
            state.dangerLine = null; state.dangerSession?.forceEnter()
        }, onNo = {
            state.dangerLine = null; state.dangerSession?.sendRaw("\u0015")
        })
    }
    IncomingDialog(state)
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = !immersive,
        drawerContent = { DrawerContent(state) { scope.launch { drawer.close() } } }
    ) {
        Column(Modifier.fillMaxSize()) {
            if (!immersive && !(state.zen && screen == Screen.Terminal)) {
                CompositionLocalProvider(LocalReveal provides true) { TopBar(state, screen) { scope.launch { drawer.open() } } }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (screen) {
                    Screen.Terminal -> CompositionLocalProvider(LocalReveal provides true) { TerminalScreen(state) }
                    Screen.Projects -> ProjectsScreen(state)
                    Screen.Editor -> EditorScreen(state)
                    Screen.Notepad -> NotepadScreen(state)
                    Screen.Graph -> GraphScreen(state)
                    Screen.Wifi -> WifiScreen(state)
                    Screen.Ai -> AiScreen(state)
                    Screen.Tools -> ToolsScreen(state)
                    Screen.Settings -> SettingsScreen(state)
                    Screen.About -> AboutScreen()
                }
                if (immersive) {
                    // The only thing left on screen besides the terminal and the key toolbar: a small exit button.
                    IconButton(
                        onClick = { state.fullscreen = false },
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp).size(32.dp).graphicsLayer { alpha = 0.45f }
                    ) { Icon(Icons.Filled.FullscreenExit, "Exit full screen", tint = C.white, modifier = Modifier.size(20.dp)) }
                }
            }
        }
    }
}

@Composable
fun TopBar(state: AppState, screen: Screen, openMenu: () -> Unit) {
    val accent = C.red
    Row(
        Modifier.fillMaxWidth().background(C.panel).height(56.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = openMenu, modifier = Modifier.rAlpha(2.4f, 0.5f)) { Icon(Icons.Filled.Menu, "Menu", tint = C.white) }
        if (state.stack.size > 1) {
            IconButton(onClick = { state.back() }, modifier = Modifier.rAlpha(2.4f, 0.5f)) { Icon(Icons.Filled.ArrowBack, "Back", tint = C.white) }
        }
        Logo(30.dp, Modifier.rScale(2.4f, 0.5f))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).rAlpha(2.9f, 0.6f)) {
            Text(titleOf(screen), color = C.white, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1)
            Text(
                if (state.mode == Mode.CYBER) "CYBER SECURITY MODE" else "DEVELOPER MODE",
                color = accent, fontSize = 10.sp, letterSpacing = 2.sp
            )
        }
        Text(state.maintenance, color = C.muted, fontSize = 10.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.padding(end = 4.dp).rAlpha(2.9f, 0.6f))
        if (screen == Screen.Terminal) {
            IconButton(onClick = { state.fullscreen = true }, modifier = Modifier.size(34.dp).rAlpha(2.4f, 0.5f)) {
                Icon(Icons.Filled.Fullscreen, "Full screen", tint = C.white, modifier = Modifier.size(20.dp))
            }
        }
    }
    Box(
        Modifier.fillMaxWidth().height(1.dp).drawBehind {
            val p = if (Reveal.done) 1f else Reveal.p(0f, 0.7f)
            drawRect(accent.copy(alpha = .5f), size = androidx.compose.ui.geometry.Size(size.width * p, size.height))
        }
    )
}

@Composable
fun DrawerItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) }, selected = selected, onClick = { Sfx.click(); onClick() },
        icon = { Icon(icon, null) },
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = C.redDim.copy(alpha = .45f), unselectedContainerColor = Color.Transparent,
            selectedTextColor = C.white, unselectedTextColor = C.white,
            selectedIconColor = C.red, unselectedIconColor = C.muted
        )
    )
}

@Composable
fun ModeCard(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, active: Boolean, accent: Color, onClick: () -> Unit, children: @Composable ColumnScope.() -> Unit) {
    HudCard(Modifier.fillMaxWidth(), accent = if (active) accent else C.redDim.copy(alpha = .4f), pad = 8.dp) {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = onClick).padding(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(icon, null, tint = if (active) accent else C.muted)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = C.white, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(sub, color = C.muted, fontSize = 11.sp)
            }
            if (active) Text("ACTIVE", color = accent, fontSize = 10.sp, letterSpacing = 2.sp)
        }
        if (active) children()
    }
}

@Composable
fun DrawerContent(state: AppState, close: () -> Unit) {
    val cur = state.stack.last()
    ModalDrawerSheet(drawerContainerColor = C.panel, drawerContentColor = C.white) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Logo(56.dp)
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("TERMUX X", color = C.red, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 3.sp)
                    Text("@tonix toolkit", color = C.muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            DrawerItem(Icons.Filled.Terminal, "Terminal", cur == Screen.Terminal) { state.goRoot(Screen.Terminal); close() }
            DrawerItem(Icons.Filled.EditNote, "Notepad", cur == Screen.Notepad) { state.goRoot(Screen.Notepad); close() }
            DrawerItem(Icons.Filled.Computer, "Ubuntu Linux", false) { state.openUbuntu(); close() }
            ModeCard("Developer", "Code, web and scripts", Icons.Filled.Code, state.mode == Mode.DEV, C.red,
                onClick = { state.switchMode(Mode.DEV); state.goRoot(Screen.Terminal); close() }) {
                DrawerItem(Icons.Filled.Folder, "Projects", cur == Screen.Projects) { state.goRoot(Screen.Projects); close() }
                DrawerItem(Icons.Filled.Edit, "Web Development", cur == Screen.Editor) { state.goRoot(Screen.Editor); close() }
            }
            ModeCard("Cyber Security", "Network and wireless lab", Icons.Filled.Security, state.mode == Mode.CYBER, C.red,
                onClick = { state.switchMode(Mode.CYBER); state.goRoot(Screen.Terminal); close() }) {
                DrawerItem(Icons.Filled.Wifi, "Wi-Fi, Interfaces, USB", cur == Screen.Wifi) { state.goRoot(Screen.Wifi); close() }
                DrawerItem(Icons.Filled.Hub, "Network Graph", cur == Screen.Graph) { state.goRoot(Screen.Graph); close() }
                DrawerItem(Icons.Filled.Download, "Add Your Tool Link", cur == Screen.Tools) { state.goRoot(Screen.Tools); close() }
            }
            DrawerItem(Icons.Filled.SmartToy, "AI Assistant", cur == Screen.Ai) { state.goRoot(Screen.Ai); close() }
            HorizontalDivider(color = C.redDim)
            DrawerItem(Icons.Filled.Settings, "Settings", cur == Screen.Settings) { state.goRoot(Screen.Settings); close() }
            DrawerItem(Icons.Filled.Info, "About", cur == Screen.About) { state.goRoot(Screen.About); close() }
        }
    }
}
