package com.uiforge.ui.uistudio.delegate

import com.uiforge.model.font.BitmapFontDefinition
import com.uiforge.model.font.BitmapFontGlyph
import com.uiforge.model.font.BitmapFontMode
import com.uiforge.service.font.BitmapFontService
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.utils.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * UI Studio 位图字体业务域委托 (BitmapFontDelegate)。
 *
 * 负责当前工程位图字体的加载、创建、元数据更新、字形增删及字体删除。
 * 状态采用独立 StateFlow 承载，以实现独立解耦与无冲突编译。
 */
class BitmapFontDelegate(
    private val getState: () -> UIStudioState,
    private val setState: (UIStudioState) -> Unit,
    private val scope: CoroutineScope
) {
    companion object {
        private const val TAG = "BitmapFontDelegate"
    }

    private val _fonts = MutableStateFlow<List<BitmapFontDefinition>>(emptyList())
    val fonts: StateFlow<List<BitmapFontDefinition>> = _fonts.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isManagerDialogOpen = MutableStateFlow(false)
    val isManagerDialogOpen: StateFlow<Boolean> = _isManagerDialogOpen.asStateFlow()

    private val _selectedFontId = MutableStateFlow<String?>(null)
    val selectedFontId: StateFlow<String?> = _selectedFontId.asStateFlow()

    private val currentTemplateName: String
        get() = getState().project?.projectId ?: "default_project"

    /**
     * 打开位图字体管理弹窗并可选定位到指定字体。
     */
    fun openManagerDialog(initialFontId: String? = null) {
        _isManagerDialogOpen.value = true
        if (initialFontId != null) {
            _selectedFontId.value = initialFontId
        }
        reloadFonts()
    }

    /**
     * 关闭位图字体管理弹窗。
     */
    fun closeManagerDialog() {
        _isManagerDialogOpen.value = false
    }

    /**
     * 选中指定字体。
     */
    fun selectFont(fontId: String?) {
        _selectedFontId.value = fontId
    }

    /**
     * 重新加载当前工程全部位图字体。
     */
    fun reloadFonts() {
        val templateName = currentTemplateName
        scope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val loaded = BitmapFontService.listFonts(templateName)
                _fonts.value = loaded
                val currentSelected = _selectedFontId.value
                if (currentSelected == null || loaded.none { it.id == currentSelected }) {
                    _selectedFontId.value = loaded.firstOrNull()?.id
                }
                AppLogger.d(TAG, "已加载工程位图字体数量: ${loaded.size}")
            } catch (e: Throwable) {
                AppLogger.e(TAG, "加载位图字体失败: template=$templateName", e)
                _errorMessage.value = e.message
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * 创建全新位图字体并原子持久化。
     */
    fun createFont(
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
        onSuccess: ((BitmapFontDefinition) -> Unit)? = null
    ) {
        val templateName = currentTemplateName
        scope.launch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                val created = BitmapFontService.createFont(
                    templateName = templateName,
                    id = id,
                    name = name,
                    mode = mode,
                    baseSize = baseSize,
                    lineHeight = lineHeight,
                    baseLine = baseLine,
                    spaceAdvance = spaceAdvance,
                    letterSpacing = letterSpacing,
                    tintable = tintable,
                    autoScale = autoScale,
                    glyphs = glyphs
                )
                _fonts.update { list ->
                    (list.filterNot { it.id == created.id } + created).sortedBy { it.name }
                }
                _selectedFontId.value = created.id
                onSuccess?.invoke(created)
                AppLogger.i(TAG, "成功创建位图字体: ${created.id}")
            } catch (e: Throwable) {
                AppLogger.e(TAG, "创建位图字体失败: id=$id", e)
                _errorMessage.value = e.message
            } finally {
                _isLoading.value = false
            }
        }
    }

    /**
     * 更新已有位图字体基础元数据。
     */
    fun updateFontMeta(font: BitmapFontDefinition) {
        val templateName = currentTemplateName
        scope.launch {
            try {
                val updated = BitmapFontService.updateFontMeta(
                    templateName = templateName,
                    fontId = font.id,
                    name = font.name,
                    baseSize = font.baseSize,
                    lineHeight = font.lineHeight,
                    baseLine = font.baseLine,
                    spaceAdvance = font.spaceAdvance,
                    letterSpacing = font.letterSpacing,
                    tintable = font.tintable,
                    autoScale = font.autoScale
                )
                if (updated != null) {
                    _fonts.update { list ->
                        list.map { if (it.id == updated.id) updated else it }
                    }
                    AppLogger.d(TAG, "已更新位图字体元数据: ${font.id}")
                }
            } catch (e: Throwable) {
                AppLogger.e(TAG, "更新位图字体元数据失败: fontId=${font.id}", e)
                _errorMessage.value = e.message
            }
        }
    }

    /**
     * 插入或更新单个字形。
     */
    fun upsertGlyph(fontId: String, glyph: BitmapFontGlyph) {
        val templateName = currentTemplateName
        scope.launch {
            try {
                val updated = BitmapFontService.upsertGlyph(
                    templateName = templateName,
                    fontId = fontId,
                    glyph = glyph
                )
                if (updated != null) {
                    _fonts.update { list ->
                        list.map { if (it.id == updated.id) updated else it }
                    }
                    AppLogger.d(TAG, "已更新字形: font=$fontId, charCode=${glyph.charCode}")
                }
            } catch (e: Throwable) {
                AppLogger.e(TAG, "更新字形失败: fontId=$fontId, charCode=${glyph.charCode}", e)
                _errorMessage.value = e.message
            }
        }
    }

    /**
     * 移除单个字形。
     */
    fun removeGlyph(fontId: String, charCode: Int) {
        val templateName = currentTemplateName
        scope.launch {
            try {
                val updated = BitmapFontService.removeGlyph(
                    templateName = templateName,
                    fontId = fontId,
                    charCode = charCode
                )
                if (updated != null) {
                    _fonts.update { list ->
                        list.map { if (it.id == updated.id) updated else it }
                    }
                    AppLogger.d(TAG, "已移除字形: font=$fontId, charCode=$charCode")
                }
            } catch (e: Throwable) {
                AppLogger.e(TAG, "移除字形失败: fontId=$fontId, charCode=$charCode", e)
                _errorMessage.value = e.message
            }
        }
    }

    /**
     * 删除指定位图字体。
     */
    fun deleteFont(fontId: String) {
        val templateName = currentTemplateName
        scope.launch {
            try {
                val success = BitmapFontService.deleteFont(templateName, fontId)
                if (success) {
                    _fonts.update { list -> list.filterNot { it.id == fontId } }
                    if (_selectedFontId.value == fontId) {
                        _selectedFontId.value = _fonts.value.firstOrNull()?.id
                    }
                    AppLogger.i(TAG, "已成功删除位图字体: $fontId")
                }
            } catch (e: Throwable) {
                AppLogger.e(TAG, "删除位图字体失败: fontId=$fontId", e)
                _errorMessage.value = e.message
            }
        }
    }
}
