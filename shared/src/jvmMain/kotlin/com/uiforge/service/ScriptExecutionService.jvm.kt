package com.uiforge.service

import com.uiforge.getCurrentTimeMillis
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.PythonEnvResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.jetbrains.skiko.hostOs
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class JvmScriptExecutionService : ScriptExecutionService {

    companion object {
        private const val MAX_OUTPUT_BYTES = 16 * 1024 // 16 KB per stream
    }

    override suspend fun probeCapabilities(): ScriptRuntimeCapabilities = withContext(Dispatchers.IO) {
        val pythonCmd = PythonEnvResolver.resolvePythonExecutable()
        val nodeVersion = resolveNodeVersion()
        val shellCmd = resolveShellCommand()
        val recommended = when {
            pythonCmd != null -> "python"
            nodeVersion != null -> "node"
            else -> "shell"
        }
        ScriptRuntimeCapabilities(
            pythonAvailable = pythonCmd != null,
            pythonCommand = pythonCmd,
            nodeAvailable = nodeVersion != null,
            nodeVersion = nodeVersion,
            shellAvailable = shellCmd != null,
            shellName = shellCmd ?: if (hostOs.isWindows) "powershell" else "bash",
            recommendedLanguage = recommended
        )
    }

    override suspend fun execute(request: ScriptExecutionRequest): ScriptExecutionResult = withContext(Dispatchers.IO) {
        val taskId = "script_exec_${getCurrentTimeMillis()}"
        val targetLabel = request.scriptPath?.takeIf { it.isNotBlank() }?.let { File(it).name }
            ?: request.language.ifBlank { "auto" }
        BackgroundTaskManager.startTask(
            id = taskId,
            title = "执行脚本: $targetLabel",
            detail = "正在准备运行环境...",
            category = BackgroundTaskCategory.SYSTEM
        )
        try {
            val result = executeInternal(request, taskId)
            if (result.success) {
                BackgroundTaskManager.completeTask(taskId, "执行成功 (${result.durationMs}ms)")
            } else {
                BackgroundTaskManager.failTask(taskId, result.errorMessage ?: "退出码: ${result.exitCode}")
            }
            result
        } catch (e: CancellationException) {
            BackgroundTaskManager.cancelTask(taskId, "已取消")
            throw e
        } catch (t: Throwable) {
            BackgroundTaskManager.failTask(taskId, t.message ?: t::class.simpleName ?: "执行异常")
            throw t
        }
    }

    private suspend fun executeInternal(
        request: ScriptExecutionRequest,
        taskId: String
    ): ScriptExecutionResult = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        val rawScript = request.script?.takeIf { it.isNotBlank() }
        val rawScriptPath = request.scriptPath?.takeIf { it.isNotBlank() }

        if (rawScript == null && rawScriptPath == null) {
            return@withContext ScriptExecutionResult(
                success = false,
                selectedLanguage = request.language,
                runtimeCommand = "",
                exitCode = -1,
                stdout = "",
                stderr = "",
                errorMessage = "Either 'script' or 'scriptPath' must be provided."
            )
        }

        val caps = probeCapabilities()
        val normalizedLang = request.language.trim().lowercase().ifBlank { "auto" }
        val selectedLang = when (normalizedLang) {
            "python", "py" -> "python"
            "node", "nodejs", "js", "javascript" -> "node"
            "shell", "sh", "bash", "powershell", "pwsh" -> "shell"
            "auto" -> inferBestLanguage(rawScript, rawScriptPath, caps)
            else -> {
                return@withContext ScriptExecutionResult(
                    success = false,
                    selectedLanguage = normalizedLang,
                    runtimeCommand = "",
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    errorMessage = "Unsupported language '$normalizedLang'. Supported values: auto, python, node, shell."
                )
            }
        }

        val workDirFile = resolveWorkingDir(request.workingDir)
        if (!workDirFile.exists()) {
            workDirFile.mkdirs()
        }

        val timeoutSec = request.timeoutSeconds.coerceIn(1, 300)
        var tempScriptFile: File? = null

        try {
            val targetScriptFile: File = if (rawScriptPath != null) {
                val f = File(rawScriptPath).let { if (it.isAbsolute) it else File(workDirFile, rawScriptPath) }
                if (!f.exists() || !f.isFile) {
                    return@withContext ScriptExecutionResult(
                        success = false,
                        selectedLanguage = selectedLang,
                        runtimeCommand = "",
                        exitCode = -1,
                        stdout = "",
                        stderr = "",
                        errorMessage = "Script file not found: ${f.absolutePath}"
                    )
                }
                f
            } else {
                val ext = when (selectedLang) {
                    "python" -> "py"
                    "node" -> "mjs"
                    else -> if (hostOs.isWindows) "ps1" else "sh"
                }
                val tempDir = java.io.File(LocalFileStorage().getDataDir(), "temp/scripts").apply { mkdirs() }
                val f = java.io.File(tempDir, "exec_${System.currentTimeMillis()}_${(1000..9999).random()}.$ext")
                f.writeText(rawScript!!, StandardCharsets.UTF_8)
                tempScriptFile = f
                f
            }

            val command = buildCommand(selectedLang, caps, targetScriptFile, request.args)
                ?: return@withContext ScriptExecutionResult(
                    success = false,
                    selectedLanguage = selectedLang,
                    runtimeCommand = "",
                    exitCode = -1,
                    stdout = "",
                    stderr = "",
                    errorMessage = buildUnavailableRuntimeError(selectedLang, caps)
                )

            BackgroundTaskManager.updateTask(taskId, detail = "正在运行 $selectedLang 脚本...")

            val pb = ProcessBuilder(command).directory(workDirFile)
            pb.environment()["PYTHONIOENCODING"] = "utf-8"
            pb.environment()["NODE_NO_WARNINGS"] = "1"

            val process = pb.start()
            val (stdoutPair, stderrPair, finished) = coroutineScope {
                val outDeferred = async { readStreamBounded(process.inputStream, MAX_OUTPUT_BYTES) }
                val errDeferred = async { readStreamBounded(process.errorStream, MAX_OUTPUT_BYTES) }
                val completed = process.waitFor(timeoutSec.toLong(), TimeUnit.SECONDS)
                if (!completed) {
                    process.destroyForcibly()
                    process.waitFor(2, TimeUnit.SECONDS)
                }
                Triple(outDeferred.await(), errDeferred.await(), completed)
            }

            val duration = System.currentTimeMillis() - startTime
            val exitCode = if (finished) process.exitValue() else -1
            val (stdoutStr, stdoutTrunc) = stdoutPair
            val (stderrStr, stderrTrunc) = stderrPair

            ScriptExecutionResult(
                success = finished && exitCode == 0,
                selectedLanguage = selectedLang,
                runtimeCommand = command.firstOrNull().orEmpty(),
                exitCode = exitCode,
                stdout = stdoutStr,
                stderr = stderrStr,
                stdoutTruncated = stdoutTrunc,
                stderrTruncated = stderrTrunc,
                timedOut = !finished,
                durationMs = duration,
                errorMessage = if (!finished) "Script execution timed out after ${timeoutSec}s." else null
            )
        } catch (t: Throwable) {
            ScriptExecutionResult(
                success = false,
                selectedLanguage = selectedLang,
                runtimeCommand = "",
                exitCode = -1,
                stdout = "",
                stderr = "",
                durationMs = System.currentTimeMillis() - startTime,
                errorMessage = "Script execution failed: ${t.message ?: t::class.simpleName}"
            )
        } finally {
            tempScriptFile?.let { runCatching { it.delete() } }
        }
    }

    private fun inferBestLanguage(
        script: String?,
        scriptPath: String?,
        caps: ScriptRuntimeCapabilities
    ): String {
        val ext = scriptPath?.substringAfterLast('.', "")?.lowercase()
        when (ext) {
            "py" -> if (caps.pythonAvailable) return "python"
            "js", "mjs", "cjs" -> if (caps.nodeAvailable) return "node"
            "ps1", "sh", "bat", "cmd" -> return "shell"
        }

        if (!script.isNullOrBlank()) {
            val trimmed = script.trim()
            val looksLikeNode = trimmed.contains("require(") ||
                trimmed.contains("process.argv") ||
                trimmed.contains("console.log(") ||
                trimmed.contains("import fs from") ||
                trimmed.contains("from 'fs'") ||
                trimmed.contains("from \"fs\"") ||
                trimmed.contains("async function ")
            val looksLikePython = trimmed.contains("from PIL ") ||
                trimmed.contains("import cv2") ||
                trimmed.contains("import numpy") ||
                trimmed.contains("def ") ||
                trimmed.contains("if __name__") ||
                trimmed.startsWith("import ")
            val looksLikeShell = trimmed.startsWith("#!/bin/") ||
                trimmed.contains("\$env:") ||
                trimmed.contains("Get-ChildItem")

            if (looksLikeNode && caps.nodeAvailable) return "node"
            if (looksLikePython && caps.pythonAvailable) return "python"
            if (looksLikeShell && caps.shellAvailable) return "shell"
        }

        return caps.recommendedLanguage
    }

    private fun buildCommand(
        lang: String,
        caps: ScriptRuntimeCapabilities,
        scriptFile: File,
        args: List<String>
    ): List<String>? {
        return when (lang) {
            "python" -> {
                val py = caps.pythonCommand ?: return null
                listOf(py, "-u", scriptFile.absolutePath) + args
            }
            "node" -> {
                if (!caps.nodeAvailable) return null
                listOf("node", scriptFile.absolutePath) + args
            }
            "shell" -> {
                val shell = caps.shellName
                if (hostOs.isWindows) {
                    if (shell.contains("pwsh") || shell.contains("powershell")) {
                        listOf(shell, "-NoProfile", "-ExecutionPolicy", "Bypass", "-File", scriptFile.absolutePath) + args
                    } else {
                        listOf("cmd", "/c", scriptFile.absolutePath) + args
                    }
                } else {
                    listOf(shell, scriptFile.absolutePath) + args
                }
            }
            else -> null
        }
    }

    private fun buildUnavailableRuntimeError(lang: String, caps: ScriptRuntimeCapabilities): String {
        val available = buildList {
            if (caps.pythonAvailable) add("python")
            if (caps.nodeAvailable) add("node (${caps.nodeVersion})")
            if (caps.shellAvailable) add("shell (${caps.shellName})")
        }.joinToString(", ")
        return "Requested runtime '$lang' is not available on this host. Available runtimes: [$available]."
    }

    private suspend fun resolveWorkingDir(workingDir: String?): java.io.File {
        val root = java.io.File(LocalFileStorage().getDataDir())
        if (workingDir.isNullOrBlank()) return root
        val f = java.io.File(workingDir)
        return if (f.isAbsolute) f else java.io.File(root, workingDir)
    }

    private fun resolveNodeVersion(): String? {
        return try {
            val process = ProcessBuilder("node", "--version").redirectErrorStream(true).start()
            val out = process.inputStream.bufferedReader().readText().trim()
            if (process.waitFor(3, TimeUnit.SECONDS) && process.exitValue() == 0 && out.isNotBlank()) {
                out.removePrefix("v")
            } else null
        } catch (_: Throwable) {
            null
        }
    }

    private fun resolveShellCommand(): String? {
        val candidates = if (hostOs.isWindows) listOf("pwsh", "powershell", "cmd") else listOf("bash", "sh")
        for (cmd in candidates) {
            try {
                val checkArgs = if (cmd == "cmd") listOf(cmd, "/c", "echo ok") else listOf(cmd, "--version")
                val p = ProcessBuilder(checkArgs).redirectErrorStream(true).start()
                if (p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0) {
                    return cmd
                }
            } catch (_: Throwable) {
            }
        }
        return if (hostOs.isWindows) "powershell" else "sh"
    }

    private fun readStreamBounded(stream: java.io.InputStream, maxBytes: Int): Pair<String, Boolean> {
        val buffer = ByteArrayOutputStream()
        val chunk = ByteArray(4096)
        var truncated = false
        var total = 0
        while (true) {
            val n = stream.read(chunk)
            if (n <= 0) break
            val remaining = maxBytes - total
            if (remaining > 0) {
                val toWrite = minOf(n, remaining)
                buffer.write(chunk, 0, toWrite)
                total += toWrite
                if (toWrite < n) truncated = true
            } else {
                truncated = true
            }
        }
        return String(buffer.toByteArray(), StandardCharsets.UTF_8) to truncated
    }
}

actual fun createScriptExecutionService(): ScriptExecutionService = JvmScriptExecutionService()
