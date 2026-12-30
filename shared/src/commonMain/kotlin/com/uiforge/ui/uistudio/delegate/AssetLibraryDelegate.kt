package com.uiforge.ui.uistudio.delegate

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import com.uiforge.data.TemplateFile
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.getPlatform
import com.uiforge.manager.BackgroundTaskManager
import com.uiforge.model.app.BackgroundTaskCategory
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.ImageScaleMode
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.service.LocalMattingService
import com.uiforge.service.studio.AssetRecycleBinService
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.uistudio.UIStudioLeftBottomTab
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.UIStudioToolWindow
import com.uiforge.ui.uistudio.component.SYSTEM_ASSETS_FOLDER_ID
import com.uiforge.ui.uistudio.component.SYSTEM_SRC_FOLDER_ID
import com.uiforge.ui.uistudio.component.SYSTEM_VIEWS_FOLDER_ID
import com.uiforge.ui.uistudio.model.AssetAtlasExportMode
import com.uiforge.ui.uistudio.model.AssetHashRemapper
import com.uiforge.ui.uistudio.model.AssetHashRevalidateResult
import com.uiforge.ui.uistudio.model.AssetRecycleEntry
import com.uiforge.ui.uistudio.model.UIAssetFolder
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.ui.uistudio.model.UIStudioImageEditTarget
import com.uiforge.ui.uistudio.model.ImportConflictFile
import com.uiforge.ui.uistudio.model.ImportConflictState
import com.uiforge.ui.uistudio.model.ImportConflictStrategy
import com.uiforge.ui.uistudio.model.compareNaturalAssetName
import com.uiforge.ui.uistudio.utils.StudioDataDiagnostics
import com.uiforge.utils.AppLogger
import com.uiforge.utils.LocalFileStorage
import com.uiforge.utils.Toast
import com.uiforge.utils.executeConfirmedAction
import com.uiforge.utils.asset.AssetFileNameGuard
import com.uiforge.utils.bindParents
import com.uiforge.utils.blockingAwait
import com.uiforge.utils.calculateShortFileHash
import com.uiforge.utils.copyLocalFile
import com.uiforge.utils.isSupportedImageFile
import com.uiforge.utils.listFilesRecursively
import com.uiforge.utils.readLocalFileBytes
import com.uiforge.utils.scaleImage
import com.uiforge.utils.toShortHash
import com.uiforge.utils.updateBlockInList
import org.jetbrains.skia.Image
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 素材库域委托：承载素材库加载、物理磁盘自愈扫描与哈希一致性重校验、一键去背、素材库持久化、
 * 文件夹与素材 CRUD、哈希检索、外部统一导入管道、素材树交互（展开折叠/重命名/
 * 资源管理器定位）、素材画布挂载以及 AI 生成图片入库等素材资产管理核心操作。
 *
 * 通过构造注入宿主的状态桥接（getState/setState）、协程作用域、JSON 序列化器、
 * 本地文件存储、本地抠图服务与画布编辑域委托，实现跨域协同而零循环依赖。
 */
class AssetLibraryDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope,
    private val jsonHelper: Json,
    internal val storage: LocalFileStorage,
    private val mattingService: LocalMattingService,
    private val canvasEditor: CanvasEditorDelegate,
    private val onSaveWorkspaceLayout: () -> Unit = {}
) {
    /** 宿主状态桥接属性：使迁入方法体内的 state 读写零改动平移 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /** 素材哈希一致性重校验子域引擎：串行锁、对账算法与页面引用迁移均在 [AssetHashRevalidator]，本委托经构造器注入状态桥接与账本落盘动作 */
    private val assetHashRevalidator = AssetHashRevalidator(
        getState = getState,
        setState = setState,
        saveAssetLibrary = { saveAssetLibrary() }
    )

    /**
     * 读取项目本地的 asset_library.json 加载素材库，并自动触发本地物理切片自愈扫描。
     * 账本就绪后顺带在后台重校验素材哈希一致性，纠偏外部改写文件导致的账本失配与页面悬挂引用。
     */
    fun loadAssetLibrary(projectId: String) {
        AppLogger.d("AssetLibrary", "[加载素材库] 开始加载工程素材库: projectId=$projectId")
        scope.launch(Dispatchers.Default) {
            loadAssetLibraryFromDisk(projectId)
            revalidateAssetHashes("load")
            val sanitized = projectId.trim().replace(" ", "_")
            runCatching {
                AssetRecycleBinService.cleanupExpired(sanitized)
            }
        }
    }

    /**
     * 挂起实时从磁盘读取 asset_library.json 并执行自愈扫描，确保导出时获取最新素材清单而非内存缓存。
     */
    suspend fun loadAssetLibraryFromDisk(projectId: String): UIAssetLibrary {
        AppLogger.d("AssetLibrary", "[磁盘重读] 挂起从磁盘加载素材库: projectId=$projectId")
        val sanitized = projectId.trim().replace(" ", "_")
        val path = "templates/$sanitized/asset_library.json"
        var loadedLib: UIAssetLibrary? = null
        try {
            val tFile = TemplateFile(path)
            if (tFile.exists()) {
                val bytes = tFile.readBytes()
                if (bytes != null && bytes.isNotEmpty()) {
                    loadedLib = jsonHelper.decodeFromString<UIAssetLibrary>(bytes.decodeToString())
                }
            }
        } catch (e: Exception) {
            AppLogger.w("UIStudioViewModel", "读取素材库失败或不存在: ${e.message}")
        }

        val baseLib = loadedLib ?: UIAssetLibrary()
        val healedLib = healAssetLibrary(sanitized, baseLib)
        state = state.copy(assetLibrary = healedLib)
        AppLogger.i(
            "UIStudioViewModel",
            "已加载素材库: ${healedLib.items.size} 个素材, ${healedLib.folders.size} 个文件夹"
        )

        if (healedLib.items.size != baseLib.items.size) {
            saveAssetLibrary()
        }
        return healedLib
    }

    /**
     * 素材库本地物理资产自愈扫描引擎。
     * 当本地已存在切片图片但 asset_library.json 未收录或为空时，
     * 自动从项目图元元数据及物理磁盘 assets 目录扫描补齐，并持久化保存。
     */
    /**
     * 自动深度自愈素材库账本（双通道物理扫描与同步修复）：
     * 1. 哈希自愈：补齐或规整 16 位短内容哈希；
     * 2. 文件夹与素材树递归物理扫描：递归扫描 templates/$sanitized/assets/image 下的所有物理子目录与切片文件；
     * 3. 缺失文件夹自动建档：若磁盘存在子目录但在账本中缺失对应 UIAssetFolder，自动补建并维护层级；
     * 4. 存量素材 folderId 自动纠偏：若切片实际位于某子目录但账本中 folderId 错为 null，自动纠偏归属；
     * 5. 孤儿切片自动收录：将磁盘已存在但未登记的切片安全入库。
     */
    private suspend fun healAssetLibrary(sanitized: String, initialLib: UIAssetLibrary): UIAssetLibrary {
        var hasChanges = false
        val foldersList = initialLib.folders.toMutableList()

        // 1. 规整已有 items 的内容哈希并建立哈希映射（天然去重历史重复数据）
        val rawItemCount = initialLib.items.size
        val itemsMap = mutableMapOf<String, UIAssetItem>()
        for (item in initialLib.items) {
            val curHash = item.hash
            val effectiveHash = if (curHash.isBlank()) {
                val computed = calculateShortFileHash(item.relativePath) ?: item.relativePath.hashCode().toString(16)
                hasChanges = true
                computed
            } else if (curHash.length > 16) {
                hasChanges = true
                curHash.toShortHash()
            } else {
                curHash
            }
            if (itemsMap.containsKey(effectiveHash)) {
                hasChanges = true
                AppLogger.w(
                    "UIStudioViewModel",
                    "🧹 自愈扫描发现同 Hash 重复资产 [${item.name}] (hash=$effectiveHash)，自动去重清洗，保留首个项 [${itemsMap[effectiveHash]?.name}]"
                )
            } else {
                itemsMap[effectiveHash] = item.copy(hash = effectiveHash)
            }
        }
        if (itemsMap.size < rawItemCount) {
            hasChanges = true
        }

        val existingPaths = itemsMap.values.map { it.relativePath.replace("\\", "/") }.toMutableSet()
        val existingHashes = itemsMap.keys.toMutableSet()
        val newItems = mutableListOf<UIAssetItem>()

        // 辅助函数：根据目录名获取或创建 UIAssetFolder
        fun getOrCreateFolder(folderName: String, parentId: String?): UIAssetFolder {
            val cleanName = folderName.trim()
            val existing =
                foldersList.find { it.name.equals(cleanName, ignoreCase = true) && it.parentFolderId == parentId }
            if (existing != null) return existing
            val newFolder = UIAssetFolder(
                id = "folder_${getCurrentTimeMillis()}_${(cleanName.hashCode() and 0xFFFF)}",
                name = cleanName,
                parentFolderId = parentId
            )
            foldersList.add(newFolder)
            hasChanges = true
            AppLogger.i(
                "UIStudioViewModel",
                "📁 磁盘自愈探测到新物理目录，自动补建素材库文件夹: ${newFolder.name} (id=${newFolder.id})"
            )
            return newFolder
        }

        // 递归扫描目录函数
        suspend fun scanFolderRecursive(relDir: String, currentFolderId: String?) {
            try {
                // A. 扫描当前目录下的所有直接图片文件
                val files = storage.listFiles(relDir).sortedWith(::compareNaturalAssetName)
                for (file in files) {
                    if (file.endsWith(".png", ignoreCase = true) || file.endsWith(
                            ".webp",
                            ignoreCase = true
                        ) || file.endsWith(".jpg", ignoreCase = true)
                    ) {
                        val relPath = "$relDir/$file"
                        val tFile = TemplateFile(relPath)
                        val fileBytes = try {
                            tFile.readBytes() ?: readLocalFileBytes(relPath)
                        } catch (_: Exception) {
                            null
                        }
                        if (fileBytes == null || fileBytes.isEmpty()) {
                            AppLogger.w(
                                "UIStudioViewModel",
                                "🗑️ 自愈扫描探测到 0 字节损坏坏文件，拒绝收录并自动物理清除: $relPath"
                            )
                            try {
                                tFile.delete()
                            } catch (_: Exception) {
                            }
                            continue
                        }

                        val normalizedRelPath = relPath.replace("\\", "/")
                        val existingItem =
                            itemsMap.values.find { it.relativePath.replace("\\", "/") == normalizedRelPath }
                        if (existingItem != null) {
                            // 纠偏 folderId：若文件实际位于子目录但账本中 folderId 不一致，自动修正
                            if (existingItem.folderId != currentFolderId) {
                                hasChanges = true
                                itemsMap[existingItem.hash] = existingItem.copy(folderId = currentFolderId)
                                AppLogger.i(
                                    "UIStudioViewModel",
                                    "🔄 修正素材归属文件夹: ${existingItem.name} -> folderId=$currentFolderId"
                                )
                            }
                        } else if (!existingPaths.contains(normalizedRelPath)) {
                            // 新素材收录
                            val fileHash = calculateShortFileHash(normalizedRelPath) ?: file.hashCode().toString(16)
                            if (existingHashes.contains(fileHash)) continue

                            val (w, h) = try {
                                val skiaImg = Image.makeFromEncoded(fileBytes)
                                skiaImg.width to skiaImg.height
                            } catch (_: Exception) {
                                100 to 100
                            }

                            val newItem = UIAssetItem(
                                hash = fileHash,
                                relativePath = normalizedRelPath,
                                width = w,
                                height = h,
                                category = "image",
                                folderId = currentFolderId
                            )
                            newItems.add(newItem)
                            existingPaths.add(normalizedRelPath)
                            existingHashes.add(fileHash)
                            hasChanges = true
                            AppLogger.i(
                                "UIStudioViewModel",
                                "✨ 磁盘自愈发现并收录新切片: ${newItem.name} (folderId=$currentFolderId)"
                            )
                        }
                    }
                }

                // B. 递归扫描当前目录下的所有子文件夹
                val subDirs = storage.listDirectories(relDir).sortedWith(::compareNaturalAssetName)
                for (sub in subDirs) {
                    val subFolder = getOrCreateFolder(sub, currentFolderId)
                    scanFolderRecursive("$relDir/$sub", subFolder.id)
                }
            } catch (e: Exception) {
                AppLogger.w("UIStudioViewModel", "扫描物理目录异常 ($relDir): ${e.message}")
            }
        }

        // 2. 启动扫描：主素材库位于 templates/$sanitized/assets/image
        try {
            val imageBaseRel = "templates/$sanitized/assets/image"
            if (TemplateFile(imageBaseRel).exists()) {
                scanFolderRecursive(imageBaseRel, null)
            }

            // 对 assets 根目录下的其它零散文件（如 generated 等）做非递归收录
            val assetsDirRel = "templates/$sanitized/assets"
            val directFiles = storage.listFiles(assetsDirRel).sortedWith(::compareNaturalAssetName)
            for (file in directFiles) {
                if (file.endsWith(".png", ignoreCase = true) || file.endsWith(".webp", ignoreCase = true)) {
                    val relPath = "$assetsDirRel/$file".replace("\\", "/")
                    if (!existingPaths.contains(relPath)) {
                        val fileHash = calculateShortFileHash(relPath) ?: file.hashCode().toString(16)
                        if (!existingHashes.contains(fileHash)) {
                            val newItem = UIAssetItem(
                                hash = fileHash,
                                relativePath = relPath,
                                width = 100,
                                height = 100,
                                category = "image",
                                folderId = null
                            )
                            newItems.add(newItem)
                            existingPaths.add(relPath)
                            existingHashes.add(fileHash)
                            hasChanges = true
                        }
                    }
                }
            }
        } catch (e: Exception) {
            AppLogger.w("UIStudioViewModel", "物理目录自愈扫描异常: ${e.message}")
        }

        return if (hasChanges || newItems.isNotEmpty()) {
            val finalItems = itemsMap.values.toList() + newItems
            val updated = initialLib.copy(folders = foldersList, items = finalItems)
            AppLogger.i(
                "UIStudioViewModel",
                "🎉 素材库物理自愈全流程完成: 现有文件夹 ${foldersList.size} 个, 素材总数 ${finalItems.size} 个"
            )
            updated
        } else {
            initialLib
        }
    }

    /**
     * 素材哈希一致性重校验门面：对账、账本纠偏、页面引用迁移与磁盘回写算法见 [AssetHashRevalidator.revalidate]。
     *
     * @param reason 触发来源标识（如 load / refresh / execute_script），仅用于日志追踪
     */
    suspend fun revalidateAssetHashes(reason: String): AssetHashRevalidateResult = assetHashRevalidator.revalidate(reason)

    /**
     * 对素材库中指定的单个素材执行一键去除背景生成透明 PNG。
     */
    fun removeAssetBackground(assetHash: String) {
        val asset = state.assetLibrary.items.find { it.hash == assetHash } ?: return
        if (state.isMattingAsset) return

        state = state.copy(
            isMattingAsset = true,
            mattingAssetHash = assetHash
        )
        val taskId = "asset_matting_$assetHash"
        BackgroundTaskManager.startTask(
            id = taskId,
            title = "素材 AI 去背",
            detail = "正在处理 ${asset.name}...",
            category = BackgroundTaskCategory.ASSET
        )

        scope.launch(Dispatchers.Default) {
            try {
                Toast.show("🪄 正在调用本地引擎去除背景: ${asset.name}...", ToastType.INFO)
                val tFile = TemplateFile(asset.relativePath)
                val rawBytes = tFile.readBytes()
                if (rawBytes == null || rawBytes.isEmpty()) {
                    Toast.show("无法读取素材文件: ${asset.relativePath}", ToastType.ERROR)
                    state = state.copy(isMattingAsset = false, mattingAssetHash = null)
                    BackgroundTaskManager.failTask(taskId, "无法读取素材文件: ${asset.relativePath}")
                    return@launch
                }

                val transparentBytes = mattingService.removeBackground(rawBytes) { log ->
                    AppLogger.d("UIStudioViewModel", log)
                    val cleanLog = log.trim()
                    if (cleanLog.isNotBlank()) {
                        BackgroundTaskManager.updateTask(taskId, detail = cleanLog.take(80))
                    }
                }

                if (transparentBytes != null && transparentBytes.isNotEmpty()) {
                    // 覆盖写入前先写时复制备份原图至 .turn_trash，支持轮次秒级还原
                    val projName = state.project?.projectId ?: "default"
                    com.uiforge.service.studio.StudioAssetManagerService.backupAssetFileToTurnTrash(projName, asset)
                    // 原地覆盖写入透明 PNG
                    tFile.writeBytes(transparentBytes)
                    val now = getCurrentTimeMillis()
                    // 解析透明处理后的物理分辨率
                    val (newW, newH) = try {
                        val skiaImg = Image.makeFromEncoded(transparentBytes)
                        skiaImg.width to skiaImg.height
                    } catch (_: Exception) {
                        asset.width to asset.height
                    }
                    // 保持 hash 守恒不变，仅更新 updatedAt 与物理宽高以触发 UI 刷新
                    val updatedItems = state.assetLibrary.items.map {
                        if (it.hash == assetHash) {
                            it.copy(
                                updatedAt = now,
                                width = newW,
                                height = newH
                            )
                        } else it
                    }
                    state = state.copy(
                        assetLibrary = state.assetLibrary.copy(items = updatedItems),
                        isMattingAsset = false,
                        mattingAssetHash = null
                    )
                    saveAssetLibrary()
                    BackgroundTaskManager.completeTask(taskId, "${asset.name} 去背完成")
                    Toast.show("✨ 成功去除背景并更新为透明图片！", ToastType.SUCCESS)
                } else {
                    state = state.copy(isMattingAsset = false, mattingAssetHash = null)
                    BackgroundTaskManager.failTask(taskId, "抠图处理失败，请检查本地 Python 环境")
                    Toast.show("抠图处理失败，请检查本地 Python 环境", ToastType.ERROR)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消素材去背")
                state = state.copy(isMattingAsset = false, mattingAssetHash = null)
                throw e
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "去除背景异常", e)
                state = state.copy(isMattingAsset = false, mattingAssetHash = null)
                BackgroundTaskManager.failTask(taskId, e.message ?: "去背异常")
                Toast.show("去背异常: ${e.message}", ToastType.ERROR)
            }
        }
    }

    /**
     * 切换切图时是否自动执行一键去背生成透明图片。
     */
    fun updateAutoRemoveBgOnSlice(enabled: Boolean) {
        state = state.copy(autoRemoveBgOnSlice = enabled)
    }

    /**
     * 手动触发素材库物理全量刷新与双向对齐校验。
     * 1. 物理存在性校验：扫描并剔除磁盘中已被手动删除或为 0 字节损坏坏文件的失效孤儿项；
     * 2. 本地新增自愈：扫描物理磁盘 assets 目录，自动收录未登记的切片；
     * 3. 配置持久化与状态更新：将清洗后的干净配置回写至 asset_library.json，并弹出统计 Toast。
     * @param focusAssetPath 可选：刷新完成后需自动聚焦并高亮选中的素材相对路径
     */
    fun refreshAssetLibrary(focusAssetPath: String? = null) {
        AppLogger.d("AssetLibrary", "[刷新素材库] 手动触发刷新: focusAssetPath=$focusAssetPath, isRefreshing=${state.isRefreshingAssetLibrary}")
        if (state.isRefreshingAssetLibrary) return
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")

        state = state.copy(isRefreshingAssetLibrary = true)
        val taskId = "asset_refresh_lib"
        BackgroundTaskManager.startTask(
            id = taskId,
            title = "刷新素材库索引",
            detail = "正在校验物理文件...",
            category = BackgroundTaskCategory.ASSET,
            progress = 0.2f
        )

        scope.launch(Dispatchers.Default) {
            try {
                AppLogger.i(
                    "UIStudioViewModel",
                    "🔄 开始手动触发素材库物理全量刷新与校验: $sanitized (聚焦目标: $focusAssetPath)"
                )
                val currentLib = state.assetLibrary
                var prunedCount = 0

                // 1. 物理存在性校验：检查每个已登记素材的物理文件是否存在且非 0 字节
                val validItems = mutableListOf<UIAssetItem>()
                val refreshTimestamp = getCurrentTimeMillis()
                for (item in currentLib.items) {
                    val fileBytes = try {
                        val t = TemplateFile(item.relativePath)
                        if (t.exists()) t.readBytes() else readLocalFileBytes(item.relativePath)
                    } catch (_: Exception) {
                        null
                    }
                    val isInvalid = fileBytes == null || fileBytes.isEmpty()
                    if (isInvalid) {
                        prunedCount++
                        AppLogger.w(
                            "UIStudioViewModel",
                            "🗑️ 探测到物理文件缺失或为 0 字节损坏坏文件，自动剔除失效素材并清理残卷: ${item.name} (${item.relativePath})"
                        )
                        try {
                            TemplateFile(item.relativePath).delete()
                        } catch (_: Exception) {
                        }
                    } else {
                        // 刷新更新时间戳，强制击穿 Compose 内存位图缓存，确保外部修改的文件被重新加载
                        validItems.add(item.copy(updatedAt = refreshTimestamp))
                    }
                }

                // 2. 磁盘物理新增扫描自愈
                BackgroundTaskManager.updateTask(
                    id = taskId,
                    detail = "正在扫描磁盘新增素材...",
                    progress = 0.6f
                )
                val intermediateLib = currentLib.copy(items = validItems)
                val healedLib = healAssetLibrary(sanitized, intermediateLib)
                val addedCount = (healedLib.items.size - validItems.size).coerceAtLeast(0)

                // 3. 选中项与聚焦项状态安全计算
                val focusedItem = if (focusAssetPath != null) {
                    healedLib.items.find {
                        it.relativePath.equals(focusAssetPath, ignoreCase = true) ||
                                it.relativePath.endsWith(focusAssetPath.substringAfterLast('/'), ignoreCase = true)
                    }
                } else null

                val newSelectedAssetHash = when {
                    focusedItem != null -> focusedItem.hash
                    validItems.any { it.hash == state.selectedAssetHash } -> state.selectedAssetHash
                    else -> null
                }
                val prevExpandedFolderIds = state.expandedFolderIds
                val newExpandedFolderIds = if (focusedItem?.folderId != null) {
                    prevExpandedFolderIds + focusedItem.folderId
                } else prevExpandedFolderIds

                // 4. 更新 UI 状态
                state = state.copy(
                    assetLibrary = healedLib,
                    selectedAssetHash = newSelectedAssetHash,
                    expandedFolderIds = newExpandedFolderIds,
                    isRefreshingAssetLibrary = false
                )

                // 若聚焦素材触发了新文件夹展开，同步持久化折叠状态
                if (newExpandedFolderIds != prevExpandedFolderIds) {
                    onSaveWorkspaceLayout()
                }

                // 5. 若有变动（剔除或新增），自动持久化更新 asset_library.json
                if (prunedCount > 0 || addedCount > 0) {
                    saveAssetLibrary()
                }

                // 6. 弹出统计 Toast
                val msg =
                    "素材库已刷新：有效 ${healedLib.items.size} 项 (清理失效 $prunedCount 项，同步新增 $addedCount 项)"
                BackgroundTaskManager.completeTask(
                    taskId,
                    "有效 ${healedLib.items.size} 项 (清理 $prunedCount，新增 $addedCount)"
                )
                Toast.show(msg, ToastType.SUCCESS)
                AppLogger.i("UIStudioViewModel", "✅ $msg")

                // 7. 刷新完成后后台重校验素材哈希一致性，纠偏外部改写文件导致的账本失配与页面悬挂引用
                scope.launch(Dispatchers.Default) { revalidateAssetHashes("refresh") }
            } catch (e: kotlinx.coroutines.CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消刷新")
                state = state.copy(isRefreshingAssetLibrary = false)
                throw e
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "刷新素材库失败", e)
                BackgroundTaskManager.failTask(taskId, e.message ?: "刷新失败")
                Toast.show("素材库刷新失败: ${e.message}", ToastType.ERROR)
                state = state.copy(isRefreshingAssetLibrary = false)
            }
        }
    }

    /**
     * 将当前素材库状态持久化保存至本地磁盘 templates/{proj}/asset_library.json（异步非阻塞）。
     */
    fun saveAssetLibrary() {
        AppLogger.d("AssetLibrary", "[保存素材库] 请求异步持久化: itemsCount=${state.assetLibrary.items.size}, foldersCount=${state.assetLibrary.folders.size}")
        val currentLib = state.assetLibrary
        scope.launch(Dispatchers.Default) {
            flushAssetLibraryDiskSync(currentLib)
        }
    }

    /**
     * 同步挂起执行素材库磁盘物理持久化落盘。
     */
    suspend fun flushAssetLibraryDiskSync(library: UIAssetLibrary = state.assetLibrary) {
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        val path = "templates/$sanitized/asset_library.json"
        try {
            val jsonStr = jsonHelper.encodeToString(UIAssetLibrary.serializer(), library)
            TemplateFile(path).writeBytes(jsonStr.encodeToByteArray())
            AppLogger.i(
                "UIStudioViewModel",
                "💾 素材库物理落盘成功: ${library.items.size} 个素材, ${library.folders.size} 个文件夹"
            )
        } catch (e: Exception) {
            AppLogger.e("UIStudioViewModel", "保存素材库失败", e)
        }
    }

    /**
     * 在素材库中创建新的分类文件夹（统一委托至公用服务 StudioAssetManagerService.createFolder）。
     */
    fun createAssetFolder(name: String, parentFolderId: String? = state.selectedFolderId) {
        AppLogger.d("AssetLibrary", "[新建文件夹] 创建素材分类文件夹: name=$name, parentFolderId=$parentFolderId")
        if (name.isBlank()) return
        val proj = state.project?.projectId ?: "default"
        scope.launch {
            com.uiforge.service.studio.StudioAssetManagerService.createFolder(
                projectName = proj,
                folderName = name,
                parentFolderId = parentFolderId,
                storage = storage,
                syncActiveWorkspace = true,
                showToast = true
            )
        }
    }

    /**
     * 将素材文件移动到指定的文件夹（若 targetFolderId == null 则移动到根目录）。
     * 统一委托至公用服务 StudioAssetManagerService.moveAssets。
     */
    fun moveAssetToFolder(assetHash: String, targetFolderId: String?, repo: TemplateRepository) {
        moveAssetsToFolder(setOf(assetHash), targetFolderId, repo)
    }

    /**
     * 批量将多个素材移动至指定文件夹（targetFolderId 为 null 时移至根目录）。
     */
    fun moveAssetsToFolder(assetHashes: Set<String>, targetFolderId: String?, repo: TemplateRepository) {
        AppLogger.d("AssetLibrary", "[移动素材] 批量移动素材至文件夹: count=${assetHashes.size}, targetFolderId=$targetFolderId")
        if (assetHashes.isEmpty()) return
        val proj = state.project?.projectId ?: "default"
        scope.launch {
            com.uiforge.service.studio.StudioAssetManagerService.moveAssets(
                projectName = proj,
                assetHashes = assetHashes,
                targetFolderId = targetFolderId,
                storage = storage,
                syncActiveWorkspace = true,
                showToast = true
            )
        }
    }

    /**
     * 递归收集指定文件夹及其所有子孙文件夹的 ID 集合。
     */
    fun collectAllDescendantFolderIds(folderId: String): Set<String> {
        return state.assetLibrary.collectAllDescendantFolderIds(folderId)
    }

    /**
     * 解析文件夹对应的物理相对路径（例如 "templates/$sanitized/assets/image/new"）。
     */
    fun resolveFolderRelativePath(sanitizedProject: String, folderId: String): String {
        val subPath = state.assetLibrary.getFolderDisplayPath(folderId)
        if (subPath.isBlank()) return ""
        return "templates/$sanitizedProject/assets/image/$subPath"
    }

    /**
     * 彻底删除指定素材文件夹及其包含的全部素材切片。
     * 遵循二次确认即时物理落盘通用契约：
     * 1. 内存中级联移除目标文件夹、所有子文件夹以及内部归属的全部素材；
     * 2. 磁盘上递归物理删除该文件夹目录（包含全部物理图片与子目录）；
     * 3. 即时将最新的 asset_library.json 物理刷盘持久化，彻底杜绝冷启动自愈复活。
     */
    fun deleteAssetFolder(folderId: String) {
        val targetFolder = state.assetLibrary.folders.find { it.id == folderId } ?: return
        val allFolderIds = collectAllDescendantFolderIds(folderId) + folderId
        val affectedItems = state.assetLibrary.items.filter { it.folderId in allFolderIds }

        val sanitized = state.project?.projectId?.trim()?.replace(" ", "_") ?: "default"
        val folderRelPath = resolveFolderRelativePath(sanitized, folderId)

        // 预先计算更新后的素材库状态
        val updatedFolders = state.assetLibrary.folders.filterNot { it.id in allFolderIds }
        val updatedItems = state.assetLibrary.items.filterNot { it.folderId in allFolderIds }
        val newLibrary = state.assetLibrary.copy(folders = updatedFolders, items = updatedItems)

        executeConfirmedAction(
            actionName = "彻底删除素材文件夹: ${targetFolder.name}",
            scope = scope,
            onApplyState = {
                state = state.copy(
                    assetLibrary = newLibrary,
                    selectedFolderId = if (state.selectedFolderId in allFolderIds) null else state.selectedFolderId,
                    selectedAssetHash = if (affectedItems.any { it.hash == state.selectedAssetHash }) null else state.selectedAssetHash
                )
            },
            onDiskIo = {
                // 0. 备份受影响素材至 .turn_trash，支持轮次还原
                for (item in affectedItems) {
                    com.uiforge.service.studio.StudioAssetManagerService.backupAssetFileToTurnTrash(sanitized, item)
                }
                // 1. 递归物理删除文件夹磁盘目录
                if (folderRelPath.isNotBlank()) {
                    try {
                        val tDir = TemplateFile(folderRelPath)
                        val deleted = tDir.delete(recursive = true)
                        AppLogger.i("UIStudioViewModel", "🗑️ 物理递归删除文件夹目录: $folderRelPath (结果=$deleted)")
                    } catch (e: Exception) {
                        AppLogger.e("UIStudioViewModel", "物理删除文件夹目录异常: $folderRelPath", e)
                    }
                }
                // 2. 兜底清理受影响素材的物理文件（防止路径散落）
                for (item in affectedItems) {
                    try {
                        val tFile = TemplateFile(item.relativePath)
                        if (tFile.exists()) {
                            tFile.delete(recursive = false)
                        }
                    } catch (_: Exception) {
                    }
                }
            },
            onFlushPersistence = {
                flushAssetLibraryDiskSync(newLibrary)
            },
            successToast = "已彻底删除文件夹「${targetFolder.name}」及 ${affectedItems.size} 个素材"
        )
    }

    /**
     * 选中素材文件夹。
     */
    fun selectAssetFolder(folderId: String?) {
        state = state.copy(selectedFolderId = folderId, selectedAssetHash = null)
    }

    /**
     * 上一次点击的素材哈希锚点，用于支持 Shift 范围多选。
     */
    private var lastClickedAssetHash: String? = null

    /**
     * 选中单个或批量素材，支持 PC 端常规修饰键 (Ctrl/Cmd 追加/反选, Shift 区间连选)。
     */
    fun selectAsset(
        assetHash: String?,
        isCtrlOrCmd: Boolean = false,
        isShift: Boolean = false,
        visibleAssetHashes: List<String> = emptyList()
    ) {
        if (assetHash == null) {
            clearAssetSelection()
            return
        }

        val currentSelected = state.selectedAssetHashes
        val newSelected = when {
            isCtrlOrCmd -> {
                // Ctrl / Cmd: 追加或反选
                lastClickedAssetHash = assetHash
                if (currentSelected.contains(assetHash)) {
                    currentSelected - assetHash
                } else {
                    currentSelected + assetHash
                }
            }

            isShift && lastClickedAssetHash != null && visibleAssetHashes.isNotEmpty() -> {
                // Shift: 区间连选
                val startIndex = visibleAssetHashes.indexOf(lastClickedAssetHash)
                val endIndex = visibleAssetHashes.indexOf(assetHash)
                if (startIndex != -1 && endIndex != -1) {
                    val range = if (startIndex <= endIndex) startIndex..endIndex else endIndex..startIndex
                    val rangeHashes = range.mapNotNull { visibleAssetHashes.getOrNull(it) }.toSet()
                    currentSelected + rangeHashes
                } else {
                    lastClickedAssetHash = assetHash
                    setOf(assetHash)
                }
            }

            else -> {
                // 常规单选
                lastClickedAssetHash = assetHash
                setOf(assetHash)
            }
        }

        state = state.copy(
            selectedAssetHash = assetHash,
            selectedAssetHashes = newSelected,
            selectedBlockId = if (newSelected.isNotEmpty()) null else state.selectedBlockId
        )
    }

    /**
     * 全选所有可见的素材。
     */
    fun selectAllAssets(visibleAssetHashes: List<String>) {
        if (visibleAssetHashes.isEmpty()) return
        state = state.copy(
            selectedAssetHash = visibleAssetHashes.firstOrNull(),
            selectedAssetHashes = visibleAssetHashes.toSet()
        )
    }

    /**
     * 清空素材选中集合。
     */
    fun clearAssetSelection() {
        lastClickedAssetHash = null
        state = state.copy(
            selectedAssetHash = null,
            selectedAssetHashes = emptySet()
        )
    }

    /**
     * 彻底删除单个素材并清理磁盘物理文件，遵循二次确认即时物理落盘通用契约。
     */
    fun deleteAsset(assetHash: String) {
        deleteAssets(setOf(assetHash))
    }

    /**
     * 批量彻底删除选中的多个素材并清理磁盘物理文件，遵循二次确认即时物理落盘通用契约。
     */
    fun deleteAssets(targetHashes: Set<String>) {
        AppLogger.d("AssetLibrary", "[删除素材] 批量彻底删除素材: count=${targetHashes.size}, hashes=$targetHashes")
        if (targetHashes.isEmpty()) return
        val targets = state.assetLibrary.items.filter { it.hash in targetHashes }
        if (targets.isEmpty()) return

        val updatedItems = state.assetLibrary.items.filterNot { it.hash in targetHashes }
        val newLibrary = state.assetLibrary.copy(items = updatedItems)

        executeConfirmedAction(
            actionName = if (targets.size == 1) "彻底删除素材: ${targets.first().name}" else "批量彻底删除 ${targets.size} 个素材切片",
            scope = scope,
            onApplyState = {
                state = state.copy(
                    assetLibrary = newLibrary,
                    selectedAssetHash = null,
                    selectedAssetHashes = emptySet()
                )
            },
            onDiskIo = {
                val projName = state.project?.projectId ?: "default"
                targets.forEach { target ->
                    com.uiforge.service.studio.StudioAssetManagerService.backupAssetFileToTurnTrash(projName, target)
                    try {
                        val tFile = TemplateFile(target.relativePath)
                        val deleted = tFile.delete(recursive = false)
                        if (deleted) {
                            AppLogger.i("UIStudioViewModel", "🗑️ 物理删除素材文件成功: ${target.relativePath}")
                        } else {
                            AppLogger.w(
                                "UIStudioViewModel",
                                "⚠️ 物理删除素材文件未成功或文件已不存在: ${target.relativePath}"
                            )
                        }
                    } catch (e: Exception) {
                        AppLogger.e("UIStudioViewModel", "💥 物理删除素材文件异常: ${target.relativePath}", e)
                    }
                }
            },
            onFlushPersistence = {
                flushAssetLibraryDiskSync(newLibrary)
            },
            successToast = if (targets.size == 1) "已彻底删除素材: ${targets.first().name}" else "已彻底删除 ${targets.size} 个素材切片"
        )
    }

    // ====== 素材库哈希引用体系与统一导入管道 ======

    /**
     * 通过内容哈希检索素材条目。
     * 这是页面图元 (assetHash) 寻址物理资源的唯一通道：
     * 图元仅持有哈希 → 素材条目持有「当前路径账本」(relativePath) → 物理文件。
     * 条目被移动/改名时账本路径更新，但哈希不变，图元引用永不断链。
     */
    fun findAssetByHash(hash: String?): UIAssetItem? {
        if (hash.isNullOrBlank()) return null
        val target = hash.trim().lowercase()
        return state.assetLibrary.items.firstOrNull { item ->
            val itemHash = item.hash.trim().lowercase()
            itemHash == target || itemHash.startsWith(target) || target.startsWith(itemHash)
        }
    }

    /**
     * 按素材 Hash 在左侧资源库中定位并高亮对应素材切片：
     * 自动展开左侧视图面板及「资源」手风琴、清空搜索过滤、展开目标所在文件夹及其祖先文件夹，
     * 并派发滚动定位请求。
     */
    fun locateAssetInLibraryByHash(assetHash: String?) {
        val asset = findAssetByHash(assetHash)
        if (asset == null) {
            Toast.show("资源库中未找到对应图片资源", com.uiforge.ui.component.ToastType.INFO)
            return
        }
        revealAssetInLibrary(asset)
    }

    /**
     * 在左侧资源库中定位并高亮指定图元关联的素材切片：
     * 自动展开左侧视图面板及「资源」手风琴、清空搜索过滤、展开目标所在文件夹及其祖先文件夹，
     * 并派发滚动定位请求。
     */
    fun locateAssetInLibrary(block: UIStudioBlock) {
        val asset = findAssetByHash(block.url)
            ?: if (block.url.isNullOrBlank()) {
                state.assetLibrary.items.firstOrNull { it.name.equals(block.id, ignoreCase = true) }
            } else null

        if (asset == null) {
            Toast.show("资源库中未找到对应图片资源", com.uiforge.ui.component.ToastType.INFO)
            return
        }
        revealAssetInLibrary(asset)
    }

    private fun revealAssetInLibrary(asset: UIAssetItem) {
        val prevExpandedFolders = state.expandedFolderIds
        val prevExpandedViewFolders = state.expandedViewFolderIds
        val newExpandedFolders = prevExpandedFolders.toMutableSet()
        var currFolderId = asset.folderId
        val visited = mutableSetOf<String>()
        while (!currFolderId.isNullOrBlank() && visited.add(currFolderId)) {
            newExpandedFolders.add(currFolderId)
            currFolderId = state.assetLibrary.folders.find { it.id == currFolderId }?.parentFolderId
        }

        val newExpandedViewFolders =
            (prevExpandedViewFolders - SYSTEM_VIEWS_FOLDER_ID - SYSTEM_SRC_FOLDER_ID) + SYSTEM_ASSETS_FOLDER_ID

        lastClickedAssetHash = asset.hash
        state = state.copy(
            toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.VIEWS),
            isAssetPanelVisible = true,
            expandedViewFolderIds = newExpandedViewFolders,
            viewSearchQuery = "",
            expandedFolderIds = newExpandedFolders,
            selectedAssetHash = asset.hash,
            selectedAssetHashes = setOf(asset.hash),
            locateAssetRequest = asset.hash to getCurrentTimeMillis()
        )
        if (newExpandedFolders != prevExpandedFolders || newExpandedViewFolders != prevExpandedViewFolders) {
            onSaveWorkspaceLayout()
        }
    }

    /**
     * 清除资源库定位滚动请求标志。
     */
    fun clearLocateAssetRequest() {
        if (state.locateAssetRequest != null) {
            state = state.copy(locateAssetRequest = null)
        }
    }

    /**
     * 统一外部导入管道：支持多文件、多文件夹、文件与文件夹混合的路径列表。
     * 三条导入入口（弹窗多选、目录浏览、桌面拖放）最终全部收口于此。
     *
     * 处理流程：展开目录 → 过滤图片扩展名 → 逐文件计算 SHA-256 哈希 →
     * 同哈希去重跳过 → 物理拷贝入工程 assets/import 目录（文件名 = 哈希.扩展名）→
     * Skia 解码读取真实尺寸 → 构造素材条目入库并持久化。
     *
     * @param paths 外部文件/文件夹绝对路径列表（单一或多个均可）
     * @param targetFolderId 入库目标文件夹（默认当前选中的素材文件夹）
     */
    fun importExternalPaths(paths: List<String>, targetFolderId: String? = state.selectedFolderId) {
        AppLogger.d("AssetLibrary", "[导入外部素材] 批量扫描并导入: count=${paths.size}, targetFolderId=$targetFolderId")
        val proj = state.project ?: run {
            Toast.show("尚未打开任何工程，无法导入素材", ToastType.ERROR)
            return
        }
        if (paths.isEmpty()) return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        val taskId = "asset_import_ext"
        BackgroundTaskManager.startTask(
            id = taskId,
            title = "批量导入外部素材",
            detail = "正在扫描所选路径 (${paths.size} 项)...",
            category = BackgroundTaskCategory.ASSET,
            progress = 0f
        )
        scope.launch(Dispatchers.Default) {
            try {
                // 1. 展开路径集合：文件直接收集，文件夹递归扫描，统一过滤受支持的图片扩展名
                val candidateFiles = mutableListOf<String>()
                for (rawPath in paths) {
                    val cleanPath = rawPath.replace("\\", "/")
                    try {
                        // 优先按目录递归展开（非目录或空目录返回空列表），否则按单图片文件兜底收录
                        val nested = listFilesRecursively(cleanPath)
                        if (nested.isNotEmpty()) {
                            candidateFiles.addAll(nested.filter { isSupportedImageFile(it) })
                        } else if (isSupportedImageFile(cleanPath) && TemplateFile(cleanPath).exists()) {
                            candidateFiles.add(cleanPath)
                        }
                    } catch (e: Exception) {
                        AppLogger.w("UIStudioViewModel", "导入路径解析跳过: $cleanPath (${e.message})")
                    }
                }
                if (candidateFiles.isEmpty()) {
                    Toast.show("未在所选路径中发现可导入的图片文件", ToastType.INFO)
                    BackgroundTaskManager.completeTask(taskId, "未发现可导入的图片文件")
                    return@launch
                }

                BackgroundTaskManager.updateTask(
                    id = taskId,
                    detail = "正在校验 ${candidateFiles.size} 个候选文件...",
                    progress = 0.2f
                )

                // 2. 逐文件处理：内容去重（保留）→ 文件名改用源文件名 → 冲突分流
                val existingHashes = state.assetLibrary.items.mapNotNull { it.hash.trim().lowercase() }.toMutableSet()
                val importDirRel = "templates/$sanitized/assets/import"
                val readyList = mutableListOf<Triple<String, String, String>>() // sourcePath, desiredFileName, fileHash
                val conflictList = mutableListOf<ImportConflictFile>()
                var skippedCount = 0

                for (filePath in candidateFiles) {
                    try {
                        val fileHash = calculateShortFileHash(filePath) ?: continue
                        // ① 内容级去重快速通道保留：内容相同时覆盖/别名均无意义，静默跳过
                        if (existingHashes.any { it == fileHash || it.startsWith(fileHash) || fileHash.startsWith(it) }) {
                            skippedCount++
                            continue
                        }
                        // ② 文件名改用源文件名（原 hash 文件名废弃；清洗 + blank 兜底 hash）
                        val rawName = filePath.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
                        val safeBase = AssetFileNameGuard.sanitizeFileName(rawName).ifBlank { fileHash }
                        val extension = filePath.substringAfterLast('.', "png").lowercase()
                        val desired = "$safeBase.$extension"

                        // ③ 与目标目录已有条目 + 批内准备列表 + 磁盘物理文件做不区分大小写同名检测
                        val taken = state.assetLibrary.items.any {
                            it.relativePath.equals(
                                "$importDirRel/$desired",
                                ignoreCase = true
                            )
                        } ||
                                readyList.any { it.second.equals(desired, ignoreCase = true) } ||
                                AssetFileNameGuard.isFileNameTakenInDir(storage, importDirRel, desired)

                        if (taken) {
                            conflictList.add(
                                ImportConflictFile(
                                    sourcePath = filePath,
                                    desiredFileName = desired,
                                    fileHash = fileHash
                                )
                            )
                        } else {
                            readyList.add(Triple(filePath, desired, fileHash))
                            existingHashes.add(fileHash)
                        }
                    } catch (e: Exception) {
                        AppLogger.w("UIStudioViewModel", "导入单文件解析失败: $filePath (${e.message})")
                    }
                }

                // 无冲突项立即物理拷贝入库
                val newItems = mutableListOf<UIAssetItem>()
                val totalReady = readyList.size.coerceAtLeast(1)
                readyList.forEachIndexed { idx, (sourcePath, desired, fileHash) ->
                    val relPath = "$importDirRel/$desired"
                    val item = importSingleFile(sourcePath, relPath, targetFolderId, fileHash)
                    if (item != null) {
                        newItems.add(item)
                    }
                    BackgroundTaskManager.updateTask(
                        id = taskId,
                        detail = "正在拷贝入库 (${idx + 1}/$totalReady): $desired",
                        progress = 0.2f + 0.75f * ((idx + 1).toFloat() / totalReady)
                    )
                }

                // 3. 挂起重名冲突弹窗（若存在同名异内容冲突）
                if (conflictList.isNotEmpty()) {
                    state = state.copy(
                        importConflictState = ImportConflictState(
                            conflicts = conflictList,
                            targetFolderId = targetFolderId,
                            projectSanitizedName = sanitized
                        )
                    )
                }

                if (newItems.isNotEmpty()) {
                    state = state.copy(
                        assetLibrary = state.assetLibrary.copy(items = state.assetLibrary.items + newItems),
                        leftBottomTab = UIStudioLeftBottomTab.ASSETS,
                        toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.ASSETS)
                    )
                    saveAssetLibrary()
                }

                if (newItems.isEmpty() && conflictList.isEmpty()) {
                    val emptyMsg = if (skippedCount > 0) "所选素材均已存在（跳过 $skippedCount 个重复项）" else "导入失败，未新增任何素材"
                    Toast.show(emptyMsg, ToastType.INFO)
                    BackgroundTaskManager.completeTask(taskId, emptyMsg)
                } else if (newItems.isNotEmpty()) {
                    val dupHint = if (skippedCount > 0) "，跳过重复 $skippedCount 个" else ""
                    val conflictHint = if (conflictList.isNotEmpty()) "，发现 ${conflictList.size} 个重名冲突待决策" else ""
                    val okMsg = "成功导入 ${newItems.size} 个素材$dupHint$conflictHint"
                    Toast.show(okMsg, ToastType.SUCCESS)
                    BackgroundTaskManager.completeTask(taskId, okMsg)
                } else {
                    BackgroundTaskManager.completeTask(taskId, "发现 ${conflictList.size} 个重名冲突待决策")
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消外部素材导入")
                throw e
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "批量导入外部素材失败", e)
                BackgroundTaskManager.failTask(taskId, e.message ?: "批量导入失败")
                Toast.show("批量导入失败: ${e.message}", ToastType.ERROR)
            }
        }
    }

    /**
     * 辅助解码图片真实物理尺寸，失败兜底 100x100
     */
    private suspend fun decodeImageSize(relPath: String): Pair<Int, Int> {
        return try {
            val bytes = readLocalFileBytes(relPath)
            if (bytes != null) {
                val image = Image.makeFromEncoded(bytes)
                image.width.coerceAtLeast(1) to image.height.coerceAtLeast(1)
            } else {
                100 to 100
            }
        } catch (_: Exception) {
            100 to 100
        }
    }

    /**
     * 辅助执行单文件拷贝与条目构建
     */
    private suspend fun importSingleFile(
        sourcePath: String,
        relPath: String,
        targetFolderId: String?,
        fileHash: String
    ): UIAssetItem? {
        if (!copyLocalFile(sourcePath, relPath)) {
            AppLogger.w("UIStudioViewModel", "素材拷贝失败: $sourcePath -> $relPath")
            return null
        }
        val (imgWidth, imgHeight) = decodeImageSize(relPath)
        return UIAssetItem(
            hash = fileHash,
            relativePath = relPath,
            width = imgWidth,
            height = imgHeight,
            category = "image",
            folderId = targetFolderId
        )
    }

    /**
     * 处理导入重名冲突（AppImportConflictDialog 回调入口）。
     * 替换 = 覆盖目标目录下同名文件内容，仅刷新条目宽高与更新时间，hash/id/引用链不动；
     * 保留两者 = 自动追加 _N 序号别名后作为新条目入库；
     * 跳过 = 放弃冲突文件。
     */
    fun resolveImportConflicts(strategy: ImportConflictStrategy) {
        AppLogger.d("AssetLibrary", "[解决导入冲突] 处理冲突策略: strategy=$strategy, conflictsCount=${state.importConflictState?.conflicts?.size ?: 0}")
        val conflict = state.importConflictState ?: return
        state = state.copy(importConflictState = null)
        val taskId = "asset_import_ext"
        val totalConflicts = conflict.conflicts.size.coerceAtLeast(1)
        BackgroundTaskManager.startTask(
            id = taskId,
            title = "批量导入外部素材",
            detail = "正在处理 ${conflict.conflicts.size} 个重名冲突...",
            category = BackgroundTaskCategory.ASSET,
            progress = 0f
        )
        scope.launch(Dispatchers.Default) {
            try {
                val importDirRel = "templates/${conflict.projectSanitizedName}/assets/import"
                var overwritten = 0
                var added = 0
                val newItems = mutableListOf<UIAssetItem>()
                var currentItems = state.assetLibrary.items

                conflict.conflicts.forEachIndexed { idx, c ->
                    try {
                        when (strategy) {
                            ImportConflictStrategy.SKIP -> Unit
                            ImportConflictStrategy.KEEP_BOTH -> {
                                val existingByHash = currentItems.find { it.hash == c.fileHash }
                                if (existingByHash != null) {
                                    AppLogger.i(
                                        "UIStudioViewModel",
                                        "♻️ 导入文件内容与已有素材 [${existingByHash.name}] 完全一致 (hash=${c.fileHash})，保留既有项，跳过冗余别名导入"
                                    )
                                    return@forEachIndexed
                                }
                                val base = c.desiredFileName.substringBeforeLast('.')
                                val ext = c.desiredFileName.substringAfterLast('.', "")
                                var n = 1
                                var candidate = c.desiredFileName
                                while (
                                    currentItems.any {
                                        it.relativePath.equals(
                                            "$importDirRel/$candidate",
                                            ignoreCase = true
                                        )
                                    } ||
                                    AssetFileNameGuard.isFileNameTakenInDir(storage, importDirRel, candidate)
                                ) {
                                    candidate = if (ext.isBlank()) "${base}_$n" else "${base}_$n.$ext"
                                    n++
                                }
                                val relPath = "$importDirRel/$candidate"
                                val item = importSingleFile(c.sourcePath, relPath, conflict.targetFolderId, c.fileHash)
                                if (item != null) {
                                    newItems.add(item)
                                    currentItems = currentItems + item
                                    added++
                                }
                            }

                            ImportConflictStrategy.OVERWRITE -> {
                                val targetItem = currentItems.firstOrNull {
                                    it.relativePath.equals("$importDirRel/${c.desiredFileName}", ignoreCase = true)
                                }
                                if (targetItem != null) {
                                    val bytes = readLocalFileBytes(c.sourcePath)
                                    if (bytes != null) {
                                        storage.saveBytesToFile(targetItem.relativePath, bytes)
                                        val (w, h) = decodeImageSize(targetItem.relativePath)
                                        currentItems = currentItems.map {
                                            if (it.hash == targetItem.hash) {
                                                it.copy(width = w, height = h, updatedAt = getCurrentTimeMillis())
                                            } else it
                                        }
                                        overwritten++
                                    }
                                }
                            }
                        }
                    } catch (e: Exception) {
                        AppLogger.w("UIStudioViewModel", "冲突处理失败: ${c.sourcePath} (${e.message})")
                    }
                    BackgroundTaskManager.updateTask(
                        id = taskId,
                        detail = "正在处理冲突 (${idx + 1}/$totalConflicts): ${c.desiredFileName}",
                        progress = (idx + 1).toFloat() / totalConflicts
                    )
                }

                if (overwritten > 0 || added > 0) {
                    state = state.copy(
                        assetLibrary = state.assetLibrary.copy(items = currentItems),
                        leftBottomTab = UIStudioLeftBottomTab.ASSETS,
                        toolWindowLayout = state.toolWindowLayout.withActivated(UIStudioToolWindow.ASSETS)
                    )
                    saveAssetLibrary()
                }

                val msg = when (strategy) {
                    ImportConflictStrategy.OVERWRITE -> "冲突处理完成：替换 $overwritten 个文件"
                    ImportConflictStrategy.KEEP_BOTH -> "冲突处理完成：别名新增 $added 个文件"
                    ImportConflictStrategy.SKIP -> "冲突处理完成：已跳过"
                }
                BackgroundTaskManager.completeTask(taskId, msg)
                Toast.show(msg, ToastType.SUCCESS)
            } catch (e: kotlinx.coroutines.CancellationException) {
                BackgroundTaskManager.cancelTask(taskId, "已取消冲突处理")
                throw e
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "处理导入冲突失败", e)
                BackgroundTaskManager.failTask(taskId, e.message ?: "冲突处理失败")
                Toast.show("冲突处理失败: ${e.message}", ToastType.ERROR)
            }
        }
    }

    fun openNewFolderDialog() {
        state = state.copy(isNewFolderDialogVisible = true)
    }

    fun closeNewFolderDialog() {
        state = state.copy(isNewFolderDialogVisible = false)
    }

    /**
     * 切换素材文件夹的展开/折叠状态，并持久化到工作台布局配置。
     */
    fun toggleFolderExpanded(folderId: String) {
        val current = state.expandedFolderIds
        state = state.copy(
            expandedFolderIds = if (current.contains(folderId)) current - folderId else current + folderId
        )
        onSaveWorkspaceLayout()
    }

    /**
     * 一键全部展开或全部折叠所有素材文件夹，并持久化到工作台布局配置。
     */
    fun toggleAllFoldersExpanded() {
        val folders = state.assetLibrary.folders
        if (folders.isEmpty()) return
        val allExpanded = folders.all { state.expandedFolderIds.contains(it.id) }
        state = state.copy(
            expandedFolderIds = if (allExpanded) emptySet() else folders.map { it.id }.toSet()
        )
        onSaveWorkspaceLayout()
    }

    /**
     * 全部展开所有素材文件夹，并持久化到工作台布局配置。
     */
    fun expandAllFolders() {
        val folders = state.assetLibrary.folders
        if (folders.isEmpty()) return
        state = state.copy(expandedFolderIds = folders.map { it.id }.toSet())
        onSaveWorkspaceLayout()
    }

    /**
     * 全部折叠所有素材文件夹，并持久化到工作台布局配置。
     */
    fun collapseAllFolders() {
        if (state.expandedFolderIds.isEmpty()) return
        state = state.copy(expandedFolderIds = emptySet())
        onSaveWorkspaceLayout()
    }

    fun setDraggedAssetHash(hash: String?) {
        state = state.copy(draggedAssetHash = hash)
    }

    fun setHoveredFolderId(id: String?) {
        state = state.copy(hoveredFolderId = id)
    }

    fun startRenameFolder(folder: UIAssetFolder) {
        state = state.copy(renamingFolder = folder)
    }

    fun cancelRenameFolder() {
        state = state.copy(renamingFolder = null)
    }

    fun commitRenameFolder(folderId: String, newName: String) {
        AppLogger.d("AssetLibrary", "[重命名文件夹] 确认重命名: folderId=$folderId, newName=$newName")
        if (newName.isBlank()) return
        val proj = state.project?.projectId ?: "default"
        scope.launch {
            com.uiforge.service.studio.StudioAssetManagerService.renameFolder(
                projectName = proj,
                folderId = folderId,
                newName = newName,
                storage = storage,
                syncActiveWorkspace = true,
                showToast = true
            )
        }
    }

    fun startRenameAsset(asset: UIAssetItem) {
        state = state.copy(renamingAsset = asset)
    }

    fun cancelRenameAsset() {
        state = state.copy(renamingAsset = null)
    }

    suspend fun commitRenameAsset(assetHash: String, newName: String): Boolean {
        AppLogger.d("AssetLibrary", "[重命名素材] 确认重命名: assetHash=$assetHash, newName=$newName")
        val proj = state.project?.projectId ?: "default"
        return com.uiforge.service.studio.StudioAssetManagerService.renameAsset(
            projectName = proj,
            assetHash = assetHash,
            newName = newName,
            storage = storage,
            syncActiveWorkspace = true,
            showToast = true
        ).isSuccess
    }

    fun revealAssetInExplorer(asset: UIAssetItem) {
        val path = TemplateFile(asset.relativePath).getAbsolutePath()
        getPlatform().openInFileExplorer(path)
    }

    /**
     * 获取或计算素材的 16 位紧凑短哈希值
     * 若素材模型中已有 hash 则规整后返回；若为空则即时计算并持久化回填
     */
    suspend fun getOrComputeAssetHash(asset: UIAssetItem): String? {
        val existing = asset.hash
        if (existing.isNotBlank()) {
            if (existing.length > 16) {
                val shortHash = existing.toShortHash()
                val updated = asset.copy(hash = shortHash)
                val updatedItems = state.assetLibrary.items.map { if (it.hash == asset.hash) updated else it }
                state = state.copy(assetLibrary = state.assetLibrary.copy(items = updatedItems))
                saveAssetLibrary()
                return shortHash
            }
            return existing
        }
        val absPath = TemplateFile(asset.relativePath).getAbsolutePath()
        val calculated = calculateShortFileHash(absPath)
        if (!calculated.isNullOrBlank()) {
            val updated = asset.copy(hash = calculated)
            val updatedItems = state.assetLibrary.items.map { if (it.hash == asset.hash) updated else it }
            state = state.copy(assetLibrary = state.assetLibrary.copy(items = updatedItems))
            saveAssetLibrary()
            return calculated
        }
        return null
    }

    fun revealFolderInExplorer(folderId: String? = state.selectedFolderId) {
        val proj = state.project?.projectId ?: "default"
        val relPath = com.uiforge.service.studio.StudioAssetManagerService.resolveFolderPhysicalRelPath(
            projectName = proj,
            library = state.assetLibrary,
            folderId = folderId
        )
        val tDir = TemplateFile(relPath)
        scope.launch {
            try {
                TemplateFile("$relPath/placeholder.tmp").createParentDirs()
            } catch (_: Exception) {
            }
            getPlatform().openInFileExplorer(tDir.getAbsolutePath())
        }
    }

    fun addAssetToCanvas(
        asset: UIAssetItem,
        logicalX: Float? = null,
        logicalY: Float? = null,
        repo: TemplateRepository
    ) {
        AppLogger.d("AssetLibrary", "[置入画布] 添加素材至当前画布: name=${asset.name}, hash=${asset.hash}, logicalX=$logicalX, logicalY=$logicalY")
        val view = state.currentView ?: run {
            Toast.show("当前没有处于活跃的视图界面，请先选择或新建视图", ToastType.INFO)
            return
        }
        val activeContainer = state.activeContainerBlock
        val targetW = asset.width.coerceAtLeast(32)
        val targetH = asset.height.coerceAtLeast(32)
        val effectiveHash = asset.hash.toShortHash().ifBlank {
            blockingAwait {
                calculateShortFileHash(asset.relativePath)
            } ?: ""
        }
        if (effectiveHash.isNotBlank() && asset.hash != effectiveHash) {
            val updatedLib = state.assetLibrary.copy(
                items = state.assetLibrary.items.map { if (it.hash == asset.hash) it.copy(hash = effectiveHash) else it }
            )
            state = state.copy(assetLibrary = updatedLib)
            saveAssetLibrary()
        }
        canvasEditor.saveSnapshot("添加素材: ${asset.name}")

        if (activeContainer != null) {
            // 当前处于父组件打开的独立编辑视口：添加到该父组件内（居中落位在光标松手点）
            val posX =
                if (logicalX != null) logicalX - (targetW / 2f) else ((activeContainer.bounds.width - targetW).coerceAtLeast(
                    0f
                ) / 2f)
            val posY =
                if (logicalY != null) logicalY - (targetH / 2f) else ((activeContainer.bounds.height - targetH).coerceAtLeast(
                    0f
                ) / 2f)
            val newBlock = UIStudioBlock(
                id = "block_${asset.name}_${Random.nextInt(1000, 9999)}",
                type = UIBlockType.IMAGE,
                bounds = SerialRect(posX, posY, posX + targetW, posY + targetH),
                url = effectiveHash
            )
            val updatedContainer = activeContainer.copy(children = activeContainer.children + newBlock)
            val updatedBlocks = view.blocks.updateBlockInList(activeContainer.id) { updatedContainer }.bindParents()
            canvasEditor.updateViewBlocksAndSave(view.id, updatedBlocks, repo)
            state = state.copy(selectedBlockId = newBlock.id)
            Toast.show("已将素材添加到容器「${activeContainer.id}」: ${asset.name}", ToastType.SUCCESS)
        } else {
            // 主视图界面：添加到页面根级 blocks（居中落位在光标松手点）
            val posX =
                if (logicalX != null) logicalX - (targetW / 2f) else ((view.width - targetW).coerceAtLeast(0f) / 2f)
            val posY =
                if (logicalY != null) logicalY - (targetH / 2f) else ((view.height - targetH).coerceAtLeast(0f) / 2f)
            val newBlock = UIStudioBlock(
                id = "block_${asset.name}_${Random.nextInt(1000, 9999)}",
                type = UIBlockType.IMAGE,
                bounds = SerialRect(posX, posY, posX + targetW, posY + targetH),
                url = effectiveHash
            )
            val updatedBlocks = (view.blocks + newBlock).bindParents()
            canvasEditor.updateViewBlocksAndSave(view.id, updatedBlocks, repo)
            state = state.copy(selectedBlockId = newBlock.id)
            Toast.show("已将素材添加到视图: ${asset.name}", ToastType.SUCCESS)
        }
    }

    /**
     * 将 AI 聊天生成的纯内存图片字节按需持久化存入项目素材库（assets/image/）。
     * 仅当用户主动触发「存入素材库」或「添加到页面」时调用，彻底告别 assets/generated 垃圾落盘。
     *
     * @param imageBytes 原始或去背后的图片字节数据
     * @param fileName 用户自定义的文件名（如 "gold_chest"）
     * @param subPath 目标子文件夹相对路径（如 "icons/rewards"，若为空则存入 assets/image/ 根目录）
     * @param isPng 是否为透明 PNG 格式
     * @return 成功保存后的素材库相对路径（例如 "templates/MyProj/assets/image/icons/rewards/gold_chest.png"），失败返回 null
     */
    suspend fun saveChatImageToAssetLibrary(
        imageBytes: ByteArray,
        fileName: String,
        subPath: String = "",
        isPng: Boolean = true
    ): String? {
        val proj = state.project?.projectId?.ifBlank { null } ?: return null
        val res = com.uiforge.service.studio.StudioAssetManagerService.saveImageToLibrary(
            projectName = proj,
            imageBytes = imageBytes,
            fileName = fileName,
            folderPath = subPath,
            isTransparent = isPng,
            autoRemoveBg = false,
            conflictPolicy = com.uiforge.service.studio.NameConflictPolicy.REJECT,
            storage = storage,
            syncActiveWorkspace = true,
            showToast = true
        )
        return res.getOrNull()?.relativePath
    }

    /**
     * 将 AI 聊天生成的图片一键存入素材库，并直接作为图元挂载添加到当前激活页面或容器的中心。
     */
    suspend fun addChatImageToCurrentView(
        imageBytes: ByteArray,
        fileName: String,
        width: Float = 256f,
        height: Float = 256f,
        subPath: String = "",
        isPng: Boolean = true,
        repo: TemplateRepository = TemplateRepository()
    ): Boolean {
        val savedRelPath = saveChatImageToAssetLibrary(imageBytes, fileName, subPath, isPng) ?: return false
        val cleanName = fileName.trim().substringBeforeLast('.')
        return try {
            val item = state.assetLibrary.items.find { it.relativePath == savedRelPath }
                ?: UIAssetItem(
                    hash = calculateShortFileHash(savedRelPath) ?: savedRelPath.hashCode().toString(16),
                    relativePath = savedRelPath,
                    width = width.toInt().coerceAtLeast(1),
                    height = height.toInt().coerceAtLeast(1),
                    category = "image"
                )
            addAssetToCanvas(asset = item, repo = repo)
            true
        } catch (e: Exception) {
            AppLogger.e("UIStudioViewModel", "将 AI 图片添加到视图失败", e)
            Toast.show("添加到视图失败: ${e.message}", ToastType.ERROR)
            false
        }
    }

    // ====== 图片编辑器 (ImageEditorDialog) 接入与双向持久化 ======

    /**
     * 双击素材库中的图片打开图片编辑器。
     */
    fun openImageEditorForAsset(asset: UIAssetItem) {
        val absPath = TemplateFile(asset.relativePath).getAbsolutePath()
        state = state.copy(
            editingImageTarget = UIStudioImageEditTarget(
                assetHash = asset.hash,
                blockId = null,
                displayName = asset.name,
                imagePath = absPath,
                targetWidth = asset.width.toFloat().coerceAtLeast(1f),
                targetHeight = asset.height.toFloat().coerceAtLeast(1f)
            )
        )
    }

    /**
     * 双击画布中间渲染的 IMAGE 图元打开图片编辑器。
     */
    fun openImageEditorForBlock(block: UIStudioBlock) {
        if (block.type != UIBlockType.IMAGE) return
        val asset = block.url?.let { h -> state.assetLibrary.items.firstOrNull { it.hash == h } }
        if (asset == null) {
            Toast.show("该图片图元尚未绑定本地素材，请先绑定图片资源", ToastType.INFO)
            return
        }
        val absPath = TemplateFile(asset.relativePath).getAbsolutePath()
        state = state.copy(
            editingImageTarget = UIStudioImageEditTarget(
                assetHash = asset.hash,
                blockId = block.id,
                displayName = block.id.ifBlank { asset.name },
                imagePath = absPath,
                targetWidth = block.bounds.width.coerceAtLeast(1f),
                targetHeight = block.bounds.height.coerceAtLeast(1f)
            )
        )
    }

    fun closeImageEditor() {
        state = state.copy(editingImageTarget = null)
    }

    /**
     * 应用图片编辑结果：
     * - overwriteOriginal == true：覆写原素材物理文件、更新像素尺寸与哈希，并同步刷新所有引用该原哈希的图元；
     * - overwriteOriginal == false：另存为新素材入库；若从画布图元打开，则自动将图元绑定切换为新素材。
     */
    fun applyEditedImage(
        target: UIStudioImageEditTarget,
        editedBytes: ByteArray,
        overwriteOriginal: Boolean,
        repo: TemplateRepository = TemplateRepository(),
        onBlockUpdated: (blockId: String, newHash: String) -> Unit
    ) {
        val proj = state.project?.projectId ?: return
        scope.launch {
            try {
                val (newW, newH) = runCatching {
                    val img = Image.makeFromEncoded(editedBytes)
                    img.width to img.height
                }.getOrDefault(target.targetWidth.toInt() to target.targetHeight.toInt())

                val originAsset = target.assetHash?.let { h -> state.assetLibrary.items.firstOrNull { it.hash == h } }
                val storage = LocalFileStorage()

                if (overwriteOriginal && originAsset != null) {
                    storage.saveBytesToFile(originAsset.relativePath, editedBytes)
                    val newHash = calculateShortFileHash(originAsset.relativePath)
                        ?: originAsset.hash
                    val updatedItems = state.assetLibrary.items.map { item ->
                        if (item.hash == originAsset.hash || item.relativePath == originAsset.relativePath) {
                            item.copy(hash = newHash, width = newW, height = newH)
                        } else item
                    }
                    val updatedLib = state.assetLibrary.copy(items = updatedItems)
                    state = state.copy(assetLibrary = updatedLib, editingImageTarget = null)
                    saveAssetLibrary()

                    // 同步更新画布中引用该旧哈希的图元（含当前编辑图元与全工程同哈希图元）
                    if (target.blockId != null) {
                        onBlockUpdated(target.blockId, newHash)
                    }
                    if (newHash != originAsset.hash) {
                        val currentProject = state.project
                        if (currentProject != null) {
                            val newlyDirtyPageIds = mutableSetOf<String>()
                            val updatedPages = currentProject.studioPages.map { page ->
                                val replaced = AssetHashRemapper.replaceAssetHashRecursive(page.blocks, originAsset.hash, newHash)
                                if (replaced != page.blocks) {
                                    newlyDirtyPageIds.add(page.id)
                                    page.copy(blocks = replaced)
                                } else {
                                    page
                                }
                            }
                            if (newlyDirtyPageIds.isNotEmpty()) {
                                state = state.copy(
                                    project = currentProject.copy(studioPages = updatedPages),
                                    dirtyPageIds = state.dirtyPageIds + newlyDirtyPageIds
                                )
                            }
                        }
                    }
                    Toast.show("已保存图片修改并更新素材库", ToastType.SUCCESS)
                } else {
                    val baseName = target.displayName.substringBeforeLast('.').ifBlank { "edited_image" }
                    val newFileName = "${baseName}_edited_${getCurrentTimeMillis() % 10000}.png"
                    val subPath = originAsset?.relativePath
                        ?.substringAfter("assets/", "")
                        ?.removePrefix("image/")
                        ?.substringBeforeLast('/', "")
                        ?: ""
                    val saveResult = com.uiforge.service.studio.StudioAssetManagerService.saveImageToLibrary(
                        projectName = proj,
                        imageBytes = editedBytes,
                        fileName = newFileName,
                        folderPath = subPath,
                        isTransparent = true,
                        autoRemoveBg = false,
                        conflictPolicy = com.uiforge.service.studio.NameConflictPolicy.AUTO_RENAME,
                        storage = storage,
                        syncActiveWorkspace = true,
                        showToast = false
                    )
                    val savedItem = saveResult.getOrNull()
                    if (savedItem != null) {
                        if (target.blockId != null) {
                            onBlockUpdated(target.blockId, savedItem.hash)
                        }
                        state = state.copy(editingImageTarget = null)
                        Toast.show("已另存为新素材: ${savedItem.name}", ToastType.SUCCESS)
                    } else {
                        Toast.show("另存素材失败", ToastType.ERROR)
                    }
                }
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "应用图片编辑结果失败", e)
                Toast.show("保存图片编辑失败: ${e.message}", ToastType.ERROR)
            }
        }
    }

    /**
     * 对 AI 聊天生成的本地图片执行一键去背景，返回透明通道 PNG 字节流。
     */
    suspend fun removeBgForChatImageBytes(imageUri: String): ByteArray? {
        return try {
            val bytes = readLocalFileBytes(imageUri) ?: return null
            val resultBytes = mattingService.removeBackground(bytes)
            if (resultBytes != null) {
                Toast.show("去背景处理完成，已保存至素材库", ToastType.SUCCESS)
            } else {
                Toast.show("去背景未能生成有效结果", ToastType.ERROR)
            }
            resultBytes
        } catch (e: Exception) {
            AppLogger.e("UIStudioViewModel", "AI 生图去背景失败", e)
            Toast.show("去背景失败: ${e.message}", ToastType.ERROR)
            null
        }
    }

    /**
     * 更新指定素材的纹理集（图集）导出策略与分组，并持久化素材库账本。
     */
    fun updateAssetTextureSet(
        assetHash: String,
        mode: AssetAtlasExportMode,
        group: String,
        repo: TemplateRepository = TemplateRepository()
    ) {
        val currentLib = state.assetLibrary
        val item = currentLib.items.firstOrNull { it.hash == assetHash } ?: return
        val updatedGroup = if (mode == AssetAtlasExportMode.ASSIGNED) group.trim() else ""
        val updatedItem = item.copy(
            atlasExportMode = mode,
            atlasGroup = updatedGroup
        )
        val updatedItems = currentLib.items.map {
            if (it.hash == assetHash) updatedItem else it
        }
        val updatedLibrary = currentLib.copy(items = updatedItems)
        state = state.copy(assetLibrary = updatedLibrary)
        saveAssetLibrary()
    }

    /**
     * 保存自定义图集分组配置，并批量级联更新已分配该图集分组的素材（支持分组重命名与删除回退）。
     *
     * @param groups 最新排布的图集分组名列表
     * @param renamedMap 旧分组名到新分组名的映射（例如 A -> B）
     * @param deletedGroups 被删除的分组名集合
     */
    fun saveCustomAtlasGroups(
        groups: List<String>,
        renamedMap: Map<String, String> = emptyMap(),
        deletedGroups: Set<String> = emptySet()
    ) {
        val cleanedGroups = groups
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "0" }
            .distinct()
            .toList()

        val currentLib = state.assetLibrary
        val updatedItems = currentLib.items.map { item ->
            if (item.atlasExportMode == AssetAtlasExportMode.ASSIGNED && item.atlasGroup in deletedGroups) {
                item.copy(
                    atlasExportMode = AssetAtlasExportMode.DEFAULT,
                    atlasGroup = ""
                )
            } else if (item.atlasExportMode == AssetAtlasExportMode.ASSIGNED && renamedMap.containsKey(item.atlasGroup)) {
                item.copy(
                    atlasGroup = renamedMap[item.atlasGroup]!!
                )
            } else {
                item
            }
        }

        state = state.copy(
            assetLibrary = currentLib.copy(
                items = updatedItems,
                customAtlasGroups = cleanedGroups
            )
        )
        saveAssetLibrary()
    }

    /**
     * 递归检索指定图元 ID 节点。
     */
    private fun findBlockRecursive(blocks: List<UIStudioBlock>, targetId: String): UIStudioBlock? {
        for (b in blocks) {
            if (b.id == targetId) return b
            val found = findBlockRecursive(b.children, targetId)
            if (found != null) return found
        }
        return null
    }

    /**
     * 递归更新指定图元 ID 节点。
     */
    private fun updateBlockRecursive(
        blocks: List<UIStudioBlock>,
        targetId: String,
        transform: (UIStudioBlock) -> UIStudioBlock
    ): List<UIStudioBlock> {
        return blocks.map { b ->
            if (b.id == targetId) {
                transform(b)
            } else if (b.children.isNotEmpty()) {
                b.copy(children = updateBlockRecursive(b.children, targetId, transform))
            } else {
                b
            }
        }
    }

    /**
     * 针对组件绑定的超大图片素材执行一键等比 Cover 缩放以贴合图元边界（或全工程最大引用尺寸），
     * 原图自动备份至项目回收站，且强行锁定素材 Hash 不变。
     */
    fun resizeOversizedImageForBlock(pageId: String, blockId: String, targetAssetHash: String? = null) {
        val project = state.project ?: return
        val page = project.studioPages.find { it.id == pageId } ?: return
        val block = findBlockRecursive(page.blocks, blockId) ?: return
        val resolvedHash = targetAssetHash?.takeIf { it.isNotBlank() } ?: block.url
        val asset = resolvedHash?.let { h -> state.assetLibrary.items.firstOrNull { it.hash == h } }
        if (asset == null) {
            Toast.show("未找到关联素材资产", ToastType.WARNING)
            return
        }

        val maxRef = StudioDataDiagnostics.findMaxReferencedSizeForAsset(project, asset.hash, state.assetLibrary)
        val targetRefW = maxRef?.first ?: block.bounds.width
        val targetRefH = maxRef?.second ?: block.bounds.height
        val scale = maxOf(targetRefW / asset.width.toFloat(), targetRefH / asset.height.toFloat())
        if (targetRefW <= 0f || targetRefH <= 0f || asset.width <= 0 || asset.height <= 0 || scale >= 1f) {
            Toast.show("当前原图已贴合或小于全工程最大引用尺寸（${targetRefW.toInt()}×${targetRefH.toInt()}），无需缩小", ToastType.INFO)
            return
        }
        val targetW = (asset.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (asset.height * scale).roundToInt().coerceAtLeast(1)

        val projId = project.projectId.trim().replace(" ", "_")

        scope.launch(Dispatchers.Default) {
            val srcFile = TemplateFile(asset.relativePath)
            if (!srcFile.exists()) {
                withContext(Dispatchers.Main) {
                    Toast.show("原图文件不存在: ${asset.relativePath}", ToastType.ERROR)
                }
                return@launch
            }
            val originalBytes = srcFile.readBytes()
            if (originalBytes == null || originalBytes.isEmpty()) {
                withContext(Dispatchers.Main) {
                    Toast.show("读取原图文件失败", ToastType.ERROR)
                }
                return@launch
            }

            val isPng = !asset.relativePath.endsWith(".jpg", ignoreCase = true) &&
                        !asset.relativePath.endsWith(".jpeg", ignoreCase = true)
            val scaledBytes = scaleImage(originalBytes, targetW, targetH, isPng)
            if (scaledBytes == null) {
                withContext(Dispatchers.Main) {
                    Toast.show("缩放图片处理失败", ToastType.ERROR)
                }
                return@launch
            }

            AssetRecycleBinService.backupBeforeReplace(
                projectName = projId,
                item = asset,
                originalBytes = originalBytes,
                newWidth = targetW,
                newHeight = targetH,
                reason = "超限一键等比缩放 (${asset.width}×${asset.height} → ${targetW}×${targetH})"
            )

            srcFile.writeBytes(scaledBytes)

            withContext(Dispatchers.Main) {
                val currentProject = state.project ?: return@withContext
                val currentLib = state.assetLibrary
                val updatedItems = currentLib.items.map { item ->
                    if (item.hash == asset.hash) {
                        item.copy(
                            width = targetW,
                            height = targetH,
                            updatedAt = getCurrentTimeMillis(),
                            hashLocked = true
                        )
                    } else {
                        item
                    }
                }

                var newDirtyPages = state.dirtyPageIds
                var updatedPages = currentProject.studioPages
                if (block.url == asset.hash && block.properties is BlockProperties.ImageProperties && block.properties.scaleMode == ImageScaleMode.NINE_PATCH) {
                    val oldNine = block.properties.ninePatchConfig
                    val newNine = oldNine.copy(
                        left = (oldNine.left * scale).roundToInt().coerceAtLeast(0),
                        top = (oldNine.top * scale).roundToInt().coerceAtLeast(0),
                        right = (oldNine.right * scale).roundToInt().coerceAtLeast(0),
                        bottom = (oldNine.bottom * scale).roundToInt().coerceAtLeast(0)
                    )
                    val updatedBlock = block.copy(
                        properties = block.properties.copy(ninePatchConfig = newNine)
                    )
                    updatedPages = updatedPages.map { p ->
                        if (p.id == pageId) {
                            p.copy(blocks = updateBlockRecursive(p.blocks, blockId) { updatedBlock })
                        } else {
                            p
                        }
                    }
                    newDirtyPages = newDirtyPages + pageId
                }

                val newEntries = if (state.showAssetRecycleBinDialog) {
                    AssetRecycleBinService.listEntries(projId)
                } else {
                    state.assetRecycleEntries
                }

                state = state.copy(
                    project = currentProject.copy(studioPages = updatedPages),
                    dirtyPageIds = newDirtyPages,
                    assetLibrary = currentLib.copy(items = updatedItems),
                    assetRecycleEntries = newEntries
                )

                saveAssetLibrary()
                val protectNote = if (maxRef != null && (maxRef.first > block.bounds.width || maxRef.second > block.bounds.height)) {
                    "（已按全工程最大引用尺寸 ${targetRefW.toInt()}×${targetRefH.toInt()} 保护缩放）"
                } else {
                    ""
                }
                Toast.show(
                    "已等比缩放 ${asset.name}：${asset.width}×${asset.height} → ${targetW}×${targetH}$protectNote（原图已移入回收站，Hash 未变）",
                    ToastType.SUCCESS
                )
            }
        }
    }

    /**
     * 打开素材回收站弹窗并拉取历史备份清单。
     */
    fun openRecycleBinDialog() {
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        state = state.copy(showAssetRecycleBinDialog = true)
        scope.launch(Dispatchers.Default) {
            val entries = AssetRecycleBinService.listEntries(sanitized)
            withContext(Dispatchers.Main) {
                state = state.copy(assetRecycleEntries = entries)
            }
        }
    }

    /**
     * 关闭素材回收站弹窗。
     */
    fun closeRecycleBinDialog() {
        state = state.copy(showAssetRecycleBinDialog = false)
    }

    /**
     * 从回收站还原指定备份条目。
     */
    fun restoreRecycleEntry(entryId: String) {
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        scope.launch(Dispatchers.Default) {
            val entry = AssetRecycleBinService.restoreEntry(sanitized, entryId)
            if (entry != null) {
                val currentLib = state.assetLibrary
                val updatedItems = currentLib.items.map { item ->
                    if (item.hash == entry.assetHash) {
                        item.copy(
                            width = entry.originalWidth,
                            height = entry.originalHeight,
                            updatedAt = getCurrentTimeMillis()
                        )
                    } else {
                        item
                    }
                }
                val entries = AssetRecycleBinService.listEntries(sanitized)
                withContext(Dispatchers.Main) {
                    state = state.copy(
                        assetLibrary = currentLib.copy(items = updatedItems),
                        assetRecycleEntries = entries
                    )
                    saveAssetLibrary()
                    Toast.show("已成功还原素材 ${entry.displayName}", ToastType.SUCCESS)
                }
            } else {
                withContext(Dispatchers.Main) {
                    Toast.show("还原素材失败", ToastType.ERROR)
                }
            }
        }
    }

    /**
     * 使用系统默认关联软件直接打开回收站中的备份文件（按原扩展名懒生成预览副本）。
     */
    fun openRecycleBinEntry(entryId: String) {
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        scope.launch(Dispatchers.Default) {
            val openPath = AssetRecycleBinService.prepareOpenableFilePath(sanitized, entryId)
            withContext(Dispatchers.Main) {
                if (openPath != null) {
                    getPlatform().openFileWithSystemApp(openPath)
                } else {
                    Toast.show("无法打开回收站文件（备份可能已缺失）", ToastType.ERROR)
                }
            }
        }
    }

    /**
     * 彻底删除回收站中的指定条目备份文件及记录。
     */
    fun deleteRecycleEntry(entryId: String) {
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        scope.launch(Dispatchers.Default) {
            val success = AssetRecycleBinService.deleteEntry(sanitized, entryId)
            val entries = AssetRecycleBinService.listEntries(sanitized)
            withContext(Dispatchers.Main) {
                state = state.copy(assetRecycleEntries = entries)
                if (success) {
                    Toast.show("已彻底删除该备份记录", ToastType.SUCCESS)
                } else {
                    Toast.show("删除失败", ToastType.ERROR)
                }
            }
        }
    }

    /**
     * 清空回收站中全部备份。
     */
    fun clearRecycleBin() {
        val proj = state.project ?: return
        val sanitized = proj.projectId.trim().replace(" ", "_")
        scope.launch(Dispatchers.Default) {
            val count = AssetRecycleBinService.clearAll(sanitized)
            val entries = AssetRecycleBinService.listEntries(sanitized)
            withContext(Dispatchers.Main) {
                state = state.copy(assetRecycleEntries = entries)
                Toast.show("已清空回收站（共清理 $count 项）", ToastType.SUCCESS)
            }
        }
    }
}
