package com.uiforge.ui.dialog.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uiforge.getPlatform
import com.uiforge.model.app.FullEnvironmentStatus
import com.uiforge.state.app.AppGlobalState
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.AppButton
import com.uiforge.ui.component.AppButtonTier
import com.uiforge.ui.component.AppButtonVariant
import com.uiforge.ui.component.AppIconButton
import com.uiforge.ui.component.AppIconButtonTier
import com.uiforge.ui.component.AppIconButtonVariant
import com.uiforge.ui.component.dialog.AppDraggableDialog
import com.uiforge.ui.component.dialog.draggableDialogHandle
import com.uiforge.ui.component.dialog.rememberDraggableDialogState
import com.uiforge.ui.theme.AppShapes
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.ui.theme.selectedBackground
import com.uiforge.ui.theme.selectedBorder
import com.uiforge.ui.theme.success
import com.uiforge.viewmodel.AppEnvViewModel
import com.uiforge.viewmodel.AppSettingsViewModel
import com.uiforge.viewmodel.AppViewModel
import org.jetbrains.compose.resources.stringResource
import uiforge.composeapp.generated.resources.*

/**
 * 首次启动新手引导全向导弹窗。
 *
 * 引导用户快速完成语言外观、工程存储目录、AI 与运行环境的初次初始化。
 */
@Composable
fun OnboardingWizardDialog(
    globalState: AppGlobalState,
    appViewModel: AppViewModel,
    settingsViewModel: AppSettingsViewModel,
    envViewModel: AppEnvViewModel,
    envStatus: FullEnvironmentStatus,
    onLanguageChanged: () -> Unit,
    onDismiss: () -> Unit,
    onFinishToCreateProject: () -> Unit,
    onFinishToLobby: () -> Unit
) {
    val spacing = LocalAppSpacing.current
    val isWeb = remember { getPlatform().name == "Web with Kotlin/JS" }
    val availableSteps = remember(isWeb) {
        if (isWeb) {
            listOf(OnboardingStep.WELCOME, OnboardingStep.AI_AND_ENV, OnboardingStep.READY)
        } else {
            OnboardingStep.entries.toList()
        }
    }

    var currentStep by remember { mutableStateOf(OnboardingStep.WELCOME) }

    val draggableState = rememberDraggableDialogState(
        resizable = true,
        cacheKey = "onboarding_wizard_v3",
        minWidth = 720.dp,
        minHeight = 560.dp,
        initialWidthRatio = 0.62f,
        initialHeightRatio = 0.78f
    )

    AppDraggableDialog(
        onDismissRequest = onDismiss,
        state = draggableState
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            shape = AppShapes.large,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 8.dp
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // 1. 顶部 Header (品牌图标 + 标题副标题 + 拖拽手柄 + 关闭按钮)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggableDialogHandle(draggableState)
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = AppShapes.small,
                            color = MaterialTheme.colorScheme.selectedBackground,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.selectedBorder),
                            modifier = Modifier.size(32.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(spacing.medium))
                        Column {
                            Text(
                                text = stringResource(Res.string.onboarding_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = stringResource(Res.string.onboarding_subtitle),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    AppIconButton(
                        imageVector = Icons.Default.Close,
                        onClick = onDismiss,
                        tier = AppIconButtonTier.STANDARD,
                        variant = AppIconButtonVariant.GHOST,
                        tooltip = "关闭"
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), thickness = 0.5.dp)

                // 2. 步骤条 (Stepper Bar)
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = spacing.large, vertical = spacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        availableSteps.forEachIndexed { index, step ->
                            val isCurrent = step == currentStep
                            val currentIndex = availableSteps.indexOf(currentStep)
                            val isCompleted = index < currentIndex
                            val stepNumber = index + 1

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(AppShapes.small)
                                    .clickable { currentStep = step }
                                    .padding(horizontal = spacing.small, vertical = spacing.extraSmall)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = when {
                                        isCompleted -> MaterialTheme.colorScheme.success.copy(alpha = 0.15f)
                                        isCurrent -> MaterialTheme.colorScheme.primary
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    border = BorderStroke(
                                        1.dp,
                                        when {
                                            isCompleted -> MaterialTheme.colorScheme.success
                                            isCurrent -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                        }
                                    ),
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (isCompleted) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.success,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "$stepNumber",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(spacing.small))
                                Text(
                                    text = when (step) {
                                        OnboardingStep.WELCOME -> "欢迎与外观"
                                        OnboardingStep.WORKSPACE -> "工程目录"
                                        OnboardingStep.AI_AND_ENV -> "AI 与环境"
                                        OnboardingStep.READY -> "就绪起航"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                    color = when {
                                        isCurrent -> MaterialTheme.colorScheme.primary
                                        isCompleted -> MaterialTheme.colorScheme.onSurface
                                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }

                            if (index < availableSteps.lastIndex) {
                                HorizontalDivider(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(horizontal = spacing.small),
                                    thickness = 1.dp,
                                    color = if (index < availableSteps.indexOf(currentStep)) {
                                        MaterialTheme.colorScheme.success.copy(alpha = 0.5f)
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)
                                    }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), thickness = 0.5.dp)

                // 3. 中间内容区 (带垂直滚动条与各步骤组件)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    val scrollState = rememberScrollState()

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .padding(spacing.large),
                        verticalArrangement = Arrangement.spacedBy(spacing.medium)
                    ) {
                        when (currentStep) {
                            OnboardingStep.WELCOME -> OnboardingWelcomeStep(
                                globalState = globalState,
                                appViewModel = appViewModel,
                                settingsViewModel = settingsViewModel,
                                onLanguageChanged = onLanguageChanged
                            )
                            OnboardingStep.WORKSPACE -> OnboardingWorkspaceStep(
                                globalState = globalState,
                                appViewModel = appViewModel,
                                settingsViewModel = settingsViewModel
                            )
                            OnboardingStep.AI_AND_ENV -> OnboardingAiEnvStep(
                                globalState = globalState,
                                appViewModel = appViewModel,
                                settingsViewModel = settingsViewModel,
                                envViewModel = envViewModel,
                                envStatus = envStatus
                            )
                            OnboardingStep.READY -> OnboardingReadyStep(
                                globalState = globalState,
                                envStatus = envStatus,
                                modifier = Modifier
                            )
                        }
                    }

                    VerticalScrollbarAdapter(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight(),
                        scrollState = scrollState
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f), thickness = 0.5.dp)

                // 4. 底部导航栏
                val currentIndex = availableSteps.indexOf(currentStep)
                val isFirstStep = currentIndex == 0
                val isLastStep = currentIndex == availableSteps.lastIndex

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = spacing.large, vertical = spacing.medium),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isLastStep) {
                        AppButton(
                            variant = AppButtonVariant.GHOST,
                            tier = AppButtonTier.STANDARD,
                            text = stringResource(Res.string.onboarding_skip),
                            onClick = onDismiss
                        )
                    } else {
                        Spacer(Modifier)
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(spacing.small),
                        verticalAlignment = Alignment.CenterVertically
                    ) {

                        if (!isFirstStep) {
                            AppButton(
                                variant = AppButtonVariant.OUTLINED,
                                tier = AppButtonTier.STANDARD,
                                text = "上一步",
                                onClick = {
                                    if (currentIndex > 0) {
                                        currentStep = availableSteps[currentIndex - 1]
                                    }
                                }
                            )
                        }

                        if (!isLastStep) {
                            AppButton(
                                variant = AppButtonVariant.PRIMARY,
                                tier = AppButtonTier.STANDARD,
                                text = "下一步",
                                onClick = {
                                    if (currentIndex < availableSteps.lastIndex) {
                                        currentStep = availableSteps[currentIndex + 1]
                                    }
                                }
                            )
                        } else {
                            AppButton(
                                variant = AppButtonVariant.OUTLINED,
                                tier = AppButtonTier.STANDARD,
                                text = "进入工程大厅",
                                onClick = onFinishToLobby
                            )
                            AppButton(
                                variant = AppButtonVariant.PRIMARY,
                                tier = AppButtonTier.STANDARD,
                                text = "创建第一个项目",
                                onClick = onFinishToCreateProject
                            )
                        }
                    }
                }
            }
        }
    }
}
