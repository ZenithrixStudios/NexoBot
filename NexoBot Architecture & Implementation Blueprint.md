# NexoBot — Native Android Frontend & On-Device Execution Blueprint

**Target Platform:** Native Android (Standalone On-Device Execution — Personal & Commercial Friendly)  
**Brand Identity:** Plush emerald-green bot mascot (`#10B981` with soft mint glow) on deep dark charcoal (`#121516`)  
**Design & Runtime Inspiration:** Rakazo-style clean mobile UI patterns + OpenBot/Rakazo-style agent loop, tool calling, and human-in-the-loop approvals — adapted to run **locally on the phone** without requiring a PC, VPS, or remote-desktop bridge.

---

## 1. Core Principles & Scope

1. **Native-Mobile-Only Execution:** NexoBot runs its agent state machine, tool router, and shell/command runner directly on the Android device. No external host server or remote-desktop relay is required for core operation.
2. **Commercial-Ready Architecture:** Built cleanly for personal and commercial use with permissive dependencies (`Apache-2.0` / `MIT` where third-party code or libraries are used) and original **NexoBot** branding.
3. **Safety-First Command Execution:** Every shell or system command passes through deterministic pre-execution checks (blocking destructive patterns such as `rm -rf`, `rm -r`, `chmod -R`, `dd`, `mkfs`, or format/wipe commands), execution timeouts, output caps, and explicit user confirmation prompts before running.
4. **No Forced Folder Lock:** Supports user-selected paths and standard storage workflows while keeping high-risk operations gated behind clear previews and manual approval.

---

## 2. High-Level System Architecture

```text
+-------------------------------------------------------------------+
|                     NEXO BOT ANDROID APP (UI)                     |
|  +--------------------+  +--------------------+  +--------------+ |
|  | Mascot & Chat Hub  |  | Live Run & Tool    |  | Approval &   | |
|  | (Emerald/Charcoal) |  | Output Stream      |  | Guardrail UI | |
|  +--------------------+  +--------------------+  +--------------+ |
+---------------------------------|---------------------------------+
                                  | UI State / Approval Events
                                  v
+-------------------------------------------------------------------+
|                  ON-DEVICE AGENT & RUNTIME ENGINE                 |
|  +--------------------+  +--------------------+  +--------------+ |
|  | Session & Context  |  | Model / LLM        |  | Task & Routine| |
|  | Manager (Local DB) |  | Adapter (Local/API)|  | Scheduler    | |
|  +--------------------+  +--------------------+  +--------------+ |
+---------------------------------|---------------------------------+
                                  | Tool Calls
                                  v
+-------------------------------------------------------------------+
|               SAFETY GUARDRAIL & EXECUTION LAYER                  |
|  +-------------------------------------------------------------+  |
|  | Command Policy Guard (Blocklist, Risk Classifier, Timeouts) |  |
|  +-------------------------------------------------------------+  |
|                | Approved                         | Blocked/Hold
|                v                                  v
|  +---------------------------+      +---------------------------+  |
|  | Native Command / File /   |      | User Confirmation Sheet   |  |
|  | Tool Runner + Stop/Kill   |      | (Approve / Deny / Edit)   |  |
|  +---------------------------+      +---------------------------+  |
+-------------------------------------------------------------------+
```

---

## 3. Frontend Design & UI Structure (Rakazo-Inspired + NexoBot Theme)

### 3.1 Visual System
* **Primary Canvas:** Deep Charcoal (`#121516`) with elevated card surfaces (`#181C1E` and `#1F2427`) and hairline borders (`#2A3034`).
* **Primary Accent:** Emerald Green (`#10B981`) with soft mint highlights (`#34D399`) for active states, mascots, and primary actions.
* **Alert / Risk Accent:** Amber (`#F59E0B`) for warnings and Coral/Red (`#EF4444`) for blocked/destructive command indicators.
* **Mascot Integration:** Uses the custom fluffy emerald bot mascot in the header status pill, idle/thinking/alert states, and empty-state greeting—keeping launcher icons clean and watermark-free.

### 3.2 Core Screens & Navigation
1. **Agent Chat & Task Hub (Primary Screen)**
   * Top bar with the **NexoBot** fluffy mascot badge, active model/provider indicator, runtime status (`Ready`, `Running`, `Waiting Approval`), and a **Stop / Kill** button when a task is active.
   * Clean message stream supporting user prompts, assistant responses, collapsible tool/command cards, and quick prompt chips.
   * Bottom composer with text input, quick action shortcuts (file inspect, run command, list tasks), and send/stop controls.
2. **Execution & Tool Log Drawer / Tab**
   * Shows real-time `stdout` / `stderr`, exit codes, elapsed runtime, and active process status.
   * Enforces readable output truncation in the UI while preserving full logs for inspection.
3. **Command Approval Bottom Sheet (Modal Guardrail)**
   * Appears automatically whenever an agent proposes a shell command or high-impact operation.
   * Displays:
     * **Exact command** to be executed
     * **Target path(s)** affected
     * **Risk level & reason** (e.g., *"Recursive delete / permission change / disk write detected"*)
     * **Action buttons:** `Deny`, `Approve Once`, or `Approve & Run`
4. **Routines & Settings Screen**
   * Configure model/API credentials or local model endpoints, default command timeout, max output lines, and saved quick routines.
   * Manage app permissions and view safety audit history.

### 3.3 Frontend State Model (Conceptual)

```ts
export type RuntimeStatus =
  | "idle"
  | "thinking"
  | "awaiting_approval"
  | "running_command"
  | "error";

export type RiskLevel = "low" | "medium" | "high" | "blocked";

export interface CommandApprovalRequest {
  requestId: string;
  sessionId: string;
  command: string;
  workingDir?: string;
  riskLevel: RiskLevel;
  reasons: string[];
  createdAt: number;
}

export interface ToolExecutionEntry {
  id: string;
  command: string;
  status: "queued" | "pending_approval" | "running" | "completed" | "denied" | "blocked" | "timed_out" | "failed";
  exitCode?: number;
  outputPreview: string;
  truncated: boolean;
  durationMs?: number;
}

export interface ChatMessage {
  id: string;
  role: "user" | "assistant" | "system";
  content: string;
  timestamp: number;
  toolExecution?: ToolExecutionEntry;
  approvalRequest?: CommandApprovalRequest;
}
```

---

## 4. Backend Logic: On-Device Agent, Guardrails & Runner

### 4.1 Agent Turn & Tool Loop
Like modern agent runtimes (OpenBot / Rakazo style), NexoBot runs a bounded tool-calling loop on the device:

1. **Load Context:** Fetch recent messages for the active session, active device/workspace metadata, and enabled tools from local storage.
2. **Request Next Model Step:** Send the conversation + tool schemas to the configured LLM/agent provider (or local model endpoint).
3. **Handle Response:**
   * If the model returns a **text response**, append it to the chat session and finish the turn.
   * If the model requests a **command/tool call**, pass the payload through the **Command Policy Guard** before touching the execution runner.
4. **Loop Guard:** Enforce a maximum tool-call step count per user prompt (for example, `maxSteps = 8`) so the agent cannot loop infinitely.

### 4.2 Command Policy Guard (Destructive Command & Safety Filter)
Before any shell command runs, `evaluateCommand(command)` inspects the raw command and normalized tokens:

* **Hard-Blocked Destructive Patterns (Blocked by default):**
  * Recursive forced deletion targeting root, system, or broad wildcards: e.g., `rm -rf /`, `rm -rf /*`, `rm -rf ~`, `rm -rf .`, `rm -fr` variants.
  * Disk/partition formatting or raw block writes: `mkfs`, `fdisk`, `parted`, `dd if=... of=/dev/...`, `wipefs`.
  * System power/boot/recovery state changes: `reboot`, `shutdown`, `poweroff`, `fastboot`, `flashall`.
* **High-Risk Commands Requiring Explicit Approval:**
  * Any `rm -rf` or `rm -r` (even on narrower paths—user must explicitly review and approve).
  * Recursive permission/ownership changes (`chmod -R`, `chown -R`).
  * Archive extraction/overwrites (`unzip -o`, `tar -xf`), environment/network changes, or script execution (`sh`, `bash`, `curl | sh`).
* **Low/Medium Commands:**
  * Read-only or standard inspection commands (e.g., `ls`, `pwd`, `cat`, `grep`, `find`, `date`, `uname`) can either run directly or follow the user's approval preference.

### 4.3 Execution Runner, Timeouts & Cancellation
Every executed command is wrapped with strict resource boundaries:

* **Timeout Enforcement:** Kill the process automatically if execution exceeds `timeoutMs` (e.g., `30_000 ms` default, configurable per task), marking status as `timed_out`.
* **Output Capping:** Stream `stdout` and `stderr` in chunks, cap stored/rendered output size (e.g., max `64 KB` or `500` lines per run), and set `truncated = true` if exceeded so large outputs never freeze the Android UI.
* **User Abort / Kill:** Pressing **Stop** in the UI sends a cancellation signal to the active process and updates the UI state cleanly.

### 4.4 Reference Backend Logic (TypeScript / Node-Style Pseudocode for On-Device Engine)

```ts
export interface PolicyDecision {
  allowed: boolean;
  requiresApproval: boolean;
  riskLevel: RiskLevel;
  reasons: string[];
}

const HARD_BLOCK_PATTERNS: Array<{ regex: RegExp; reason: string }> = [
  {
    regex: /\brm\s+-[a-zA-Z]*r[a-zA-Z]*f|\brm\s+-[a-zA-Z]*f[a-zA-Z]*r/i,
    reason: "Recursive forced deletion (rm -rf) detected",
  },
  {
    regex: /\b(mkfs|fdisk|parted|wipefs)\b/i,
    reason: "Filesystem or partition formatting command detected",
  },
  {
    regex: /\bdd\b.*\bof=\/dev\//i,
    reason: "Direct raw block-device write (dd) detected",
  },
  {
    regex: /\b(reboot|shutdown|poweroff)\b/i,
    reason: "Device power/reboot command detected",
  },
];

const HIGH_RISK_PATTERNS: Array<{ regex: RegExp; reason: string }> = [
  {
    regex: /\brm\s+-[a-zA-Z]*r/i,
    reason: "Recursive file/directory removal detected",
  },
  {
    regex: /\b(chmod|chown)\s+-R\b/i,
    reason: "Recursive permission/ownership change detected",
  },
  {
    regex: /\b(curl|wget)\b.*\|\s*(sh|bash|zsh)\b/i,
    reason: "Piped remote script execution detected",
  },
];

export function evaluateCommand(rawCommand: string): PolicyDecision {
  const command = rawCommand.trim();
  const reasons: string[] = [];

  if (!command) {
    return {
      allowed: false,
      requiresApproval: false,
      riskLevel: "blocked",
      reasons: ["Empty command"],
    };
  }

  for (const rule of HARD_BLOCK_PATTERNS) {
    if (rule.regex.test(command)) {
      reasons.push(rule.reason);
    }
  }

  // Block any rm -rf outright by default per safety guardrail rule
  if (reasons.length > 0) {
    return {
      allowed: false,
      requiresApproval: false,
      riskLevel: "blocked",
      reasons,
    };
  }

  for (const rule of HIGH_RISK_PATTERNS) {
    if (rule.regex.test(command)) {
      reasons.push(rule.reason);
    }
  }

  if (reasons.length > 0) {
    return {
      allowed: true,
      requiresApproval: true,
      riskLevel: "high",
      reasons,
    };
  }

  return {
    allowed: true,
    requiresApproval: true, // Default to confirmation for shell actions unless user opts into auto-safe mode
    riskLevel: "medium",
    reasons: ["Shell command requires confirmation before execution"],
  };
}

export interface RunnerOptions {
  timeoutMs: number;
  maxOutputChars: number;
  signal?: AbortSignal;
}

export interface RunnerResult {
  status: "completed" | "timed_out" | "cancelled" | "failed";
  exitCode: number | null;
  output: string;
  truncated: boolean;
  durationMs: number;
}

export async function runShellCommandWithGuardrails(
  executor: (cmd: string, opts: { signal: AbortSignal }) => Promise<{ exitCode: number | null; output: string }>,
  command: string,
  options: RunnerOptions
): Promise<RunnerResult> {
  const startedAt = Date.now();
  const controller = new AbortController();

  const onExternalAbort = () => controller.abort();
  options.signal?.addEventListener("abort", onExternalAbort, { once: true });

  let timedOut = false;
  const timer = setTimeout(() => {
    timedOut = true;
    controller.abort();
  }, options.timeoutMs);

  try {
    const raw = await executor(command, { signal: controller.signal });
    clearTimeout(timer);
    options.signal?.removeEventListener("abort", onExternalAbort);

    const truncated = raw.output.length > options.maxOutputChars;
    const output = truncated
      ? raw.output.slice(0, options.maxOutputChars) + "\n... [output truncated]"
      : raw.output;

    if (timedOut) {
      return {
        status: "timed_out",
        exitCode: raw.exitCode,
        output,
        truncated,
        durationMs: Date.now() - startedAt,
      };
    }

    if (controller.signal.aborted) {
      return {
        status: "cancelled",
        exitCode: raw.exitCode,
        output,
        truncated,
        durationMs: Date.now() - startedAt,
      };
    }

    return {
      status: raw.exitCode === 0 ? "completed" : "failed",
      exitCode: raw.exitCode,
      output,
      truncated,
      durationMs: Date.now() - startedAt,
    };
  } catch (err) {
    clearTimeout(timer);
    options.signal?.removeEventListener("abort", onExternalAbort);

    const message = err instanceof Error ? err.message : String(err);
    return {
      status: timedOut ? "timed_out" : controller.signal.aborted ? "cancelled" : "failed",
      exitCode: null,
      output: message,
      truncated: false,
      durationMs: Date.now() - startedAt,
    };
  }
}
```

### 4.5 End-to-End Approval + Execution Flow

```ts
export interface ApprovalGate {
  requestApproval(req: CommandApprovalRequest): Promise<boolean>;
}

export async function executeAgentCommandFlow(params: {
  sessionId: string;
  command: string;
  workingDir?: string;
  approvalGate: ApprovalGate;
  executor: (cmd: string, opts: { signal: AbortSignal }) => Promise<{ exitCode: number | null; output: string }>;
  runnerOptions: RunnerOptions;
  onStatusChange: (entry: ToolExecutionEntry) => void;
}): Promise<ToolExecutionEntry> {
  const id = `exec_${Date.now()}_${Math.random().toString(36).slice(2, 7)}`;
  const policy = evaluateCommand(params.command);

  let entry: ToolExecutionEntry = {
    id,
    command: params.command,
    status: "queued",
    outputPreview: "",
    truncated: false,
  };
  params.onStatusChange(entry);

  if (!policy.allowed) {
    entry = {
      ...entry,
      status: "blocked",
      outputPreview: `Blocked by NexoBot safety policy: ${policy.reasons.join("; ")}`,
    };
    params.onStatusChange(entry);
    return entry;
  }

  if (policy.requiresApproval) {
    entry = { ...entry, status: "pending_approval" };
    params.onStatusChange(entry);

    const approved = await params.approvalGate.requestApproval({
      requestId: `appr_${id}`,
      sessionId: params.sessionId,
      command: params.command,
      workingDir: params.workingDir,
      riskLevel: policy.riskLevel,
      reasons: policy.reasons,
      createdAt: Date.now(),
    });

    if (!approved) {
      entry = {
        ...entry,
        status: "denied",
        outputPreview: "Command execution declined by user.",
      };
      params.onStatusChange(entry);
      return entry;
    }
  }

  entry = { ...entry, status: "running" };
  params.onStatusChange(entry);

  const result = await runShellCommandWithGuardrails(
    params.executor,
    params.command,
    params.runnerOptions
  );

  entry = {
    ...entry,
    status: result.status,
    exitCode: result.exitCode ?? undefined,
    outputPreview: result.output,
    truncated: result.truncated,
    durationMs: result.durationMs,
  };
  params.onStatusChange(entry);
  return entry;
}
```

---

## 5. Recommended Build Sequence (MVP -> V1)

1. **Phase 1 — UI Shell & Mascot Theme:** Build the emerald-on-charcoal chat hub, live log card, and approval bottom sheet using your cleaned fluffy mascot asset.
2. **Phase 2 — Guardrails & Runner:** Wire `evaluateCommand` and `runShellCommandWithGuardrails` with timeouts, output caps, and a manual test button before connecting an LLM.
3. **Phase 3 — Agent Loop & Persistence:** Connect model tool-calling to `executeAgentCommandFlow` and save chat/audit history locally on the device.
4. **Phase 4 — Routines & Polish:** Add scheduled/quick routines, error recovery, and release checks for personal and commercial distribution.