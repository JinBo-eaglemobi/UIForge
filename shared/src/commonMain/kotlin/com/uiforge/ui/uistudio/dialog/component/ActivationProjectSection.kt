package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.uiforge.model.gameproject.GameProjectInspection
import com.uiforge.model.gameproject.GameProjectKind
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.pathBannerBackground
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 游戏工程物理路径配置与智能工程特征检测状态卡片区块。
 *
 * 包含：
 * 1. 项目名称与宿主机保存父目录输入表单（支持目录选择与快速清空）；
 * 2. 完整物理路径概览指示条（支持选中文本与一键复制）；
 * 3. 智能工程特征检测结果卡片（成熟工程 / 已有源码 / 全新脚手架）与路径校验错误提示。
 *
 * 当 `isProjectLocked == true`（已绑定/已创建游戏工程）时，项目名称与保存目录禁止再次编辑。
 */
@Composable
fun ActivationProjectSection(
    inputProjectName: String,
    onProjectNameChange: (String) -> Unit,
    inputParentPath: String,
    onParentPathChange: (String) -> Unit,
    finalProjectDirectory: String,
    isPathValid: Boolean,
    pathErrorMsg: String?,
    isActivating: Boolean,
    inspection: GameProjectInspection?,
    onPickDirectory: () -> Unit,
    onCopyFullPath: (String, String) -> Unit,
    showInspectionCard: Boolean = true,
    isProjectLocked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val labelWidth = spacing.inspectorLabelWidth + spacing.small
    val copiedFullPathMsg = stringResource(Res.string.game_activation_toast_copy_full_path)
    val isFieldEditable = !isActivating && !isProjectLocked

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        Text(
            text = stringResource(Res.string.game_activation_section_project_path),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
        ) {
            InspectorPropRow(
                label = stringResource(Res.string.game_activation_label_project_name),
                labelWidth = labelWidth,
                tooltip = stringResource(Res.string.game_activation_tip_project_name)
            ) {
                SelectAllOutlinedTextField(
                    value = inputProjectName,
                    onValueChange = onProjectNameChange,
                    singleLine = true,
                    enabled = isFieldEditable,
                    readOnly = isProjectLocked,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            InspectorPropRow(
                label = stringResource(Res.string.game_activation_label_save_dir),
                labelWidth = labelWidth,
                tooltip = stringResource(Res.string.game_activation_tip_save_dir)
            ) {
                SelectAllOutlinedTextField(
                    value = inputParentPath,
                    onValueChange = onParentPathChange,
                    placeholder = {
                        Text(
                            text = stringResource(Res.string.game_activation_placeholder_save_dir),
                            style = MaterialTheme.typography.bodySmall
                        )
                    },
                    singleLine = true,
                    isError = !isPathValid,
                    enabled = isFieldEditable,
                    readOnly = isProjectLocked,
                    trailingIcon = {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                            modifier = Modifier.padding(end = spacing.extraSmall)
                        ) {
                            if (inputParentPath.isNotEmpty() && isFieldEditable) {
                                AppIconButton(
                                    imageVector = Icons.Default.Clear,
                                    onClick = { onParentPathChange("") },
                                    tier = AppIconButtonTier.COMPACT,
                                    tooltip = stringResource(Res.string.game_activation_tip_clear_path)
                                )
                            }
                            AppIconButton(
                                imageVector = Icons.Default.FolderOpen,
                                onClick = onPickDirectory,
                                tier = AppIconButtonTier.COMPACT,
                                tooltip = stringResource(Res.string.gp_form_save_path_pick),
                                enabled = isFieldEditable
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 完整物理路径概览指示条（Unity / Figma 工业中性风格）
            Surface(
                shape = RoundedCornerShape(spacing.inspectorFieldCornerRadius),
                color = MaterialTheme.colorScheme.pathBannerBackground,
                border = BorderStroke(
                    1.dp,
                    if (!isPathValid) MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.small, vertical = spacing.inspectorRowSpacing),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Route,
                            contentDescription = null,
                            tint = if (!isPathValid) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(spacing.iconCompactSize)
                        )
                        Text(
                            text = stringResource(Res.string.game_activation_label_full_path),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        SelectionContainer(modifier = Modifier.weight(1f, fill = false)) {
                            if (finalProjectDirectory.isNotBlank()) {
                                val cleanParent = inputParentPath.trim().replace('\\', '/').trimEnd('/')
                                val cleanName = inputProjectName.trim()
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (cleanParent.isNotBlank()) {
                                        Text(
                                            text = "$cleanParent/",
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                fontFamily = FontFamily.Monospace
                                            ),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Text(
                                        text = cleanName.ifBlank { "—" },
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (!isPathValid) MaterialTheme.colorScheme.error
                                        else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            } else {
                                Text(
                                    text = "—",
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    if (finalProjectDirectory.isNotBlank()) {
                        AppIconButton(
                            imageVector = Icons.Default.ContentCopy,
                            onClick = { onCopyFullPath(finalProjectDirectory, copiedFullPathMsg) },
                            tier = AppIconButtonTier.MICRO,
                            tooltip = stringResource(Res.string.game_activation_tip_copy_full_path)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(spacing.small)
        ) {
            if (showInspectionCard && inspection != null && inspection.kind != GameProjectKind.ALREADY_ACTIVATED) {
                val cardColor: Color
                val borderColor: Color
                val iconVector: ImageVector
                val iconTint: Color
                val titleText: String
                when (inspection.kind) {
                    GameProjectKind.COMPLETE_PROJECT -> {
                        cardColor = MaterialTheme.colorScheme.successContainer
                        borderColor = MaterialTheme.colorScheme.success.copy(alpha = 0.5f)
                        iconVector = Icons.Default.VerifiedUser
                        iconTint = MaterialTheme.colorScheme.success
                        titleText = stringResource(Res.string.game_activation_kind_complete)
                    }
                    GameProjectKind.PARTIAL_SOURCE_PROJECT -> {
                        cardColor = MaterialTheme.colorScheme.selectedBackground
                        borderColor = MaterialTheme.colorScheme.selectedBorder
                        iconVector = Icons.Default.Inventory2
                        iconTint = MaterialTheme.colorScheme.onSurface
                        titleText = stringResource(Res.string.game_activation_kind_source)
                    }
                    GameProjectKind.EMPTY_OR_NEW -> {
                        cardColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        borderColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
                        iconVector = Icons.Default.AutoAwesome
                        iconTint = MaterialTheme.colorScheme.onSurface
                        titleText = stringResource(Res.string.game_activation_kind_new)
                    }
                    GameProjectKind.ALREADY_ACTIVATED -> error("unreachable")
                }

                Surface(
                    shape = RoundedCornerShape(spacing.small),
                    color = cardColor,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(spacing.small),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(spacing.small)
                    ) {
                        Icon(
                            imageVector = iconVector,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(spacing.iconLargeSize)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = titleText,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = inspection.summaryText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (!isPathValid && !pathErrorMsg.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall),
                    modifier = Modifier.padding(start = spacing.extraSmall)
                ) {
                    Icon(
                        imageVector = Icons.Default.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(spacing.inspectorInlineIconSize)
                    )
                    Text(
                        text = pathErrorMsg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}
