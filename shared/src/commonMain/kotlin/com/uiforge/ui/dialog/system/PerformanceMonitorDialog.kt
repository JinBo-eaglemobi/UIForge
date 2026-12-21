package com.uiforge.ui.dialog.system

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.service.PerformanceWindowController
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.dialog.system.component.PerformanceMonitorPanel
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing

/**
 * 性能与掉帧监控非桌面宿主回退弹窗
 * 当未处于桌面独立窗口托管环境（如 Web / Android 或无多窗能力宿主）时使用该模态可拖拽/可拉伸对话框展示监控面板。
 *
 * @param onDismiss 关闭弹窗回调
 */
@Composable
fun PerformanceMonitorDialog(
    onDismiss: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val canSwitchWindowMode by PerformanceWindowController.isDesktopPerfWindowHosted.collectAsState()
    val dialogState = rememberDraggableDialogState(
        resizable = true,
        cacheKey = "performance_monitor_dialog_v2",
        minWidth = 820.dp,
        minHeight = 560.dp,
        initialWidthRatio = 0.70f,
        initialHeightRatio = 0.80f
    )

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = dialogState
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = AppShapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = spacing.small
        ) {
            PerformanceMonitorPanel(
                headerDragModifier = Modifier.draggableDialogHandle(dialogState),
                isStandaloneWindow = false,
                canSwitchWindowMode = canSwitchWindowMode,
                onToggleWindowMode = { PerformanceWindowController.setUseStandaloneWindow(true) },
                onClose = onDismiss
            )
        }
    }
}
