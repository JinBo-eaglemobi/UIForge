package com.uiforge.service.font

import com.uiforge.data.repository.TemplateRepository
import com.uiforge.getCurrentTimeMillis
import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.font.BitmapFontGlyph
import com.uiforge.model.font.BitmapFontIndexItem
import com.uiforge.model.font.BitmapFontMode
import com.uiforge.utils.AppLogger

/**
 * 位图字体领域服务单例（无状态共享领域服务，供 UI 与 MCP 工具共用）。
 *
 * 负责位图字体定义 (fonts/{id}.json) 的增删改查、字形 (glyph) 规范化去重排序，
 * 以及工程 template.json 中轻量字体索引清单 (fontIndex) 的双向同步。
 */
object BitmapFontService {

    private const val TAG = "BitmapFontService"

    /**
     * 列出指定工程中所有位图字体完整定义。
     */
    suspend fun listFonts(
        templateName: String,
        repository: TemplateRepository = TemplateRepository
    ): List<BitmapFontDefinition> {
        val ids = repository.listBitmapFontIds(templateName)
        return ids.mapNotNull { id ->
            repository.loadBitmapFont(templateName, id)
        }
    }

    /**
     * 获取指定工程中特定位图字体的定义。
     */
    suspend fun getFont(
        templateName: String,
        fontId: String,
        repository: TemplateRepository = TemplateRepository
    ): BitmapFontDefinition? {
        if (fontId.isBlank()) return null
        return repository.loadBitmapFont(templateName, fontId)
    }

    /**
     * 创建全新位图字体并原子持久化，同时同步更新 template.json 的 fontIndex。
     */
    suspend fun createFont(
        templateName: String,
        id: String,
        name: String,
        mode: BitmapFontMode = BitmapFontMode.SPRITE_REF,
        baseSize: Int = 32,
        lineHeight: Int = 0,
        baseLine: Int = 0,
        spaceAdvance: Int = 12,
        letterSpacing: Int = 0,
        tintable: Boolean = false,
        autoScale: Boolean = true,
        glyphs: List<BitmapFontGlyph> = emptyList(),
        repository: TemplateRepository = TemplateRepository
    ): BitmapFontDefinition {
        val cleanId = id.trim()
        val cleanName = name.trim().ifBlank { cleanId }
        val normalizedGlyphs = normalizeGlyphs(glyphs)
        val font = BitmapFontDefinition(
            id = cleanId,
            name = cleanName,
            mode = mode,
            baseSize = baseSize,
            lineHeight = lineHeight,
            baseLine = baseLine,
            spaceAdvance = spaceAdvance,
            letterSpacing = letterSpacing,
            tintable = tintable,
            autoScale = autoScale,
            glyphs = normalizedGlyphs
        )
        repository.saveBitmapFont(templateName, font)
        syncFontIndex(templateName, font, repository)
        AppLogger.i(TAG, "✅ 已创建位图字体: $cleanId ($cleanName) 共 ${normalizedGlyphs.size} 个字形")
        return font
    }

    /**
     * 更新已有位图字体的基础元数据（传入 null 的字段保持原值不变），并同步更新 template.json 的 fontIndex。
     */
    suspend fun updateFontMeta(
        templateName: String,
        fontId: String,
        name: String? = null,
        baseSize: Int? = null,
        lineHeight: Int? = null,
        baseLine: Int? = null,
        spaceAdvance: Int? = null,
        letterSpacing: Int? = null,
        tintable: Boolean? = null,
        autoScale: Boolean? = null,
        repository: TemplateRepository = TemplateRepository
    ): BitmapFontDefinition? {
        val existing = repository.loadBitmapFont(templateName, fontId) ?: run {
            AppLogger.w(TAG, "⚠️ 字体不存在，无法更新元数据: $fontId ($templateName)")
            return null
        }
        val updated = existing.copy(
            name = name?.trim()?.ifBlank { existing.name } ?: existing.name,
            baseSize = baseSize ?: existing.baseSize,
            lineHeight = lineHeight ?: existing.lineHeight,
            baseLine = baseLine ?: existing.baseLine,
            spaceAdvance = spaceAdvance ?: existing.spaceAdvance,
            letterSpacing = letterSpacing ?: existing.letterSpacing,
            tintable = tintable ?: existing.tintable,
            autoScale = autoScale ?: existing.autoScale
        )
        repository.saveBitmapFont(templateName, updated)
        syncFontIndex(templateName, updated, repository)
        AppLogger.i(TAG, "📝 已更新位图字体元数据: $fontId")
        return updated
    }

    /**
     * 插入或更新单个字形（按 charCode 匹配，后者覆盖前者并重新升序排序），并同步更新 template.json。
     */
    suspend fun upsertGlyph(
        templateName: String,
        fontId: String,
        glyph: BitmapFontGlyph,
        repository: TemplateRepository = TemplateRepository
    ): BitmapFontDefinition? {
        val existing = repository.loadBitmapFont(templateName, fontId) ?: run {
            AppLogger.w(TAG, "⚠️ 字体不存在，无法添加/更新字形: $fontId ($templateName)")
            return null
        }
        val normalizedGlyphs = normalizeGlyphs(existing.glyphs + glyph)
        val updated = existing.copy(glyphs = normalizedGlyphs)
        repository.saveBitmapFont(templateName, updated)
        syncFontIndex(templateName, updated, repository)
        AppLogger.d(TAG, "🔤 已更新字形: font=$fontId, charCode=${glyph.charCode} ('${glyph.char}')")
        return updated
    }

    /**
     * 移除单个字形（按 charCode 匹配），并同步更新 template.json。
     */
    suspend fun removeGlyph(
        templateName: String,
        fontId: String,
        charCode: Int,
        repository: TemplateRepository = TemplateRepository
    ): BitmapFontDefinition? {
        val existing = repository.loadBitmapFont(templateName, fontId) ?: run {
            AppLogger.w(TAG, "⚠️ 字体不存在，无法移除字形: $fontId ($templateName)")
            return null
        }
        val filtered = existing.glyphs.filterNot { it.charCode == charCode }
        if (filtered.size == existing.glyphs.size) {
            return existing
        }
        val updated = existing.copy(glyphs = filtered)
        repository.saveBitmapFont(templateName, updated)
        syncFontIndex(templateName, updated, repository)
        AppLogger.d(TAG, "🗑️ 已移除字形: font=$fontId, charCode=$charCode")
        return updated
    }

    /**
     * 删除指定位图字体文件，并同步从 template.json 的 fontIndex 中注销。
     */
    suspend fun deleteFont(
        templateName: String,
        fontId: String,
        repository: TemplateRepository = TemplateRepository
    ): Boolean {
        val existing = repository.loadBitmapFont(templateName, fontId)
        repository.deleteBitmapFont(templateName, fontId)
        removeFromFontIndex(templateName, fontId, repository)
        val success = existing != null
        if (success) {
            AppLogger.i(TAG, "🗑️ 已删除位图字体: $fontId ($templateName)")
        } else {
            AppLogger.w(TAG, "⚠️ 待删除的位图字体不存在: $fontId ($templateName)")
        }
        return success
    }

    /**
     * 单个字形规范化：自动补充缺失的单字符 [char]（根据 Unicode [charCode] 计算）。
     */
    fun normalizeGlyph(glyph: BitmapFontGlyph): BitmapFontGlyph {
        val charStr = if (glyph.char.isEmpty() && glyph.charCode > 0) {
            try {
                if (glyph.charCode in 0..0xFFFF) {
                    glyph.charCode.toChar().toString()
                } else if (glyph.charCode in 0x10000..0x10FFFF) {
                    val high = (((glyph.charCode - 0x10000) ushr 10) + 0xD800).toChar()
                    val low = (((glyph.charCode - 0x10000) and 0x3FF) + 0xDC00).toChar()
                    "$high$low"
                } else {
                    glyph.char
                }
            } catch (_: Exception) {
                glyph.char
            }
        } else {
            glyph.char
        }
        return if (charStr != glyph.char) glyph.copy(char = charStr) else glyph
    }

    /**
     * 字形列表规整化：规范化字符文本，按 charCode 去重（后者覆盖前者），并按 charCode 升序排列。
     */
    fun normalizeGlyphs(glyphs: List<BitmapFontGlyph>): List<BitmapFontGlyph> {
        val map = linkedMapOf<Int, BitmapFontGlyph>()
        for (raw in glyphs) {
            val normalized = normalizeGlyph(raw)
            map[normalized.charCode] = normalized
        }
        return map.values.sortedBy { it.charCode }
    }

    /**
     * 同步或添加字体条目至工程 template.json 的 fontIndex 清单中。
     */
    private suspend fun syncFontIndex(
        templateName: String,
        font: BitmapFontDefinition,
        repository: TemplateRepository
    ) {
        try {
            val config = repository.loadProjectConfig(templateName) ?: return
            val newItem = BitmapFontIndexItem(
                id = font.id,
                name = font.name,
                mode = font.mode,
                glyphCount = font.glyphs.size
            )
            val updatedIndex = config.fontIndex
                .filterNot { it.id == font.id }
                .plus(newItem)
                .sortedBy { it.id }
            val updatedConfig = config.copy(
                fontIndex = updatedIndex,
                updatedAt = getCurrentTimeMillis()
            )
            repository.saveProjectConfig(templateName, updatedConfig)
            AppLogger.d(TAG, "📋 已同步 fontIndex: ${font.id} (共 ${updatedIndex.size} 个字体)")
        } catch (e: Exception) {
            AppLogger.w(TAG, "⚠️ 同步 template.json 的 fontIndex 失败: ${font.id}: ${e.message}")
        }
    }

    /**
     * 从工程 template.json 的 fontIndex 清单中移除指定字体条目。
     */
    private suspend fun removeFromFontIndex(
        templateName: String,
        fontId: String,
        repository: TemplateRepository
    ) {
        try {
            val config = repository.loadProjectConfig(templateName) ?: return
            val updatedIndex = config.fontIndex.filterNot { it.id == fontId }
            if (updatedIndex.size != config.fontIndex.size) {
                val updatedConfig = config.copy(
                    fontIndex = updatedIndex,
                    updatedAt = getCurrentTimeMillis()
                )
                repository.saveProjectConfig(templateName, updatedConfig)
                AppLogger.d(TAG, "📋 已自 fontIndex 注销字体: $fontId (剩余 ${updatedIndex.size} 个字体)")
            }
        } catch (e: Exception) {
            AppLogger.w(TAG, "⚠️ 从 template.json 的 fontIndex 移除字体条目失败: $fontId: ${e.message}")
        }
    }
}
