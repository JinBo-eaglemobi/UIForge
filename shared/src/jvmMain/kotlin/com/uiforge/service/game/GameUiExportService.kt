package com.uiforge.service.game

import kotlinx.serialization.json.*
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.export.AtlasMetadataFormat
import com.uiforge.model.export.UIExportConfig
import com.uiforge.model.export.UIExportFormat
import com.uiforge.model.export.UIExportManifest
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.gameproject.ForgeGameProjectConfig
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.TextStyled
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder
import com.uiforge.service.atlas.AtlasPackerService
import com.uiforge.service.atlas.AtlasPackedFrame
import com.uiforge.service.atlas.AtlasPageResult
import com.uiforge.service.atlas.AtlasSpriteInput
import com.uiforge.ui.uistudio.model.AssetAtlasExportMode
import com.uiforge.ui.uistudio.model.UIAssetItem
import com.uiforge.ui.uistudio.model.UIAssetLibrary
import com.uiforge.utils.AppLogger
import com.uiforge.utils.GlobalAppEnv
import com.uiforge.utils.looseJson
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 纯静态 UI 资源导出服务 (GameUiExportService)。
 *
 * 核心设计准则（职责纯化、绝对解耦）：
 * 1. 程序只专职负责将 UI Studio 视图树导出为纯静态 UI 资源（支持明文 JSON 与二进制压缩两种格式）；
 * 2. 程序只专职负责将切片图片资源物理同步到 build/assets/{gameDir}/ 静态目录；
 * 3. 程序同步输出 export_manifest.json 元数据清单，包含当前导出格式的标准初始化代码配置 (initCodeSnippet)，
 *    供程序内嵌入的 AI 架构师读取消费；
 * 4. 程序绝对不参与业务代码 (Main.ts) 的篡改，绝对不参与编译打包与运行调度，代码与运行完全交由嵌入式 AI 自主执行！
 */
object GameUiExportService {

    private const val TAG = "GameUiExportService"

    const val DEFAULT_BUNDLE_KEY = "TypeScriptLib_UIFactory_2026_Key"

    /**
     * 检查导出目录中是否已存在当前选定格式对应的完整导出资源，且时间比当前项目最后修改时间更新。
     *
     * @param gameRootDir 游戏工程根目录
     * @param projectId 当前 UI Studio 工程 ID
     * @param projectUpdatedAt 工程内存中记录的最后修改时间戳
     * @param pages 全工程页面列表
     * @param exportConfig 当前导出格式配置
     * @return true 表示导出目录资源齐全且比项目最后修改时间新，可跳过导出；false 表示需要重新导出
     */
    fun isExportUpToDate(
        gameRootDir: File,
        projectId: String,
        projectUpdatedAt: Long,
        pages: List<UIStudioPage>,
        exportConfig: UIExportConfig,
        activePageId: String = ""
    ): Boolean {
        if (!gameRootDir.exists() || !gameRootDir.isDirectory || pages.isEmpty()) return false

        // 1. 校验 forge-game.json 中记录的导出格式、主入口界面、主页面尺寸与图集模式是否与当前配置一致
        val config = GameScaffoldService.readForgeGameConfig(gameRootDir)
        if (config == null || config.exportManifest?.format != exportConfig.format) return false
        val expectedMainPageId = if (exportConfig.followActivePage) {
            activePageId.ifBlank { pages.firstOrNull()?.id.orEmpty() }
        } else {
            exportConfig.mainPageId.ifBlank { activePageId.ifBlank { pages.firstOrNull()?.id.orEmpty() } }
        }
        if (config.exportManifest.mainPageId != expectedMainPageId) return false
        val expectedMainPage = pages.find { it.id == expectedMainPageId }
        if (expectedMainPage != null) {
            if (config.canvasWidth != expectedMainPage.width.toInt() || config.canvasHeight != expectedMainPage.height.toInt()) {
                return false
            }
        }
        // 2. 校验当前格式对应的导出布局产物是否全部物理存在且非空
        val dirs = resolveEffectiveExportDirs(gameRootDir, exportConfig)
        val outputLayoutDir = File(gameRootDir, "build/${dirs.layoutDirRelToBuild}")
        if (!outputLayoutDir.isDirectory) return false
        val targetExt = if (exportConfig.format == UIExportFormat.BINARY) "bin" else "json"
        val expectedFiles = outputLayoutDir.listFiles()?.filter { it.isFile && it.extension.equals(targetExt, ignoreCase = true) } ?: emptyList()
        if (expectedFiles.isEmpty() || expectedFiles.any { it.length() <= 0L }) {
            return false
        }
        if (config.exportManifest.atlasFiles.isNotEmpty()) {
            val outputAssetDir = File(gameRootDir, "build/${dirs.assetDirRelToBuild}")
            val hasAtlasPng = outputAssetDir.listFiles()?.any { it.isFile && it.name.startsWith("atlas_") && it.extension.equals("png", ignoreCase = true) } == true
            if (!hasAtlasPng) return false
        }

        // 2.5 校验 build/config.js 是否已注入导出清单标记（防止初始化脚手架覆盖后缺失按需加载清单）
        val configJsFile = File(gameRootDir, "build/config.js")
        if (configJsFile.isFile) {
            val configJsText = runCatching { configJsFile.readText(Charsets.UTF_8) }.getOrDefault("")
            if (!configJsText.contains("// __UIFORGE_EXPORT_BEGIN__")) {
                return false
            }
        }

        // 2.6 若存在游戏模块 res.js 且当前仍为空数组 res: []，强制重新导出以回写资源清单
        val assetsRoot = File(gameRootDir, "build/assets")
        if (assetsRoot.isDirectory) {
            val hasEmptyResJs = assetsRoot.listFiles()
                ?.filter { it.isDirectory && it.name != "configs" && it.name != "font" && it.name != "js" && it.name != "languages" }
                ?.map { File(it, "res.js") }
                ?.filter { it.isFile }
                ?.any { resFile ->
                    val txt = runCatching { resFile.readText(Charsets.UTF_8) }.getOrDefault("")
                    Regex("res:\\s*\\[\\s*]").containsMatchIn(txt)
                } ?: false
            if (hasEmptyResJs) {
                return false
            }
        }

        // 3. 计算导出产物的有效时间（取最旧的产物文件时间，确保全部为最新导出）
        val exportTime = expectedFiles.minOf { it.lastModified() }
        if (exportTime <= 0L) return false

        // 4. 计算当前项目最后修改时间（综合内存 updatedAt 与本地工程磁盘文件最大修改时间）
        val sanitizedName = projectId.trim().replace(" ", "_")
        val userHome = System.getProperty("user.home") ?: ""
        val projectDir = File(com.uiforge.utils.GlobalAppEnv.resolveProjectDir(sanitizedName))
        var diskProjectMaxTime = 0L
        if (projectDir.isDirectory) {
            val templateFile = File(projectDir, "template.json")
            if (templateFile.exists()) {
                diskProjectMaxTime = maxOf(diskProjectMaxTime, templateFile.lastModified())
            }
            val assetLibFile = File(projectDir, "asset_library.json")
            if (assetLibFile.exists()) {
                diskProjectMaxTime = maxOf(diskProjectMaxTime, assetLibFile.lastModified())
            }
            val pagesDir = File(projectDir, "pages")
            if (pagesDir.isDirectory) {
                pagesDir.walkTopDown().forEach { f ->
                    if (f.isFile && f.name.endsWith(".json")) {
                        diskProjectMaxTime = maxOf(diskProjectMaxTime, f.lastModified())
                    }
                }
            }
            val assetsDir = File(projectDir, "assets")
            if (assetsDir.isDirectory) {
                assetsDir.walkTopDown().forEach { f ->
                    if (f.isFile && f.extension.lowercase() in setOf("png", "webp", "jpg", "jpeg")) {
                        diskProjectMaxTime = maxOf(diskProjectMaxTime, f.lastModified())
                    }
                }
            }
            val fontsDir = File(projectDir, "fonts")
            if (fontsDir.isDirectory) {
                fontsDir.walkTopDown().forEach { f ->
                    if (f.isFile && f.name.endsWith(".json")) {
                        diskProjectMaxTime = maxOf(diskProjectMaxTime, f.lastModified())
                    }
                }
            }
        }
        val effectiveProjectTime = maxOf(projectUpdatedAt, diskProjectMaxTime)

        return exportTime > effectiveProjectTime
    }

    /**
     * 将当前页面或全工程页面图元树与切片资产完整导出至游戏工程目录。
     *
     * @param gameRootDir 游戏工程根目录（本地文件）
     * @param page 当前活跃页面
     * @param allPages 全工程所有平级页面列表（若为空则默认仅导出当前页面）
     * @param assetLibrary 项目切片素材库实体
     * @param exportConfig 导出格式专属配置（二元格式、相对路径等）
     * @param onLog 实时日志回调
     */
    suspend fun exportPageToGameProject(
        gameRootDir: File,
        page: UIStudioPage,
        assetLibrary: UIAssetLibrary?,
        allPages: List<UIStudioPage> = listOf(page),
        viewFolders: List<UIViewFolder> = emptyList(),
        exportConfig: UIExportConfig = UIExportConfig(),
        projectName: String = "",
        onLog: (String) -> Unit = {}
    ): Result<Unit> = runCatching {
        val pagesToExport = if (allPages.isNotEmpty()) allPages else listOf(page)
        AppLogger.i(TAG, "[导出静态资源] 开始导出静态资源: gameRoot=${gameRootDir.absolutePath}, pageId=${page.id}, totalPages=${pagesToExport.size}, format=${exportConfig.format.name}")
        if (!gameRootDir.exists() || !gameRootDir.isDirectory) {
            error("游戏项目根目录不存在: ${gameRootDir.absolutePath}")
        }
        GameScaffoldService.ensureRequiredProjectFiles(
            gameRootDir = gameRootDir,
            projectName = projectName.takeIf { it.isNotBlank() },
            onLog = onLog
        )
        val effectiveMainPage = if (exportConfig.followActivePage) {
            page
        } else {
            allPages.find { it.id == exportConfig.mainPageId } ?: page
        }
        val mainPageId = effectiveMainPage.id
        onLog("🚀 开始导出 UI Studio 静态界面资源 (格式: ${exportConfig.format.name}, 页面数: ${pagesToExport.size}, 主入口: $mainPageId)...")

        // 1. 解析有效导出目录（默认归入 build/assets/{gameDir}/ 与 res.js 同目录）
        val dirs = resolveEffectiveExportDirs(gameRootDir, exportConfig)
        val outputAssetDir = File(gameRootDir, "build/${dirs.assetDirRelToBuild}").apply { mkdirs() }
        val outputLayoutDir = File(gameRootDir, "build/${dirs.layoutDirRelToBuild}").apply { mkdirs() }
        val appDataDir = File(com.uiforge.utils.GlobalAppEnv.ensureInitialized())

        // 建立 Hash 到 UIAssetItem 的索引映射
        val assetHashMap = mutableMapOf<String, UIAssetItem>()
        assetLibrary?.let { collectAssetItems(it, assetHashMap) }

        // 2. 扫描图元并按模式分流切片图片资源（独立单图 STANDALONE/STANDALONE_NPOT vs 分组图集 DEFAULT/ASSIGNED）
        val blockAssetNames = mutableMapOf<String, String>() // block.id -> fileName
        val blockAssetDimensions = mutableMapOf<String, Pair<Int, Int>>() // block.id -> (width, height)
        val assetHashToFileName = mutableMapOf<String, String>() // assetHash -> fileName
        val standaloneAssets = linkedMapOf<String, Pair<File, UIAssetItem>>() // fileName -> (sourceFile, assetItem)
        val atlasGroupsMap = linkedMapOf<String, LinkedHashMap<String, File>>() // groupKey -> (fileName -> sourceFile)
        val exportedAtlasFiles = mutableListOf<String>()
        val usedFontIds = linkedSetOf<String>()

        fun syncAssetByHash(hash: String): String? {
            val assetItem = assetHashMap[hash] ?: return null
            val relativePath = assetItem.relativePath
            val remappedPath = com.uiforge.utils.GlobalAppEnv.remapTemplatePath(relativePath)
            val sourceFile = if (remappedPath != null) File(remappedPath) else File(appDataDir, relativePath)
            val fileName = File(relativePath).name
            assetHashToFileName[hash] = fileName

            if (!sourceFile.exists()) {
                val warnMsg = "未找到切片源文件: $fileName (relativePath=$relativePath, resolved=${sourceFile.absolutePath})"
                AppLogger.w(TAG, "[同步切片素材] 未找到切片源文件: fileName=$fileName, relativePath=$relativePath, resolvedPath=${sourceFile.absolutePath}")
                onLog("⚠️ $warnMsg")
                return fileName
            }

            val mode = assetItem.atlasExportMode
            if (mode == AssetAtlasExportMode.STANDALONE || mode == AssetAtlasExportMode.STANDALONE_NPOT) {
                if (!standaloneAssets.containsKey(fileName)) {
                    standaloneAssets[fileName] = sourceFile to assetItem
                }
            } else {
                val groupKey = if (mode == AssetAtlasExportMode.ASSIGNED && assetItem.atlasGroup.isNotBlank() && assetItem.atlasGroup.trim() != "0") {
                    assetItem.atlasGroup.trim()
                } else {
                    "0"
                }
                val groupMap = atlasGroupsMap.getOrPut(groupKey) { linkedMapOf() }
                if (!groupMap.containsKey(fileName)) {
                    groupMap[fileName] = sourceFile
                }
            }
            AppLogger.d(TAG, "[同步切片素材] 切片映射成功: hash=$hash, fileName=$fileName, mode=$mode")
            return fileName
        }

        fun scanBlockAssets(block: UIStudioBlock) {
            val hash = block.url
            if (!hash.isNullOrBlank()) {
                val fileName = syncAssetByHash(hash)
                if (fileName != null) {
                    blockAssetNames[block.id] = fileName
                }
                assetHashMap[hash]?.let { blockAssetDimensions[block.id] = it.width to it.height }
            }
            if (block.type == UIBlockType.LIST) {
                val listProps = block.properties as? BlockProperties.ListProperties
                if (listProps != null && !listProps.clearDataOnExport) {
                    for (item in listProps.listItems) {
                        if (item.icon.isNotBlank()) syncAssetByHash(item.icon)
                        if (item.selectedIcon.isNotBlank()) syncAssetByHash(item.selectedIcon)
                    }
                }
            }
            val textStyled = block.properties as? TextStyled
            if (textStyled != null && textStyled.fontId.isNotBlank()) {
                usedFontIds.add(textStyled.fontId.trim())
            }
            for (gear in block.gears) {
                val type = (gear["type"] as? JsonPrimitive)?.contentOrNull
                    ?: (gear["property"] as? JsonPrimitive)?.contentOrNull
                val fontGearObj = if (type.equals("gearFont", ignoreCase = true)) {
                    gear
                } else {
                    gear["gearFont"] as? JsonObject
                }
                if (fontGearObj != null) {
                    val pagesObj = fontGearObj["pages"] as? JsonObject
                    pagesObj?.values?.forEach { v ->
                        val fid = (v as? JsonPrimitive)?.contentOrNull
                        if (!fid.isNullOrBlank()) {
                            usedFontIds.add(fid.trim())
                        }
                    }
                    val defVal = ((fontGearObj["default"] ?: fontGearObj["defaultValue"]) as? JsonPrimitive)?.contentOrNull
                    if (!defVal.isNullOrBlank()) {
                        usedFontIds.add(defVal.trim())
                    }
                }
            }
            for (child in block.children) {
                scanBlockAssets(child)
            }
        }

        for (p in pagesToExport) {
            for (block in p.blocks) {
                scanBlockAssets(block)
            }
        }

        // 解析当前工程目录并加载被引用的位图字体定义，让字形切片同步进入图集分流
        val sanitizedProjectName = if (projectName.isNotBlank()) {
            projectName.trim().replace(" ", "_")
        } else {
            assetHashMap.values.firstNotNullOfOrNull { item ->
                val norm = item.relativePath.replace("\\", "/").trimStart('/')
                if (norm.startsWith("templates/")) {
                    val after = norm.removePrefix("templates/")
                    val slash = after.indexOf('/')
                    if (slash >= 0) after.substring(0, slash) else after.takeIf { it.isNotBlank() }
                } else null
            } ?: ""
        }
        val templateDir = if (sanitizedProjectName.isNotBlank()) {
            File(GlobalAppEnv.resolveProjectDir(sanitizedProjectName))
        } else {
            null
        }

        fun findFontDefinitionFile(fontId: String): File? {
            if (templateDir != null) {
                val f1 = File(templateDir, "fonts/$fontId.json")
                if (f1.isFile) return f1
            }
            if (sanitizedProjectName.isNotBlank()) {
                val remapped = GlobalAppEnv.remapTemplatePath("templates/$sanitizedProjectName/fonts/$fontId.json")
                if (remapped != null) {
                    val f2 = File(remapped)
                    if (f2.isFile) return f2
                }
                val f3 = File(appDataDir, "templates/$sanitizedProjectName/fonts/$fontId.json")
                if (f3.isFile) return f3
            }
            val f4 = File(appDataDir, "fonts/$fontId.json")
            if (f4.isFile) return f4
            return null
        }

        val loadedBitmapFonts = linkedMapOf<String, BitmapFontDefinition>()
        for (fontId in usedFontIds) {
            val fontFile = findFontDefinitionFile(fontId)
            if (fontFile == null || !fontFile.isFile) {
                val warnMsg = "未找到位图字体定义文件: fonts/$fontId.json"
                AppLogger.w(TAG, "[位图字体导出] $warnMsg")
                onLog("⚠️ $warnMsg")
                continue
            }
            val fontDef = runCatching {
                val content = fontFile.readText(Charsets.UTF_8)
                looseJson.decodeFromString<BitmapFontDefinition>(content)
            }.getOrElse { e ->
                val warnMsg = "解析位图字体定义文件失败: fonts/$fontId.json (${e.message})"
                AppLogger.w(TAG, "[位图字体导出] $warnMsg", e)
                onLog("⚠️ $warnMsg")
                null
            } ?: continue

            loadedBitmapFonts[fontId] = fontDef
            for (glyph in fontDef.glyphs) {
                if (glyph.assetHash.isNotBlank()) {
                    syncAssetByHash(glyph.assetHash)
                }
            }
        }

        // 先清理 outputAssetDir 下的旧图片、旧独立 atlas 与旧位图字体配置文件
        outputAssetDir.listFiles()?.forEach { file ->
            if (file.isFile && (
                    file.extension.lowercase() in setOf("png", "webp", "jpg", "jpeg") ||
                    file.name == "atlas.json" ||
                    file.name == "atlas.atlas" ||
                    (file.name.startsWith("atlas_") && file.extension.lowercase() in setOf("json", "atlas", "png"))
                )
            ) {
                file.delete()
            }
        }
        val oldFontsDir = File(outputAssetDir, "fonts")
        if (oldFontsDir.isDirectory) {
            oldFontsDir.listFiles()?.forEach { f ->
                if (f.isFile && f.extension.equals("json", ignoreCase = true)) {
                    f.delete()
                }
            }
        }

        // 写出所有 STANDALONE / STANDALONE_NPOT 独立图片文件
        val standaloneAssetFiles = mutableSetOf<String>()
        val oldToNewStandaloneNames = mutableMapOf<String, String>()
        val updatedStandaloneAssets = linkedMapOf<String, Pair<File, UIAssetItem>>()
        for ((fileName, pair) in standaloneAssets) {
            val (sourceFile, item) = pair
            val bytes = if (sourceFile.exists()) sourceFile.readBytes() else ByteArray(0)
            val crc = CRC32()
            crc.update(bytes)
            val crc8 = "%08x".format(crc.value)
            val ext = sourceFile.extension
                .ifBlank { item.relativePath.substringAfterLast('.', "") }
                .ifBlank { "png" }
                .lowercase()
            val newFileName = "atlas_${crc8}.$ext"
            val targetFile = File(outputAssetDir, newFileName)
            if (sourceFile.exists()) {
                sourceFile.copyTo(targetFile, overwrite = true)
            }
            standaloneAssetFiles.add(newFileName)
            exportedAtlasFiles.add("${dirs.assetDirRelToBuild}/$newFileName")
            oldToNewStandaloneNames[fileName] = newFileName
            updatedStandaloneAssets[newFileName] = pair
            onLog("📦 独立切片导出: $newFileName (原名: $fileName, ${item.width}x${item.height}, 模式: ${item.atlasExportMode.name})")
        }
        standaloneAssets.clear()
        standaloneAssets.putAll(updatedStandaloneAssets)

        // 同步更新导出包内对该独立资源的路径/纹理引用（图元引用与列表项图标）
        for ((blockId, oldName) in blockAssetNames.entries.toList()) {
            oldToNewStandaloneNames[oldName]?.let { newName ->
                blockAssetNames[blockId] = newName
            }
        }
        for ((hash, oldName) in assetHashToFileName.entries.toList()) {
            oldToNewStandaloneNames[oldName]?.let { newName ->
                assetHashToFileName[hash] = newName
            }
        }

        // 对 atlasGroupsMap 每个分组分别调用 AtlasPackerService.packBundle(...) 打包图集
        val allGroupPages = mutableListOf<AtlasPageResult>()
        for ((groupKey, fileMap) in atlasGroupsMap) {
            if (fileMap.isEmpty()) continue
            val groupBaseName = "atlas_$groupKey"
            val spriteInputs = fileMap.map { (name, file) ->
                AtlasSpriteInput(name = name, bytes = file.readBytes())
            }
            val packResult = AtlasPackerService.packBundle(
                inputs = spriteInputs,
                baseName = groupBaseName,
                maxSize = exportConfig.atlasMaxSize.takeIf { it > 0 } ?: 2048,
                padding = 0,
                extrude = 1,
                premultipliedAlpha = exportConfig.atlasPremultipliedAlpha,
                extractAlpha = exportConfig.atlasExtractAlpha,
                powerOfTwo = exportConfig.atlasPowerOfTwo,
                autoPage = exportConfig.atlasAutoPage,
                forceSquare = exportConfig.atlasForceSquare,
                allowRotation = exportConfig.atlasAllowRotation,
                trimTransparent = exportConfig.atlasTrimTransparent,
                metadataFormat = exportConfig.atlasMetadataFormat,
                singleMetadata = exportConfig.atlasSingleMetadata
            )
            for (atlasPage in packResult.pages) {
                val imgFile = File(outputAssetDir, atlasPage.imageFileName)
                imgFile.writeBytes(atlasPage.pngBytes)
                exportedAtlasFiles.add("${dirs.assetDirRelToBuild}/${atlasPage.imageFileName}")
                val alphaFileName = atlasPage.alphaImageFileName
                val alphaBytes = atlasPage.alphaPngBytes
                if (!alphaFileName.isNullOrBlank() && alphaBytes != null) {
                    val alphaFile = File(outputAssetDir, alphaFileName)
                    alphaFile.writeBytes(alphaBytes)
                    exportedAtlasFiles.add("${dirs.assetDirRelToBuild}/$alphaFileName")
                    onLog("🧩 生成图集 Alpha 通道图 [$groupKey]: $alphaFileName")
                }
                allGroupPages.add(atlasPage)
                onLog("🧩 生成图集图片 [$groupKey]: ${atlasPage.imageFileName} (${atlasPage.width}x${atlasPage.height}, 含 ${atlasPage.frames.size} 张切片)")
            }
        }

        val embeddedAtlasJson: JsonObject? = if (allGroupPages.isNotEmpty()) {
            buildJsonObject {
                for (atlasPage in allGroupPages) {
                    val pageKey = atlasPage.imageFileName
                    putJsonObject(pageKey) {
                        for (frame in atlasPage.frames) {
                            val frameKey = frame.name
                            putJsonObject(frameKey) {
                                put("frame", buildJsonObject {
                                    put("x", frame.x)
                                    put("y", frame.y)
                                    put("w", frame.width)
                                    put("h", frame.height)
                                })
                                if (frame.rotated) {
                                    put("rotated", true)
                                }
                                if (frame.trimmed) {
                                    put("trimmed", true)
                                    put("spriteSourceSize", buildJsonObject {
                                        put("x", frame.offsetX)
                                        put("y", frame.offsetY)
                                        put("w", frame.width)
                                        put("h", frame.height)
                                    })
                                    put("sourceSize", buildJsonObject {
                                        put("w", frame.origWidth)
                                        put("h", frame.origHeight)
                                    })
                                }
                            }
                        }
                    }
                }
            }.also {
                onLog("🗺️ 图集坐标已内嵌至导出资源根节点 atlas 字段 (共 ${allGroupPages.size} 页)")
            }
        } else {
            if (atlasGroupsMap.isNotEmpty()) {
                onLog("ℹ️ 未检测到需打包的切片资源，跳过图集生成")
            }
            null
        }

        // 构建切片名称到图集帧坐标信息的映射表（name -> (imageFileName, frame)）
        val frameByName = mutableMapOf<String, Pair<String, AtlasPackedFrame>>()
        for (atlasPage in allGroupPages) {
            for (frame in atlasPage.frames) {
                frameByName[frame.name] = atlasPage.imageFileName to frame
            }
        }

        // 构造并导出位图字体配置文件（回写图集坐标 storage="atlas" 或独立切片 storage="standalone"）
        if (loadedBitmapFonts.isNotEmpty()) {
            val fontOutputDir = File(outputAssetDir, "fonts").apply { mkdirs() }
            val fontPrettyJson = Json { prettyPrint = true; encodeDefaults = true }
            for (font in loadedBitmapFonts.values) {
                val glyphJsonList = mutableListOf<JsonObject>()
                for (glyph in font.glyphs) {
                    val fileName = if (glyph.assetHash.isNotBlank()) assetHashToFileName[glyph.assetHash] else null
                    val glyphObj = buildJsonObject {
                        put("charCode", glyph.charCode)
                        put("char", glyph.char)
                        put("xOffset", glyph.xOffset)
                        put("yOffset", glyph.yOffset)
                        put("xAdvance", glyph.xAdvance)

                        val framePair = if (fileName != null) frameByName[fileName] else null
                        if (framePair != null) {
                            val (imageFileName, frame) = framePair
                            put("storage", "atlas")
                            put("atlas", imageFileName)
                            put("frame", fileName)
                            put("x", frame.x)
                            put("y", frame.y)
                            put("w", frame.width)
                            put("h", frame.height)
                            put("rotated", frame.rotated)
                            put("offsetX", frame.offsetX)
                            put("offsetY", frame.offsetY)
                            put("sourceW", frame.origWidth)
                            put("sourceH", frame.origHeight)
                        } else if (fileName != null && standaloneAssetFiles.contains(fileName)) {
                            put("storage", "standalone")
                            put("file", fileName)
                        } else {
                            val warnMsg = "字体 '${font.id}' 字形 '${glyph.char}'(code=${glyph.charCode}) 未找到导出的切片图片 (hash=${glyph.assetHash})"
                            AppLogger.w(TAG, "[位图字体导出] $warnMsg")
                            onLog("⚠️ $warnMsg")
                            put("storage", "missing")
                        }
                    }
                    glyphJsonList.add(glyphObj)
                }

                val exportFontJson = buildJsonObject {
                    put("id", font.id)
                    put("name", font.name)
                    put("formatVersion", font.formatVersion)
                    put("baseSize", font.baseSize)
                    put("lineHeight", font.lineHeight)
                    put("baseLine", font.baseLine)
                    put("spaceAdvance", font.spaceAdvance)
                    put("letterSpacing", font.letterSpacing)
                    put("tintable", font.tintable)
                    put("autoScale", font.autoScale)
                    put("glyphs", JsonArray(glyphJsonList))
                }

                val fontJsonFile = File(fontOutputDir, "${font.id}.json")
                fontJsonFile.writeText(fontPrettyJson.encodeToString(exportFontJson), Charsets.UTF_8)
                exportedAtlasFiles.add("${dirs.assetDirRelToBuild}/fonts/${font.id}.json")
                onLog("🔤 导出位图字体配置: fonts/${font.id}.json (含 ${glyphJsonList.size} 个有效字形)")
            }
        }

        // 3. 目标目录前置定点物理清理 (格式互斥输出，彻底清除异构历史产物与旧版 build/res)
        purgeLegacyExportArtifacts(
            outputLayoutDir = outputLayoutDir,
            gameRootDir = gameRootDir,
            currentFormat = exportConfig.format,
            isInsideAssets = dirs.layoutDirRelToBuild.startsWith("assets/"),
            onLog = onLog
        )

        // 4. 构建全工程页面的纯代码 JsonObject 内存字典
        //    当布局输出在 assets/ 下时，Laya.URL.basePath 已包含 assets/，因此 JSON 内部引用的 src 需剥离前导 assets/ 以匹配 res.js 缓存键
        val serializeLayoutDir = dirs.layoutDirRelToBuild.removePrefix("assets/")
        val layoutMap = mutableMapOf<String, JsonObject>()
        val jsonSerializer = Json { prettyPrint = true; encodeDefaults = true }

        val folderMap = viewFolders.associateBy { it.id }
        val bundledPageIds: Set<String> = pagesToExport.map { it.id }.toSet()

        val allPagesMap = pagesToExport.associateBy { it.id }
        for (p in pagesToExport) {
            val pageJson = serializePageToJson(
                page = p,
                assetNameMap = blockAssetNames,
                layoutDir = serializeLayoutDir,
                bundledPageIds = bundledPageIds,
                allPagesMap = allPagesMap,
                assetHashToFileName = assetHashToFileName,
                assetDimensionsMap = blockAssetDimensions
            )
            val pathKey = "${dirs.layoutDirRelToBuild}/${p.id}.json"
            layoutMap[pathKey] = pageJson
        }

        // 校验选定的主入口界面根节点 type 必须为 "panel"
        val mainPageType = layoutMap["${dirs.layoutDirRelToBuild}/${mainPageId}.json"]
            ?.get("type")?.jsonPrimitive?.contentOrNull
        if (mainPageType != "panel") {
            error("主入口界面 '$mainPageId' 的根类型必须为 panel，当前为: ${mainPageType ?: "unknown"}")
        }

        // 4.1 导出前全量 Schema 与拓扑语义校验（对齐 uifactory-layout.schema.json 与 layout-validator.js）
        val allErrors = mutableListOf<String>()
        var warningCount = 0
        for (p in pagesToExport) {
            val pageJson = layoutMap["${dirs.layoutDirRelToBuild}/${p.id}.json"] ?: continue
            val report = GameUiLayoutValidator.validatePage(pageId = p.id, root = pageJson)
            if (report.warnings.isNotEmpty()) {
                warningCount += report.warnings.size
                report.warnings.take(10).forEach { w ->
                    onLog("⚠️ [布局校验][${p.id}] ${w.format()}")
                }
                if (report.warnings.size > 10) {
                    onLog("⚠️ [布局校验][${p.id}] 另有 ${report.warnings.size - 10} 条警告已折叠")
                }
            }
            if (!report.isValid) {
                report.errors.forEach { err ->
                    val line = "[${p.id}] ${err.format()}"
                    allErrors.add(line)
                    onLog("❌ [布局校验] $line")
                }
            }
        }
        if (allErrors.isNotEmpty()) {
            val preview = allErrors.take(10).joinToString("\n")
            val extra = if (allErrors.size > 10) "\n... 另有 ${allErrors.size - 10} 个错误" else ""
            error("导出布局校验未通过（共 ${allErrors.size} 个错误，${warningCount} 个警告）：\n$preview$extra")
        }
        if (warningCount > 0) {
            onLog("ℹ️ 布局校验完成：0 个错误，${warningCount} 个警告")
        } else {
            onLog("✅ 布局校验通过：${pagesToExport.size} 个页面全部符合 UIFactory Schema 规范")
        }

        // 5. 按逻辑文件夹规则分流合包（根节点页面统一合并为工程包；同根文件夹含子文件夹强制合包），再按明文/二进制编码输出
        val standalonePagePaths = mutableListOf<String>()
        val folderBundlesMap = mutableMapOf<String, String>()
        val exportedPagePaths = mutableListOf<String>()
        var mainBundleUrl = ""
        var mainLayoutKey = ""
        val isBinary = exportConfig.format == UIExportFormat.BINARY
        val ext = if (isBinary) "bin" else "json"

        val rootPages = mutableListOf<UIStudioPage>()
        val groupedByRootFolder = linkedMapOf<UIViewFolder, MutableList<UIStudioPage>>()

        for (p in pagesToExport) {
            val rootFolder = resolveRootViewFolder(p.folderId, folderMap)
            if (rootFolder == null) {
                rootPages.add(p)
            } else {
                groupedByRootFolder.getOrPut(rootFolder) { mutableListOf() }.add(p)
            }
        }

        // 5.1 直接位于根节点（folderId == null）的全部页面：合并为同一个工程包 ($safeProjectName.$ext)，不再逐页独立输出
        if (rootPages.isNotEmpty()) {
            val safeProjectName = projectName.ifBlank { gameRootDir.name }
                .trim()
                .replace(Regex("[\\\\/:*?\"<>|]"), "_")
                .ifBlank { "project" }
            val rootLayouts = buildJsonObject {
                for (rp in rootPages) {
                    val pageJson = layoutMap["${dirs.layoutDirRelToBuild}/${rp.id}.json"] ?: continue
                    put(rp.id, pageJson)
                }
            }
            val rootPackageBundle = buildJsonObject {
                put("version", "1.0.0")
                put("package", safeProjectName)
                put("timestamp", getCurrentTimeMillis())
                put("layouts", rootLayouts)
                if (embeddedAtlasJson != null && embeddedAtlasJson.isNotEmpty()) {
                    put("atlas", embeddedAtlasJson)
                }
            }
            val outFile = File(outputLayoutDir, "$safeProjectName.$ext")
            val relPath = "${dirs.layoutDirRelToBuild}/$safeProjectName.$ext"
            if (isBinary) {
                val rawBytes = rootPackageBundle.toString().toByteArray(Charsets.UTF_8)
                outFile.writeBytes(packBinaryBundle(rawBytes, compress = exportConfig.binaryCompress, encrypt = exportConfig.binaryEncrypt))
            } else {
                outFile.writeText(jsonSerializer.encodeToString(rootPackageBundle), Charsets.UTF_8)
            }
            folderBundlesMap[safeProjectName] = relPath
            exportedPagePaths.add(relPath)
            if (rootPages.any { it.id == mainPageId }) {
                mainBundleUrl = relPath
                mainLayoutKey = mainPageId
            }
            onLog("📦 [根节点合包] $safeProjectName (${rootPages.size} 个视图, $ext) -> build/$relPath")
        }

        // 5.2 逻辑根文件夹（含子文件夹）视图：强制合并导出为同一个 {rootFolderName}.{json|bin}
        for ((rootFolder, groupPages) in groupedByRootFolder) {
            val safeFolderName = rootFolder.name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").ifBlank { rootFolder.id }
            val groupLayouts = buildJsonObject {
                for (gp in groupPages) {
                    val pageJson = layoutMap["${dirs.layoutDirRelToBuild}/${gp.id}.json"] ?: continue
                    put(gp.id, pageJson)
                }
            }
            val packageBundle = buildJsonObject {
                put("version", "1.0.0")
                put("package", safeFolderName)
                put("timestamp", getCurrentTimeMillis())
                put("layouts", groupLayouts)
                if (embeddedAtlasJson != null && embeddedAtlasJson.isNotEmpty()) {
                    put("atlas", embeddedAtlasJson)
                }
            }
            val outFile = File(outputLayoutDir, "$safeFolderName.$ext")
            val relPath = "${dirs.layoutDirRelToBuild}/$safeFolderName.$ext"
            if (isBinary) {
                val rawBytes = packageBundle.toString().toByteArray(Charsets.UTF_8)
                outFile.writeBytes(packBinaryBundle(rawBytes, compress = exportConfig.binaryCompress, encrypt = exportConfig.binaryEncrypt))
            } else {
                outFile.writeText(jsonSerializer.encodeToString(packageBundle), Charsets.UTF_8)
            }
            folderBundlesMap[safeFolderName] = relPath
            exportedPagePaths.add(relPath)
            if (groupPages.any { it.id == mainPageId }) {
                mainBundleUrl = relPath
                mainLayoutKey = mainPageId
            }
            onLog("📦 [文件夹强制合包] ${rootFolder.name} (${groupPages.size} 个视图, $ext) -> build/$relPath")
        }

        // 5.2.5 为避免混淆，清理 outputLayoutDir 中不在本次 exportedPagePaths 集合内的旧 .json/.bin 布局文件（保护 atlas.json/atlas_*.json）
        val exportedFileNames = exportedPagePaths.map { File(it).name }.toSet()
        outputLayoutDir.listFiles()?.forEach { file ->
            if (file.isFile && (file.extension.equals("json", ignoreCase = true) || file.extension.equals("bin", ignoreCase = true))) {
                val isAtlasMeta = file.extension.equals("json", ignoreCase = true) &&
                    (file.name.equals("atlas.json", ignoreCase = true) || file.name.startsWith("atlas_", ignoreCase = true))
                if (!isAtlasMeta && file.name !in exportedFileNames) {
                    file.delete()
                    onLog("🧹 清理未使用的旧布局文件: ${file.name}")
                }
            }
        }

        onLog("✨ 导出完成 [${exportConfig.format.name}]：合并包 ${folderBundlesMap.size} 个。")

        // 5.3 动态编译写入 build/config.js 导出清单，供游戏端上线按实际存在情况加载防 404
        syncExportStateToConfigJs(
            gameRootDir = gameRootDir,
            formatName = exportConfig.format.name,
            isBinary = isBinary,
            layoutDir = dirs.layoutDirRelToBuild,
            assetDir = "${dirs.assetDirRelToBuild}/",
            mainPageId = mainPageId,
            mainBundleUrl = mainBundleUrl,
            mainLayoutKey = mainLayoutKey,
            standalonePages = standalonePagePaths,
            folderBundles = folderBundlesMap,
            canvasWidth = effectiveMainPage.width.toInt(),
            canvasHeight = effectiveMainPage.height.toInt(),
            onLog = onLog
        )

        // 5.4 将本次导出的布局与切片资源写入 build/assets/{gameDir}/res.js
        syncExportAssetsToResJs(
            gameRootDir = gameRootDir,
            isBinary = isBinary,
            assetDirRel = dirs.assetDirRelToBuild,
            outputAssetDir = outputAssetDir,
            exportedPagePaths = exportedPagePaths,
            onLog = onLog
        )

        // 6. 自动清理已废弃的历史 TypeScript 布局源码文件 (若存在)
        val oldTsFile = File(gameRootDir, "game/src/ui/layoutConfig.ts")
        if (oldTsFile.exists()) {
            oldTsFile.delete()
            onLog("🧹 已自动清理过时的旧版 TypeScript 布局配置: game/src/ui/layoutConfig.ts")
        }

        // 7. 清理 build/res/layout/ 中误放的旧 export_manifest.json (保持静态资源目录 100% 纯净)
        val legacyManifestInLayout = File(outputLayoutDir, "export_manifest.json")
        if (legacyManifestInLayout.exists()) {
            legacyManifestInLayout.delete()
        }

        // 8. 将导出元数据清单与初始化代码配置记录至工程根目录的 forge-game.json (或工程根目录)
        val initSnippet = generateInitCodeSnippet(
            format = exportConfig.format,
            mainPageId = mainPageId,
            layoutDir = dirs.layoutDirRelToBuild,
            assetDir = "${dirs.assetDirRelToBuild}/"
        )
        val manifest = UIExportManifest(
            format = exportConfig.format,
            timestamp = getCurrentTimeMillis(),
            mainPageId = mainPageId,
            exportedPages = exportedPagePaths,
            initCodeSnippet = initSnippet,
            atlasFiles = exportedAtlasFiles
        )
        val forgeGameFile = File(gameRootDir, "forge-game.json")
        if (forgeGameFile.exists()) {
            try {
                val oldConfig = jsonSerializer.decodeFromString<ForgeGameProjectConfig>(forgeGameFile.readText(Charsets.UTF_8))
                val updatedConfig = oldConfig.copy(
                    canvasWidth = effectiveMainPage.width.toInt(),
                    canvasHeight = effectiveMainPage.height.toInt(),
                    exportManifest = manifest,
                    updatedAt = getCurrentTimeMillis()
                )
                forgeGameFile.writeText(jsonSerializer.encodeToString(updatedConfig), Charsets.UTF_8)
                onLog("📋 导出清单与初始化代码已成功记录至工程根配置: forge-game.json")
            } catch (e: Exception) {
                val rootManifestFile = File(gameRootDir, "export_manifest.json")
                rootManifestFile.writeText(jsonSerializer.encodeToString(manifest), Charsets.UTF_8)
                onLog("📋 导出清单已记录至工程根目录: export_manifest.json")
            }
        } else {
            val rootManifestFile = File(gameRootDir, "export_manifest.json")
            rootManifestFile.writeText(jsonSerializer.encodeToString(manifest), Charsets.UTF_8)
            onLog("📋 导出清单已记录至工程根目录: export_manifest.json")
        }

        onLog("🎉 UI 静态资源导出完成！具体的业务逻辑代码与运行由嵌入式 AI 自主执行。")
        AppLogger.i(TAG, "[导出静态资源] 静态资源导出成功: gameRoot=${gameRootDir.absolutePath}, format=${exportConfig.format.name}, exportedPagesCount=${exportedPagePaths.size}")
    }.onFailure { e ->
        AppLogger.e(TAG, "[导出静态资源] 静态资源导出失败: gameRoot=${gameRootDir.absolutePath}, error=${e.message}", e)
    }

    private fun collectAssetItems(library: UIAssetLibrary, map: MutableMap<String, UIAssetItem>) {
        for (item in library.items) {
            map[item.hash] = item
        }
    }

    /**
     * 向上溯源解析视图所属的顶级根逻辑文件夹（支持任意深度子文件夹；带环路保护）
     */
    private fun resolveRootViewFolder(folderId: String?, folderMap: Map<String, UIViewFolder>): UIViewFolder? {
        if (folderId.isNullOrBlank()) return null
        var current = folderMap[folderId] ?: return null
        val visited = mutableSetOf(current.id)
        while (current.parentId != null) {
            val parent = folderMap[current.parentId] ?: break
            if (!visited.add(parent.id)) break
            current = parent
        }
        return current
    }

    /**
     * 将本次导出结果动态编译写入 build/config.js，确保游戏端按实际导出情况按需加载，彻底防 404
     */
    private fun syncExportStateToConfigJs(
        gameRootDir: File,
        formatName: String,
        isBinary: Boolean,
        layoutDir: String,
        assetDir: String,
        mainPageId: String,
        mainBundleUrl: String,
        mainLayoutKey: String,
        standalonePages: List<String>,
        folderBundles: Map<String, String>,
        canvasWidth: Int? = null,
        canvasHeight: Int? = null,
        onLog: (String) -> Unit
    ) {
        val configJsFile = File(gameRootDir, "build/config.js")
        if (!configJsFile.exists() || !configJsFile.isFile) return
        val exportJson = Json { prettyPrint = true; encodeDefaults = true }
        // 明文 JSON 与二进制 .bin 导出内容语义一致，统一按 arraybuffer 加载以走同一条 UIFactory.loadBundle 路径（parsePayload 对明文 JSON 会跳过解密直接解析，且能正确截取目录前缀注册合图）
        val initType = "arraybuffer"
        try {
            val initEntries = mutableListOf<String>()
            (folderBundles["init"] ?: folderBundles["init_layout"])?.let { path ->
                initEntries.add("    {url: ${exportJson.encodeToString(toBaseUrlRelativePath(path))}, type: \"$initType\"}")
            }
            folderBundles["common"]?.let { path ->
                initEntries.add("    {url: ${exportJson.encodeToString(toBaseUrlRelativePath(path))}, type: \"$initType\"}")
            }
            val initBlock = if (initEntries.isEmpty()) {
                "init = [];"
            } else {
                "init = [\n${initEntries.joinToString(",\n")}\n];"
            }
            val commonBlock = folderBundles["common"]?.let { path ->
                "common = [\n    {url: ${exportJson.encodeToString(toBaseUrlRelativePath(path))}, type: \"$initType\"}\n];"
            } ?: "common = [];"

            val exportedObj = buildJsonObject {
                put("format", formatName)
                put("layoutDir", layoutDir)
                put("assetDir", assetDir)
                put("mainPageId", mainPageId)
                put("mainBundleUrl", mainBundleUrl)
                put("mainLayoutKey", mainLayoutKey)
                put("standalonePages", JsonArray(standalonePages.map { JsonPrimitive(it) }))
                put("folderBundles", buildJsonObject {
                    folderBundles.forEach { (k, v) -> put(k, v) }
                })
            }
            val blockText = """
                |// __UIFORGE_EXPORT_BEGIN__
                |$initBlock
                |$commonBlock
                |window.__uiforgeExported = ${exportJson.encodeToString(exportedObj)};
                |// __UIFORGE_EXPORT_END__
            """.trimMargin()

            val oldContent = configJsFile.readText(Charsets.UTF_8)
            val markerRegex = Regex("// __UIFORGE_EXPORT_BEGIN__[\\s\\S]*?// __UIFORGE_EXPORT_END__")
            var newContent = if (markerRegex.containsMatchIn(oldContent)) {
                markerRegex.replace(oldContent, Regex.escapeReplacement(blockText))
            } else {
                "$oldContent\n\n$blockText\n"
            }
            if (canvasWidth != null) {
                newContent = Regex("""(gameWidth\s*:\s*)\d+""").replace(newContent) { matchResult ->
                    "${matchResult.groupValues[1]}$canvasWidth"
                }
            }
            if (canvasHeight != null) {
                newContent = Regex("""(gameHeight\s*:\s*)\d+""").replace(newContent) { matchResult ->
                    "${matchResult.groupValues[1]}$canvasHeight"
                }
            }
            configJsFile.writeText(newContent, Charsets.UTF_8)
            onLog("📝 已动态更新 build/config.js 导出清单（防 404 按需加载配置同步完毕）")
        } catch (e: Exception) {
            onLog("⚠️ 更新 build/config.js 导出清单失败: ${e.message}")
        }
    }

    /**
     * 将本次导出的布局配置与切片图片资源同步写入游戏模块 res.js 的 res 数组中（路径相对于 baseUrls = ["./assets/"]）。
     */
    private fun syncExportAssetsToResJs(
        gameRootDir: File,
        isBinary: Boolean,
        assetDirRel: String,
        outputAssetDir: File,
        exportedPagePaths: List<String>,
        onLog: (String) -> Unit
    ) {
        val assetsRoot = File(gameRootDir, "build/assets")
        if (!assetsRoot.isDirectory) return
        val resJsFiles = assetsRoot.listFiles()
            ?.filter { it.isDirectory && it.name != "configs" && it.name != "font" && it.name != "js" && it.name != "languages" }
            ?.map { File(it, "res.js") }
            ?.filter { it.isFile }
            ?: emptyList()
        if (resJsFiles.isEmpty()) return

        val jsonCodec = Json { encodeDefaults = true }
        val cleanAssetDir = assetDirRel.trim().trim('/')
        // 布局包无论明文 JSON 还是二进制 .bin，统一按 arraybuffer 加载以复用同一条 loadBundle + 目录前缀合图注册流程
        val layoutType = "arraybuffer"
        val entries = mutableListOf<String>()

        for (relPath in exportedPagePaths) {
            val url = jsonCodec.encodeToString(toBaseUrlRelativePath(relPath))
            entries.add("        {url: $url, type: \"$layoutType\"}")
        }

        val imageFiles = outputAssetDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in setOf("png", "webp", "jpg", "jpeg") }
            ?.sortedBy { it.name }
            ?: emptyList()
        for (img in imageFiles) {
            val url = jsonCodec.encodeToString(toBaseUrlRelativePath("$cleanAssetDir/${img.name}"))
            entries.add("        {url: $url, type: \"image\"}")
        }

        val atlasMetaFiles = outputAssetDir.listFiles()
            ?.filter {
                it.isFile &&
                    (it.name.startsWith("atlas_") || it.name == "atlas.json" || it.name == "atlas.atlas") &&
                    it.extension.lowercase() in setOf("json", "atlas")
            }
            ?.sortedBy { it.name }
            ?: emptyList()
        for (meta in atlasMetaFiles) {
            val url = jsonCodec.encodeToString(toBaseUrlRelativePath("$cleanAssetDir/${meta.name}"))
            val metaType = if (meta.extension.equals("json", ignoreCase = true)) "json" else "text"
            entries.add("        {url: $url, type: \"$metaType\"}")
        }

        val fontFiles = File(outputAssetDir, "fonts").listFiles()
            ?.filter { it.isFile && it.extension.lowercase() == "json" }
            ?.sortedBy { it.name }
            ?: emptyList()
        for (fontFile in fontFiles) {
            val url = jsonCodec.encodeToString(toBaseUrlRelativePath("$cleanAssetDir/fonts/${fontFile.name}"))
            entries.add("        {url: $url, type: \"json\"}")
        }

        val resArrayBlock = if (entries.isEmpty()) {
            "res: []"
        } else {
            "res: [\n${entries.joinToString(",\n")}\n    ]"
        }
        val resFieldRegex = Regex("res:\\s*\\[[\\s\\S]*?]")

        for (resJsFile in resJsFiles) {
            try {
                val oldText = resJsFile.readText(Charsets.UTF_8)
                val newText = if (resFieldRegex.containsMatchIn(oldText)) {
                    resFieldRegex.replaceFirst(oldText, Regex.escapeReplacement(resArrayBlock))
                } else {
                    oldText
                }
                resJsFile.writeText(newText, Charsets.UTF_8)
                onLog("📝 已同步 ${entries.size} 项导出资源至 build/assets/${resJsFile.parentFile.name}/res.js")
            } catch (e: Exception) {
                onLog("⚠️ 更新 res.js 失败 (${resJsFile.name}): ${e.message}")
            }
        }
    }

    /**
     * 根据当前选定的导出格式，精准生成对应的 TypeScript 初始化调用代码片段
     */
    fun generateInitCodeSnippet(
        format: UIExportFormat,
        mainPageId: String = "",
        layoutDir: String = "assets",
        assetDir: String = "assets/"
    ): String = when (format) {
        UIExportFormat.PLAIN_JSON -> """
// [明文 JSON 格式加载范式（根目录单页独立加载，文件夹按合包加载）]
tsCore.UIFactory.resBasePath = "$assetDir";
const layout = await Laya.loader.load("$layoutDir/$mainPageId.json", Laya.Loader.JSON);
const mainPanel = tsCore.UIFactory.createPanel(layout, width, height);
if (mainPanel && fgui.GRoot && fgui.GRoot.inst) {
    fgui.GRoot.inst.addChild(mainPanel);
}
        """.trimIndent()

        UIExportFormat.BINARY -> """
// [二进制压缩格式加载范式（28 字节 UIFB 头 + Raw-Deflate）]
tsCore.UIFactory.resBasePath = "$assetDir";
await tsCore.UIFactory.loadBundle("$layoutDir/$mainPageId");
const mainPanel = tsCore.UIFactory.createFromConfig("$layoutDir/$mainPageId.json");
if (mainPanel && fgui.GRoot && fgui.GRoot.inst) {
    fgui.GRoot.inst.addChild(mainPanel);
}
        """.trimIndent()
    }

    /**
     * 将单个 UIStudioPage 页面序列化为符合 UIFactory 标准的 JsonObject (IPanelConfig)
     */
    fun serializePageToJson(
        page: UIStudioPage,
        assetNameMap: Map<String, String>,
        layoutDir: String = "res/layout",
        bundledPageIds: Set<String> = emptySet(),
        allPagesMap: Map<String, UIStudioPage> = emptyMap(),
        assetHashToFileName: Map<String, String> = emptyMap(),
        visitingPageIds: Set<String> = emptySet(),
        assetDimensionsMap: Map<String, Pair<Int, Int>> = emptyMap()
    ): JsonObject = GameUiLayoutSerializer.serializePageToJson(
        page = page,
        assetNameMap = assetNameMap,
        layoutDir = layoutDir,
        bundledPageIds = bundledPageIds,
        allPagesMap = allPagesMap,
        assetHashToFileName = assetHashToFileName,
        visitingPageIds = visitingPageIds,
        assetDimensionsMap = assetDimensionsMap
    )

    /**
     * 递归将单个 UIStudioBlock 序列化为符合 UIFactory 标准的 JsonObject
     */
    fun serializeBlockToJson(
        block: UIStudioBlock,
        assetNameMap: Map<String, String>,
        layoutDir: String = "res/layout",
        bundledPageIds: Set<String> = emptySet(),
        allPagesMap: Map<String, UIStudioPage> = emptyMap(),
        assetHashToFileName: Map<String, String> = emptyMap(),
        visitingPageIds: Set<String> = emptySet(),
        assetDimensionsMap: Map<String, Pair<Int, Int>> = emptyMap()
    ): JsonObject = GameUiLayoutSerializer.serializeBlockToJson(
        block = block,
        assetNameMap = assetNameMap,
        layoutDir = layoutDir,
        bundledPageIds = bundledPageIds,
        allPagesMap = allPagesMap,
        assetHashToFileName = assetHashToFileName,
        visitingPageIds = visitingPageIds,
        assetDimensionsMap = assetDimensionsMap
    )

    /**
     * 将原始合包 JSON 字节流打包为与 TypeScriptLib `bundle-layouts.js` 的 `encodePayload` 完全对齐的二进制文件流 (ui_bundle.bin)。
     * 支持可选 Raw Deflate 压缩与 AES-256-ECB 加密，无文件头。
     *
     * @param rawJsonBytes 待打包的原始 JSON 字节数组
     * @param key AES-256 加密密钥（默认 DEFAULT_BUNDLE_KEY）
     * @param compress 是否启用 Raw Deflate 压缩（默认 true）
     * @param encrypt 是否启用 AES-256-ECB 加密（默认 true）
     */
    fun packBinaryBundle(
        rawJsonBytes: ByteArray,
        key: String = DEFAULT_BUNDLE_KEY,
        compress: Boolean = true,
        encrypt: Boolean = true
    ): ByteArray {
        var payload = rawJsonBytes
        if (compress) {
            val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
            deflater.setInput(payload)
            deflater.finish()

            val compBuffer = ByteArray(payload.size.coerceAtLeast(1024))
            val compStream = ByteArrayOutputStream()
            while (!deflater.finished()) {
                val count = deflater.deflate(compBuffer)
                compStream.write(compBuffer, 0, count)
            }
            deflater.end()
            payload = compStream.toByteArray()
        }

        if (encrypt) {
            val rawKey = key.toByteArray(Charsets.UTF_8)
            val keyBuf = ByteArray(32)
            for (i in 0 until 32) {
                keyBuf[i] = if (rawKey.isNotEmpty()) {
                    ((rawKey[i % rawKey.size].toInt() and 0xFF) xor ((i * 17) and 0xFF)).toByte()
                } else {
                    ((i * 17) and 0xFF).toByte()
                }
            }

            val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(keyBuf, "AES"))
            payload = cipher.doFinal(payload)
        }

        AppLogger.d(TAG, "[打包二进制Bundle] 二进制数据打包完成: rawSize=${rawJsonBytes.size}, packedSize=${payload.size}, compress=$compress, encrypt=$encrypt")
        return payload
    }

    /**
     * 前置定点物理清理非当前编码格式的历史异构导出产物。
     */
    private fun purgeLegacyExportArtifacts(
        outputLayoutDir: File,
        gameRootDir: File,
        currentFormat: UIExportFormat,
        isInsideAssets: Boolean = false,
        onLog: (String) -> Unit
    ) {
        if (!outputLayoutDir.exists()) return

        var purgedCount = 0
        val legacyResBin = File(gameRootDir, "build/res/ui_bundle.bin")
        if (legacyResBin.exists()) {
            legacyResBin.delete()
            purgedCount++
        }
        if (isInsideAssets) {
            val legacyResDir = File(gameRootDir, "build/res")
            if (legacyResDir.exists()) {
                legacyResDir.deleteRecursively()
                purgedCount++
            }
        }

        val obsoleteExt = if (currentFormat == UIExportFormat.BINARY) "json" else "bin"
        val layoutFiles = outputLayoutDir.listFiles() ?: emptyArray()
        for (f in layoutFiles) {
            if (!f.isFile || !f.extension.equals(obsoleteExt, ignoreCase = true)) continue
            // 保护刚刚生成的图集坐标描述文件（atlas.json / atlas_*.json），避免在 BINARY 模式下被当成旧布局 JSON 误删
            val isAtlasMeta = obsoleteExt == "json" &&
                (f.name.equals("atlas.json", ignoreCase = true) || f.name.startsWith("atlas_", ignoreCase = true))
            if (isAtlasMeta) continue
            f.delete()
            purgedCount++
        }
        if (purgedCount > 0) {
            onLog("🧹 [格式切换自动净化] 已自动清理 $purgedCount 个旧格式历史导出产物")
        }
    }

    private fun resolveEffectiveExportDirs(
        gameRootDir: File,
        exportConfig: UIExportConfig
    ): EffectiveExportDirs {
        val assetsRoot = File(gameRootDir, "build/assets")
        val detectedGameDir = if (assetsRoot.isDirectory) {
            assetsRoot.listFiles()
                ?.firstOrNull { it.isDirectory && File(it, "res.js").isFile }
                ?.name
        } else null

        val cfgName = GameScaffoldService.readForgeGameConfig(gameRootDir)?.gameProjectName
        val gameDirName = detectedGameDir ?: cfgName?.let { raw ->
            val parts = raw.trim().split(Regex("[^A-Za-z0-9]+")).filter { it.isNotBlank() }
            if (parts.isEmpty()) null else {
                val joined = parts.joinToString("") { p -> p.lowercase().replaceFirstChar { it.uppercase() } }
                val safe = if (joined.first().isDigit()) "Game$joined" else joined
                safe.replaceFirstChar { it.lowercase() }
            }
        }

        val defaultLayout = exportConfig.outputLayoutDir.trim().trim('/')
        val defaultAsset = exportConfig.outputAssetDir.trim().trim('/')
        val effectiveLayout = if (gameDirName != null && (defaultLayout == "res/layout" || defaultLayout.isBlank())) {
            "assets/$gameDirName"
        } else {
            defaultLayout.ifBlank { "assets" }
        }
        val effectiveAsset = if (gameDirName != null && (defaultAsset == "res/gameui" || defaultAsset.isBlank())) {
            "assets/$gameDirName"
        } else {
            defaultAsset.ifBlank { "assets" }
        }
        return EffectiveExportDirs(
            layoutDirRelToBuild = effectiveLayout,
            assetDirRelToBuild = effectiveAsset,
            gameDirName = gameDirName
        )
    }

    /**
     * 将相对于 build/ 的路径转换为相对于 build/assets/ (baseUrls = ["./assets/"]) 的路径
     */
    private fun toBaseUrlRelativePath(relToBuild: String): String {
        val clean = relToBuild.trim().trimStart('/')
        return if (clean.startsWith("assets/")) {
            clean.removePrefix("assets/")
        } else {
            "../$clean"
        }
    }
}
