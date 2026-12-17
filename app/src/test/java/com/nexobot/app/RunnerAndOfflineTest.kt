package com.nexobot.app

import com.nexobot.app.agent.OfflineInterpreter
import com.nexobot.app.agent.OfflinePlan
import com.nexobot.app.model.ToolStatus
import com.nexobot.app.runner.OutputLimiter
import com.nexobot.app.runner.ShellRunner
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunnerAndOfflineTest {

    @Test
    fun outputLimiterKeepsShortOutput() {
        val (text, truncated) = OutputLimiter.preview("hello", 100, 10)
        assertEquals("hello", text)
        assertFalse(truncated)
    }

    @Test
    fun outputLimiterCapsCharsAndLines() {
        val (charsText, charsTruncated) = OutputLimiter.preview("abcdefghij", 4, 100)
        assertTrue(charsTruncated)
        assertTrue(charsText.startsWith("abcd"))
        assertTrue(charsText.contains("output truncated"))

        val manyLines = (1..20).joinToString("\n") { "line $it" }
        val (lineText, lineTruncated) = OutputLimiter.preview(manyLines, 10_000, 5)
        assertTrue(lineTruncated)
        assertTrue(lineText.startsWith("line 1"))
        assertFalse(lineText.contains("line 6"))
    }

    @Test
    fun shellRunnerRunsAndCapturesOutput() = runBlocking {
        val runner = ShellRunner()
        val result = runner.run("printf hello", null, 5000, 1024, 100)
        assertEquals(ToolStatus.COMPLETED, result.status)
        assertEquals(0, result.exitCode)
        assertEquals("hello", result.output)
        assertFalse(result.truncated)
    }

    @Test
    fun shellRunnerReportsNonZeroExit() = runBlocking {
        val runner = ShellRunner()
        val result = runner.run("exit 3", null, 5000, 1024, 100)
        assertEquals(ToolStatus.FAILED, result.status)
        assertEquals(3, result.exitCode)
    }

    @Test
    fun shellRunnerEnforcesTimeout() = runBlocking {
        val runner = ShellRunner()
        val result = runner.run("sleep 5", null, 1000, 1024, 100)
        assertEquals(ToolStatus.TIMED_OUT, result.status)
        assertTrue(result.durationMs < 4000)
    }

    @Test
    fun shellRunnerCapsPreviewOutput() = runBlocking {
        val runner = ShellRunner()
        val result = runner.run("printf abcdefghij", null, 5000, 4, 100)
        assertEquals(ToolStatus.COMPLETED, result.status)
        assertTrue(result.truncated)
        assertTrue(result.output.startsWith("abcd"))
        assertTrue(result.fullOutput.contains("abcdefghij"))
    }

    @Test
    fun offlineInterpreterParsesQuickActions() {
        val run = OfflineInterpreter.plan("run: uname -a")
        assertTrue(run is OfflinePlan.Tool)
        assertEquals("run_shell_command", (run as OfflinePlan.Tool).request.name)
        assertTrue(run.request.arguments.contains("uname -a"))

        val list = OfflineInterpreter.plan("list files in my workspace")
        assertTrue(list is OfflinePlan.Tool)
        assertEquals("list_directory", (list as OfflinePlan.Tool).request.name)

        val read = OfflineInterpreter.plan("read README.md")
        assertTrue(read is OfflinePlan.Tool)
        assertEquals("read_file", (read as OfflinePlan.Tool).request.name)

        val info = OfflineInterpreter.plan("device info")
        assertTrue(info is OfflinePlan.Tool)
        assertEquals("get_device_info", (info as OfflinePlan.Tool).request.name)

        val tasks = OfflineInterpreter.plan("list tasks")
        assertTrue(tasks is OfflinePlan.Tool)
        assertEquals("list_tasks", (tasks as OfflinePlan.Tool).request.name)

        val text = OfflineInterpreter.plan("hello there")
        assertTrue(text is OfflinePlan.Text)
    }
}
