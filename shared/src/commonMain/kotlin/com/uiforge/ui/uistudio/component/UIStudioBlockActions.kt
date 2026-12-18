package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerticalAlignBottom
import androidx.compose.material.icons.filled.VerticalAlignTop
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.uiforge.data.repository.TemplateRepository
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.uistudio.UIStudioState
import com.uiforge.ui.uistudio.UIStudioViewModel
import com.uiforge.utils.toShortHash
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.hierarchy_menu_convert_to_component
import uiforge.composeapp.generated.resources.hierarchy_menu_replace_with_page

/**
 * 统一处理图元双击动作（供图层树与画布渲染层共同复用）：
 * - 若为绑定有效独立页面的 COMPONENT 或配置有效子项单页的 LIST，打开对应视图标签页；
 * - 否则若为 IMAGE 类型，打开图片编辑器。
 */
fun handleUIBlockDoubleClick(
    block: UIStudioBlock,
    viewModel: UIStudioViewModel,
    state: UIStudioState
) {
    val pages = state.project?.studioPages.orEmpty()
    val listDefaultItem = if (block.type == UIBlockType.LIST) {
        (block.properties as? BlockProperties.ListProperties)?.defaultItem?.takeIf { it.isNotBlank() }
    } else {
        null
    }
    val refPageId = when (block.type) {
        UIBlockType.COMPONENT -> block.targetPageId?.takeIf { it.isNotBlank() }
        UIBlockType.LIST -> block.targetPageId?.takeIf { it.isNotBlank() } ?: listDefaultItem
        else -> block.targetPageId?.takeIf { it.isNotBlank() }
    }
    if (refPageId != null && pages.any { it.id == refPageId }) {
        viewModel.pageManager.openContainerTab(block.id)
    } else if (block.type == UIBlockType.IMAGE) {
        viewModel.assetLibrary.openImageEditorForBlock(block)
    }
}

/**
 * 图层与画布渲染层共用的图元上下文右键菜单内容。
 */
@Composable
fun UIBlockContextMenuContent(
    block: UIStudioBlock,
    viewModel: UIStudioViewModel,
    templateRepo: TemplateRepository,
    onOpenReplaceDialog: () -> Unit,
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val state = viewModel.state
    val copy = rememberClipboardAction()

    val hasChildren = block.children.isNotEmpty()
    val isContainer = block.type == UIBlockType.COMPONENT ||
        block.type == UIBlockType.LIST ||
        hasChildren ||
        block.targetPageId != null
    val canConvertOrReplace = state.activeContainerId == null &&
        block.parent == null &&
        block.targetPageId.isNullOrBlank()

    AppMenuItemRow(
        title = "上移一层",
        icon = Icons.Default.KeyboardArrowUp,
        onClick = {
            viewModel.canvasEditor.moveBlockUp(block.id, templateRepo)
            onDismiss()
        }
    )
    AppMenuItemRow(
        title = "下移一层",
        icon = Icons.Default.KeyboardArrowDown,
        onClick = {
            viewModel.canvasEditor.moveBlockDown(block.id, templateRepo)
            onDismiss()
        }
    )
    AppMenuItemRow(
        title = "置于顶层",
        icon = Icons.Default.VerticalAlignTop,
        onClick = {
            viewModel.canvasEditor.bringBlockToFront(block.id, templateRepo)
            onDismiss()
        }
    )
    AppMenuItemRow(
        title = "置于底层",
        icon = Icons.Default.VerticalAlignBottom,
        onClick = {
            viewModel.canvasEditor.sendBlockToBack(block.id, templateRepo)
            onDismiss()
        }
    )

    HorizontalDivider(
        modifier = Modifier.padding(vertical = spacing.extraSmall, horizontal = spacing.small),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )

    AppMenuItemRow(
        title = if (block.isLocked) "解除锁定" else "锁定组件",
        icon = if (block.isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
        onClick = {
            viewModel.canvasEditor.toggleBlockLock(block.id, templateRepo)
            onDismiss()
        }
    )

    if (canConvertOrReplace) {
        AppMenuItemRow(
            title = stringResource(Res.string.hierarchy_menu_convert_to_component),
            icon = Icons.Default.Widgets,
            onClick = {
                viewModel.canvasEditor.convertBlockToComponent(block.id, templateRepo)
                onDismiss()
            }
        )
    }

    AppMenuItemRow(
        title = stringResource(Res.string.hierarchy_menu_replace_with_page),
        icon = Icons.Default.SwapHoriz,
        onClick = {
            onDismiss()
            onOpenReplaceDialog()
        }
    )

    val listDefaultItem = if (block.type == UIBlockType.LIST) {
        (block.properties as? BlockProperties.ListProperties)?.defaultItem?.takeIf { it.isNotBlank() }
    } else {
        null
    }
    val openablePageId = block.targetPageId?.takeIf { it.isNotBlank() } ?: listDefaultItem
    if (openablePageId != null && state.project?.studioPages?.any { it.id == openablePageId } == true) {
        AppMenuItemRow(
            title = if (block.type == UIBlockType.LIST) "打开子项单页 ($openablePageId)" else "打开独立页面视图",
            icon = Icons.Default.Layers,
            onClick = {
                viewModel.pageManager.openContainerTab(block.id)
                onDismiss()
            }
        )
    }

    if (isContainer && block.targetPageId.isNullOrBlank()) {
        AppMenuItemRow(
            title = "解散父容器",
            icon = Icons.Default.LayersClear,
            onClick = {
                viewModel.canvasEditor.ungroupContainer(block.id, templateRepo)
                onDismiss()
            }
        )
    }

    HorizontalDivider(
        modifier = Modifier.padding(vertical = spacing.extraSmall, horizontal = spacing.small),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
    )

    if (!block.assetHash.isNullOrBlank()) {
        AppMenuItemRow(
            title = "在库中定位",
            icon = Icons.Default.ImageSearch,
            onClick = {
                viewModel.assetLibrary.locateAssetInLibrary(block)
                onDismiss()
            }
        )

        val shortHash = block.assetHash.toShortHash()
        AppMenuItemRow(
            title = "复制资源哈希 (Hash)",
            icon = Icons.Default.ContentCopy,
            onClick = {
                copy(shortHash, "已复制资源哈希: $shortHash")
                onDismiss()
            }
        )
    }

    AppMenuItemRow(
        title = "复制图元 ID",
        icon = Icons.Default.ContentCopy,
        onClick = {
            copy(block.id, "已复制图元 ID: ${block.id}")
            onDismiss()
        }
    )

    AppMenuItemRow(
        title = "重命名",
        icon = Icons.Default.Edit,
        onClick = {
            viewModel.canvasEditor.startRenameBlock(block.id)
            onDismiss()
        }
    )

    AppMenuItemRow(
        title = "删除组件",
        icon = Icons.Default.DeleteOutline,
        iconTint = MaterialTheme.colorScheme.error,
        textColor = MaterialTheme.colorScheme.error,
        onClick = {
            viewModel.canvasEditor.requestDeleteBlock(block.id, templateRepo)
            onDismiss()
        }
    )
}
