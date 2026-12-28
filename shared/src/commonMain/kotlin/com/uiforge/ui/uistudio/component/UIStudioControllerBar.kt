package com.uiforge.ui.uistudio.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.AppMenu
import com.uiforge.ui.component.AppMenuItemRow
import com.uiforge.ui.component.AppMenuTier
import com.uiforge.ui.component.tip
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.uistudio.dialog.UIStudioRenameDialog
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * UI Studio 画布渲染区顶部不透明自动换行控制器栏组件。
 *
 * 遵循 8pt/4pt 人机工程学空间网格系统、实色防遮挡规范与单文件单 Composable 原则：
 * 1. 当 [controllers] 为空时直接返回，不占位不留白；
 * 2. 实色 surfaceContainerLow 背景 + 底部 outlineVariant 1dp 分割线，严禁半透明露底；
 * 3. 采用 Compose FlowRow 实现无横向滚动的自然流式折行；
 * 4. 每个控制器以胶囊组呈现，支持页签切换与小菜单（添加页、重命名、删除）；
 * 5. 末尾提供快捷添加控制器按钮。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UIStudioControllerBar(
    controllers: List<JsonObject>,
    onSelectPage: (controllerName: String, pageIndex: Int) -> Unit,
    onAddController: (name: String) -> Unit,
    onDeleteController: (controllerName: String) -> Unit,
    onRenameController: (oldName: String, newName: String) -> Unit,
    onAddControllerPage: (controllerName: String, pageLabel: String) -> Unit,
    modifier: Modifier = Modifier
) {
    if (controllers.isEmpty()) {
        return
    }

    val spacing = LocalAppSpacing.current
    var targetCtrlForRename by remember { mutableStateOf<String?>(null) }
    var targetCtrlForAddPage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = spacing.medium,
                    vertical = spacing.small
                ),
            horizontalArrangement = Arrangement.spacedBy(spacing.small),
            verticalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            controllers.forEach { ctrl ->
                val ctrlName = ctrl["name"]?.jsonPrimitive?.contentOrNull ?: ""
                val selectedIndex = ctrl["selectedIndex"]?.jsonPrimitive?.intOrNull ?: 0
                val rawPages = (ctrl["pages"] as? JsonArray).orEmpty()
                val pageLabels = rawPages.mapIndexed { pIdx, pElem ->
                    when (pElem) {
                        is JsonPrimitive -> {
                            val raw = pElem.contentOrNull ?: pIdx.toString()
                            val commaIdx = raw.indexOf(',')
                            if (commaIdx >= 0) {
                                raw.substring(commaIdx + 1).trim().ifBlank { pIdx.toString() }
                            } else {
                                raw
                            }
                        }
                        is JsonObject -> {
                            pElem["name"]?.jsonPrimitive?.contentOrNull ?: pIdx.toString()
                        }
                        else -> pIdx.toString()
                    }
                }

                key(ctrlName) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                        modifier = Modifier
                            .clip(AppShapes.small)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, AppShapes.small)
                            .padding(
                                start = spacing.small,
                                end = spacing.extraSmall,
                                top = spacing.extraSmall,
                                bottom = spacing.extraSmall
                            )
                    ) {
                        Text(
                            text = ctrlName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        pageLabels.forEachIndexed { idx, pageLabel ->
                            val isSelected = selectedIndex == idx
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .clip(AppShapes.extraSmall)
                                    .background(
                                        if (isSelected) {
                                            MaterialTheme.colorScheme.selectedBackground
                                        } else {
                                            Color.Transparent
                                        }
                                    )
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(1.dp, MaterialTheme.colorScheme.selectedBorder, AppShapes.extraSmall)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .clickable {
                                        onSelectPage(ctrlName, idx)
                                    }
                                    .padding(
                                        horizontal = spacing.small,
                                        vertical = spacing.extraSmall
                                    )
                            ) {
                                Text(
                                    text = pageLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        var menuExpanded by remember { mutableStateOf(false) }
                        Box {
                            AppIconButton(
                                onClick = { menuExpanded = true },
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = stringResource(Res.string.uistudio_controller_bar_rename),
                                tier = AppIconButtonTier.MICRO,
                                variant = AppIconButtonVariant.GHOST
                            )
                            AppMenu(
                                expanded = menuExpanded,
                                onDismissRequest = { menuExpanded = false },
                                tier = AppMenuTier.COMPACT
                            ) {
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_controller_bar_add_page),
                                    icon = Icons.Default.Add,
                                    onClick = {
                                        menuExpanded = false
                                        targetCtrlForAddPage = ctrlName
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_controller_bar_rename),
                                    icon = Icons.Default.Edit,
                                    onClick = {
                                        menuExpanded = false
                                        targetCtrlForRename = ctrlName
                                    }
                                )
                                AppMenuItemRow(
                                    title = stringResource(Res.string.uistudio_controller_bar_delete),
                                    icon = Icons.Default.Delete,
                                    textColor = MaterialTheme.colorScheme.error,
                                    iconTint = MaterialTheme.colorScheme.error,
                                    onClick = {
                                        menuExpanded = false
                                        onDeleteController(ctrlName)
                                    }
                                )
                            }
                        }
                    }
                }
            }

            val nextCtrlName = "c${controllers.size + 1}"
            AppIconButton(
                onClick = { onAddController(nextCtrlName) },
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(Res.string.uistudio_controller_bar_add),
                tier = AppIconButtonTier.COMPACT,
                variant = AppIconButtonVariant.OUTLINED,
                modifier = Modifier.tip(stringResource(Res.string.uistudio_controller_bar_add))
            )
        }

        HorizontalDivider(
            thickness = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }

    targetCtrlForRename?.let { oldName ->
        UIStudioRenameDialog(
            title = stringResource(Res.string.uistudio_controller_bar_rename),
            initialName = oldName,
            onConfirm = { newName ->
                val trimmed = newName.trim()
                if (trimmed.isNotEmpty() && trimmed != oldName) {
                    onRenameController(oldName, trimmed)
                }
                targetCtrlForRename = null
            },
            onDismiss = { targetCtrlForRename = null }
        )
    }

    targetCtrlForAddPage?.let { ctrlName ->
        val ctrl = controllers.find {
            (it["name"]?.jsonPrimitive?.contentOrNull ?: "") == ctrlName
        }
        val currentPagesCount = (ctrl?.get("pages") as? JsonArray)?.size ?: 0
        UIStudioRenameDialog(
            title = stringResource(Res.string.uistudio_controller_bar_add_page),
            initialName = "p$currentPagesCount",
            onConfirm = { pageLabel ->
                val trimmed = pageLabel.trim()
                if (trimmed.isNotEmpty()) {
                    onAddControllerPage(ctrlName, trimmed)
                }
                targetCtrlForAddPage = null
            },
            onDismiss = { targetCtrlForAddPage = null }
        )
    }
}
