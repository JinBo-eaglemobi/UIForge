package com.uiforge.ui.component.chat.bubble

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.uiforge.getCurrentTimeMillis
import com.uiforge.getPlatform
import com.uiforge.service.ai.GoogleWebTranslateService
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.thinking_translate_failed_prefix
import uiforge.composeapp.generated.resources.thinking_translate_loading
import uiforge.composeapp.generated.resources.thinking_translate_open_browser
import uiforge.composeapp.generated.resources.thinking_translate_original_tip
import uiforge.composeapp.generated.resources.thinking_translate_show_original
import uiforge.composeapp.generated.resources.thinking_translate_tip
import uiforge.composeapp.generated.resources.thinking_translate_to_current
import kotlin.math.roundToInt

/**
 * 模型真实思考思维链折叠与微光脉冲动效卡片 (一文件一 Composable)
 *
 * 核心特性：
 * 1. 去伪存真：仅真实呈现大模型输出的明文思考过程 (thought_summary)，绝不凭空拼凑伪造凭据；
 * 2. 思考中状态：呈现微光呼吸脉冲动画 (0.35f ~ 0.9f) 与毫秒级秒表计时，提供实时推理反馈；
 * 3. 思考完成状态：转为淡雅高阶卡片，呈现“查看/收起深度思考过程”标签及推理耗时（秒），支持折叠与一键复制思维链；
 * 4. 严格遵循 Design Tokens 与 UI/UX 人机工程学规范 (折叠触发条 ≥ 36dp，复制按钮 ≥ 28dp)。
 */
@Composable
fun ThinkingProcessCard(
    thought: String,
    isThinking: Boolean = false,
    durationMs: Long? = null,
    cardKey: String = "default",
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val coroutineScope = rememberCoroutineScope()
    var isExpanded by remember(cardKey) { mutableStateOf(false) }

    val hasThoughtContent = thought.isNotBlank()
    val currentLangCode = Locale.current.language
    val shouldShowTranslate = remember(thought, isThinking, currentLangCode) {
        !isThinking && hasThoughtContent && GoogleWebTranslateService.shouldShowTranslateButton(
            text = thought,
            targetLangCode = currentLangCode
        )
    }

    var translatedText by remember(cardKey, thought, currentLangCode) {
        mutableStateOf(
            if (shouldShowTranslate) GoogleWebTranslateService.getCachedTranslation(thought, currentLangCode) else null
        )
    }
    var isShowingTranslation by remember(cardKey, thought, currentLangCode) { mutableStateOf(false) }
    var isTranslating by remember(cardKey, thought, currentLangCode) { mutableStateOf(false) }
    var translateError by remember(cardKey, thought, currentLangCode) { mutableStateOf<String?>(null) }

    val translateLabel = stringResource(Res.string.thinking_translate_to_current)
    val showOriginalLabel = stringResource(Res.string.thinking_translate_show_original)
    val translatingLabel = stringResource(Res.string.thinking_translate_loading)
    val translateTip = stringResource(Res.string.thinking_translate_tip)
    val originalTip = stringResource(Res.string.thinking_translate_original_tip)
    val translateFailedPrefix = stringResource(Res.string.thinking_translate_failed_prefix)
    val openBrowserLabel = stringResource(Res.string.thinking_translate_open_browser)

    fun onToggleTranslate() {
        if (isTranslating) return
        if (isShowingTranslation) {
            isShowingTranslation = false
            return
        }
        isExpanded = true
        val existing = translatedText ?: GoogleWebTranslateService.getCachedTranslation(thought, currentLangCode)
        if (existing != null) {
            translatedText = existing
            translateError = null
            isShowingTranslation = true
            return
        }
        isTranslating = true
        translateError = null
        coroutineScope.launch {
            val result = GoogleWebTranslateService.translate(thought, currentLangCode)
            isTranslating = false
            result.onSuccess { translated ->
                translatedText = translated
                translateError = null
                isShowingTranslation = true
            }.onFailure { err ->
                translateError = err.message ?: err::class.simpleName ?: "Unknown error"
            }
        }
    }

    // 顶栏标题统一为短标题
    val headerTitle = "思考"

    // 思考中秒表计时器
    var elapsedSeconds by remember { mutableStateOf(0f) }
    LaunchedEffect(isThinking) {
        if (isThinking) {
            val startTime = getCurrentTimeMillis()
            while (isActive) {
                delay(100L)
                val current = getCurrentTimeMillis()
                elapsedSeconds = (current - startTime) / 1000f
            }
        }
    }

    // 微光呼吸脉冲动画 (仅在 isThinking = true 时启动)
    val infiniteTransition = rememberInfiniteTransition(label = "ThinkingPulseTransition")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ThinkingPulseAlpha"
    )

    val effectiveAlpha = if (isThinking) pulseAlpha else 1f
    val borderColor = if (isThinking) {
        MaterialTheme.colorScheme.selectedBorder.copy(alpha = pulseAlpha)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
    }
    val containerColor = if (isThinking) {
        MaterialTheme.colorScheme.selectedBackground
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.45f)
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = spacing.medium, vertical = spacing.small)) {
            // 顶栏操作与状态行 (通过 DisableSelection 阻断外层划选光标侵入；触发条热区 ≥ 36dp)
            DisableSelection {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 36.dp)
                        .clickable(enabled = hasThoughtContent) { isExpanded = !isExpanded },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isThinking) {
                        Icon(
                            Icons.Default.Psychology,
                            contentDescription = "思考中",
                            modifier = Modifier.size(16.dp).alpha(effectiveAlpha),
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    } else {
                        Icon(
                            Icons.Default.Lightbulb,
                            contentDescription = "已完成思考",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                    }

                    Spacer(Modifier.width(spacing.small))

                    Text(
                        text = headerTitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    // 耗时与字符数摘要指示器
                    val displayTime = when {
                        isThinking -> "${((elapsedSeconds * 10).roundToInt() / 10f)}s"
                        durationMs != null -> "${((durationMs / 100f).roundToInt() / 10f)}s"
                        else -> null
                    }
                    if (displayTime != null) {
                        Spacer(Modifier.width(spacing.extraSmall))
                        Text(
                            text = "· $displayTime",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }
                    if (hasThoughtContent) {
                        Spacer(Modifier.width(spacing.extraSmall))
                        Text(
                            text = "· ${thought.length} 字",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                        )
                    }

                    Spacer(Modifier.weight(1f))

                    if (shouldShowTranslate) {
                        AppButton(
                            onClick = ::onToggleTranslate,
                            text = when {
                                isTranslating -> translatingLabel
                                isShowingTranslation -> showOriginalLabel
                                else -> translateLabel
                            },
                            tier = AppButtonTier.COMPACT,
                            variant = AppButtonVariant.GHOST,
                            icon = Icons.Default.Language,
                            tooltip = if (isShowingTranslation) originalTip else translateTip,
                            isLoading = isTranslating
                        )
                        Spacer(Modifier.width(spacing.extraSmall))
                    }

                    if (hasThoughtContent) {
                        Icon(
                            if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = if (isExpanded) "折叠" else "展开",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 展开后的思维链详情区：仅真实呈现大模型输出的真实明文思维链（或按需切换的译文）
            AnimatedVisibility(visible = isExpanded && hasThoughtContent) {
                Column(modifier = Modifier.padding(top = spacing.small)) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f),
                        thickness = 1.dp
                    )
                    if (translateError != null && !isShowingTranslation) {
                        Spacer(Modifier.height(spacing.extraSmall))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(spacing.small)
                        ) {
                            Text(
                                text = "$translateFailedPrefix$translateError",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.weight(1f)
                            )
                            AppButton(
                                onClick = {
                                    getPlatform().openInBrowser(
                                        GoogleWebTranslateService.buildWebTranslateUrl(thought, currentLangCode)
                                    )
                                },
                                text = openBrowserLabel,
                                tier = AppButtonTier.COMPACT,
                                variant = AppButtonVariant.OUTLINED
                            )
                        }
                    }
                    Spacer(Modifier.height(spacing.extraSmall))

                    val displayContent = if (isShowingTranslation && translatedText != null) {
                        translatedText!!
                    } else {
                        thought
                    }
                    AppMarkdown(
                        content = displayContent,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}
