package com.uiforge.ui.settings.component

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.uiforge.ui.component.SelectAllOutlinedTextField

/**
 * Skiko 文本类属性输入控件。
 * 具备本地草稿态隔离、失焦/回车提交、格式合法性校验与错误提示展示能力。
 */
@Composable
fun SkikoTextSettingControl(
    value: String,
    placeholder: String,
    validator: (String) -> Boolean,
    invalidMessage: String,
    onCommit: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var draft by remember(value) { mutableStateOf(value) }
    var isError by remember { mutableStateOf(false) }

    LaunchedEffect(value) {
        draft = value
        isError = false
    }

    val commitAction: () -> Unit = {
        val trimmed = draft.trim()
        if (validator(trimmed)) {
            isError = false
            if (trimmed != value) {
                onCommit(trimmed)
            }
        } else {
            isError = true
        }
    }

    Column(modifier = modifier) {
        SelectAllOutlinedTextField(
            value = draft,
            onValueChange = { newText ->
                draft = newText
                if (isError && validator(newText.trim())) {
                    isError = false
                }
            },
            placeholder = {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodySmall.copy(
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.50f)
                    )
                )
            },
            isError = isError,
            singleLine = true,
            onEnterConfirm = commitAction,
            onBlurConfirm = commitAction,
            modifier = Modifier.fillMaxWidth()
        )

        if (isError) {
            Text(
                text = invalidMessage,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(top = 2.dp, start = 4.dp)
            )
        }
    }
}
