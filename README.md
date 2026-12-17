# NexoBot

Native Android agent runtime with a safety-first, human-in-the-loop shell runner. Built with Kotlin + Jetpack Compose, runs entirely on the device, and follows the emerald-on-charcoal NexoBot visual identity.

## Features

- **Agent Chat & Task Hub** — mascot status bar, provider/model indicator, runtime status (`Ready`, `Thinking`, `Waiting Approval`, `Running`, `Error`), Stop/Kill button, collapsible tool cards, quick prompt chips and composer shortcuts.
- **Execution & Tool Log** — live stdout/stderr stream, exit codes, elapsed runtime, readable output truncation with preserved full logs.
- **Command Approval Bottom Sheet** — exact editable command, affected target paths, working directory, risk level + reasons, and `Deny` / `Approve Once` / `Approve & Run`.
- **Routines & Settings** — saved quick routines (manual or interval scheduled), offline or OpenAI-compatible provider configuration (cloud or local endpoint), guardrail limits, workspace selection, optional all-files access, and safety audit history.
- **Command Policy Guard** — deterministic pre-execution checks:
  - Hard-blocked: any `rm -rf`/`rm -fr` variants, formatting/partition tools (`mkfs*`, `fdisk`, `parted`, `wipefs`, …), `dd of=/dev/...`, and power/recovery commands (`reboot`, `shutdown`, `poweroff`, `fastboot`, `flashall`).
  - High risk (approval required): `rm -r`, recursive `chmod/chown`, piped remote scripts (`curl … | sh`), archive extraction/overwrite (`unzip -o`, `tar -x…`), script execution, environment/network changes, destructive `find`.
  - Medium risk: any other shell command requires confirmation. Read-only commands are `low` risk and only auto-run when the user opts into **Auto-run safe read-only commands**.
  - Chained commands (`&&`, `||`, `;`, `|`) are split and evaluated segment-by-segment with the strictest outcome winning.
- **Guarded Shell Runner** — process execution via `/system/bin/sh`, per-run timeout (default 30s), output caps (default 500 lines / 64 KB preview, full log preserved up to 1 MB), process-tree kill on timeout or Stop, cancellation.
- **Agent Loop** — bounded tool-calling loop (`maxSteps = 8` default) with tools `run_shell_command`, `read_file`, `list_directory`, `get_device_info`, `list_tasks`. Supports any OpenAI-compatible `/chat/completions` endpoint (cloud or local Ollama/vLLM/LM Studio) plus a deterministic **Offline mode** with no model required.
- **Local Persistence** — SQLite database for sessions, chat messages, tool executions, audit log and routines; SharedPreferences for settings.
- **PWA-free native UI** — adaptive launcher icon, splash theme, edge-to-edge dark Compose interface with original fluffy emerald mascot drawn in Canvas.

## Offline mode quick start

No API key is needed to try NexoBot. With provider set to **Offline**:

- `run: uname -a` — proposes a shell command through the guard + approval sheet
- `list files` — lists the workspace
- `read README.md` — reads a workspace file
- `device info` — shows device/workspace info
- `list tasks` — lists saved routines

To use a model, open **Routines → Model & Provider**, pick **OpenAI-compatible**, and fill in Base URL, Model and API key (or a local endpoint such as `http://127.0.0.1:11434/v1`).

## Build

GitHub Actions builds the debug APK on every push to `main` (`.github/workflows/android.yml`):

1. Open the **Actions** tab → latest **Android CI** run.
2. Download the `nexobot-debug-apk` artifact (`app-debug.apk`) and install it on an Android 8.0+ device.

Local build requires JDK 21 and Android SDK platform 36 / build-tools 36:

```bash
./gradlew testDebugUnitTest assembleDebug
```

## Project layout

```
app/src/main/java/com/nexobot/app/
├─ MainActivity.kt / MainViewModel.kt
├─ model/Models.kt               # blueprint state + data models
├─ policy/CommandPolicy.kt       # evaluateCommand + target path extraction
├─ runner/ShellRunner.kt         # process, timeout, caps, cancellation
├─ agent/AgentEngine.kt          # tool loop + approval gate + audit
├─ agent/OfflineInterpreter.kt   # no-model fallback
├─ llm/LlmClient.kt              # OpenAI-compatible tool-calling client
├─ data/AppDatabase.kt           # SQLite local DB
├─ data/SettingsStore.kt         # local settings
├─ routines/RoutineScheduler.kt  # interval routines while app is active
└─ ui/                           # Compose theme, mascot, screens
```

## Known platform notes

- The on-device shell is Android's `/system/bin/sh` (toybox), not a full Termux userspace. Available commands depend on the device. NexoBot does not require root, adb or Shizuku.
- No LLM weights are bundled; local models are supported via any OpenAI-compatible endpoint.
- Scheduled routines run while the app process is alive and always route through the approval gate. Background execution while the app is force-stopped is out of scope for this MVP.
- The API key is stored in local SharedPreferences and never logged or shown unmasked in full. `usesCleartextTraffic` is enabled so local/LAN HTTP endpoints work.

## License

MIT © 2026 Zenithrix Studios. See [LICENSE](LICENSE).
