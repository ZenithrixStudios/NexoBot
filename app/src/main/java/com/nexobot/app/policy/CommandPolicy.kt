package com.nexobot.app.policy

import com.nexobot.app.model.PolicyDecision
import com.nexobot.app.model.RiskLevel
import java.io.File

/**
 * Deterministic pre-execution safety guard modelled on NexoBot blueprint §4.2 / §4.4.
 * Pure Kotlin so it is unit-testable on the JVM.
 */
object CommandPolicy {

    private val HARD_BLOCK_COMMANDS = setOf(
        "fdisk", "parted", "wipefs", "sfdisk", "gdisk", "cfdisk", "mke2fs",
        "reboot", "shutdown", "poweroff", "fastboot", "flashall", "halt",
        "format", "wipe"
    )

    private val POWER_REGEX = Regex("""\b(reboot|shutdown|poweroff|fastboot|flashall|halt)\b""")
    private val DD_BLOCK_REGEX = Regex("""\bdd\b[^;&|]*\bof=/dev/""")
    private val PIPED_REMOTE_REGEX =
        Regex("""\b(curl|wget)\b[^|]*\|\s*(sudo\s+)?(sh|bash|zsh|dash|ash|ksh)\b""")
    private val SHELLS = setOf("sh", "bash", "zsh", "dash", "ash", "ksh")
    private val NETWORK_ADMIN_COMMANDS = setOf(
        "export", "setenv", "setprop", "ip", "ifconfig", "iptables", "ip6tables",
        "route", "nmcli", "ndc", "svc", "settings", "cmd", "pm", "am", "wm"
    )
    private val SAFE_READ_ONLY = setOf(
        "ls", "pwd", "cat", "grep", "find", "date", "uname", "echo", "printf",
        "head", "tail", "wc", "whoami", "id", "df", "du", "ps", "which",
        "stat", "file", "realpath", "dirname", "basename", "true", "false",
        "test", "[", "hostname", "uptime", "free", "sleep", "env", "printenv"
    )
    private val ENV_ASSIGN_REGEX = Regex("""^[A-Za-z_][A-Za-z0-9_]*=.*$""")

    fun evaluateCommand(rawCommand: String, autoRunSafe: Boolean = false): PolicyDecision {
        val command = rawCommand.trim()
        if (command.isEmpty()) {
            return PolicyDecision(
                allowed = false,
                requiresApproval = false,
                riskLevel = RiskLevel.BLOCKED,
                reasons = listOf("Empty command"),
                targetPaths = emptyList()
            )
        }

        val normalized = normalizeForMatching(command)
        val segments = splitSegments(normalized).ifEmpty { listOf(normalized) }
        val targetPaths = extractTargetPaths(command)

        val hardReasons = mutableListOf<String>()
        val highReasons = mutableListOf<String>()
        val mediumReasons = mutableListOf<String>()
        var allSafe = true

        // Whole-command checks (needed for pipelines like curl | sh)
        if (PIPED_REMOTE_REGEX.containsMatchIn(normalized)) {
            highReasons += "Piped remote script execution detected"
        }
        if (DD_BLOCK_REGEX.containsMatchIn(normalized)) {
            hardReasons += "Direct raw block-device write (dd) detected"
        }
        if (POWER_REGEX.containsMatchIn(normalized)) {
            hardReasons += "Device power/reboot/recovery command detected"
        }
        if (Regex("""\bsvc\s+power\s+reboot\b""").containsMatchIn(normalized)) {
            hardReasons += "Device power/reboot/recovery command detected"
        }

        for (rawSegment in segments) {
            val segment = rawSegment.trim()
            if (segment.isEmpty()) continue
            val tokens = tokenize(segment)
            if (tokens.isEmpty()) continue

            // Leading environment assignments (e.g. FOO=bar cmd)
            var index = 0
            var hasEnvAssignment = false
            while (index < tokens.size && ENV_ASSIGN_REGEX.matches(tokens[index])) {
                hasEnvAssignment = true
                index++
            }
            if (index >= tokens.size) {
                if (hasEnvAssignment) {
                    highReasons += "Environment variable modification detected"
                    allSafe = false
                }
                continue
            }
            if (hasEnvAssignment) {
                highReasons += "Environment variable modification detected"
                allSafe = false
            }

            var cmdToken = tokens[index]
            var cmd = baseName(cmdToken)
            var args = tokens.drop(index + 1)

            // Unwrap harmless prefixes
            if (cmd == "command" && args.isNotEmpty()) {
                cmd = baseName(args.first())
                args = args.drop(1)
            }
            // busybox rm ...
            if (cmd == "busybox" && args.isNotEmpty()) {
                cmd = baseName(args.first())
                args = args.drop(1)
            }

            // rm checks
            if (cmd == "rm") {
                val flags = args.takeWhile { !it.startsWith("rm") && it.startsWith("-") }
                val recursive = flags.any { f ->
                    f == "--recursive" || (f.startsWith("-") && !f.startsWith("--") && f.contains('r'))
                }
                val force = flags.any { f ->
                    f == "--force" || (f.startsWith("-") && !f.startsWith("--") && f.contains('f'))
                }
                if (recursive && force) {
                    hardReasons += "Recursive forced deletion (rm -rf) detected"
                } else if (recursive) {
                    highReasons += "Recursive file/directory removal detected"
                }
                allSafe = false
            }

            if (cmd.startsWith("mkfs")) {
                hardReasons += "Filesystem or partition formatting command detected"
                allSafe = false
            }
            if (cmd in HARD_BLOCK_COMMANDS) {
                hardReasons += "Blocked destructive/system command detected: $cmd"
                allSafe = false
            }

            // dd without /dev target (with /dev handled globally)
            if (cmd == "dd") {
                if (args.any { it.startsWith("of=/dev/") }) {
                    hardReasons += "Direct raw block-device write (dd) detected"
                }
                allSafe = false
            }

            // chmod/chown recursive
            if (cmd == "chmod" || cmd == "chown") {
                val recursive = args.any { a ->
                    a == "--recursive" || (a.startsWith("-") && !a.startsWith("--") && a.contains('r'))
                }
                if (recursive) {
                    highReasons += "Recursive permission/ownership change detected"
                }
                allSafe = false
            }

            // archive extraction/overwrite
            if (cmd == "unzip") {
                val overwrite = args.any { a ->
                    a == "-o" || (a.startsWith("-") && !a.startsWith("--") && a.contains('o'))
                }
                if (overwrite) {
                    highReasons += "Archive extraction/overwrite detected"
                    allSafe = false
                }
            }
            if (cmd == "tar") {
                val extracts = args.any { a ->
                    a == "--extract" || a == "--get" ||
                        (a.startsWith("-") && !a.startsWith("--") && a.contains('x'))
                }
                if (extracts) {
                    highReasons += "Archive extraction/overwrite detected"
                    allSafe = false
                }
            }

            // script execution
            if (cmd in SHELLS) {
                highReasons += "Script execution detected"
                allSafe = false
            }
            if (cmd == "source" || cmd == ".") {
                highReasons += "Script execution detected"
                allSafe = false
            }
            if (cmdToken.startsWith("./") || cmdToken.startsWith("../")) {
                highReasons += "Local script/executable execution detected"
                allSafe = false
            }

            // environment / network admin changes
            if (cmd in NETWORK_ADMIN_COMMANDS) {
                highReasons += "Environment/network configuration change detected"
                allSafe = false
            }

            // find -delete / -exec (high risk)
            if (cmd == "find" && args.any { it == "-delete" || it == "-exec" || it == "-execdir" }) {
                highReasons += "Destructive or scripted find operation detected"
                allSafe = false
            }

            // redirection / command substitution disqualifies read-only
            if (segment.contains(">") || segment.contains("$(") || segment.contains('`')) {
                allSafe = false
            }
            if (cmd !in SAFE_READ_ONLY) {
                allSafe = false
            }
        }

        val hard = hardReasons.distinct()
        if (hard.isNotEmpty()) {
            return PolicyDecision(
                allowed = false,
                requiresApproval = false,
                riskLevel = RiskLevel.BLOCKED,
                reasons = hard,
                targetPaths = targetPaths
            )
        }

        val high = highReasons.distinct()
        if (high.isNotEmpty()) {
            return PolicyDecision(
                allowed = true,
                requiresApproval = true,
                riskLevel = RiskLevel.HIGH,
                reasons = high,
                targetPaths = targetPaths
            )
        }

        if (allSafe) {
            if (autoRunSafe) {
                return PolicyDecision(
                    allowed = true,
                    requiresApproval = false,
                    riskLevel = RiskLevel.LOW,
                    reasons = listOf("Read-only command permitted by auto-safe setting"),
                    targetPaths = targetPaths
                )
            }
            return PolicyDecision(
                allowed = true,
                requiresApproval = true,
                riskLevel = RiskLevel.LOW,
                reasons = listOf("Read-only command requires confirmation before execution"),
                targetPaths = targetPaths
            )
        }

        return PolicyDecision(
            allowed = true,
            requiresApproval = true,
            riskLevel = RiskLevel.MEDIUM,
            reasons = listOf("Shell command requires confirmation before execution"),
            targetPaths = targetPaths
        )
    }

    private fun baseName(token: String): String {
        val noQuotes = token.trim().trim('\'', '"')
        return File(noQuotes).name.lowercase()
    }

    /** Strips quotes/backslash obfuscation and lowercases for matching only. */
    internal fun normalizeForMatching(command: String): String {
        var s = command.replace("\\\n", " ").replace("\\\r\n", " ")
        s = Regex("""\\(.)""").replace(s, "$1")
        s = s.replace("\"", "").replace("'", "")
        return s.lowercase().replace(Regex("""\s+"""), " ").trim()
    }

    internal fun splitSegments(command: String): List<String> {
        // Split on ; && || | and newlines. Also inspect command substitution bodies.
        val parts = command.split(Regex("""&&|\|\||;|\||\n|\r"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableList()
        val substitution = Regex("""\$\(([^()]*)\)|`([^`]*)`""")
        substitution.findAll(command).forEach { m ->
            val inner = (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
            if (inner.isNotEmpty()) {
                parts += splitSegments(inner)
            }
        }
        return parts
    }

    internal fun tokenize(segment: String): List<String> {
        // Quotes were stripped by normalizeForMatching; split on whitespace and shell separators.
        return segment.split(Regex("""[\s()<>]+"""))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    /** Extracts likely affected target paths for the approval sheet. */
    fun extractTargetPaths(rawCommand: String): List<String> {
        val result = LinkedHashSet<String>()
        val segments = rawCommand.split(Regex("""&&|\|\||;|\||\n|\r"""))
        for (rawSegment in segments) {
            val segment = rawSegment.trim()
            if (segment.isEmpty()) continue
            val tokens = simpleTokens(segment)
            if (tokens.isEmpty()) continue
            var i = 0
            // skip env assignments
            while (i < tokens.size && ENV_ASSIGN_REGEX.matches(tokens[i])) i++
            if (i >= tokens.size) continue
            val cmd = baseName(tokens[i])
            i++
            val args = tokens.drop(i)

            when (cmd) {
                "dd" -> args.forEach { a ->
                    if (a.startsWith("of=")) result += a.removePrefix("of=")
                    if (a.startsWith("if=")) result += a.removePrefix("if=")
                }
                "chmod", "chown" -> {
                    args.filter { !it.startsWith("-") }.drop(1).forEach { result += it }
                }
                "rm", "ls", "cat", "head", "tail", "mkdir", "rmdir", "touch", "stat",
                "file", "find", "grep", "cp", "mv", "unzip", "tar", "du" -> {
                    args.filter { !it.startsWith("-") }.forEach { a ->
                        if (a != "|" && !a.contains("=")) result += a
                    }
                }
                else -> {
                    args.forEach { a ->
                        if (looksLikePath(a)) result += a
                    }
                }
            }

            // redirection targets
            for (j in tokens.indices) {
                val t = tokens[j]
                if ((t == ">" || t == ">>") && j + 1 < tokens.size) {
                    result += tokens[j + 1]
                } else if (t.startsWith(">") && t.length > 1) {
                    result += t.trimStart('>')
                }
            }
        }
        return result.map { it.trim().trim('\'', '"') }.filter { it.isNotEmpty() }.distinct().take(20)
    }

    private fun simpleTokens(segment: String): List<String> {
        val out = mutableListOf<String>()
        val current = StringBuilder()
        var quote: Char? = null
        var pendingRedir = false
        fun flush() {
            if (current.isNotEmpty()) {
                out += current.toString()
                current.clear()
            }
        }
        for (ch in segment) {
            when {
                quote != null -> {
                    if (ch == quote) quote = null else current.append(ch)
                }
                ch == '\'' || ch == '"' -> quote = ch
                ch.isWhitespace() -> flush()
                ch == '>' -> {
                    if (pendingRedir) {
                        flush()
                        out += ">>"
                        pendingRedir = false
                    } else {
                        flush()
                        pendingRedir = true
                    }
                }
                ch == '<' -> {
                    flush()
                    if (pendingRedir) pendingRedir = false
                }
                else -> {
                    if (pendingRedir) {
                        out += ">"
                        pendingRedir = false
                    }
                    current.append(ch)
                }
            }
        }
        flush()
        if (pendingRedir) out += ">"
        return out
    }

    private fun looksLikePath(token: String): Boolean {
        if (token.length < 2) return false
        if (token.startsWith("http://") || token.startsWith("https://")) return false
        return token.startsWith("/") || token.startsWith("./") || token.startsWith("../") ||
            token.startsWith("~/") || (token.contains("/") && !token.startsWith("-"))
    }
}
