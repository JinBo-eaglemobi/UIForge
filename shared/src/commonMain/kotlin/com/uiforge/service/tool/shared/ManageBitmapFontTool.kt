package com.uiforge.service.tool.shared

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.manager.ConfigManager
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.font.BitmapFontGlyph
import com.uiforge.model.font.BitmapFontMode
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.service.font.BitmapFontService
import com.uiforge.service.mcp.McpUiActionPipeline
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.bindParents
import com.uiforge.utils.looseJson

/**
 * 原生位图字体管理工具 (ManageBitmapFontTool)。
 *
 * 统一承载 AI 与 MCP 客户端对 UI Studio 工程内位图字体（Bitmap Font）的完整生命周期管理：
 * 支持字体列表检索、详情查询、创建字体、元数据更新、字形映射增删改、安全物理删除及组件绑定。
 *
 * 底层字体配置持久化与索引同步统一委托给 [BitmapFontService]，页面图元绑定直接读写 [TemplateRepository]。
 */
class ManageBitmapFontTool(
    private val repository: TemplateRepository = TemplateRepository()
) : ToolDefinition {

    override val name: String = "manage_bitmap_font"

    override val description: String =
        "Full-lifecycle native bitmap font manager for UI Studio projects. Supports 8 actions:\n" +
            "1. list_fonts: List all bitmap fonts registered in the project with lightweight index summary.\n" +
            "2. get_font: Retrieve the complete definition and glyph mapping details of a specific font.\n" +
            "3. create_font: Create a new bitmap font (empty or with initial glyphs array).\n" +
            "4. update_font_meta: Update font metadata attributes (name, baseSize, lineHeight, baseLine, spaceAdvance, letterSpacing, tintable, autoScale).\n" +
            "5. upsert_glyph: Add or update a glyph mapping in a font (single glyph or batch glyphs).\n" +
            "6. remove_glyph: Remove a specific glyph by charCode from a font.\n" +
            "7. delete_font: Delete a bitmap font definition file and its index entry (destructive; requires confirmDestructive=true).\n" +
            "8. bind_to_block: Bind a bitmap font (or unbind by passing empty fontId) to a TEXT or INPUT block in a target page."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = false,
        idempotentHint = false
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("required", buildJsonArray {
            add("projectName")
            add("action")
        })
        put("properties", buildJsonObject {
            put("projectName", buildJsonObject {
                put("type", "string")
                put("description", "Target project name (e.g. 'New_UI_Project').")
            })
            put("action", buildJsonObject {
                put("type", "string")
                put("description", "Bitmap font management action to execute.")
                put("enum", buildJsonArray {
                    add("list_fonts")
                    add("get_font")
                    add("create_font")
                    add("update_font_meta")
                    add("upsert_glyph")
                    add("remove_glyph")
                    add("delete_font")
                    add("bind_to_block")
                })
            })
            put("fontId", buildJsonObject {
                put("type", "string")
                put("description", "Unique identifier of the bitmap font (e.g. 'font_battle_num'). Required for get_font, update_font_meta, upsert_glyph, remove_glyph, delete_font, bind_to_block.")
            })
            put("fontName", buildJsonObject {
                put("type", "string")
                put("description", "Display name of the font (for create_font or update_font_meta).")
            })
            put("name", buildJsonObject {
                put("type", "string")
                put("description", "Alias for fontName.")
            })
            put("mode", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Font mode: 'SPRITE_REF' (default, per-glyph assetHash) or 'ATLAS' (single atlas with UV regions).")
                put("enum", buildJsonArray {
                    add("SPRITE_REF")
                    add("ATLAS")
                })
            })
            put("baseSize", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Standard design reference font size in pixels (default 32).")
            })
            put("lineHeight", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Default line height in pixels (0 or negative for auto height calculation).")
            })
            put("baseLine", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Baseline vertical offset in pixels (default 0).")
            })
            put("spaceAdvance", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Horizontal advance width for space character (Unicode 32) in pixels (default 12).")
            })
            put("letterSpacing", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Font-level default letter spacing in pixels (default 0).")
            })
            put("tintable", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Whether font glyphs can be tinted with textColor (default false).")
            })
            put("autoScale", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Whether to auto-scale font glyphs according to block textSize / baseSize (default true).")
            })
            put("glyphs", buildJsonObject {
                put("type", "array")
                put("description", "Optional: Array of glyph mappings for batch initialization or update. Each item: { charCode: Int, char?: String, assetHash: String, imageName?: String, xOffset?: Int, yOffset?: Int, xAdvance?: Int }.")
                put("items", buildJsonObject { put("type", "object") })
            })
            put("glyph", buildJsonObject {
                put("type", "object")
                put("description", "Optional: Single glyph mapping object for upsert_glyph. { charCode: Int, char?: String, assetHash: String, imageName?: String, xOffset?: Int, yOffset?: Int, xAdvance?: Int }.")
            })
            put("charCode", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Unicode character code point for remove_glyph or single glyph upsert_glyph (e.g. 48 for '0').")
            })
            put("char", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Visual character string (e.g. '0', 'A'). If charCode is omitted, first char's Unicode code point is used.")
            })
            put("assetHash", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Material library asset hash for single glyph upsert_glyph.")
            })
            put("imageName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Asset display filename for single glyph upsert_glyph.")
            })
            put("xOffset", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: X offset in pixels for single glyph rendering.")
            })
            put("yOffset", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Y offset in pixels for single glyph rendering.")
            })
            put("xAdvance", buildJsonObject {
                put("type", "integer")
                put("description", "Optional: Cursor advance width in pixels (<= 0 auto fallbacks to image width).")
            })
            put("confirmDestructive", buildJsonObject {
                put("type", "boolean")
                put("description", "Optional: Explicit confirmation flag for destructive actions (delete_font). Blocked if false.")
            })
            put("pageId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target page ID for bind_to_block (e.g. 'MainPage').")
            })
            put("viewName", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Alias for pageId in bind_to_block.")
            })
            put("blockId", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Target UI block ID for bind_to_block.")
            })
            put("id", buildJsonObject {
                put("type", "string")
                put("description", "Optional: Generic ID alias (used as fallback for fontId or blockId).")
            })
        })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult = withContext(Dispatchers.Default) {
        val rawProj = arguments["projectName"]?.jsonPrimitive?.contentOrNull?.trim()
        val activeProj = McpUiActionPipeline.getActiveUiStudioViewModel()?.state?.project?.projectId
        val projectName = if (!rawProj.isNullOrBlank()) rawProj else {
            activeProj ?: ConfigManager().loadKey("CURRENT_ACTIVE_PROJECT")?.ifBlank { null } ?: "DefaultProject"
        }
        val sanitized = projectName.trim().replace(" ", "_")

        val action = arguments["action"]?.jsonPrimitive?.contentOrNull?.trim()
            ?: return@withContext ToolResult.error("❌ 缺少必填参数 'action' (Missing required parameter 'action')。")

        when (action) {
            "list_fonts" -> {
                val fonts = BitmapFontService.listFonts(sanitized, repository)
                val fontArray = fonts.map { item ->
                    buildJsonObject {
                        put("id", item.id)
                        put("name", item.name)
                        put("mode", item.mode.name)
                        put("glyphCount", item.glyphs.size)
                    }
                }
                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("projectName", sanitized)
                    put("totalFonts", fonts.size)
                    put("fonts", JsonArray(fontArray))
                }
                ToolResult.text(resultObj.toString())
            }

            "get_font" -> {
                val fontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'get_font' 动作缺少必填参数 'fontId' (Missing required parameter 'fontId')。")

                val font = BitmapFontService.getFont(sanitized, fontId, repository)
                    ?: return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到位图字体 '$fontId' (Bitmap font '$fontId' not found in project '$sanitized')。")

                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("projectName", sanitized)
                    put("font", looseJson.encodeToJsonElement(BitmapFontDefinition.serializer(), font))
                }
                ToolResult.text(resultObj.toString())
            }

            "create_font" -> {
                val fontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'create_font' 动作缺少必填参数 'fontId' (Missing required parameter 'fontId')。")

                val fontName = arguments["fontName"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["name"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: fontId

                val rawMode = arguments["mode"]?.jsonPrimitive?.contentOrNull?.trim()?.uppercase()
                val mode = if (rawMode == "ATLAS") BitmapFontMode.ATLAS else BitmapFontMode.SPRITE_REF
                val baseSize = arguments["baseSize"]?.jsonPrimitive?.intOrNull ?: 32
                val lineHeight = arguments["lineHeight"]?.jsonPrimitive?.intOrNull ?: 0
                val baseLine = arguments["baseLine"]?.jsonPrimitive?.intOrNull ?: 0
                val spaceAdvance = arguments["spaceAdvance"]?.jsonPrimitive?.intOrNull ?: 12
                val letterSpacing = arguments["letterSpacing"]?.jsonPrimitive?.intOrNull ?: 0
                val tintable = arguments["tintable"]?.jsonPrimitive?.booleanOrNull ?: false
                val autoScale = arguments["autoScale"]?.jsonPrimitive?.booleanOrNull ?: true

                val parsedGlyphs = parseGlyphsArgument(arguments)

                try {
                    val created = BitmapFontService.createFont(
                        templateName = sanitized,
                        id = fontId,
                        name = fontName,
                        mode = mode,
                        baseSize = baseSize,
                        lineHeight = lineHeight,
                        baseLine = baseLine,
                        spaceAdvance = spaceAdvance,
                        letterSpacing = letterSpacing,
                        tintable = tintable,
                        autoScale = autoScale,
                        glyphs = parsedGlyphs.distinctBy { it.charCode }.sortedBy { it.charCode },
                        repository = repository
                    )
                    val resultObj = buildJsonObject {
                        put("status", "success")
                        put("message", "位图字体 '$fontId' 创建成功 (Bitmap font '$fontId' created successfully)")
                        put("projectName", sanitized)
                        put("font", looseJson.encodeToJsonElement(BitmapFontDefinition.serializer(), created))
                    }
                    ToolResult.text(resultObj.toString())
                } catch (e: Exception) {
                    ToolResult.error("❌ 创建位图字体失败: ${e.message ?: "未知错误"} (Failed to create bitmap font)")
                }
            }

            "update_font_meta" -> {
                val fontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'update_font_meta' 动作缺少必填参数 'fontId' (Missing required parameter 'fontId')。")

                val fontName = arguments["fontName"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["name"]?.jsonPrimitive?.contentOrNull?.trim()
                val baseSize = arguments["baseSize"]?.jsonPrimitive?.intOrNull
                val lineHeight = arguments["lineHeight"]?.jsonPrimitive?.intOrNull
                val baseLine = arguments["baseLine"]?.jsonPrimitive?.intOrNull
                val spaceAdvance = arguments["spaceAdvance"]?.jsonPrimitive?.intOrNull
                val letterSpacing = arguments["letterSpacing"]?.jsonPrimitive?.intOrNull
                val tintable = arguments["tintable"]?.jsonPrimitive?.booleanOrNull
                val autoScale = arguments["autoScale"]?.jsonPrimitive?.booleanOrNull

                val updated = BitmapFontService.updateFontMeta(
                    templateName = sanitized,
                    fontId = fontId,
                    name = fontName,
                    baseSize = baseSize,
                    lineHeight = lineHeight,
                    baseLine = baseLine,
                    spaceAdvance = spaceAdvance,
                    letterSpacing = letterSpacing,
                    tintable = tintable,
                    autoScale = autoScale,
                    repository = repository
                )
                if (updated == null) {
                    return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到位图字体 '$fontId'，无法更新元数据 (Bitmap font '$fontId' not found)。")
                }

                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("message", "位图字体 '$fontId' 元数据更新成功 (Font metadata updated successfully)")
                    put("projectName", sanitized)
                    put("font", looseJson.encodeToJsonElement(BitmapFontDefinition.serializer(), updated))
                }
                ToolResult.text(resultObj.toString())
            }

            "upsert_glyph" -> {
                val fontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'upsert_glyph' 动作缺少必填参数 'fontId' (Missing required parameter 'fontId')。")

                val glyphsArray = arguments["glyphs"]?.jsonArray
                val updated = if (glyphsArray != null && glyphsArray.isNotEmpty()) {
                    val glyphList = glyphsArray.mapNotNull {
                        (it as? JsonObject)?.let { obj -> parseSingleGlyph(obj) }
                    }
                    if (glyphList.isEmpty()) {
                        return@withContext ToolResult.error("❌ 'upsert_glyph' 提供的 'glyphs' 数组无有效字形数据 (No valid glyphs found in 'glyphs' array)。")
                    }
                    var latest: BitmapFontDefinition? = null
                    for (glyph in glyphList) {
                        latest = BitmapFontService.upsertGlyph(sanitized, fontId, glyph, repository)
                            ?: return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到位图字体 '$fontId' (Bitmap font '$fontId' not found)。")
                    }
                    latest ?: return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到位图字体 '$fontId' (Bitmap font '$fontId' not found)。")
                } else {
                    val single = parseSingleGlyph(arguments)
                        ?: return@withContext ToolResult.error("❌ 'upsert_glyph' 缺少字形必填参数（需指定 'charCode' 或 'char'，以及 'assetHash'）(Missing charCode/char or assetHash)。")
                    BitmapFontService.upsertGlyph(sanitized, fontId, single, repository)
                        ?: return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到位图字体 '$fontId' (Bitmap font '$fontId' not found)。")
                }

                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("message", "字形添加/更新成功 (Glyph(s) upserted successfully)")
                    put("projectName", sanitized)
                    put("fontId", fontId)
                    put("totalGlyphs", updated.glyphs.size)
                    put("font", looseJson.encodeToJsonElement(BitmapFontDefinition.serializer(), updated))
                }
                ToolResult.text(resultObj.toString())
            }

            "remove_glyph" -> {
                val fontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'remove_glyph' 动作缺少必填参数 'fontId' (Missing required parameter 'fontId')。")

                val charCode = arguments["charCode"]?.jsonPrimitive?.intOrNull
                    ?: arguments["char"]?.jsonPrimitive?.contentOrNull?.firstOrNull()?.code
                    ?: return@withContext ToolResult.error("❌ 'remove_glyph' 动作缺少必填参数 'charCode' 或 'char' (Missing required parameter 'charCode' or 'char')。")

                val updated = BitmapFontService.removeGlyph(sanitized, fontId, charCode, repository)
                    ?: return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到位图字体 '$fontId' (Bitmap font '$fontId' not found)。")

                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("message", "字符码点 $charCode 字形移除成功 (Glyph $charCode removed successfully)")
                    put("projectName", sanitized)
                    put("fontId", fontId)
                    put("removedCharCode", charCode)
                    put("remainingGlyphs", updated.glyphs.size)
                }
                ToolResult.text(resultObj.toString())
            }

            "delete_font" -> {
                val confirmDestructive = arguments["confirmDestructive"]?.jsonPrimitive?.booleanOrNull ?: false
                if (!confirmDestructive) {
                    return@withContext ToolResult.error(
                        "⚠️【破坏性操作警示】删除位图字体将永久物理删除 fonts/{fontId}.json 配置文件并清理工程索引。如确认删除，请显式传入 confirmDestructive: true。(Destructive action blocked; pass confirmDestructive: true to proceed)"
                    )
                }

                val fontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'delete_font' 动作缺少必填参数 'fontId' (Missing required parameter 'fontId')。")

                val success = BitmapFontService.deleteFont(sanitized, fontId, repository)
                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("message", if (success) "位图字体 '$fontId' 已彻底物理删除 (Bitmap font '$fontId' deleted successfully)" else "位图字体 '$fontId' 删除完成 (Bitmap font deleted)")
                    put("projectName", sanitized)
                    put("deletedFontId", fontId)
                }
                ToolResult.text(resultObj.toString())
            }

            "bind_to_block" -> {
                val pageId = arguments["pageId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["viewName"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["page"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'bind_to_block' 缺少必填参数 'pageId' (或 'viewName') (Missing required parameter 'pageId')。")

                val blockId = arguments["blockId"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: arguments["id"]?.jsonPrimitive?.contentOrNull?.trim()
                    ?: return@withContext ToolResult.error("❌ 'bind_to_block' 缺少必填参数 'blockId' (或 'id') (Missing required parameter 'blockId')。")

                val targetFontId = arguments["fontId"]?.jsonPrimitive?.contentOrNull?.trim() ?: ""

                // 1. 若 fontId 非空，检查目标字体是否存在于项目中
                if (targetFontId.isNotBlank()) {
                    val existingFont = BitmapFontService.getFont(sanitized, targetFontId, repository)
                    if (existingFont == null) {
                        return@withContext ToolResult.error(
                            "❌ 工程 '$sanitized' 中不存在位图字体 '$targetFontId'，无法绑定。请先通过 create_font 创建。(Bitmap font '$targetFontId' does not exist in project '$sanitized')"
                        )
                    }
                }

                // 2. 从 TemplateRepository 加载指定页面
                val page = repository.loadStudioPage(sanitized, pageId)
                    ?: return@withContext ToolResult.error("❌ 未在工程 '$sanitized' 中找到页面 '$pageId' (Page '$pageId' not found)。")

                // 3. 递归查找目标图元
                fun findBlock(blocks: List<UIStudioBlock>, id: String): UIStudioBlock? {
                    for (b in blocks) {
                        if (b.id == id) return b
                        val child = findBlock(b.children, id)
                        if (child != null) return child
                    }
                    return null
                }

                val targetBlock = findBlock(page.blocks, blockId)
                    ?: return@withContext ToolResult.error("❌ 未在页面 '$pageId' 中找到 id 为 '$blockId' 的图元 (Block '$blockId' not found in page '$pageId')。")

                // 4. 校验图元类型是否为 TEXT 或 INPUT
                if (targetBlock.type != UIBlockType.TEXT && targetBlock.type != UIBlockType.INPUT) {
                    return@withContext ToolResult.error(
                        "❌ 图元 '$blockId' 类型为 ${targetBlock.type}，位图字体仅支持绑定至 TEXT 或 INPUT 组件。(Bitmap fonts can only be bound to TEXT or INPUT blocks)"
                    )
                }

                // 5. 更新图元的 fontId 属性
                val updatedProps = when (targetBlock.type) {
                    UIBlockType.TEXT -> {
                        val p = targetBlock.properties as? BlockProperties.TextProperties ?: BlockProperties.TextProperties()
                        p.copy(fontId = targetFontId)
                    }
                    UIBlockType.INPUT -> {
                        val p = targetBlock.properties as? BlockProperties.InputProperties ?: BlockProperties.InputProperties()
                        p.copy(fontId = targetFontId)
                    }
                    else -> targetBlock.properties
                }
                val updatedBlock = targetBlock.copy(properties = updatedProps)

                // 6. 递归替换图元树中的 block 并重新绑定 parent 引用
                fun updateBlockRecursively(blocks: List<UIStudioBlock>, id: String, transform: (UIStudioBlock) -> UIStudioBlock): List<UIStudioBlock> {
                    return blocks.map { b ->
                        if (b.id == id) {
                            transform(b)
                        } else if (b.children.isNotEmpty()) {
                            b.copy(children = updateBlockRecursively(b.children, id, transform))
                        } else {
                            b
                        }
                    }
                }

                val finalBlocks = updateBlockRecursively(page.blocks, blockId) { updatedBlock }.bindParents()
                val updatedPage = page.copy(blocks = finalBlocks)

                // 7. 直接保存页面到 TemplateRepository
                repository.saveStudioPage(sanitized, updatedPage)

                // 8. 若当前 UI Studio 工作区打开了该工程，同步刷新内存与画布
                val activeVm = McpUiActionPipeline.getActiveUiStudioViewModel()
                if (activeVm != null && repository.sanitizeName(activeVm.state.project?.projectId ?: "").equals(sanitized, ignoreCase = true)) {
                    val currentProj = activeVm.state.project
                    if (currentProj != null) {
                        val newPages = currentProj.studioPages.map { p ->
                            if (p.id == updatedPage.id) updatedPage else p
                        }
                        activeVm.reload(currentProj.copy(studioPages = newPages))
                    }
                }

                val actionDesc = if (targetFontId.isBlank()) {
                    "已还原为系统默认字体 (Reset to default system font)"
                } else {
                    "已成功绑定至位图字体 '$targetFontId' (Bound to bitmap font '$targetFontId')"
                }

                val resultObj = buildJsonObject {
                    put("status", "success")
                    put("message", "图元 '$blockId' (类型: ${targetBlock.type}) $actionDesc")
                    put("projectName", sanitized)
                    put("pageId", pageId)
                    put("blockId", blockId)
                    put("blockType", targetBlock.type.name)
                    put("fontId", targetFontId)
                }
                ToolResult.text(resultObj.toString())
            }

            else -> ToolResult.error("❌ 未知的 action '$action' (Unknown action '$action')。")
        }
    }

    private fun parseSingleGlyph(obj: JsonObject): BitmapFontGlyph? {
        val targetObj = (obj["glyph"] as? JsonObject) ?: obj
        val charStr = targetObj["char"]?.jsonPrimitive?.contentOrNull?.trim()
        val charCode = targetObj["charCode"]?.jsonPrimitive?.intOrNull
            ?: charStr?.firstOrNull()?.code
            ?: return null
        val visualChar = charStr ?: if (charCode > 0) charCode.toChar().toString() else ""
        val assetHash = targetObj["assetHash"]?.jsonPrimitive?.contentOrNull?.trim() ?: ""
        val imageName = targetObj["imageName"]?.jsonPrimitive?.contentOrNull?.trim() ?: ""
        val xOffset = targetObj["xOffset"]?.jsonPrimitive?.intOrNull ?: 0
        val yOffset = targetObj["yOffset"]?.jsonPrimitive?.intOrNull ?: 0
        val xAdvance = targetObj["xAdvance"]?.jsonPrimitive?.intOrNull ?: 0
        return BitmapFontGlyph(
            charCode = charCode,
            char = visualChar,
            assetHash = assetHash,
            imageName = imageName,
            xOffset = xOffset,
            yOffset = yOffset,
            xAdvance = xAdvance
        )
    }

    private fun parseGlyphsArgument(arguments: JsonObject): List<BitmapFontGlyph> {
        val glyphsArray = arguments["glyphs"]?.jsonArray ?: return emptyList()
        return glyphsArray.mapNotNull { element ->
            val obj = element as? JsonObject ?: return@mapNotNull null
            parseSingleGlyph(obj)
        }
    }
}
