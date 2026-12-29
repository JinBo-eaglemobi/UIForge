package com.uiforge.ui.dialog.system.settings

import androidx.compose.ui.unit.dp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.uiforge.service.cert.createLocalSslCertBridge
import com.uiforge.service.game.PreviewNetworkInterfaceInfo
import com.uiforge.service.game.createPreviewServerBridge
import com.uiforge.service.mcp.PreviewRuntimeRegistry
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.dialog.system.settings.component.CrossNetworkAccessGuideCard
import com.uiforge.ui.dialog.system.settings.component.PreviewServerConfigCard
import com.uiforge.ui.dialog.system.settings.component.SslCertManagerCard
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import com.uiforge.viewmodel.AppSettingsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 预览服务与本地 SSL 证书设置面板 (ServerAndCertSettings)。
 *
 * 整合预览服务器网络参数配置、本地自签 SSL/CA 证书全生命周期与跨设备网络访问方案指引。
 *
 * @param globalState 全局状态管理对象，提供预览服务器网络开关与默认端口
 * @param settingsViewModel 设置中心业务视图模型，负责网络配置持久化
 * @param modifier 外部排版修饰符
 */
@Composable
fun ServerAndCertSettings(
    globalState: AppGlobalState,
    settingsViewModel: AppSettingsViewModel,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val serverBridge = remember { createPreviewServerBridge() }
    val certBridge = remember { createLocalSslCertBridge() }
    val snapshot by PreviewRuntimeRegistry.snapshot.collectAsState()
    val scope = rememberCoroutineScope()

    var allowLan by remember { mutableStateOf(globalState.previewServerAllowLan) }
    var autoStart by remember { mutableStateOf(globalState.previewServerAutoStart) }
    var httpPortText by remember { mutableStateOf(globalState.previewServerHttpPort.toString()) }
    var httpsPortText by remember { mutableStateOf(globalState.previewServerHttpsPort.toString()) }
    var networkEntries by remember { mutableStateOf<List<PreviewNetworkInterfaceInfo>>(emptyList()) }
    val lanAddresses = remember(networkEntries) { networkEntries.map { it.ip } }

    val applySuccessToast = stringResource(Res.string.server_settings_apply_success)
    val startSuccessToast = stringResource(Res.string.server_settings_start_success)
    val stopSuccessToast = stringResource(Res.string.server_settings_stop_success)
    val lanRefreshedToast = stringResource(Res.string.server_settings_lan_ips_refreshed)

    fun refreshLanIps(showToast: Boolean = false) {
        networkEntries = serverBridge.getLocalNetworkEntries()
        if (showToast) {
            Toast.show(lanRefreshedToast, ToastType.INFO)
        }
    }

    LaunchedEffect(Unit) {
        refreshLanIps(showToast = false)
        val config = settingsViewModel.loadPreviewServerConfig()
        allowLan = config.allowLan
        httpPortText = config.httpPort.toString()
        httpsPortText = config.httpsPort.toString()
        autoStart = config.autoStart
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val scrollState = rememberScrollState()
        val hasBoundedHeight = maxHeight < Dp.Infinity

        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (hasBoundedHeight) Modifier.verticalScroll(scrollState) else Modifier)
                .padding(end = if (hasBoundedHeight) spacing.small else 0.dp),
            verticalArrangement = Arrangement.spacedBy(spacing.medium)
        ) {
            // 1. 预览服务与局域网网络配置卡片
            PreviewServerConfigCard(
                allowLan = allowLan,
                onAllowLanChange = { allowLan = it },
                autoStart = autoStart,
                onAutoStartChange = { enabled -> autoStart = enabled },
                httpPortText = httpPortText,
                onHttpPortTextChange = { httpPortText = it },
                httpsPortText = httpsPortText,
                onHttpsPortTextChange = { httpsPortText = it },
                snapshot = snapshot,
                networkEntries = networkEntries,
                onRefreshLanIps = { refreshLanIps(showToast = true) },
                onSaveAndApply = {
                    val httpPort = httpPortText.trim().toIntOrNull()?.coerceIn(0, 65535) ?: 0
                    val httpsPort = httpsPortText.trim().toIntOrNull()?.coerceIn(0, 65535) ?: 0
                    settingsViewModel.updatePreviewServerConfig(allowLan, httpPort, httpsPort, autoStart)
                    serverBridge.applyConfig(allowLan, httpPort, httpsPort, restartIfRunning = true)
                    Toast.show(applySuccessToast)
                },
                onStartServer = {
                    val httpPort = httpPortText.trim().toIntOrNull()?.coerceIn(0, 65535) ?: 0
                    val httpsPort = httpsPortText.trim().toIntOrNull()?.coerceIn(0, 65535) ?: 0
                    scope.launch(Dispatchers.Default) {
                        settingsViewModel.updatePreviewServerConfig(allowLan, httpPort, httpsPort, autoStart)
                        serverBridge.startServers(allowLan, httpPort, httpsPort)
                        Toast.show(startSuccessToast, ToastType.SUCCESS)
                    }
                },
                onStopServer = {
                    scope.launch(Dispatchers.Default) {
                        serverBridge.stopServers()
                        Toast.show(stopSuccessToast, ToastType.INFO)
                    }
                },
                onRestartServer = {
                    scope.launch(Dispatchers.Default) {
                        serverBridge.restartRunningServers()
                        Toast.show(applySuccessToast)
                    }
                }
            )

            // 2. 本地自签 SSL/CA 证书管理卡片
            SslCertManagerCard(
                lanAddresses = lanAddresses,
                onCertChanged = {
                    refreshLanIps(showToast = false)
                }
            )

            // 3. 跨设备网络访问指引卡片
            CrossNetworkAccessGuideCard(
                rootCaPemPath = certBridge.getRootCaPemPath(),
                lanAddresses = lanAddresses,
                activeHttpPort = snapshot.httpPort,
                activeHttpsPort = snapshot.httpsPort,
                onOpenCertDirectory = {
                    certBridge.openCertDirectory()
                }
            )
        }

        if (hasBoundedHeight) {
            VerticalScrollbarAdapter(
                modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight(),
                scrollState = scrollState
            )
        }
    }
}
