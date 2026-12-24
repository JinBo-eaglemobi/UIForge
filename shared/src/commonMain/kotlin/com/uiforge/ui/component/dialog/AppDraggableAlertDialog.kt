package com.uiforge.ui.component.dialog

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.uiforge.ui.theme.AppShapes

/**
 * 通用可拖拽现代化警告/确认对话框。
 *
 * 100% 对齐 Material 3 [androidx.compose.material3.AlertDialog] 标准参数签名，
 * 内置 [AppDraggableDialog] 视口安全防丢夹具、标题栏拖拽抓手与双击居中复位能力，
 * 可直接平替系统原生的 AlertDialog。
 *
 * @param onDismissRequest 关闭对话框请求
 * @param confirmButton 确认操作按钮
 * @param modifier 弹窗修饰符
 * @param dismissButton 取消/关闭按钮插槽
 * @param icon 顶部图标插槽
 * @param title 标题插槽
 * @param text 正文内容插槽
 * @param shape 弹窗外框圆角
 * @param containerColor 背景色
 * @param tonalElevation 拟物海拔高度
 * @param properties 弹窗平台属性（默认允许外部点击与 ESC 关闭，强制决策场景可按需覆写）
 * @param showCloseButton 是否显示右上角关闭按钮（默认隐藏）
 * @param showScrim 是否显示模态背景遮罩（默认 true；设 false 时切换为无遮罩 Popup 浮层）
 */
@Composable
fun AppDraggableAlertDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: @Composable (() -> Unit)? = null,
    icon: @Composable (() -> Unit)? = null,
    title: @Composable (() -> Unit)? = null,
    text: @Composable (() -> Unit)? = null,
    shape: Shape = RoundedCornerShape(16.dp),
    containerColor: Color = MaterialTheme.colorScheme.surface,
    tonalElevation: Dp = 0.dp,
    properties: DialogProperties = DialogProperties(
        usePlatformDefaultWidth = false,
        dismissOnBackPress = true,
        dismissOnClickOutside = true
    ),
    showCloseButton: Boolean = false,
    showScrim: Boolean = true
) {
    val draggableState = rememberDraggableDialogState()

    AppDraggableDialog(
        onDismissRequest = onDismissRequest,
        state = draggableState,
        properties = properties,
        showScrim = showScrim
    ) {
        Surface(
            modifier = modifier.widthIn(min = 320.dp),
            shape = shape,
            color = containerColor,
            tonalElevation = tonalElevation,
            shadowElevation = 24.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        ) {
            Column(
                modifier = Modifier.fillMaxWidth()
            ) {
                // 1. 顶部与标题栏区域（从弹窗最顶边到标题下沿整体挂载拖拽抓手与双击居中复位，标题统一居中）
                if (title != null || icon != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggableDialogHandle(draggableState)
                            .padding(start = 20.dp, top = 20.dp, end = 20.dp, bottom = 16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .align(Alignment.Center)
                                .fillMaxWidth()
                                .padding(horizontal = if (showCloseButton) 40.dp else 0.dp)
                        ) {
                            if (icon != null) {
                                Box(modifier = Modifier.padding(end = 12.dp)) {
                                    icon()
                                }
                            }
                            if (title != null) {
                                ProvideTextStyle(
                                    value = MaterialTheme.typography.titleLarge.copy(
                                        textAlign = TextAlign.Center
                                    )
                                ) {
                                    title()
                                }
                            }
                        }

                        // 右上角轻量快速关闭按钮
                        if (showCloseButton) {
                            IconButton(
                                onClick = onDismissRequest,
                                modifier = Modifier.align(Alignment.CenterEnd)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    // 无标题场景下保留顶部 20dp 可拖拽抓手条
                    Spacer(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .draggableDialogHandle(draggableState)
                    )
                }

                // 2. 正文内容区域
                if (text != null) {
                    Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
                        ProvideTextStyle(value = MaterialTheme.typography.bodyMedium) {
                            text()
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }

                // 3. 底部操作按钮栏
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (dismissButton != null) {
                        dismissButton()
                        Spacer(modifier = Modifier.width(8.dp))
                    }
                    confirmButton()
                }
            }
        }
    }
}
