package com.uiforge.ui.uistudio.delegate

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.uiforge.data.TemplateFile
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.model.AssetHashRevalidateResult
import com.uiforge.ui.uistudio.model.AssetHashRemapper
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.utils.AppLogger
import com.uiforge.utils.bindParents
import com.uiforge.utils.calculateShortFileHash
import com.uiforge.utils.readLocalFileBytes
import org.jetbrains.skia.Image

/**
 * 素材哈希一致性重校验子域引擎：自 [AssetLibraryDelegate] 零改动平移，
 * 宿主的状态读写桥接与账本落盘动作经构造器注入，对外仅暴露串行化的 [revalidate]。
 */
class AssetHashRevalidator(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val saveAssetLibrary: () -> Unit
) {
    /** 宿主状态桥接属性：使迁入方法体内的 state 读写零改动平移 */
    private var state: UIStudioState
        get() = getState()
        set(value) = setState(value)

    /** 素材哈希重校验串行锁：同一时刻仅允许一轮重校验，重入调用排队等待 */
    private val revalidateMutex = Mutex()

    /**
     * 素材哈希一致性重校验引擎（纠偏而非删除，不弹确认框与 Toast）：
     * 1. 逐项重算物理文件哈希并与账本比对，超出 [MAX_REVALIDATE_ITEMS] 的部分仅告警不处理；
     * 2. 失配项改写为新哈希并重读物理宽高，新哈希与账本其他素材冲突（内容重复）时跳过并告警；
     * 3. 全量迁移页面图元的 assetHash 引用（旧 → 新）并同步落盘，确保后续从磁盘重载时不会把迁移结果冲掉：
     *    已释放内存的卸载页面在磁盘副本上迁移；已有未保存编辑的页面仅迁移内存并保持脏标记（交由常规保存落盘），
     *    同时把磁盘基线一并迁移（放弃编辑后重载亦不悬挂）；其余页面迁移内存后直接回写磁盘。
     * 同一时刻仅允许一轮重校验，重入调用排队等待。
     *
     * @param reason 触发来源标识（如 load / refresh / execute_script），仅用于日志追踪
     */
    suspend fun revalidate(reason: String): AssetHashRevalidateResult {
        return revalidateMutex.withLock {
            try {
                revalidateAssetHashesLocked(reason)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e("UIStudioViewModel", "💥 素材哈希重校验($reason)异常终止", e)
                AssetHashRevalidateResult(checked = 0, repaired = 0, remapped = emptyMap(), skipped = 0)
            }
        }
    }

    private suspend fun revalidateAssetHashesLocked(reason: String): AssetHashRevalidateResult {
        val projectId = state.project?.projectId
        val items = state.assetLibrary.items
        val processed = items.take(MAX_REVALIDATE_ITEMS)
        if (items.size > MAX_REVALIDATE_ITEMS) {
            AppLogger.w(
                "UIStudioViewModel",
                "⚠️ 素材哈希重校验($reason)超出单轮上限 $MAX_REVALIDATE_ITEMS 项，仅处理前 $MAX_REVALIDATE_ITEMS 项 (共 ${items.size} 项)"
            )
        }

        // 新哈希不得占用账本现存哈希；已纠偏项的旧哈希随即释放，允许被后续项接管
        val occupiedHashes = items.map { it.hash }.toMutableSet()
        val repairedItems = mutableMapOf<String, UIAssetItem>()
        val remapped = linkedMapOf<String, String>()
        var missingCount = 0
        var conflictCount = 0
        val now = getCurrentTimeMillis()
        for (item in processed) {
            // 已锁定哈希的素材（如原地等比缩放替换后）严格保持原 hash 不变
            if (item.hashLocked) continue
            val newHash = calculateShortFileHash(item.relativePath)
            if (newHash == null) {
                missingCount++
                continue
            }
            if (newHash == item.hash) continue
            if (!occupiedHashes.add(newHash)) {
                conflictCount++
                AppLogger.w(
                    "UIStudioViewModel",
                    "⚠️ 素材哈希重校验($reason)发现新哈希与账本其他素材冲突（内容重复），跳过修复: ${item.name} (${item.relativePath})"
                )
                continue
            }
            val (w, h) = measureAssetDimensions(item.relativePath)
            occupiedHashes.remove(item.hash)
            repairedItems[item.hash] = item.copy(hash = newHash, width = w, height = h, updatedAt = now)
            remapped[item.hash] = newHash
            AppLogger.d("UIStudioViewModel", "🔧 素材哈希重校验($reason)纠偏: ${item.name} (${item.relativePath}) ${item.hash} -> $newHash")
        }

        val skipped = missingCount + conflictCount
        val checked = processed.size - skipped
        if (remapped.isEmpty()) {
            AppLogger.d(
                "UIStudioViewModel",
                "素材哈希重校验完成($reason): 校验 $checked 项, 无失配项, 跳过 $skipped 项 (文件缺失 $missingCount, 哈希冲突 $conflictCount)"
            )
            return AssetHashRevalidateResult(checked, 0, emptyMap(), skipped)
        }

        val checkedProject = state.project
        if (checkedProject == null || checkedProject.projectId != projectId) {
            AppLogger.w("UIStudioViewModel", "⚠️ 素材哈希重校验($reason)期间工程已切换或卸载，放弃本轮纠偏")
            return AssetHashRevalidateResult(checked, 0, emptyMap(), skipped)
        }

        // 账本纠偏：按「旧哈希 + 相对路径」双重匹配，兼容校验期间的并发账本变更
        state = state.copy(
            assetLibrary = state.assetLibrary.copy(
                items = state.assetLibrary.items.map { item ->
                    repairedItems[item.hash]?.takeIf { it.relativePath == item.relativePath } ?: item
                }
            )
        )
        saveAssetLibrary()

        var migratedPageCount = 0
        val repo = TemplateRepository()
        for (pageId in checkedProject.studioPages.map { it.id }) {
            val latestProject = state.project
            if (latestProject == null || latestProject.projectId != projectId) {
                AppLogger.w("UIStudioViewModel", "⚠️ 素材哈希重校验($reason)期间工程已切换或卸载，中断剩余页面迁移")
                break
            }
            if (pageId in state.unloadedPageIds) {
                // 已释放内存的页面：在磁盘副本上迁移并回写，内存保持卸载态
                val diskPage = repo.loadStudioPage(latestProject.projectId, pageId) ?: continue
                val migratedDiskBlocks = migrateAssetHashes(diskPage.blocks, remapped)
                if (migratedDiskBlocks == diskPage.blocks) continue
                if (persistPageQuietly(latestProject.projectId, diskPage.copy(blocks = migratedDiskBlocks), repo)) {
                    migratedPageCount++
                }
                continue
            }
            val page = latestProject.studioPages.find { it.id == pageId } ?: continue
            val migratedBlocks = migrateAssetHashes(page.blocks, remapped)
            if (migratedBlocks == page.blocks) continue
            val migratedPage = page.copy(blocks = migratedBlocks.bindParents())
            state = state.copy(
                project = latestProject.copy(
                    studioPages = latestProject.studioPages.map { if (it.id == pageId) migratedPage else it }
                )
            )
            migratedPageCount++
            if (pageId in state.dirtyPageIds) {
                // 已有未保存编辑：内存保持脏标记交由常规保存落盘；磁盘基线同步迁移，确保日后放弃编辑重载也不悬挂
                val diskPage = repo.loadStudioPage(latestProject.projectId, pageId)
                if (diskPage != null) {
                    val migratedDiskBlocks = migrateAssetHashes(diskPage.blocks, remapped)
                    // 期间若已被常规保存落盘（脏标记清除），其保存内容已含迁移结果，无需再写磁盘基线
                    if (migratedDiskBlocks != diskPage.blocks && pageId in state.dirtyPageIds) {
                        persistPageQuietly(latestProject.projectId, diskPage.copy(blocks = migratedDiskBlocks), repo)
                    }
                }
                continue
            }
            if (!persistPageQuietly(latestProject.projectId, migratedPage, repo)) {
                state = state.copy(dirtyPageIds = state.dirtyPageIds + pageId)
            }
        }

        // 4. 同步纠偏位图字体中的切片哈希引用（glyph.assetHash 与 atlasAssetHash），防止去背/重算哈希断链
        var migratedFontCount = 0
        try {
            val fontIds = repo.listBitmapFontIds(checkedProject.projectId)
            for (fontId in fontIds) {
                val font = repo.loadBitmapFont(checkedProject.projectId, fontId) ?: continue
                var fontChanged = false

                var currentAtlasHash = font.atlasAssetHash
                for ((oldH, newH) in remapped) {
                    if (currentAtlasHash == oldH) {
                        currentAtlasHash = newH
                        fontChanged = true
                    }
                }

                val updatedGlyphs = font.glyphs.map { glyph ->
                    var currentAssetHash = glyph.assetHash
                    var glyphChanged = false
                    for ((oldH, newH) in remapped) {
                        if (currentAssetHash == oldH) {
                            currentAssetHash = newH
                            glyphChanged = true
                        }
                    }
                    if (glyphChanged) {
                        fontChanged = true
                        glyph.copy(assetHash = currentAssetHash)
                    } else {
                        glyph
                    }
                }

                if (fontChanged) {
                    val updatedFont = font.copy(
                        atlasAssetHash = currentAtlasHash,
                        glyphs = updatedGlyphs
                    )
                    repo.saveBitmapFont(checkedProject.projectId, updatedFont)
                    migratedFontCount++
                    AppLogger.d("UIStudioViewModel", "🔤 素材哈希重校验($reason)已纠偏位图字体: $fontId (${checkedProject.projectId})")
                }
            }
            if (migratedFontCount > 0) {
                AppLogger.i("UIStudioViewModel", "🔤 素材哈希重校验($reason)共纠偏位图字体 $migratedFontCount 个")
            }
        } catch (e: Exception) {
            AppLogger.w("UIStudioViewModel", "⚠️ 素材哈希重校验($reason)纠偏位图字体时异常: ${e.message}")
        }

        AppLogger.i(
            "UIStudioViewModel",
            "✅ 素材哈希重校验完成($reason): 校验 $checked 项, 纠偏 ${remapped.size} 项, 迁移页面 $migratedPageCount 个, 迁移字体 $migratedFontCount 个, 跳过 $skipped 项 (文件缺失 $missingCount, 哈希冲突 $conflictCount)"
        )
        return AssetHashRevalidateResult(checked, remapped.size, remapped, skipped)
    }

    /**
     * 按映射顺序逐条迁移图元树的 assetHash 引用（旧 → 新）。
     * 顺序应用可正确处理「某项新哈希恰为另一项旧哈希」的链式接管情形。
     */
    private fun migrateAssetHashes(blocks: List<UIStudioBlock>, remapped: Map<String, String>): List<UIStudioBlock> {
        var migrated = blocks
        for ((oldHash, newHash) in remapped) {
            migrated = AssetHashRemapper.replaceAssetHashRecursive(migrated, oldHash, newHash)
        }
        return migrated
    }

    /**
     * 读取素材物理文件并解码像素宽高，读取或解码失败回退 100×100（与自愈扫描收录新素材时一致）。
     */
    private suspend fun measureAssetDimensions(relativePath: String): Pair<Int, Int> {
        val fileBytes = try {
            TemplateFile(relativePath).readBytes() ?: readLocalFileBytes(relativePath)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return 100 to 100
        return runCatching {
            val skiaImg = Image.makeFromEncoded(fileBytes)
            skiaImg.width to skiaImg.height
        }.getOrDefault(100 to 100)
    }

    /**
     * 静默回写单个独立页面至磁盘：失败仅记日志并返回 false，协程取消照常向上传播。
     */
    private suspend fun persistPageQuietly(
        projectId: String,
        page: UIStudioPage,
        repo: TemplateRepository
    ): Boolean {
        return try {
            repo.saveStudioPage(projectId, page)
            true
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e("UIStudioViewModel", "素材哈希重校验回写独立页面失败: ${page.id}", e)
            false
        }
    }

    companion object {
        private const val MAX_REVALIDATE_ITEMS = 3000
    }
}
