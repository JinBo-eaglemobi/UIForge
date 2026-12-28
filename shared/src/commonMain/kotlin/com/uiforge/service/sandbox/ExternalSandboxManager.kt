package com.uiforge.service.sandbox

import androidx.compose.ui.graphics.ImageBitmap
import com.uiforge.getCurrentTimeMillis
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.AppScreen
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.sandbox.SandboxContentType
import com.uiforge.model.sandbox.SandboxDocumentTab
import com.uiforge.model.sandbox.SandboxLayoutFormat
import com.uiforge.model.sandbox.SandboxLayoutNode
import com.uiforge.model.sandbox.SandboxLayoutPage
import com.uiforge.model.sandbox.SandboxUifbMetadata
import com.uiforge.model.ui.SerialRect
import com.uiforge.state.sandbox.ExternalSandboxState
import com.uiforge.ui.component.ToastType
import com.uiforge.utils.AppLogger
import com.uiforge.utils.Toast
import com.uiforge.utils.getLocalFileSize
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.toComposeImageBitmap
import com.uiforge.utils.toImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.getString
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.sandbox_empty_file_error
import uiforge.composeapp.generated.resources.sandbox_file_too_large
import uiforge.composeapp.generated.resources.sandbox_json_parse_error
import uiforge.composeapp.generated.resources.sandbox_read_failed
import uiforge.composeapp.generated.resources.sandbox_src_not_found
import uiforge.composeapp.generated.resources.sandbox_uifb_decode_error
import uiforge.composeapp.generated.resources.sandbox_unknown_error
import uiforge.composeapp.generated.resources.sandbox_unsupported_format_exact
import kotlin.math.roundToInt

/**
 * 外部文件只读隔离沙盒管理器。
 *
 * 【绝对隔离原则】：
 * 1. 仅在纯内存状态（[_state] 与 [bitmapCache]）中装载外部拖入文件；
 * 2. 绝不读取、写入、修改或污染任何工程数据（`ProjectState` / `TemplateRepository` / `UIAssetLibrary`）；
 * 3. 对 `.json`、`.md`/`.markdown` 及本程序导出的 `UIFB` UI 二进制包（通常为 `.bin`）进行安全解析；
 *    其它格式经检测确认为非 UI 二进制格式后直接提示「不支持该格式文件」；
 * 4. 当关闭单个页签或退出沙盒时立即销毁对应内存快照与位图缓存。
 */
class ExternalSandboxManager {
    companion object {
        private const val TAG = "ExternalSandbox"
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(ExternalSandboxState())
    val state: StateFlow<ExternalSandboxState> = _state.asStateFlow()

    private val bitmapMutex = Mutex()
    private val bitmapCache = mutableMapOf<String, ImageBitmap?>()
    private val encodedAtlasBytesCache = mutableMapOf<String, ByteArray>()

    fun setDragHovering(hovering: Boolean) {
        _state.update { if (it.isDragHovering == hovering) it else it.copy(isDragHovering = hovering) }
    }

    /**
     * 安全接收外部拖放文件路径列表：
     * - `.json` / `.md` / `.markdown` 直接按对应引擎解析打开；
     * - 其它扩展名尝试校验是否为本程序导出的 `UIFB` UI 二进制格式，是则解压还原布局打开，否则提示不支持该格式文件。
     */
    fun openDroppedFiles(
        paths: List<String>,
        currentScreen: AppScreen,
        onNavigateToSandbox: () -> Unit
    ) {
        setDragHovering(false)
        if (paths.isEmpty()) return
        AppLogger.i(TAG, "[拖放外部文件] 接收到外部拖放文件: count=${paths.size}, currentScreen=$currentScreen")

        scope.launch {
            val taskId = "sandbox_drop_${getCurrentTimeMillis()}"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "校验拖入文件",
                detail = "正在检查 ${paths.size} 个文件...",
                category = BackgroundTaskCategory.SYSTEM
            )
            try {
                val acceptedPaths = mutableListOf<String>()
                val rejectedNames = mutableListOf<String>()

                for (rawPath in paths) {
                    if (SandboxSecurityConfig.isTextLayoutOrDocExtension(rawPath)) {
                        acceptedPaths += rawPath
                        continue
                    }
                    // 其它格式：先探测体积并检验是否为程序导出的 UIFB 二进制格式
                    val fileName = SandboxSecurityConfig.extractFileName(rawPath)
                    val fileSize = withContext(Dispatchers.Default) { getLocalFileSize(rawPath) }
                    if (fileSize <= 0L || fileSize > SandboxSecurityConfig.MAX_FILE_SIZE_BYTES) {
                        rejectedNames += fileName
                        continue
                    }
                    val bytes = withContext(Dispatchers.Default) { readLocalFileBytes(rawPath) }
                    if (bytes != null && hasUifbMagicHeader(bytes)) {
                        acceptedPaths += rawPath
                    } else {
                        rejectedNames += fileName
                    }
                }

                if (rejectedNames.isNotEmpty()) {
                    val msg = getString(
                        Res.string.sandbox_unsupported_format_exact,
                        rejectedNames.joinToString(", ")
                    )
                    Toast.show(message = msg, type = ToastType.INFO)
                }

                AppLogger.i(TAG, "[拖放外部文件] 校验拖放文件完成: acceptedCount=${acceptedPaths.size}, rejectedCount=${rejectedNames.size}")
                BackgroundTaskManager.completeTask(taskId, "已接收 ${acceptedPaths.size} 个文件")
                if (acceptedPaths.isEmpty()) return@launch

                if (currentScreen != AppScreen.EXTERNAL_SANDBOX) {
                    _state.update { it.copy(returnScreen = currentScreen) }
                }
                onNavigateToSandbox()
                acceptedPaths.forEach { path -> loadExternalFileIntoTab(path) }
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                BackgroundTaskManager.failTask(taskId, e.message ?: "校验失败")
            }
        }
    }

    /**
     * 双击含 `src` 或 `targetPageId` 的模块，在新沙盒页签打开引用界面（支持 `.json` 与 `.bin`）。
     */
    fun openExternalSrcInNewTab(tabId: String, node: SandboxLayoutNode) {
        val tab = _state.value.tabs.find { it.tabId == tabId } ?: return
        val srcRef = node.externalSrc?.takeIf { it.isNotBlank() }
            ?: node.targetPageId?.takeIf { it.isNotBlank() }?.let { "$it.json" }
            ?: return
        AppLogger.i(TAG, "[打开外部引用页签] 打开引用界面: tabId=$tabId, srcRef=$srcRef, targetPageId=${node.targetPageId}")

        // 若目标界面本身就在当前合包的其它页签中，优先直接切换或打开
        val targetId = node.targetPageId
        if (!targetId.isNullOrBlank()) {
            val bundleIdx = tab.layoutPages.indexOfFirst { it.pageId == targetId || it.pageName == targetId }
            if (bundleIdx >= 0 && tab.layoutPages.size > 1 && bundleIdx != tab.activeLayoutPageIndex) {
                selectLayoutPage(tabId, bundleIdx)
                return
            }
        }

        scope.launch {
            val resolvedPath = SandboxJsonLayoutParser.resolveExternalSrcFile(srcRef, tab.baseDir)
            if (resolvedPath == null) {
                val msg = getString(Res.string.sandbox_src_not_found, srcRef)
                Toast.show(message = msg, type = ToastType.INFO)
                return@launch
            }
            loadExternalFileIntoTab(resolvedPath)
        }
    }

    private fun loadExternalFileIntoTab(filePath: String) {
        val fileName = SandboxSecurityConfig.extractFileName(filePath)
        val baseDir = SandboxSecurityConfig.extractParentDir(filePath)
        val ext = SandboxSecurityConfig.getExtension(filePath)
        val existingTab = _state.value.tabs.find { it.filePath == filePath }
        val tabId = existingTab?.tabId ?: "sandbox_${getCurrentTimeMillis()}_${filePath.hashCode()}"

        val placeholderTab = SandboxDocumentTab(
            tabId = tabId,
            fileName = fileName,
            filePath = filePath,
            baseDir = baseDir,
            contentType = if (ext == "md" || ext == "markdown") SandboxContentType.MARKDOWN else SandboxContentType.JSON_RAW,
            isLoading = true
        )

        _state.update { cur ->
            val updatedTabs = if (existingTab != null) {
                cur.tabs.map { if (it.tabId == tabId) placeholderTab else it }
            } else {
                cur.tabs + placeholderTab
            }
            cur.copy(tabs = updatedTabs, activeTabId = tabId)
        }

        scope.launch {
            val taskId = "sandbox_parse_$tabId"
            BackgroundTaskManager.startTask(
                id = taskId,
                title = "解析沙盒文件: $fileName",
                detail = "正在读取并解析...",
                category = BackgroundTaskCategory.SYSTEM
            )
            val loadedTab = try {
                val parsed = parseFileSafely(tabId, filePath, fileName, baseDir, ext)
                if (parsed.contentType == SandboxContentType.ERROR) {
                    BackgroundTaskManager.failTask(taskId, parsed.errorMessage ?: "解析失败")
                } else {
                    BackgroundTaskManager.completeTask(taskId, "解析完成")
                }
                parsed
            } catch (e: CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消")
                throw e
            } catch (e: Exception) {
                AppLogger.w("ExternalSandbox", "沙盒解析外部文件异常 [$filePath]: ${e.message}")
                val fallbackDetail = e.message ?: getString(Res.string.sandbox_unknown_error)
                BackgroundTaskManager.failTask(taskId, fallbackDetail)
                SandboxDocumentTab(
                    tabId = tabId,
                    fileName = fileName,
                    filePath = filePath,
                    baseDir = baseDir,
                    contentType = SandboxContentType.ERROR,
                    isLoading = false,
                    errorMessage = getString(Res.string.sandbox_read_failed, fallbackDetail)
                )
            }

            _state.update { cur ->
                if (cur.tabs.none { it.tabId == tabId }) return@update cur
                cur.copy(tabs = cur.tabs.map { if (it.tabId == tabId) loadedTab else it })
            }
        }
    }

    private suspend fun parseFileSafely(
        tabId: String,
        filePath: String,
        fileName: String,
        baseDir: String,
        ext: String
    ): SandboxDocumentTab {
        val fileSize = withContext(Dispatchers.Default) { getLocalFileSize(filePath) }
        if (fileSize <= 0L) {
            return SandboxDocumentTab(
                tabId = tabId,
                fileName = fileName,
                filePath = filePath,
                baseDir = baseDir,
                fileSizeBytes = fileSize.coerceAtLeast(0L),
                contentType = SandboxContentType.ERROR,
                isLoading = false,
                errorMessage = getString(Res.string.sandbox_empty_file_error, fileName)
            )
        }

        if (fileSize > SandboxSecurityConfig.MAX_FILE_SIZE_BYTES) {
            return SandboxDocumentTab(
                tabId = tabId,
                fileName = fileName,
                filePath = filePath,
                baseDir = baseDir,
                fileSizeBytes = fileSize,
                contentType = SandboxContentType.ERROR,
                isLoading = false,
                errorMessage = getString(
                    Res.string.sandbox_file_too_large,
                    SandboxSecurityConfig.formatFileSize(fileSize)
                )
            )
        }

        val bytes = withContext(Dispatchers.Default) { readLocalFileBytes(filePath) }
            ?: return SandboxDocumentTab(
                tabId = tabId,
                fileName = fileName,
                filePath = filePath,
                baseDir = baseDir,
                fileSizeBytes = fileSize,
                contentType = SandboxContentType.ERROR,
                isLoading = false,
                errorMessage = getString(Res.string.sandbox_read_failed, fileName)
            )

        if (ext == "md" || ext == "markdown") {
            val rawText = bytes.decodeToString()
            val headings = SandboxMarkdownHeadingParser.parseHeadings(rawText)
            return SandboxDocumentTab(
                tabId = tabId,
                fileName = fileName,
                filePath = filePath,
                baseDir = baseDir,
                fileSizeBytes = fileSize,
                contentType = SandboxContentType.MARKDOWN,
                rawText = rawText,
                markdownHeadings = headings,
                activeHeadingId = headings.firstOrNull()?.id,
                isLoading = false
            )
        }

        // 若携带 UIFB 魔数头（程序导出的 UI 二进制格式），先解包并校验 CRC32
        var isUifbBinary = false
        var uifbMetadata: SandboxUifbMetadata? = null
        val jsonText: String = if (hasUifbMagicHeader(bytes) || ext == "bin") {
            val decodeRes = decodeUifbPayload(bytes)
            if (!decodeRes.isSuccess || decodeRes.jsonText.isBlank()) {
                val reason = decodeRes.errorMessage ?: getString(Res.string.sandbox_unknown_error)
                return SandboxDocumentTab(
                    tabId = tabId,
                    fileName = fileName,
                    filePath = filePath,
                    baseDir = baseDir,
                    fileSizeBytes = fileSize,
                    contentType = SandboxContentType.ERROR,
                    isUifbBinary = true,
                    isLoading = false,
                    errorMessage = getString(Res.string.sandbox_uifb_decode_error, reason)
                )
            }
            isUifbBinary = true
            uifbMetadata = SandboxUifbMetadata(
                headerVersion = decodeRes.headerVersion,
                flags = decodeRes.flags,
                rawLength = decodeRes.rawLength,
                compressedLength = decodeRes.compressedLength,
                crc32Hex = decodeRes.crc32Hex
            )
            decodeRes.jsonText
        } else if (ext == "json") {
            bytes.decodeToString()
        } else {
            return SandboxDocumentTab(
                tabId = tabId,
                fileName = fileName,
                filePath = filePath,
                baseDir = baseDir,
                fileSizeBytes = fileSize,
                contentType = SandboxContentType.ERROR,
                isLoading = false,
                errorMessage = getString(Res.string.sandbox_unsupported_format_exact, fileName)
            )
        }

        val assetResolver = SandboxAssetResolver(baseDir)
        val outcome = SandboxJsonLayoutParser.parse(
            rawText = jsonText,
            fileName = fileName,
            baseDir = baseDir,
            assetResolver = assetResolver
        )

        if (outcome.errorMessage != null) {
            return SandboxDocumentTab(
                tabId = tabId,
                fileName = fileName,
                filePath = filePath,
                baseDir = baseDir,
                fileSizeBytes = fileSize,
                contentType = SandboxContentType.ERROR,
                isUifbBinary = isUifbBinary,
                uifbMetadata = uifbMetadata,
                rawText = jsonText,
                isLoading = false,
                errorMessage = getString(Res.string.sandbox_json_parse_error, outcome.errorMessage)
            )
        }

        val hasLayout = outcome.layoutPages.isNotEmpty() && outcome.layoutFormat != SandboxLayoutFormat.UNKNOWN
        val initialControllerPages = outcome.layoutPages.firstOrNull()?.controllers
            ?.associate { it.name to it.selectedIndex }
            .orEmpty()
        return SandboxDocumentTab(
            tabId = tabId,
            fileName = fileName,
            filePath = filePath,
            baseDir = baseDir,
            fileSizeBytes = fileSize,
            contentType = if (hasLayout) SandboxContentType.JSON_LAYOUT else SandboxContentType.JSON_RAW,
            isLayoutDetected = hasLayout,
            isUifbBinary = isUifbBinary,
            uifbMetadata = uifbMetadata,
            layoutFormat = outcome.layoutFormat,
            rawText = jsonText,
            formattedJson = outcome.formattedJson,
            jsonTree = outcome.jsonTree,
            layoutPages = outcome.layoutPages,
            activeLayoutPageIndex = 0,
            selectedLayoutNodeId = null,
            activeControllerPages = initialControllerPages,
            isLoading = false,
            warningMessage = outcome.warningMessage
        )
    }

    fun switchTab(tabId: String) {
        AppLogger.d(TAG, "[切换页签] 切换沙盒页签: tabId=$tabId")
        _state.update { cur ->
            if (cur.tabs.any { it.tabId == tabId }) cur.copy(activeTabId = tabId) else cur
        }
    }

    fun closeTab(tabId: String, onAllClosed: (AppScreen) -> Unit) {
        AppLogger.i(TAG, "[关闭页签] 关闭沙盒页签: tabId=$tabId")
        var returnTarget: AppScreen? = null
        _state.update { cur ->
            val idx = cur.tabs.indexOfFirst { it.tabId == tabId }
            if (idx < 0) return@update cur
            val remaining = cur.tabs.filterNot { it.tabId == tabId }
            if (remaining.isEmpty()) {
                returnTarget = cur.returnScreen
                ExternalSandboxState(returnScreen = cur.returnScreen)
            } else {
                val nextActive = if (cur.activeTabId == tabId) {
                    remaining.getOrNull(idx.coerceAtMost(remaining.lastIndex))?.tabId
                } else {
                    cur.activeTabId
                }
                cur.copy(tabs = remaining, activeTabId = nextActive)
            }
        }
        returnTarget?.let { target ->
            clearMemoryCachesAsync()
            onAllClosed(target)
        }
    }

    fun closeAllAndClear(onClosed: (AppScreen) -> Unit) {
        val target = _state.value.returnScreen
        AppLogger.i(TAG, "[清空沙盒] 全部关闭并清空沙盒: returnScreen=$target")
        _state.value = ExternalSandboxState(returnScreen = target)
        clearMemoryCachesAsync()
        onClosed(target)
    }

    fun switchContentMode(tabId: String, mode: SandboxContentType) {
        AppLogger.d(TAG, "[切换展示模式] 切换页签展示模式: tabId=$tabId, mode=$mode")
        _state.update { cur ->
            cur.copy(
                tabs = cur.tabs.map { tab ->
                    if (tab.tabId == tabId) tab.copy(contentType = mode) else tab
                }
            )
        }
    }

    fun selectLayoutPage(tabId: String, pageIndex: Int) {
        _state.update { cur ->
            cur.copy(
                tabs = cur.tabs.map { tab ->
                    if (tab.tabId == tabId && pageIndex in tab.layoutPages.indices) {
                        val pageControllers = tab.layoutPages[pageIndex].controllers
                            .associate { it.name to it.selectedIndex }
                        tab.copy(
                            activeLayoutPageIndex = pageIndex,
                            selectedLayoutNodeId = null,
                            activeControllerPages = pageControllers
                        )
                    } else tab
                }
            )
        }
    }

    fun selectLayoutNode(tabId: String, nodeId: String?) {
        _state.update { cur ->
            cur.copy(
                tabs = cur.tabs.map { tab ->
                    if (tab.tabId == tabId) tab.copy(selectedLayoutNodeId = nodeId) else tab
                }
            )
        }
    }

    /**
     * 仅在纯内存沙盒图层树中切换节点临时显隐预览状态，绝不触碰任何源文件。
     */
    fun toggleNodeVisibility(tabId: String, nodeId: String) {
        updateActiveLayoutPage(tabId) { page ->
            val updated = mapNodesRecursive(page.rootNodes) { n ->
                if (n.id == nodeId) n.copy(isVisible = !n.isVisible) else n
            }
            page.copy(rootNodes = updated)
        }
    }

    /**
     * 一键显示/隐藏当前页面所有沙盒图层（对齐常规图层工具栏）。
     */
    fun setAllNodesVisibility(tabId: String, visible: Boolean) {
        updateActiveLayoutPage(tabId) { page ->
            val updated = mapNodesRecursive(page.rootNodes) { n ->
                n.copy(isVisible = visible)
            }
            page.copy(rootNodes = updated)
        }
    }

    /**
     * 在预览条切换当前激活控制器状态页（用于沙盒实时预览控制器对图元的控制效果）。
     */
    fun selectControllerPage(tabId: String, controllerName: String, pageIndex: Int) {
        _state.update { cur ->
            cur.copy(
                tabs = cur.tabs.map { tab ->
                    if (tab.tabId == tabId) {
                        tab.copy(activeControllerPages = tab.activeControllerPages + (controllerName to pageIndex))
                    } else tab
                }
            )
        }
    }

    fun setActiveHeading(tabId: String, headingId: String?) {
        _state.update { cur ->
            cur.copy(
                tabs = cur.tabs.map { tab ->
                    if (tab.tabId == tabId) tab.copy(activeHeadingId = headingId) else tab
                }
            )
        }
    }

    private inline fun updateActiveLayoutPage(
        tabId: String,
        crossinline transform: (SandboxLayoutPage) -> SandboxLayoutPage
    ) {
        _state.update { cur ->
            cur.copy(
                tabs = cur.tabs.map { tab ->
                    if (tab.tabId != tabId) return@map tab
                    val activeIdx = tab.activeLayoutPageIndex
                    if (activeIdx !in tab.layoutPages.indices) return@map tab
                    val nextPages = tab.layoutPages.mapIndexed { idx, p ->
                        if (idx == activeIdx) transform(p) else p
                    }
                    tab.copy(layoutPages = nextPages)
                }
            )
        }
    }

    private fun mapNodesRecursive(
        nodes: List<SandboxLayoutNode>,
        transform: (SandboxLayoutNode) -> SandboxLayoutNode
    ): List<SandboxLayoutNode> = nodes.map { node ->
        val mappedChildren = if (node.children.isNotEmpty()) {
            mapNodesRecursive(node.children, transform)
        } else emptyList()
        transform(node.copy(children = mappedChildren))
    }

    /**
     * 安全加载并缓存外部切片或图集子图位图（失败返回 null 触发破图占位）。
     */
    suspend fun loadBitmapForAsset(resolvedPath: String, atlasRegion: SerialRect?): ImageBitmap? {
        val cacheKey = if (atlasRegion == null) {
            resolvedPath
        } else {
            "$resolvedPath#${atlasRegion.left.toInt()},${atlasRegion.top.toInt()},${atlasRegion.right.toInt()},${atlasRegion.bottom.toInt()}"
        }

        bitmapMutex.withLock {
            if (cacheKey in bitmapCache) {
                return bitmapCache[cacheKey]
            }
        }

        val decoded = withContext(Dispatchers.Default) {
            try {
                if (atlasRegion == null) {
                    val bytes = withContext(Dispatchers.Default) { readLocalFileBytes(resolvedPath) } ?: return@withContext null
                    bytes.toImageBitmap()
                } else {
                    val atlasBytes = bitmapMutex.withLock { encodedAtlasBytesCache[resolvedPath] }
                        ?: withContext(Dispatchers.Default) { readLocalFileBytes(resolvedPath) }?.also { bytes ->
                            bitmapMutex.withLock { encodedAtlasBytesCache[resolvedPath] = bytes }
                        }
                        ?: return@withContext null

                    cropAtlasSubBitmap(atlasBytes, atlasRegion)
                }
            } catch (e: Exception) {
                AppLogger.w("ExternalSandbox", "解码沙盒外部图片失败 [$resolvedPath]: ${e.message}")
                null
            }
        }

        bitmapMutex.withLock {
            bitmapCache[cacheKey] = decoded
        }
        return decoded
    }

    private fun cropAtlasSubBitmap(atlasBytes: ByteArray, region: SerialRect): ImageBitmap? {
        val w = region.width.roundToInt().coerceAtLeast(1)
        val h = region.height.roundToInt().coerceAtLeast(1)
        val srcImage = Image.makeFromEncoded(atlasBytes)
        return try {
            val surface = Surface.makeRasterN32Premul(w, h)
            try {
                surface.canvas.drawImageRect(
                    srcImage,
                    Rect.makeXYWH(region.left, region.top, region.width, region.height),
                    Rect.makeWH(w.toFloat(), h.toFloat())
                )
                surface.makeImageSnapshot().toComposeImageBitmap()
            } finally {
                surface.close()
            }
        } finally {
            srcImage.close()
        }
    }

    private fun clearMemoryCachesAsync() {
        scope.launch {
            bitmapMutex.withLock {
                bitmapCache.clear()
                encodedAtlasBytesCache.clear()
            }
        }
    }
}
