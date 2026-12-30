package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.dialog.system.settings.component.SettingItemRow
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.uistudio.model.UIStudioDataErrorType
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppViewModel

private data class DiagnosticRuleDescriptor(
    val type: UIStudioDataErrorType,
    val title: String,
    val subtitle: String,
    val isWarning: Boolean
)

private val ERROR_RULES = listOf(
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.REFERENCE_WITH_CHILDREN,
        title = "引用组件含冗余子图元",
        subtitle = "图元已引用独立页面 (targetPageId)，但自身仍残留历史静态 children 配置数据（含 LIST 静态 children）",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.TARGET_PAGE_NOT_FOUND,
        title = "引用目标页面不存在",
        subtitle = "图元设置了 targetPageId，但对应页面在工程 studioPages 清单中不存在或已被删除",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.INLINE_PAGE_NESTED,
        title = "内嵌复合组件违规嵌套",
        subtitle = "无外连引用的内嵌组件携带了子树，违背独立页面复用契约（支持一键拆分修复）",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.CONTRACT_CHILD_INVALID,
        title = "契约子节点形态违规",
        subtitle = "非白名单图元携带 children、子节点非叶子、契约命名非法或数量超出规范上限",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.CONTROLLER_ON_NON_ROOT,
        title = "非根节点挂载控制器或动效",
        subtitle = "控制器或动效挂载在非根节点图元上，违背根级挂载约束",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.ROOT_CONFIG_INVALID,
        title = "根级控制器/动效配置非法",
        subtitle = "页面根级 controllers / transitions 配置格式异常，或动效 target 指向悬空节点",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.LAYOUT_SCHEMA_ERROR,
        title = "布局 Schema / 拓扑错误",
        subtitle = "统一布局校验器报告的 ERROR 级 Schema 或层级拓扑结构错误",
        isWarning = false
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.EXTENSION_TYPE_MISMATCH,
        title = "引用扩展类型不匹配",
        subtitle = "引用图元的控件类型（如 BUTTON / COMPONENT）与目标独立页面的 extensionType 不一致",
        isWarning = false
    )
)

private val WARNING_RULES = listOf(
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.LAYOUT_SCHEMA_WARNING,
        title = "布局规范警告",
        subtitle = "统一布局校验器报告的 WARNING 级布局建议与兼容性提醒",
        isWarning = true
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.IMAGE_OVERSIZED_WARNING,
        title = "图片素材尺寸超限",
        subtitle = "图元（含 BUTTON / PROGRESS_BAR 等）、LIST 列表子项及同目录同命名前缀候选素材原始像素超过显示/槽位尺寸 1.5 倍（默认开启）",
        isWarning = true
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.UNUSED_ASSET_WARNING,
        title = "未引用素材审计",
        subtitle = "扫描素材库中未被任何视图图元或 LIST 列表数据引用的图片素材（默认关闭）",
        isWarning = true
    ),
    DiagnosticRuleDescriptor(
        type = UIStudioDataErrorType.DUPLICATE_ASSET_NAME_WARNING,
        title = "同名/同词干冗余素材审计",
        subtitle = "扫描素材库中跨目录同名或剥离 _t / _vN 后缀后同词干的多版本冗余图片素材（默认开启）",
        isWarning = true
    )
)

/**
 * 检查与审计设置区块：集中管理 UI Studio 全部数据完整性与素材审计诊断开关。
 */
@Composable
fun DiagnosticsSettings(
    globalState: AppGlobalState,
    appViewModel: AppViewModel,
    settingsViewModel: AppSettingsViewModel
) {
    val spacing = LocalAppSpacing.current
    val disabledTypes = globalState.disabledDiagnosticTypes
    val totalCount = UIStudioDataErrorType.entries.size
    val enabledCount = UIStudioDataErrorType.entries.count { it.name !in disabledTypes }

    fun applyDisabledTypes(next: Set<String>) {
        settingsViewModel.saveDisabledDiagnosticTypes(next)
        appViewModel.setDisabledDiagnosticTypes(next)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(spacing.medium)
    ) {
        // 顶部统计与快捷操作栏
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.extraSmall),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "已启用 $enabledCount / $totalCount 项检查规则（全局生效，切换后画布顶部横幅即时刷新）",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.small)) {
                AppButton(
                    text = "全部开启",
                    onClick = { applyDisabledTypes(emptySet()) },
                    variant = AppButtonVariant.OUTLINED,
                    tier = AppButtonTier.COMPACT
                )
                AppButton(
                    text = "恢复默认",
                    onClick = { applyDisabledTypes(UIStudioDataErrorType.DEFAULT_DISABLED_TYPES) },
                    variant = AppButtonVariant.OUTLINED,
                    tier = AppButtonTier.COMPACT
                )
            }
        }

        // 分组一：结构与引用错误（ERROR）
        SettingSectionCard(
            title = "结构与引用错误（ERROR · ${ERROR_RULES.size} 项）",
            subtitle = "影响视图渲染拓扑或引用的关键检查项，全部默认开启"
        ) {
            ERROR_RULES.forEachIndexed { index, rule ->
                val isEnabled = rule.type.name !in disabledTypes
                SettingItemRow(
                    title = rule.title,
                    subtitle = rule.subtitle,
                    showBottomDivider = index < ERROR_RULES.lastIndex
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked ->
                                val next = if (checked) disabledTypes - rule.type.name else disabledTypes + rule.type.name
                                applyDisabledTypes(next)
                            },
                            colors = MaterialTheme.colorScheme.appSwitchColors()
                        )
                    }
                }
            }
        }

        // 分组二：质量与素材审计警告（WARNING）
        SettingSectionCard(
            title = "质量与素材审计警告（WARNING · ${WARNING_RULES.size} 项）",
            subtitle = "性能优化与素材库治理检查项；仅「未引用素材审计」默认关闭，其余默认开启"
        ) {
            WARNING_RULES.forEachIndexed { index, rule ->
                val isEnabled = rule.type.name !in disabledTypes
                SettingItemRow(
                    title = rule.title,
                    subtitle = rule.subtitle,
                    showBottomDivider = index < WARNING_RULES.lastIndex
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Switch(
                            checked = isEnabled,
                            onCheckedChange = { checked ->
                                val next = if (checked) disabledTypes - rule.type.name else disabledTypes + rule.type.name
                                applyDisabledTypes(next)
                            },
                            colors = MaterialTheme.colorScheme.appSwitchColors()
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(spacing.small))
    }
}
