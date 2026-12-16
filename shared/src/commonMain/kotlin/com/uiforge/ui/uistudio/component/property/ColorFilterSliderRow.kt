package com.uiforge.ui.uistudio.component.property

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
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
    modifier: Modifier = Modifier
) {
    val spacing = LocalAppSpacing.current
    val coercedValue = value.coerceIn(-100f, 100f)
    val intValue = round(coercedValue).toInt()
    val labelStyle = if (spacing.isCompact) {
        MaterialTheme.typography.bodySmall
    } else {
        MaterialTheme.typography.bodyMedium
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
            onValueChange = { onValueChange(round(it)) },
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
            modifier = Modifier.width(spacing.inspectorNumberFieldWidth)
        )
    }
}
