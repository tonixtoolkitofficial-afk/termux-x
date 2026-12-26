<div align="center">

<img src="docs/banner.svg" alt="TERMUX X banner" width="100%">

**A touch-first terminal workstation for Android, with a cyberpunk HUD**

*Inspired by [eDEX-UI](https://github.com/GitSquared/edex-ui)*

![Android](https://img.shields.io/badge/Android-8.0%2B-000000?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-000000?style=for-the-badge&logo=kotlin&logoColor=white)
![UI](https://img.shields.io/badge/UI-eDEX%20HUD-ff2d55?style=for-the-badge)

[**Download APK**](../../releases/tag/latest) · [Features](#-features) · [Comparison](#-termux-x-vs-termux) · [Install](#-install)

</div>

---

## ⚡ Why TERMUX X?

A standard terminal gives you a shell. TERMUX X gives you a shell **plus a workstation around it**: live telemetry, an editor with preview, project management, network views and an AI assistant, in one app.

<img src="docs/architecture.svg" alt="Architecture diagram" width="100%">

---

## 🆚 TERMUX X vs Termux

**TX** = TERMUX X. **Termux** = the official app from F-Droid or GitHub. **Play** = the Google Play build. The Google Play build is a separate, experimental branch.

| Feature | TX | Termux | Play |
|---|:---:|:---:|:---:|
| Linux shell with `pkg` / `apt` | ✅ | ✅ | ✅ |
| Multiple sessions and extra keys | ✅ | ✅ | ✅ |
| eDEX-style HUD with live widgets | ✅ | ❌ | ❌ |
| Built-in code editor and web preview | ✅ | ❌ | ❌ |
| Built-in project manager | ✅ | ❌ | ❌ |
| Built-in network graph | ✅ | ❌ | ❌ |
| Built-in AI assistant | ✅ | ❌ | ❌ |
| Built-in screen recording | ✅ | ❌ | ❌ |
| Built-in app PIN lock | ✅ | ❌ | ❌ |
| Mature, widely tested codebase | ⚠️ Young | ✅ | ⚠️ Experimental |
| Official plugin apps | ❌ | ✅ | ⚠️ Differs |

### 📊 Built-in workstation extras

<img src="docs/chart.svg" alt="TERMUX X 7 of 7 extras, Termux 0 of 7" width="100%">

Counts the seven "built-in" and HUD rows in the table.

### 🔁 Workflow: build a web page on your phone

```mermaid
flowchart TB
    subgraph X[TERMUX X]
      direction LR
      X1[New project] --> X2[Edit] --> X3[Preview] --> X4[Serve on :8080]
    end
    subgraph N[Plain terminal]
      direction LR
      N1[mkdir] --> N2[Install or open<br/>an editor] --> N3[Start a server] --> N4[Switch to browser]
    end
```

### 🤝 When to choose Termux instead

Pick the official [Termux](https://github.com/termux/termux-app) if you need its plugin apps, a long track record, or a small and simple terminal.

---

## ✨ Features

```mermaid
mindmap
  root((TERMUX X))
    HUD
      Widgets
      Full screen
      Themes
    Developer
      Projects
      Editor
      Server
    Cyber
      Wi-Fi
      LAN graph
    Extras
      Gemini AI
      Share to inbox
      Bug report
```

### 🖥️ UI and HUD

- eDEX-UI HUD: clock, rotating wireframe globe, network monitor, CPU, memory, storage and power cards, dot-grid background.
- **Full-screen toggle** that hides the system bars and leaves the terminal and key toolbar.
- Classic terminal mode with a Mac-style window.
- Accent colors, text colors, editor syntax themes, font size and a custom background image.
- Configurable boot animation and staggered load animation.
- Six sound styles, including the original eDEX-UI effects.

### ⌨️ Terminal

- Real pseudo-terminal through native C code, with tabs you can rename, duplicate and close.
- Pinch to zoom, swipe between tabs, long-press to select and copy.
- Key toolbar with shortcuts, plus a composer with suggestions and voice input. Nothing runs until you press Send.
- Confirmation prompt for recognized dangerous commands (a safety net, not a guarantee).
- `dl` and `downloads` jump to the Download folder.
- Optional background package updates, and a keep-awake service for long tasks.

### 🧑‍💻 Developer mode

- Web, Python and shell projects, with export to a folder.
- Editor with syntax highlighting, HTML preview and "Run in terminal".
- Local web server, on this phone only or across your LAN.
- **Add Your Tool Link:** clone a GitHub repository and run its entry point.

### 🛡️ Cyber Security mode

- Wi-Fi details, network interfaces and USB adapter detection.
- LAN scan and Nmap topology graph.
- Monitor mode and packet injection need root and a kernel driver.

### 🤖 AI assistant

- Gemini chat with streaming replies, using **your own API key**.

### 📤 Share and report

- **Share / Open with:** files and text from other apps are saved to `~/inbox`. They are never run automatically, and existing files are not overwritten.
- GitHub and Instagram buttons on the About screen.
- **Report a bug:** opens your email app with the report filled in. You tap Send there.

### 🔒 Privacy and security

- App PIN lock and an option to block screenshots.
- AI prompts go to Google's Gemini API. Review text before sending it.
- Run only tools and repositories you trust.

---

## 🔄 How it works

### First launch

```mermaid
flowchart TB
    A([Open the app]) --> B[Download Termux bootstrap]
    B --> C[Extract]
    C --> D[Install tools]
    D --> E([Ready])
```

### Share a file to TERMUX X

```mermaid
sequenceDiagram
    participant O as Other app
    participant X as TERMUX X
    participant I as ~/inbox
    O->>X: Share or Open with
    X->>I: Save a copy
    X-->>O: Nothing is executed
    X->>X: Offer "Open in terminal"
```

---

## 🔧 Stability fixes in this build

- Fixed a startup initialization-order bug in terminal sessions.
- Guarded long-press and back-gesture handling against crashes.
- Fixed pinch-zoom crashes.
- Reduced lag in the boot log, globe and cursor, and added output backpressure.

---

## 📥 Install

1. Open [**Releases → latest**](../../releases/tag/latest) and download `TERMUX-X-release.apk`.
2. Read the warning below, then install the APK.
3. On first launch, let it download the Termux packages (Wi-Fi recommended).

> [!WARNING]
> TERMUX X uses the same app ID as Termux (`com.termux`), so both cannot be installed together. **Uninstalling Termux or an older TERMUX X build deletes its files and packages. Back up first.**
>
> Builds are signed with a debug key that can differ between builds, so an update may refuse to install over the previous one.

**Supports:** Android 8.0+ on `arm64-v8a`, `armeabi-v7a` and `x86_64`.

## 🏗️ Build from source

GitHub Actions runs lint, unit tests and both APK builds. Locally, with JDK 17, the Android SDK, NDK 26.3.11579264 and CMake 3.22.1:

```bash
./gradlew lintDebug testDebugUnitTest assembleDebug assembleRelease
```

---

## ⚖️ Responsible use

For education, development and **authorized** security testing only. Scan only networks and devices you own or have written permission to test.

## 🙏 Credits

- **Inspired by [eDEX-UI](https://github.com/GitSquared/edex-ui)** by GitSquared. Its sound effects, composed by IceWolf, are used under GPL-3.0.
- Terminal environment: [Termux](https://termux.dev) bootstrap and packages.
- Brand icons: Font Awesome Free via compose-icons.
- Full details: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)

TERMUX X is an independent project. It is not affiliated with or endorsed by Termux or eDEX-UI.

<div align="center">

<img src="docs/developer.svg" alt="Developer: @tonix toolkit" width="100%">

**Developer: @tonix toolkit**

**[GitHub](https://github.com/tonixtoolkitofficial-afk)** · **[Instagram](https://www.instagram.com/farispachu10._?bqrl=dDFpczdibndreXg5)**

</div>
