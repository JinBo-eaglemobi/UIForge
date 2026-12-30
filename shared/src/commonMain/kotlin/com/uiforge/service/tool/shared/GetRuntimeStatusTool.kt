package com.uiforge.service.tool.shared

import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolContent
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

import kotlinx.serialization.json.*
import com.uiforge.ProjectConfig
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.manager.ConfigManager
import com.uiforge.manager.PromptManager
import com.uiforge.model.export.PreviewBrowserMode
import com.uiforge.model.ui.BaseBlock
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.service.game.createEmbeddedBrowserControlBridge
import com.uiforge.service.game.createEmbeddedPreviewBridge
import com.uiforge.service.mcp.McpInteractionBridge
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.mcp.PreviewRuntimeRegistry
import com.uiforge.service.mcp.UiRoadmapRegistry
import com.uiforge.utils.LocalFileStorage
import com.uiforge.viewmodel.AppSettingsViewModel

/**
 * 获取应用运行环境状态工具
 */
class GetRuntimeStatusTool(
    private val configManager: ConfigManager = ConfigManager(),
    private val repository: TemplateRepository = TemplateRepository(),
    private val promptManager: PromptManager = PromptManager(LocalFileStorage())
) : ToolDefinition {

    override val name: String = "get_runtime_status"

    override val description: String =
        "Get current application runtime status: app version, active UI Studio workspace (project name, active view, selectedBlock bounds/children, activeContainer), masked API keys, project counts, and active game preview URL if running."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {})
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        onProgress?.invoke(0.2f, "正在收集运行时健康数据...")

        val templates = try {
            repository.getTemplates()
        } catch (_: Exception) {
            emptyList()
        }

        val geminiKey = configManager.loadKey("GEMINI_API_KEY")?.ifBlank { null }
            ?: configManager.loadGlobalGeminiKey()?.ifBlank { null }
        val nanobananaKey = configManager.loadKey("NANOBANANA_API_KEY")?.ifBlank { null }
        val baseUrl = configManager.loadKey("GEMINI_BASE_URL")?.ifBlank { null }
            ?: "https://generativelanguage.googleapis.com"

        fun maskKey(key: String?): String {
            if (key.isNullOrBlank()) return "UNSET"
            if (key.length <= 8) return "******"
            return "${key.take(4)}...${key.takeLast(4)}"
        }

        var customizedPromptsCount = 0
        promptManager.promptMetas.forEach { meta ->
            try {
                if (promptManager.isCustomized(meta.id)) {
                    customizedPromptsCount++
                }
            } catch (_: Exception) {}
        }

        fun encodeBlockSummary(block: BaseBlock): JsonObject = buildJsonObject {
            put("id", block.id)
            put("type", block.type.name)
            put("bounds", buildJsonObject {
                put("left", block.bounds.left)
                put("top", block.bounds.top)
                put("width", block.bounds.width)
                put("height", block.bounds.height)
            })
            if (block is UIStudioBlock && !block.url.isNullOrBlank()) {
                put("url", block.url)
            }
            val isContainer = block.type == UIBlockType.COMPONENT || block.type == UIBlockType.LIST || block.children.isNotEmpty() || (block is UIStudioBlock && block.targetPageId != null)
            put("isContainer", isContainer)
            put("childrenCount", block.children.size)
            if (block.children.isNotEmpty()) {
                put("children", buildJsonArray {
                    block.children.forEach { child ->
                        add(buildJsonObject {
                            put("id", child.id)
                            put("type", child.type.name)
                            put("bounds", buildJsonObject {
                                put("left", child.bounds.left)
                                put("top", child.bounds.top)
                                put("width", child.bounds.width)
                                put("height", child.bounds.height)
                            })
                            if (child is UIStudioBlock && !child.url.isNullOrBlank()) {
                                put("url", child.url)
                            }
                            put("childrenCount", child.children.size)
                        })
                    }
                })
            }
        }

        val studioVm = McpUiActionPipeline.getActiveUiStudioViewModel()

        val resultJson = buildJsonObject {
            put("version", ProjectConfig.VERSION)
            put("uiReachable", McpInteractionBridge.isUiReachable())
            put("currentScreen", UiRoadmapRegistry.currentScreen.value.name)
            put("isUiFollowEnabled", UiRoadmapRegistry.isUiFollowEnabled.value)
            put("isAiExecuting", UiRoadmapRegistry.isAiExecuting.value)
            put("generatingProjectsCount", UiRoadmapRegistry.generatingProjects.value.size)
            put("templatesCount", templates.size)
            put("customizedPromptsCount", customizedPromptsCount)
            put("totalRegisteredPrompts", promptManager.promptMetas.size)
            if (studioVm != null) {
                val st = studioVm.state
                put("activeWorkspace", buildJsonObject {
                    put("mode", "UI_STUDIO")
                    put("projectName", st.project?.projectId ?: "")
                    put("currentViewId", st.currentView?.id ?: "")
                    put("currentViewName", st.currentView?.id ?: "")
                    put("currentViewWidth", st.currentView?.width ?: st.canvasWidth.toInt())
                    put("currentViewHeight", st.currentView?.height ?: st.canvasHeight.toInt())
                    put("selectedBlockId", st.selectedBlockId)
                    val selBlock = st.selectedBlock
                    if (selBlock != null) {
                        put("selectedBlock", encodeBlockSummary(selBlock))
                    } else {
                        put("selectedBlock", JsonNull)
                    }
                    put("activeContainerId", st.activeContainerId)
                    val actContainer = st.activeContainerBlock
                    if (actContainer != null) {
                        put("activeContainer", encodeBlockSummary(actContainer))
                    } else {
                        put("activeContainer", JsonNull)
                    }
                })
            } else {
                put("activeWorkspace", JsonNull)
            }
            put("apiCredentials", buildJsonObject {
                put("geminiKeyConfigured", !geminiKey.isNullOrBlank())
                put("geminiKeyMasked", maskKey(geminiKey))
                put("nanobananaKeyConfigured", !nanobananaKey.isNullOrBlank())
                put("nanobananaKeyMasked", maskKey(nanobananaKey))
                put("geminiBaseUrl", baseUrl)
            })

            val previewSnapshot = PreviewRuntimeRegistry.current()
            if (previewSnapshot.isRunning || !previewSnapshot.activePreviewUrl.isNullOrBlank() || previewSnapshot.mountedPreviews.isNotEmpty()) {
                val activeGamePath = studioVm?.state?.project?.gameProjectPath?.replace('\\', '/')?.trimEnd('/')
                val resolvedPreviewUrl = (if (!activeGamePath.isNullOrBlank()) previewSnapshot.mountedPreviews[activeGamePath]?.fullPreviewUrl else null)
                    ?: previewSnapshot.activePreviewUrl
                if (!resolvedPreviewUrl.isNullOrBlank()) {
                    put("previewUrl", resolvedPreviewUrl)
                }
                put("previewServer", buildJsonObject {
                    put("isRunning", previewSnapshot.isRunning)
                    put("httpPort", previewSnapshot.httpPort)
                    put("httpsPort", previewSnapshot.httpsPort)
                    put("preferredHttpPort", previewSnapshot.preferredHttpPort)
                    put("preferredHttpsPort", previewSnapshot.preferredHttpsPort)
                    put("httpPortFallback", previewSnapshot.httpPortFallback)
                    put("httpsPortFallback", previewSnapshot.httpsPortFallback)
                    if (previewSnapshot.activePreviewUrl != null) {
                        put("activePreviewUrl", previewSnapshot.activePreviewUrl)
                    } else {
                        put("activePreviewUrl", JsonNull)
                    }
                    put("mountedPreviews", buildJsonArray {
                        previewSnapshot.mountedPreviews.values.forEach { entry ->
                            add(buildJsonObject {
                                put("gameRootDirPath", entry.gameRootDirPath)
                                put("rootKey", entry.rootKey)
                                put("rawUrl", entry.rawUrl)
                                put("fullPreviewUrl", entry.fullPreviewUrl)
                                put("useHttps", entry.useHttps)
                            })
                        }
                    })
                })
            }

            val browserBridge = createEmbeddedBrowserControlBridge()
            val previewBridge = createEmbeddedPreviewBridge()
            val browserSupported = browserBridge.isPlatformSupported()
            val kernelReady = previewBridge.isKernelReady()

            val rawBrowserMode = configManager.loadKey(AppSettingsViewModel.KEY_PREVIEW_BROWSER_MODE)
            val previewBrowserMode = PreviewBrowserMode.entries.firstOrNull { it.name == rawBrowserMode }
                ?: PreviewBrowserMode.EMBEDDED

            var hasActiveBrowser = false
            var cdpPort = 0
            if (browserSupported && kernelReady) {
                try {
                    val statusObj = Json.parseToJsonElement(browserBridge.getStatus()).jsonObject
                    hasActiveBrowser = statusObj["hasActiveBrowser"]?.jsonPrimitive?.booleanOrNull ?: false
                    cdpPort = statusObj["cdpPort"]?.jsonPrimitive?.intOrNull ?: 0
                } catch (_: Exception) {}
            }

            val guidance = when {
                !browserSupported ->
                    "Embedded browser is not supported on this platform, so browser_* tools are disabled. Reuse previewUrl from previewServer (do NOT start a standalone http.server)."
                !kernelReady ->
                    "Embedded browser kernel is not installed, so browser_* tools are disabled. Reuse previewUrl from previewServer (do NOT start a standalone http.server)."
                !hasActiveBrowser ->
                    "Embedded browser kernel is ready but no browser window is active (user preference: ${previewBrowserMode.name}). Reuse previewUrl from previewServer and call browser_tab_control(action='open_preview', url=<previewUrl>) or browser_navigate(action='goto', url=<previewUrl>) to open an isolated embedded preview window without changing user settings. Do NOT start a standalone http.server."
                else ->
                    "Embedded browser is active. Use browser_* tools directly to inspect and debug the page."
            }

            put("embeddedBrowser", buildJsonObject {
                put("supported", browserSupported)
                put("kernelReady", kernelReady)
                put("hasActiveBrowser", hasActiveBrowser)
                put("previewBrowserMode", previewBrowserMode.name)
                put("cdpPort", cdpPort)
                put("guidance", guidance)
            })
        }

        return ToolResult.success(resultJson.toString())
    }
}

