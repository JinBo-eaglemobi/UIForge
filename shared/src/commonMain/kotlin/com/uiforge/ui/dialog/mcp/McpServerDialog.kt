package com.uiforge.ui.dialog.mcp

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.common.VerticalScrollbarAdapter
import androidx.compose.ui.window.DialogProperties
import uiforge.composeapp.generated.resources.*
import kotlinx.coroutines.launch
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.ui.theme.badgeBackground
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.manager.ConfigManager
import com.uiforge.service.mcp.ClientAppConfigStatus
import com.uiforge.service.mcp.McpClientConfigManager
import com.uiforge.service.mcp.McpClientType
import com.uiforge.service.mcp.McpController
import com.uiforge.service.mcp.UiRoadmapRegistry
import com.uiforge.ui.component.InspectorPropRow
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.markdown.AppMarkdownCodeBlock
import com.uiforge.ui.component.tip
import com.uiforge.ui.dialog.mcp.component.ClientBentoCard
import com.uiforge.ui.dialog.mcp.component.CollapsibleSectionCard
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.appSwitchColors
import com.uiforge.ui.theme.success
import com.uiforge.ui.theme.successContainer
import com.uiforge.userHomePath
import com.uiforge.utils.Toast
import org.jetbrains.compose.resources.stringResource

/**
 * 现代 Bento 仪表盘 + 全模块可折叠的 MCP 服务中心与客户端配置向导弹窗
 */
@Composable
fun McpServerDialog(
    onDismissRequest: () -> Unit,
    configManager: ConfigManager = remember { ConfigManager() }
) {
    val spacing = LocalAppSpacing.current
    val scope = rememberCoroutineScope()
    val copyAction = rememberClipboardAction()

    val isRunning by McpController.isRunning.collectAsState()
    val activeUrl by McpController.serverUrl.collectAsState()
    val isUiFollowEnabled by UiRoadmapRegistry.isUiFollowEnabled.collectAsState()

    var hostInput by remember { mutableStateOf("127.0.0.1") }
    var portInput by remember { mutableStateOf(18330) }

    // 三大核心功能块独立折叠状态
    var isServerConsoleExpanded by remember { mutableStateOf(true) }
    var isWizardExpanded by remember { mutableStateOf(true) }
    var isJsonSnippetExpanded by remember { mutableStateOf(false) }

    val isAllCollapsed = !isServerConsoleExpanded && !isWizardExpanded && !isJsonSnippetExpanded
    fun toggleAllCollapse() {
        val target = isAllCollapsed
        isServerConsoleExpanded = target
        isWizardExpanded = target
        isJsonSnippetExpanded = target
    }

    // 客户端探测状态列表
    var clientsStatus by remember { mutableStateOf<List<ClientAppConfigStatus>>(emptyList()) }

    val currentUrl = activeUrl ?: "http://$hostInput:$portInput/mcp"

    fun refreshClients() {
        clientsStatus = McpClientConfigManager.getSupportedClientsStatus(currentUrl)
    }

    fun toggleMcpServer() {
        if (isRunning) {
            McpController.stop()
            scope.launch { configManager.saveKey("MCP_ENABLED", "false") }
        } else {
            McpController.start(host = hostInput, port = portInput)
            scope.launch {
                configManager.saveKey("MCP_ENABLED", "true")
                configManager.saveKey("MCP_HOST", hostInput)
                configManager.saveKey("MCP_PORT", portInput.toString())
            }
        }
        refreshClients()
    }

    // 初始化加载
    LaunchedEffect(Unit) {
        val savedHost = configManager.loadKey("MCP_HOST")
        if (!savedHost.isNullOrBlank()) hostInput = savedHost
        val savedPort = configManager.loadKey("MCP_PORT")?.toIntOrNull()
        if (savedPort != null) portInput = savedPort
        val savedFollow = configManager.loadKey("MCP_UI_FOLLOW_ENABLED")
        if (savedFollow != null) {
            UiRoadmapRegistry.setUiFollowEnabled(savedFollow.toBoolean())
        }
        refreshClients()
    }

    val copiedTip = stringResource(Res.string.mcp_config_copied)

    val clientConfigJson = remember(currentUrl) {
        """
        {
          "mcpServers": {
            "ui-forge": {
              "url": "$currentUrl",
              "disabled": true
            }
          }
        }
        """.trimIndent()
    }

    val connectedClientsCount = remember(clientsStatus) {
        clientsStatus.count { it.isConfigured }
    }

    val draggableState = rememberDraggableDialogState()

    AppDraggableDialog(
        onDismissRequest = onDismissRequest,
        state = draggableState,
        modifier = Modifier.width(spacing.dialogLargeWidth).fillMaxHeight(0.92f)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(spacing.large)
            ) {
                // 1. 顶部 Header 品牌区
                Row(
                    modifier = Modifier.fillMaxWidth().draggableDialogHandle(draggableState).padding(bottom = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = AppShapes.medium,
                            color = MaterialTheme.colorScheme.badgeBackground,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.Hub,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(spacing.medium))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "MCP 服务与集成中心",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.width(spacing.small))
                                Surface(
                                    shape = AppShapes.small,
                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                ) {
                                    Text(
                                        text = "Streamable HTTP",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "开放核心功能给外部 AI 客户端直接调用，实现工程资产自主操纵",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { toggleAllCollapse() },
                            modifier = Modifier.size(32.dp).tip(if (isAllCollapsed) "一键展开全部模块" else "一键折叠全部模块")
                        ) {
                            Icon(
                                imageVector = if (isAllCollapsed) Icons.Default.UnfoldMore else Icons.Default.UnfoldLess,
                                contentDescription = "Toggle All Fold",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        Spacer(Modifier.width(spacing.small))

                        IconButton(
                            onClick = onDismissRequest,
                            modifier = Modifier.size(32.dp).tip("关闭")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }
                }

                // 2. 主体可滚动区（包含 3 大独立可折叠功能块）
                val contentScrollState = rememberScrollState()
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(contentScrollState)
                            .padding(end = spacing.small),
                        verticalArrangement = Arrangement.spacedBy(spacing.medium)
                    ) {
                    // ══════════════════════════════════════════════════════════
                    // 功能块 1：核心服务主控台 (可折叠)
                    // ══════════════════════════════════════════════════════════
                    CollapsibleSectionCard(
                        icon = Icons.Default.Dns,
                        title = "MCP 核心服务主控台",
                        isExpanded = isServerConsoleExpanded,
                        onToggle = { isServerConsoleExpanded = !isServerConsoleExpanded },
                        badge = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .background(
                                            color = if (isRunning) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                            shape = CircleShape
                                        )
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isRunning) "运行中 :$portInput" else "未启动",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isRunning) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        },
                        headerExtra = {
                            // 折叠状态下的快速启停小胶囊按钮
                            if (!isServerConsoleExpanded) {
                                Button(
                                    onClick = { toggleMcpServer() },
                                    colors = if (isRunning) {
                                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                    } else {
                                        ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.onSurface,
                                            contentColor = MaterialTheme.colorScheme.surface
                                        )
                                    },
                                    shape = AppShapes.small,
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                    modifier = Modifier.height(28.dp)
                                ) {
                                    Text(
                                        text = if (isRunning) "停止" else "启动",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = spacing.small),
                            verticalArrangement = Arrangement.spacedBy(spacing.medium)
                        ) {
                            // 运行状态横幅
                            Card(
                                shape = AppShapes.medium,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isRunning) {
                                        MaterialTheme.colorScheme.successContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(spacing.medium).fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .background(
                                                    color = if (isRunning) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    shape = CircleShape
                                                )
                                        )
                                        Spacer(Modifier.width(spacing.small))
                                        Column {
                                            Text(
                                                text = if (isRunning) "服务正常运行中" else "服务未启动",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = currentUrl,
                                                style = MaterialTheme.typography.bodySmall,
                                                fontFamily = FontFamily.Monospace,
                                                color = if (isRunning) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { copyAction(currentUrl, "已复制服务地址") },
                                            modifier = Modifier.size(32.dp).tip("复制服务 URL")
                                        ) {
                                            Icon(Icons.Default.ContentCopy, null, modifier = Modifier.size(15.dp))
                                        }

                                        Spacer(Modifier.width(spacing.small))

                                        Button(
                                            onClick = { toggleMcpServer() },
                                            colors = if (isRunning) {
                                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                            } else {
                                                ButtonDefaults.buttonColors(
                                                    containerColor = MaterialTheme.colorScheme.onSurface,
                                                    contentColor = MaterialTheme.colorScheme.surface
                                                )
                                            },
                                            shape = AppShapes.small,
                                            modifier = Modifier.tip(if (isRunning) "停止本地 MCP 服务" else "启动本地 MCP 服务")
                                        ) {
                                            Icon(
                                                imageVector = if (isRunning) Icons.Default.Stop else Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(4.dp))
                                            Text(if (isRunning) "停止服务" else "启动服务")
                                        }
                                    }
                                }
                            }

                            // 基础参数设置行（复用右侧属性面板标准两列组件规范）
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(spacing.inspectorRowSpacing)
                            ) {
                                InspectorPropRow(label = "服务端口", tooltip = "MCP 本地 Streamable HTTP 服务监听端口") {
                                    NumberOutlinedTextField(
                                        value = portInput.toString(),
                                        onValueChange = { newStr ->
                                            val newPort = newStr.toIntOrNull() ?: portInput
                                            portInput = newPort
                                            scope.launch { configManager.saveKey("MCP_PORT", newPort.toString()) }
                                        },
                                        prefixTag = "PORT",
                                        isFloat = false,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                InspectorPropRow(label = "绑定地址", tooltip = "默认 127.0.0.1 仅允许本机安全通信；0.0.0.0 允许局域网远程接入") {
                                    SelectAllOutlinedTextField(
                                        value = hostInput,
                                        onValueChange = { newHost ->
                                            hostInput = newHost
                                            scope.launch { configManager.saveKey("MCP_HOST", newHost) }
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }

                            // AI 前台视觉跟随模式开关卡片
                            Card(
                                shape = AppShapes.medium,
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isUiFollowEnabled) {
                                        MaterialTheme.colorScheme.selectedBackground
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .padding(horizontal = spacing.medium, vertical = spacing.small)
                                        .fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f).padding(end = spacing.small)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Visibility,
                                            contentDescription = null,
                                            tint = if (isUiFollowEnabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(spacing.small))
                                        Column {
                                            Text(
                                                text = stringResource(Res.string.mcp_follow_nav_title),
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(Res.string.mcp_follow_nav_desc),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    Switch(
                                        checked = isUiFollowEnabled,
                                        onCheckedChange = { isChecked ->
                                            UiRoadmapRegistry.setUiFollowEnabled(isChecked)
                                            scope.launch {
                                                configManager.saveKey("MCP_UI_FOLLOW_ENABLED", isChecked.toString())
                                            }
                                        },
                                        colors = MaterialTheme.colorScheme.appSwitchColors(),
                                        modifier = Modifier.tip(
                                            if (isUiFollowEnabled) "已开启前台视觉跟随：AI 操作将在当前界面实时展现"
                                            else "已关闭前台视觉跟随：AI 任务将在后台静默执行"
                                        )
                                    )
                                }
                            }
                        }
                    }

                    // ══════════════════════════════════════════════════════════
                    // 功能块 2：主流 AI 客户端一键配置向导 (可折叠)
                    // ══════════════════════════════════════════════════════════
                    CollapsibleSectionCard(
                        icon = Icons.Default.AutoFixHigh,
                        title = "主流 AI 客户端一键配置向导",
                        isExpanded = isWizardExpanded,
                        onToggle = { isWizardExpanded = !isWizardExpanded },
                        badge = {
                            Surface(
                                shape = AppShapes.small,
                                color = if (connectedClientsCount > 0) MaterialTheme.colorScheme.successContainer else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                            ) {
                                Text(
                                    text = "已接入 $connectedClientsCount / ${clientsStatus.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (connectedClientsCount > 0) MaterialTheme.colorScheme.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        },
                        headerExtra = {
                            IconButton(
                                onClick = { refreshClients() },
                                modifier = Modifier.size(32.dp).tip("重新扫描外部客户端配置状态")
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = "Refresh", modifier = Modifier.size(18.dp))
                            }
                        }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(top = spacing.small),
                            verticalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Text(
                                text = "自动感知本地配置文件，一键开关安全注入本工具服务（严格仅操作 ui-forge 单一服务项，其余配置与注释零破坏）：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = spacing.extraSmall)
                            )

                            // 2 列 Bento 网格排布
                            val rows = clientsStatus.chunked(2)
                            rows.forEach { rowItems ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                                ) {
                                    rowItems.forEach { status ->
                                        ClientBentoCard(
                                            status = status,
                                            onToggle = { isChecked ->
                                                val ok = McpClientConfigManager.toggleClientConfig(
                                                    clientType = status.clientType,
                                                    enable = isChecked,
                                                    serverUrl = currentUrl
                                                )
                                                if (ok) {
                                                    Toast.show(
                                                        if (isChecked) "已将 MCP 服务注入 ${status.name}" else "已从 ${status.name} 中安全移除",
                                                        ToastType.SUCCESS
                                                    )
                                                    refreshClients()
                                                } else {
                                                    Toast.show("更新 ${status.name} 配置文件失败", ToastType.ERROR)
                                                }
                                            },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    // 奇数项时补位占位
                                    if (rowItems.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    // ══════════════════════════════════════════════════════════
                    // 功能块 3：手动高级配置代码 (可折叠，默认收起)
                    // ══════════════════════════════════════════════════════════
                    CollapsibleSectionCard(
                        icon = Icons.Default.Code,
                        title = "手动高级配置代码 (mcpServers JSON)",
                        isExpanded = isJsonSnippetExpanded,
                        onToggle = { isJsonSnippetExpanded = !isJsonSnippetExpanded },
                        badge = {
                            Text(
                                text = if (isJsonSnippetExpanded) "点击收起" else "备用查看",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = spacing.small)) {
                            Text(
                                text = "若您使用的是其他支持 MCP 协议的客户端，可手动复制以下 JSON 代码片段至其配置文件中：",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = spacing.small)
                            )

                            AppMarkdownCodeBlock(
                                code = clientConfigJson,
                                language = "json",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                VerticalScrollbarAdapter(
                    scrollState = contentScrollState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                )
            }
        }
    }
}
}
