package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.uiforge.ui.component.LocalPropertyEditTransaction
import com.uiforge.ui.component.NumberOutlinedTextField
import com.uiforge.ui.theme.LocalAppSpacing
import kotlin.math.round

/**
 * 颜色滤镜参数单项滑块与数字输入组合行。
 */
@Composable
fun ColorFilterSliderRow(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    onValueChangeStarted: (() -> Unit)? = null,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val spacing = LocalAppSpacing.current
    val coercedValue = value.coerceIn(-100f, 100f)
    val intValue = round(coercedValue).toInt()
    val labelStyle = if (spacing.isCompact) {
        MaterialTheme.typography.bodySmall
    } else {
        MaterialTheme.typography.bodyMedium
    }

    val localTx = LocalPropertyEditTransaction.current
    val effectiveStarted by rememberUpdatedState(onValueChangeStarted ?: localTx?.first)
    val effectiveFinished by rememberUpdatedState(onValueChangeFinished ?: localTx?.second)
    var isSliding by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            if (isSliding) {
                isSliding = false
                effectiveFinished?.invoke()
            }
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.small)
    ) {
        Text(
            text = label,
            style = labelStyle,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(spacing.inspectorLabelWidth)
        )

        Slider(
            value = coercedValue,
            onValueChange = { newVal ->
                if (!isSliding) {
                    isSliding = true
                    effectiveStarted?.invoke()
                }
                onValueChange(round(newVal))
            },
            onValueChangeFinished = {
                if (isSliding) {
                    isSliding = false
                    effectiveFinished?.invoke()
                }
            },
            valueRange = -100f..100f,
            modifier = Modifier.weight(1f)
        )

        NumberOutlinedTextField(
            value = intValue.toString(),
            onValueChange = { str ->
                val v = str.toFloatOrNull()
                if (v != null) {
                    onValueChange(v.coerceIn(-100f, 100f))
                }
            },
            isFloat = false,
            minVal = -100f,
            maxVal = 100f,
            step = 1f,
            onDragStart = onValueChangeStarted,
            onDragEnd = onValueChangeFinished,
            modifier = Modifier.width(spacing.inspectorNumberFieldWidth)
        )
    }
}
