package com.uiforge.ui.uistudio.model

import com.uiforge.model.ui.UIStudioPage
import com.uiforge.model.ui.UIViewFolder

/**
 * 内置视图模板包加载结果（包含层级子目录与全部页面）。
 *
 * @property folders 自动根据内置模板 `pages/` 物理子目录生成的嵌套 [UIViewFolder] 列表（不含根文件夹本身）
 * @property pages 已绑定相对路径 `id` 与对应 `folderId` 的可编辑 [UIStudioPage] 列表
 */
data class BuiltInTemplateBundle(
    val folders: List<UIViewFolder>,
    val pages: List<UIStudioPage>
)
