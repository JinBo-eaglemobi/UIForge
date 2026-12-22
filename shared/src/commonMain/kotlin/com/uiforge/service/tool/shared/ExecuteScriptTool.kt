package com.uiforge.service.tool.shared

import com.uiforge.manager.AppConfigStore
import com.uiforge.manager.ConfigManager
import com.uiforge.service.ScriptExecutionRequest
import com.uiforge.service.createScriptExecutionService
import com.uiforge.service.mcp.McpInteractionBridge
import com.uiforge.service.mcp.McpJobManager
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * 自适应多语言本地脚本执行工具（Python / Node.js / Shell）
 */
class ExecuteScriptTool(
    private val configManager: ConfigManager = ConfigManager()
) : ToolDefinition {

    override val name: String = "execute_script"

    override val description: String =
        "Execute a local script using the best available host runtime (auto, python, node, or shell). Supports inline script or scriptPath, custom args, workingDir, and timeoutSeconds. READ-ONLY ANALYSIS ONLY: use it for measurement, statistics and computation (e.g. OpenCV/Pillow/Sharp pixel inspection) when standard tools are insufficient. Scripts must never create, overwrite or delete project files such as asset_library.json, assets/** or page JSON files; manage assets and layouts through the official tools (save_image_to_asset_library, edit_view_layout) instead. The system verifies project file integrity after every script execution and whenever the asset library is loaded or refreshed, so externally rewritten files are detected and their hash references repaired automatically. Requires user confirmation unless auto-execution is enabled in AI settings."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        destructiveHint = true,
        idempotentHint = false
    )

    // 等待用户确认弹窗决策时不设外层调度超时，脚本执行自身超时仍由内部 ScriptExecutor 按 timeoutSeconds 控制
    override val timeoutMs: Long = Long.MAX_VALUE

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("language", buildJsonObject {
                put("type", "string")
                put("enum", buildJsonArray {
                    add("auto")
                    add("python")
                    add("node")
                    add("shell")
                })
                put("description", "Optional: Script runtime ('auto' | 'python' | 'node' | 'shell'). Defaults to 'auto', which detects script syntax or file extension and selects the best available host runtime.")
            })
            put("script", buildJsonObject {
                put("type", "string")
                put("description", "Inline script source code to execute (written to a temporary file and cleaned up automatically). Provide either 'script' or 'scriptPath'.")
            })
            put("scriptPath", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Path to an existing local script file (absolute or relative to workingDir).")
            })
            put("args", buildJsonObject {
                put("type", "array")
                put("items", buildJsonObject { put("type", "string") })
                put("description", "Optional: Command-line arguments passed to the script.")
            })
            put("workingDir", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Working directory for script execution (defaults to ~/.uiforge/ root).")
            })
            put("timeoutSeconds", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Execution timeout in seconds (1..300, default 60).")
            })
            put("async", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Run asynchronously and return a jobId for get_job_status polling (defaults to false for immediate stdout/stderr output).")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val language = arguments["language"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { "auto" } ?: "auto"
        val script = arguments["script"]?.jsonPrimitive?.contentOrNull
        val scriptPath = arguments["scriptPath"]?.jsonPrimitive?.contentOrNull

        if (script.isNullOrBlank() && scriptPath.isNullOrBlank()) {
            return ToolResult.error("Either 'script' or 'scriptPath' must be provided.")
        }

        // 检查 AI 配置中是否已开启“免确认自动执行脚本”
        val autoAllowed = runCatching {
            AppConfigStore.loadEffectiveKey("ALLOW_AI_SCRIPT_AUTO_EXECUTION", configManager = configManager)?.toBooleanStrictOrNull() ?: false
        }.getOrDefault(false)

        if (!autoAllowed) {
            val workDirDesc = arguments["workingDir"]?.jsonPrimitive?.contentOrNull ?: "~/.uiforge/"
            val previewSection = if (!script.isNullOrBlank()) {
                val raw = script.trim()
                val langTag = when (language.lowercase()) {
                    "python" -> "python"
                    "node", "js", "javascript" -> "javascript"
                    "shell", "sh", "bash" -> "bash"
                    else -> ""
                }
                val fence = if ("```" in raw) "````" else "```"
                "**脚本预览**\n\n$fence$langTag\n$raw\n$fence"
            } else {
                "**脚本预览**\n\n文件：`$scriptPath`"
            }
            val confirmResult = McpInteractionBridge.requestConfirmation(
                title = "AI 请求执行本地脚本 ($language)",
                message = "AI 准备在工作目录 `$workDirDesc` 下运行本地脚本。\n\n$previewSection\n\n> 可在 **设置 → AI → 工具门禁** 中开启「允许 AI 免确认执行本地脚本」",
                confirmText = "允许执行",
                dismissText = "拒绝",
                isDestructive = true,
                rememberOptionLabel = "以后允许 AI 免确认执行本地脚本（可在 设置 → AI → 工具门禁 中关闭）"
            )
            if (!confirmResult.approved) {
                return ToolResult.error("User denied script execution permission. Do not retry execute_script without user consent; use built-in tools or ask the user.")
            }
            if (confirmResult.rememberSelected) {
                runCatching {
                    AppConfigStore.saveEffectiveKey("ALLOW_AI_SCRIPT_AUTO_EXECUTION", "true", configManager = configManager)
                }
            }
        }

        val isAsync = arguments["async"]?.jsonPrimitive?.booleanOrNull ?: false
        if (isAsync) {
            val jobId = McpJobManager.submitJob(name) { reporter ->
                executeInternal(arguments, reporter)
            }
            val initialJson = buildJsonObject {
                put("success", true)
                put("jobId", jobId)
                put("status", "PENDING")
                put("message", "Script execution submitted as background job. Call 'get_job_status' with waitSeconds to poll results.")
            }.toString()
            return ToolResult.text(initialJson)
        }

        return executeInternal(arguments, onProgress)
    }

    private suspend fun executeInternal(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val language = arguments["language"]?.jsonPrimitive?.contentOrNull?.trim()?.ifBlank { "auto" } ?: "auto"
        val script = arguments["script"]?.jsonPrimitive?.contentOrNull
        val scriptPath = arguments["scriptPath"]?.jsonPrimitive?.contentOrNull
        val workingDir = arguments["workingDir"]?.jsonPrimitive?.contentOrNull
        val timeoutSeconds = arguments["timeoutSeconds"]?.jsonPrimitive?.intOrNull ?: 60
        val args = (arguments["args"] as? JsonArray)
            ?.mapNotNull { it.jsonPrimitive.contentOrNull }
            ?: emptyList()

        onProgress?.invoke(0.2f, "Probing host script runtime and executing ($language)...")
        val service = createScriptExecutionService()
        val res = service.execute(
            ScriptExecutionRequest(
                language = language,
                script = script,
                scriptPath = scriptPath,
                args = args,
                workingDir = workingDir,
                timeoutSeconds = timeoutSeconds
            )
        )
        onProgress?.invoke(1.0f, "Script execution finished (exitCode=${res.exitCode})")

        val resultJson = buildJsonObject {
            put("success", res.success)
            put("selectedLanguage", res.selectedLanguage)
            put("runtimeCommand", res.runtimeCommand)
            put("exitCode", res.exitCode)
            put("durationMs", res.durationMs)
            put("timedOut", res.timedOut)
            put("stdout", res.stdout)
            put("stderr", res.stderr)
            if (res.stdoutTruncated) put("stdoutTruncated", true)
            if (res.stderrTruncated) put("stderrTruncated", true)
            res.errorMessage?.let { put("errorMessage", it) }
        }.toString()

        return if (res.success) {
            ToolResult.text(resultJson)
        } else {
            ToolResult(
                content = listOf(com.uiforge.service.tool.ToolContent.Text(resultJson)),
                isError = true
            )
        }
    }
}
