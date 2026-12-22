package com.uiforge.ui.dialog.system

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import uiforge.composeapp.generated.resources.Res
import uiforge.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource
import com.uiforge.service.mcp.McpInteractionBridge
import com.uiforge.service.mcp.McpInteractionRequest
import com.uiforge.ui.common.VerticalScrollbarAdapter
import com.uiforge.ui.component.ToastType
import com.uiforge.ui.component.dialog.AppDraggableAlertDialog
import com.uiforge.ui.component.markdown.AppMarkdown
import com.uiforge.ui.theme.LocalAppSpacing
import com.uiforge.utils.Toast
import kotlinx.coroutines.launch

/**
 * MCP 交互宿主 Composable (挂载于 App 根组合)
 * 监听 MCP 双向请求流并渲染相应的确认与抉择弹窗
 */
@Composable
fun McpInteractionHost(
    bridge: McpInteractionBridge = McpInteractionBridge
) {
    var pendingConfirmation by remember { mutableStateOf<McpInteractionRequest.Confirmation?>(null) }
    var pendingChoice by remember { mutableStateOf<McpInteractionRequest.Choice?>(null) }
    var pendingQuestion by remember { mutableStateOf<McpInteractionRequest.Question?>(null) }
    var selectedChoiceIndex by remember { mutableStateOf<Int?>(null) }
    val coroutineScope = rememberCoroutineScope()

    val activeDecision by bridge.activeDecision.collectAsState()

    DisposableEffect(Unit) {
        bridge.setHostActive(true)
        onDispose {
            bridge.setHostActive(false)
        }
    }

    LaunchedEffect(activeDecision) {
        when (val decision = activeDecision) {
            is McpInteractionRequest.Confirmation -> {
                pendingConfirmation = decision
                pendingChoice = null
                selectedChoiceIndex = null
                pendingQuestion = null
            }
            is McpInteractionRequest.Choice -> {
                pendingConfirmation = null
                if (pendingChoice?.id != decision.id) {
                    selectedChoiceIndex = null
                }
                pendingChoice = decision
                pendingQuestion = null
            }
            is McpInteractionRequest.Question -> {
                pendingConfirmation = null
                pendingChoice = null
                selectedChoiceIndex = null
                pendingQuestion = decision
            }
            null -> {
                pendingConfirmation = null
                pendingChoice = null
                selectedChoiceIndex = null
                pendingQuestion = null
            }
            else -> Unit
        }
    }

    LaunchedEffect(Unit) {
        bridge.requests.collect { req ->
            when (req) {
                is McpInteractionRequest.Notification -> {
                    val toastType = when (req.type.uppercase()) {
                        "SUCCESS" -> ToastType.SUCCESS
                        "ERROR" -> ToastType.ERROR
                        else -> ToastType.INFO
                    }
                    Toast.show(req.message, toastType, req.durationMillis)
                }
                is McpInteractionRequest.Confirmation -> {
                    pendingConfirmation = req
                }
                is McpInteractionRequest.Choice -> {
                    pendingChoice = req
                    selectedChoiceIndex = null
                }
                is McpInteractionRequest.Question -> {
                    pendingQuestion = req
                }
                is McpInteractionRequest.Dismiss -> {
                    if (pendingConfirmation?.id == req.id) {
                        pendingConfirmation = null
                    }
                    if (pendingChoice?.id == req.id) {
                        pendingChoice = null
                        selectedChoiceIndex = null
                    }
                    if (pendingQuestion?.id == req.id) {
                        pendingQuestion = null
                    }
                }
            }
        }
    }

    pendingConfirmation?.let { req ->
        var rememberChecked by remember(req.id) { mutableStateOf(false) }
        val lineCount = req.message.count { it == '\n' }
        val dialogWidth = when {
            "```" in req.message || req.message.length > 400 || lineCount >= 10 -> LocalAppSpacing.current.dialogLargeWidth
            req.message.length > 160 || lineCount >= 4 -> LocalAppSpacing.current.dialogMediumWidth
            else -> LocalAppSpacing.current.dialogConfirmWidth
        }
        AppDraggableAlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            showCloseButton = false,
            modifier = Modifier.width(dialogWidth),
            title = {
                Text(
                    text = req.title.ifBlank { stringResource(Res.string.mcp_interaction_badge) },
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                val scrollState = rememberScrollState()
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 520.dp)
                    ) {
                        SelectionContainer {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(scrollState)
                                    .padding(end = if (scrollState.maxValue > 0) 12.dp else 0.dp)
                            ) {
                                AppMarkdown(
                                    content = req.message,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        if (scrollState.maxValue > 0) {
                            VerticalScrollbarAdapter(
                                scrollState = scrollState,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .fillMaxHeight()
                            )
                        }
                    }
                    if (!req.rememberOptionLabel.isNullOrBlank()) {
                        HorizontalDivider(
                            modifier = Modifier.padding(top = LocalAppSpacing.current.small),
                            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { rememberChecked = !rememberChecked }
                                .padding(top = LocalAppSpacing.current.extraSmall),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = rememberChecked,
                                onCheckedChange = { rememberChecked = it }
                            )
                            Spacer(modifier = Modifier.width(LocalAppSpacing.current.extraSmall))
                            Text(
                                text = req.rememberOptionLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        coroutineScope.launch { bridge.completeConfirmation(req.id, true, rememberChecked) }
                        pendingConfirmation = null
                    },
                    colors = if (req.isDestructive) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors()
                    }
                ) {
                    Text(req.confirmText.ifBlank { stringResource(Res.string.mcp_confirm_default_allow) })
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch { bridge.completeConfirmation(req.id, false, false) }
                        pendingConfirmation = null
                    }
                ) {
                    Text(req.dismissText.ifBlank { stringResource(Res.string.mcp_confirm_default_deny) })
                }
            }
        )
    }

    pendingChoice?.let { req ->
        AppDraggableAlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            showCloseButton = false,
            modifier = Modifier.width(LocalAppSpacing.current.dialogMediumWidth),
            title = {
                Text(
                    text = req.title.ifBlank { stringResource(Res.string.mcp_choice_title_default) },
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (req.message.isNotBlank()) {
                        AppMarkdown(
                            content = req.message,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 12.dp)
                        )
                    }
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(req.options) { index, option ->
                            val isSelected = selectedChoiceIndex == index
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedChoiceIndex = index }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    RadioButton(
                                        selected = isSelected,
                                        onClick = { selectedChoiceIndex = index }
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = option,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosen = selectedChoiceIndex
                        if (chosen != null) {
                            coroutineScope.launch { bridge.completeChoice(req.id, chosen) }
                            pendingChoice = null
                        }
                    },
                    enabled = selectedChoiceIndex != null
                ) {
                    Text(stringResource(Res.string.mcp_choice_confirm_btn))
                }
            },
            dismissButton = if (req.allowCancel) {
                {
                    TextButton(
                        onClick = {
                            coroutineScope.launch { bridge.completeChoice(req.id, null) }
                            pendingChoice = null
                        }
                    ) {
                        Text(stringResource(Res.string.mcp_choice_cancel_btn))
                    }
                }
            } else null
        )
    }

    pendingQuestion?.let { req ->
        AskUserQuestionDialog(
            header = req.header,
            question = req.question,
            options = req.options,
            multiple = req.multiple,
            allowCustomAnswer = req.allowCustomAnswer,
            onAnswer = { answer ->
                coroutineScope.launch { bridge.completeQuestion(req.id, answer) }
                pendingQuestion = null
            },
            onCancel = {
                coroutineScope.launch { bridge.completeQuestion(req.id, null) }
                pendingQuestion = null
            }
        )
    }
}
