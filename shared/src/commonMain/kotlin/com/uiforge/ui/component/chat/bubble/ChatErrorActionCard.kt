package com.uiforge.ui.component.chat.bubble

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.extend.rememberClipboardAction
import com.uiforge.service.chat.ChatErrorRecoveryPolicy
import com.uiforge.service.chat.ClassifiedChatError
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.markdown.AppMarkdownCodeBlock
import com.uiforge.ui.theme.LocalAppSpacing
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.chat_error_continue_execution

/**
 * AI 异常诊断错误提示卡片 (一文件一 Composable)
 *
 * 核心特性：
 * 1. 结构化呈现异常标题与人类可读的友好排查建议，支持文本自由划选复制；
 * 2. 标题行内置一键复制完整错误日志按钮；
 * 3. 原始异常报文支持折叠/展开与代码块高亮呈现，遵循 UI/UX 人机工程学设计规范。
 */
@Composable
fun ChatErrorActionCard(
    classifiedError: ClassifiedChatError,
    hasRecoverableContext: Boolean = false,
    onContinueExecution: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val copy = rememberClipboardAction()
    var isRawDetailExpanded by remember { mutableStateOf(false) }
    val decision = remember(classifiedError, hasRecoverableContext) {
        ChatErrorRecoveryPolicy.decide(classifiedError, hasRecoverableContext)
    }

    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(spacing.medium)) {
            // 1. 标题行（含复制错误日志按钮）
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.ErrorOutline,
                    contentDescription = "错误提示",
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(spacing.small))
                Text(
                    text = classifiedError.friendlyTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.weight(1f))
                AppIconButton(
                    onClick = {
                        copy(classifiedError.originalMessage, "错误信息已复制到剪贴板")
                    },
                    imageVector = Icons.Default.ContentCopy,
                    contentDescription = "复制错误",
                    tooltip = "复制完整错误日志",
                    tier = AppIconButtonTier.COMPACT,
                    variant = AppIconButtonVariant.GHOST,
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                )
            }

            Spacer(Modifier.height(spacing.extraSmall))

            // 2. 友好建议
            SelectionContainer {
                Text(
                    text = classifiedError.friendlyAdvice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                )
            }

            // 醒目的开发者提示条 (未识别服务端错误码时展示)
            if (decision.developerCodeNote != null) {
                Spacer(Modifier.height(spacing.extraSmall))
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = spacing.small, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SelectionContainer {
                            Text(
                                text = decision.developerCodeNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            // 差异化恢复排查建议
            if (decision.recoveryHint.isNotBlank()) {
                Spacer(Modifier.height(spacing.extraSmall))
                SelectionContainer {
                    Text(
                        text = decision.recoveryHint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                    )
                }
            }

            // 继续执行按钮 (当具备可恢复上下文且策略允许时展示)
            if (decision.canContinueExecution && onContinueExecution != null) {
                Spacer(Modifier.height(spacing.small))
                AppButton(
                    onClick = onContinueExecution,
                    text = stringResource(Res.string.chat_error_continue_execution),
                    tier = AppButtonTier.COMPACT
                )
            }

            Spacer(Modifier.height(spacing.small))

            // 3. 原始异常堆栈/报文折叠面板
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { isRawDetailExpanded = !isRawDetailExpanded },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isRawDetailExpanded) "收起原始错误信息" else "展开原始错误诊断信息",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    if (isRawDetailExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f)
                )
            }

            AnimatedVisibility(visible = isRawDetailExpanded) {
                val rawErr = classifiedError.originalMessage
                val errLang = remember(rawErr) {
                    val t = rawErr.trim()
                    if ((t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))) "json" else "text"
                }
                Column(modifier = Modifier.padding(top = spacing.extraSmall)) {
                    AppMarkdownCodeBlock(
                        code = rawErr,
                        language = errLang,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
