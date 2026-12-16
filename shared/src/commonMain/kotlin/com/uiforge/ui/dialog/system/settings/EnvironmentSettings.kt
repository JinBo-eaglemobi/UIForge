package com.uiforge.ui.dialog.system.settings

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import uiforge.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.SelectAllOutlinedTextField
import com.uiforge.ui.dialog.system.settings.component.EnvironmentCoreItemCard
import com.uiforge.ui.dialog.system.settings.component.EnvironmentMarketPackageCard
import com.uiforge.ui.dialog.system.settings.component.EnvironmentPipPackageCard
import com.uiforge.ui.dialog.system.settings.component.SettingSectionCard
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.success

/**
 * 环境依赖与 Python 包管理设置区块 (工业流线风格重塑版)。
 *
 * 包含三大 Tab：
 * - Tab 0: 核心运行时与依赖检查 (Python/Rembg/Pillow/ONNX，日志折叠与一键安装)；
 * - Tab 1: Python 本地包管理 (批量卸载/更新、全选、实时命令终端日志流)；
 * - Tab 2: 云端探索市场 (全网 PyPI 搜索、排行榜自适应 Bento 网格卡片、分页)。
 */
@Composable
fun EnvironmentSettings(
    envViewModel: com.uiforge.viewmodel.AppEnvViewModel
) {
    val status by envViewModel.status.collectAsState()
    val pipPackages by envViewModel.pipPackages.collectAsState()
    val isPipLoading by envViewModel.isPipLoading.collectAsState()
    val pipLogs by envViewModel.pipLogs.collectAsState()
    val isPipActionInProgress by envViewModel.isPipActionInProgress.collectAsState()
    val searchResult by envViewModel.searchResult.collectAsState()
    val isSearching by envViewModel.isSearching.collectAsState()
    val topMarketPackages by envViewModel.topMarketPackages.collectAsState()
    val isMarketLoading by envViewModel.isMarketLoading.collectAsState()
    val marketPage by envViewModel.marketPage.collectAsState()

    var envTab by remember { mutableStateOf(0) }
    val collapsedLogItems = remember { mutableStateMapOf<String, Boolean>() }
    val spacing = LocalAppSpacing.current

    // ── 1. 顶部分段器 (32dp 工业流线胶囊) ──
    Surface(
        modifier = Modifier.fillMaxWidth().height(36.dp),
        shape = AppShapes.small,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
        border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf("核心依赖", "本地扩展管理", "云端探索市场").forEachIndexed { index, title ->
                val isSelected = envTab == index
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(AppShapes.small)
                        .background(if (isSelected) MaterialTheme.colorScheme.selectedBackground else Color.Transparent)
                        .clickable {
                            envTab = index
                            if (index == 2 && topMarketPackages.isEmpty()) envViewModel.loadMarketPage(0)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    Spacer(Modifier.height(spacing.small))

    // ── 2. Tab 分页内容呈现 ──
    when (envTab) {
        0 -> {
            // Tab 0: 核心依赖检查
            val itemsWithOutput = status.items.filter {
                it.isInstalling || it.installLogs.isNotEmpty() || it.lastError != null
            }
            val allOutputCollapsed = itemsWithOutput.isNotEmpty() && itemsWithOutput.all {
                collapsedLogItems[it.name] == true
            }

            SettingSectionCard(
                title = stringResource(Res.string.env_python_check_title),
                actions = {
                    if (itemsWithOutput.size >= 2) {
                        AppIconButton(
                            imageVector = if (allOutputCollapsed) Icons.Default.UnfoldMore else Icons.Default.UnfoldLess,
                            tier = AppIconButtonTier.COMPACT,
                            variant = AppIconButtonVariant.GHOST,
                            tooltip = stringResource(
                                if (allOutputCollapsed) Res.string.env_log_expand_all_tip else Res.string.env_log_collapse_all_tip
                            ),
                            onClick = {
                                val targetCollapsed = !allOutputCollapsed
                                itemsWithOutput.forEach { item ->
                                    collapsedLogItems[item.name] = targetCollapsed
                                }
                            }
                        )
                    }
                    AppButton(
                        text = stringResource(Res.string.env_action_check),
                        icon = Icons.Default.Refresh,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.TONAL,
                        isLoading = status.isChecking,
                        onClick = { envViewModel.checkEnvironment() }
                    )
                }
            ) {
                status.items.forEach { item ->
                    val hasOutputPanel = item.isInstalling || item.installLogs.isNotEmpty() || item.lastError != null
                    val isLogCollapsed = collapsedLogItems[item.name] == true

                    LaunchedEffect(hasOutputPanel, item.isInstalling) {
                        if (!hasOutputPanel) {
                            collapsedLogItems.remove(item.name)
                        } else if (item.isInstalling) {
                            collapsedLogItems[item.name] = false
                        }
                    }

                    EnvironmentCoreItemCard(
                        item = item,
                        isLogCollapsed = isLogCollapsed,
                        onToggleLog = { collapsedLogItems[item.name] = !isLogCollapsed },
                        onInstall = { envViewModel.installEnvironmentItem(item.name) },
                        onUninstall = { envViewModel.uninstallEnvironmentItem(item.name) },
                        onClearLogs = {
                            collapsedLogItems.remove(item.name)
                            envViewModel.clearEnvironmentLogs(item.name)
                        }
                    )
                }

                if (status.items.any { it.name == "python" && !it.isInstalled }) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.small,
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f))
                    ) {
                        Column(Modifier.padding(spacing.medium)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(spacing.small))
                                Text(
                                    text = stringResource(Res.string.env_error_missing_python),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            Spacer(Modifier.height(spacing.small))
                            AppButton(
                                text = stringResource(Res.string.env_action_install),
                                icon = Icons.Default.Download,
                                tier = AppButtonTier.STANDARD,
                                variant = AppButtonVariant.DESTRUCTIVE,
                                onClick = { envViewModel.installEnvironmentItem("python") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        }

        1 -> {
            // Tab 1: Python 本地包管理
            var selectedPackages by remember { mutableStateOf(setOf<String>()) }

            SettingSectionCard(
                title = "Python 本地包管理",
                actions = {
                    if (selectedPackages.isNotEmpty()) {
                        AppButton(
                            text = "卸载已选 (${selectedPackages.size})",
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.DESTRUCTIVE_OUTLINED,
                            enabled = !isPipActionInProgress,
                            onClick = {
                                envViewModel.batchUninstallPipPackages(selectedPackages.toList())
                                selectedPackages = emptySet()
                            }
                        )
                        AppButton(
                            text = "更新已选 (${selectedPackages.size})",
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.PRIMARY,
                            enabled = !isPipActionInProgress,
                            onClick = {
                                envViewModel.batchInstallPipPackages(selectedPackages.toList())
                                selectedPackages = emptySet()
                            }
                        )
                    }
                    AppButton(
                        text = "刷新",
                        icon = Icons.Default.Refresh,
                        tier = AppButtonTier.COMPACT,
                        variant = AppButtonVariant.TONAL,
                        isLoading = isPipLoading,
                        enabled = !isPipActionInProgress,
                        onClick = { envViewModel.checkEnvironment() }
                    )
                }
            ) {
                if (isPipActionInProgress && pipLogs.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 120.dp, max = 220.dp),
                        shape = AppShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.success.copy(alpha = 0.35f))
                    ) {
                        val logScroll = rememberScrollState()
                        Text(
                            text = pipLogs.joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.success,
                            modifier = Modifier.verticalScroll(logScroll).padding(spacing.small)
                        )
                        LaunchedEffect(pipLogs.size) { logScroll.animateScrollTo(logScroll.maxValue) }
                    }
                }

                if (pipPackages.isEmpty() && !isPipLoading) {
                    Text("没有检测到 Python 环境或没有安装包。", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                } else {
                    val installed = pipPackages.filter { it.isInstalled }
                    if (installed.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "已安装的包 (${installed.size})",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(onClick = {
                                selectedPackages = if (selectedPackages.containsAll(installed.map { it.name })) emptySet()
                                else selectedPackages + installed.map { it.name }
                            }) {
                                Text(if (selectedPackages.containsAll(installed.map { it.name })) "全不选" else "全选", style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                            installed.forEach { pkg ->
                                EnvironmentPipPackageCard(
                                    pkg = pkg,
                                    isSelected = selectedPackages.contains(pkg.name),
                                    isActionInProgress = isPipActionInProgress,
                                    onToggleSelect = {
                                        selectedPackages = if (selectedPackages.contains(pkg.name)) selectedPackages - pkg.name else selectedPackages + pkg.name
                                    },
                                    onOpenHome = { envViewModel.openPackageHome(pkg.name) },
                                    onUpdate = { envViewModel.batchInstallPipPackages(listOf(pkg.name)) }
                                )
                            }
                        }
                    }
                }
            }
        }

        2 -> {
            // Tab 2: 云端探索市场
            var searchQuery by remember { mutableStateOf("") }
            var selectedPackages by remember { mutableStateOf(setOf<String>()) }

            SettingSectionCard(
                title = "探索 PyPI 扩展市场",
                actions = if (selectedPackages.isNotEmpty()) {
                    {
                        AppButton(
                            text = "安装已选 (${selectedPackages.size})",
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.PRIMARY,
                            enabled = !isPipActionInProgress,
                            onClick = {
                                envViewModel.batchInstallPipPackages(selectedPackages.toList())
                                selectedPackages = emptySet()
                            }
                        )
                    }
                } else {
                    null
                }
            ) {
                // 搜索栏
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    SelectAllOutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("搜索 PyPI 全网扩展包...", style = MaterialTheme.typography.bodySmall) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        onEnterConfirm = { envViewModel.searchPipPackage(searchQuery) }
                    )
                    if (searchQuery.isNotEmpty()) {
                        AppIconButton(
                            imageVector = Icons.Default.Clear,
                            tier = AppIconButtonTier.STANDARD,
                            variant = AppIconButtonVariant.GHOST,
                            tooltip = "清空搜索",
                            onClick = { searchQuery = ""; envViewModel.clearSearchResult() }
                        )
                    }
                    AppButton(
                        text = "搜索",
                        icon = Icons.AutoMirrored.Filled.ArrowForward,
                        tier = AppButtonTier.STANDARD,
                        variant = AppButtonVariant.PRIMARY,
                        isLoading = isSearching,
                        onClick = { envViewModel.searchPipPackage(searchQuery) }
                    )
                }

                val result = searchResult
                if (result != null) {
                    EnvironmentMarketPackageCard(
                        pkg = result,
                        isSelected = selectedPackages.contains(result.name),
                        isAlreadyInstalled = pipPackages.any { it.name.equals(result.name, ignoreCase = true) && it.isInstalled },
                        isActionInProgress = isPipActionInProgress,
                        onToggleSelect = {
                            selectedPackages = if (selectedPackages.contains(result.name)) selectedPackages - result.name else selectedPackages + result.name
                        },
                        onOpenHome = { envViewModel.openPackageHome(result.name) },
                        onInstallSingle = { envViewModel.batchInstallPipPackages(listOf(result.name)) }
                    )
                }

                if (isPipActionInProgress && pipLogs.isNotEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 180.dp),
                        shape = AppShapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        val logScroll = rememberScrollState()
                        Text(
                            text = pipLogs.joinToString("\n"),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = MaterialTheme.colorScheme.success,
                            modifier = Modifier.verticalScroll(logScroll).padding(spacing.small)
                        )
                        LaunchedEffect(pipLogs.size) { logScroll.animateScrollTo(logScroll.maxValue) }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("🔥 热门排行榜", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.extraSmall)) {
                        if (marketPage > 0) {
                            AppButton(
                                text = "上一页",
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.GHOST,
                                enabled = !isMarketLoading,
                                onClick = { envViewModel.loadMarketPage(marketPage - 1) }
                            )
                        }
                        Text("第 ${marketPage + 1} 页", style = MaterialTheme.typography.labelSmall)
                        AppButton(
                            text = "下一页",
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.GHOST,
                            enabled = !isMarketLoading,
                            onClick = { envViewModel.loadMarketPage(marketPage + 1) }
                        )
                    }
                }

                if (isMarketLoading) {
                    Box(Modifier.fillMaxWidth().padding(spacing.extraLarge), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(strokeWidth = 2.dp)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = 240.dp),
                        verticalArrangement = Arrangement.spacedBy(spacing.small),
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 280.dp, max = 540.dp)
                    ) {
                        items(topMarketPackages) { pkg ->
                            val isAlreadyInstalled = pipPackages.any { it.name.equals(pkg.name, ignoreCase = true) && it.isInstalled }
                            EnvironmentMarketPackageCard(
                                pkg = pkg,
                                isSelected = selectedPackages.contains(pkg.name),
                                isAlreadyInstalled = isAlreadyInstalled,
                                isActionInProgress = isPipActionInProgress,
                                onToggleSelect = {
                                    if (!isAlreadyInstalled) {
                                        selectedPackages = if (selectedPackages.contains(pkg.name)) selectedPackages - pkg.name else selectedPackages + pkg.name
                                    }
                                },
                                onOpenHome = { envViewModel.openPackageHome(pkg.name) },
                                onInstallSingle = { envViewModel.batchInstallPipPackages(listOf(pkg.name)) }
                            )
                        }
                    }
                }
            }
        }
    }
}
