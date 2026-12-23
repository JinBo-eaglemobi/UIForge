package com.uiforge.ui.uistudio.dialog.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 本地 HTTPS 证书一键静默自动安装进度弹窗。
 *
 * 在证书签发与各端信任库安装过程中展示不可关闭的模态进度条，反馈实时执行步骤与日志文案。
 *
 * @param step 当前执行步骤序号（1-based）
 * @param totalSteps 总步骤数
 * @param message 当前步骤状态或反馈描述
 * @param modifier 外部修饰符
 */
@Composable
fun CertInstallProgressDialog(
    step: Int,
    totalSteps: Int,
    message: String,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val theme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography

    AppDraggableAlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        dismissButton = null,
        modifier = modifier.width(spacing.dialogAlertWidth),
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(spacing.small)
            ) {
                Icon(
                    imageVector = Icons.Default.Security,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(spacing.large)
                )
                Text(
                    text = stringResource(Res.string.https_auto_install_progress_title),
                    style = typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(spacing.medium)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(spacing.small)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(spacing.iconStandardSize),
                        strokeWidth = 2.dp
                    )
                    Text(
                        text = message,
                        style = typography.bodyMedium,
                        color = theme.onSurface
                    )
                }

                LinearProgressIndicator(
                    progress = { (step.toFloat() / totalSteps.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = stringResource(Res.string.https_auto_install_progress_step, step, totalSteps),
                    style = typography.labelSmall,
                    color = theme.onSurfaceVariant
                )
            }
        }
    )
}
