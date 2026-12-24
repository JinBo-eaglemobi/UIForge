package com.uiforge.ui.sandbox

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import com.uiforge.model.sandbox.SandboxContentType
import com.uiforge.service.sandbox.ExternalSandboxManager
import com.uiforge.state.sandbox.ExternalSandboxState
import com.uiforge.ui.sandbox.component.SandboxJsonStructurePane
import com.uiforge.ui.sandbox.component.SandboxLayoutPreviewPane
import com.uiforge.ui.sandbox.component.SandboxMarkdownPane
import com.uiforge.ui.sandbox.component.SandboxTabBar
import com.uiforge.ui.sandbox.component.SandboxTopToolbar
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.sandbox_empty_state
import uiforge.composeapp.generated.resources.sandbox_loading_hint
import uiforge.composeapp.generated.resources.sandbox_render_fallback_error

/**
 * 外部文件只读隔离沙盒主工作台页面。
 *
 * 与主程序工程状态完全解耦：支持多文件临时页签切换，按内容智能路由至：
 * - 「界面预览」（自动还原导出布局 JSON / UIFB 二进制包 + 三栏图层/画布/结构化检查器 + 双击 src 开新页）
 * - 「JSON 结构」（左树右全高源码渲染）
 * - 「Markdown 视图」（正文 + 右侧标题大纲联动）
 */
@Composable
fun ExternalSandboxScreen(
    state: ExternalSandboxState,
    sandboxManager: ExternalSandboxManager,
    onAllTabsClosed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val activeTab = state.activeTab

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (state.tabs.isNotEmpty()) {
            SandboxTabBar(
                tabs = state.tabs,
                activeTabId = state.activeTabId,
                onSelectTab = { sandboxManager.switchTab(it) },
                onCloseTab = { tabId ->
                    sandboxManager.closeTab(tabId) { onAllTabsClosed() }
                },
                onCloseAll = {
                    sandboxManager.closeAllAndClear { onAllTabsClosed() }
                }
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        }

        if (activeTab == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.weight(1f).fillMaxSize().padding(spacing.large)
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    Icon(
                        imageVector = Icons.Default.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                        modifier = Modifier.size(spacing.iconDisplaySize)
                    )
                    Text(
                        text = stringResource(Res.string.sandbox_empty_state),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Column
        }

        SandboxTopToolbar(
            tab = activeTab,
            onSwitchMode = { mode -> sandboxManager.switchContentMode(activeTab.tabId, mode) }
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
            when {
                activeTab.isLoading -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(spacing.iconButtonStandardSize))
                        Spacer(modifier = Modifier.height(spacing.small))
                        Text(
                            text = stringResource(Res.string.sandbox_loading_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                activeTab.contentType == SandboxContentType.ERROR -> {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.fillMaxSize().padding(spacing.large)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(spacing.iconDisplaySize)
                        )
                        Spacer(modifier = Modifier.height(spacing.small))
                        Text(
                            text = activeTab.errorMessage ?: stringResource(Res.string.sandbox_render_fallback_error),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }

                activeTab.contentType == SandboxContentType.JSON_LAYOUT -> {
                    SandboxLayoutPreviewPane(
                        tab = activeTab,
                        sandboxManager = sandboxManager,
                        onSelectLayoutPage = { idx -> sandboxManager.selectLayoutPage(activeTab.tabId, idx) },
                        onSelectNode = { nodeId -> sandboxManager.selectLayoutNode(activeTab.tabId, nodeId) },
                        onToggleNodeVisibility = { nodeId -> sandboxManager.toggleNodeVisibility(activeTab.tabId, nodeId) },
                        onSetAllNodesVisibility = { visible -> sandboxManager.setAllNodesVisibility(activeTab.tabId, visible) },
                        onSelectControllerPage = { ctrlName, pageIdx ->
                            sandboxManager.selectControllerPage(activeTab.tabId, ctrlName, pageIdx)
                        },
                        onOpenExternalSrc = { node ->
                            sandboxManager.openExternalSrcInNewTab(activeTab.tabId, node)
                        }
                    )
                }

                activeTab.contentType == SandboxContentType.JSON_RAW -> {
                    SandboxJsonStructurePane(tab = activeTab)
                }

                activeTab.contentType == SandboxContentType.MARKDOWN -> {
                    SandboxMarkdownPane(
                        tab = activeTab,
                        onSelectHeading = { headingId ->
                            sandboxManager.setActiveHeading(activeTab.tabId, headingId)
                        }
                    )
                }
            }
        }
    }
}
