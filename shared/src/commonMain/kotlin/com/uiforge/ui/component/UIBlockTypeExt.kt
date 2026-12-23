package com.uiforge.ui.component

import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.*
import org.jetbrains.compose.resources.StringResource
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Input
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.filled.*
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIPageExtensionType

/**
 * 获取页面扩展组件类型对应的多语言显示名称资源。
 */
fun UIPageExtensionType.getDisplayNameRes(): StringResource {
    return when (this) {
        UIPageExtensionType.PANEL -> Res.string.page_ext_panel
        UIPageExtensionType.BUTTON -> Res.string.page_ext_button
        UIPageExtensionType.LABEL -> Res.string.page_ext_label
        UIPageExtensionType.PROGRESS_BAR -> Res.string.page_ext_progressbar
        UIPageExtensionType.SCROLL_BAR -> Res.string.page_ext_scrollbar
        UIPageExtensionType.SLIDER -> Res.string.page_ext_slider
        UIPageExtensionType.COMBO_BOX -> Res.string.page_ext_combobox
    }
}

/**
 * 获取页面扩展组件类型对应的图标。
 */
fun UIPageExtensionType.getIcon(): ImageVector {
    return when (this) {
        UIPageExtensionType.PANEL -> Icons.Default.WebAsset
        UIPageExtensionType.BUTTON -> Icons.Default.TouchApp
        UIPageExtensionType.LABEL -> Icons.Default.Edit
        UIPageExtensionType.PROGRESS_BAR -> Icons.Default.LinearScale
        UIPageExtensionType.SCROLL_BAR -> Icons.Default.FormatLineSpacing
        UIPageExtensionType.SLIDER -> Icons.Default.Tune
        UIPageExtensionType.COMBO_BOX -> Icons.AutoMirrored.Filled.List
    }
}

/**
 * 获取图元组件类型对应的多语言显示名称资源。
 */
fun UIBlockType.getDisplayNameRes(): StringResource {
    return when (this) {
        UIBlockType.BUTTON -> Res.string.block_button
        UIBlockType.COMPONENT -> Res.string.block_component
        UIBlockType.TEXT -> Res.string.block_text
        UIBlockType.IMAGE -> Res.string.block_image
        UIBlockType.LIST -> Res.string.block_list
        UIBlockType.SPINE -> Res.string.block_spine
        UIBlockType.COMBO_BOX -> Res.string.block_combo_box
        UIBlockType.PROGRESS_BAR -> Res.string.block_progress_bar
        UIBlockType.POPUP_MENU -> Res.string.block_popup_menu
        UIBlockType.LOADER -> Res.string.block_loader
        UIBlockType.SCROLL_BAR -> Res.string.block_scroll_bar
        UIBlockType.SLIDER -> Res.string.block_slider
        UIBlockType.INPUT -> Res.string.block_input
        UIBlockType.GRAPH -> Res.string.block_graph
        UIBlockType.GROUP -> Res.string.block_group
        UIBlockType.MOVIE_CLIP -> Res.string.block_movie_clip
        UIBlockType.FLEXBOX -> Res.string.block_flexbox
        UIBlockType.LABEL -> Res.string.block_label
        UIBlockType.TREE -> Res.string.block_tree
        UIBlockType.SHADER_GRAPH -> Res.string.block_shader_graph
    }
}

/**
 * 获取图元组件类型对应的默认图标。
 */
fun UIBlockType.getIcon(): ImageVector {
    return when (this) {
        UIBlockType.BUTTON -> Icons.Default.TouchApp
        UIBlockType.COMPONENT -> Icons.Default.WebAsset
        UIBlockType.TEXT -> Icons.Default.Edit
        UIBlockType.IMAGE -> Icons.Default.Image
        UIBlockType.LIST -> Icons.Default.ViewColumn
        UIBlockType.SPINE -> Icons.Default.AutoAwesomeMotion
        UIBlockType.COMBO_BOX -> Icons.AutoMirrored.Filled.List
        UIBlockType.PROGRESS_BAR -> Icons.Default.LinearScale
        UIBlockType.POPUP_MENU -> Icons.AutoMirrored.Filled.MenuOpen
        UIBlockType.LOADER -> Icons.Default.CloudDownload
        UIBlockType.SCROLL_BAR -> Icons.Default.FormatLineSpacing
        UIBlockType.SLIDER -> Icons.Default.Tune
        UIBlockType.INPUT -> Icons.AutoMirrored.Filled.Input
        UIBlockType.GRAPH -> Icons.Default.CropSquare
        UIBlockType.GROUP -> Icons.Default.Workspaces
        UIBlockType.MOVIE_CLIP -> Icons.Default.Movie
        UIBlockType.FLEXBOX -> Icons.Default.ViewAgenda
        UIBlockType.LABEL -> Icons.Default.Label
        UIBlockType.TREE -> Icons.Default.AccountTree
        UIBlockType.SHADER_GRAPH -> Icons.Default.AutoFixHigh
    }
}
