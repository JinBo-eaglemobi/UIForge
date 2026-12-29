package com.uiforge.ui.uistudio.delegate

import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.CommonElementProperties
import com.uiforge.model.ui.TextStyled
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import com.uiforge.model.ui.createDefaultPropertiesForType
import com.uiforge.ui.uistudio.model.UIAssetItem

/**
 * 组件类型切换时的跨类型属性智能迁移工具。
 *
 * 在组件未保存切换类型时，尽可能将原类型中的通用配置（如图片 URL 引用、
 * 文本样式与文案、数值进度、滚动裁剪模式等）迁移至新类型属性，
 * 新类型不支持的字段则回退为目标类型的默认值。
 */
object BlockPropertyConverter {

    /**
     * 将 [fromBlock] 的现有属性尽可能迁移为 [targetType] 对应的属性配置。
     */
    fun convert(
        fromBlock: UIStudioBlock,
        targetType: UIBlockType,
        assetItems: List<UIAssetItem>
    ): BlockProperties {
        val fromProps = fromBlock.properties
        if (fromBlock.type == targetType) return fromProps ?: createDefaultPropertiesForType(targetType)

        val converted = when (targetType) {
            UIBlockType.LOADER -> {
                val resolvedUrl = resolveAssetFileName(fromBlock, assetItems)
                val fillMode = when (fromProps) {
                    is BlockProperties.LoaderProperties -> fromProps.fill
                    is BlockProperties.ImageProperties -> "scalefree"
                    else -> if (resolvedUrl.isNotEmpty()) "scalefree" else "none"
                }
                BlockProperties.LoaderProperties(
                    url = resolvedUrl,
                    fill = fillMode
                )
            }

            UIBlockType.TEXT -> {
                val defaultText = BlockProperties.TextProperties()
                when (fromProps) {
                    is TextStyled -> defaultText.copy(
                        text = fromProps.text,
                        textColor = fromProps.textColor,
                        textSize = fromProps.textSize,
                        isBold = fromProps.isBold,
                        isItalic = fromProps.isItalic,
                        horizontalAlign = fromProps.horizontalAlign,
                        verticalAlign = fromProps.verticalAlign,
                        strokeColor = fromProps.strokeColor,
                        strokeWidth = fromProps.strokeWidth,
                        letterSpacing = fromProps.letterSpacing,
                        fontId = fromProps.fontId,
                        singleLine = (fromProps as? BlockProperties.InputProperties)?.singleLine ?: defaultText.singleLine
                    )
                    is BlockProperties.ButtonProperties -> defaultText.copy(
                        text = fromProps.text
                    )
                    else -> defaultText
                }
            }

            UIBlockType.INPUT -> {
                val defaultInput = BlockProperties.InputProperties()
                when (fromProps) {
                    is TextStyled -> defaultInput.copy(
                        hintText = fromProps.text,
                        textColor = fromProps.textColor,
                        textSize = fromProps.textSize,
                        isBold = fromProps.isBold,
                        isItalic = fromProps.isItalic,
                        horizontalAlign = fromProps.horizontalAlign,
                        verticalAlign = fromProps.verticalAlign,
                        strokeColor = fromProps.strokeColor,
                        strokeWidth = fromProps.strokeWidth,
                        fontId = fromProps.fontId,
                        singleLine = (fromProps as? BlockProperties.TextProperties)?.singleLine ?: defaultInput.singleLine
                    )
                    is BlockProperties.ButtonProperties -> defaultInput.copy(
                        hintText = fromProps.text
                    )
                    else -> defaultInput
                }
            }

            UIBlockType.BUTTON -> {
                val defaultBtn = BlockProperties.ButtonProperties()
                when (fromProps) {
                    is TextStyled -> defaultBtn.copy(text = fromProps.text)
                    else -> defaultBtn
                }
            }

            UIBlockType.LIST -> {
                val defaultList = BlockProperties.ListProperties()
                when (fromProps) {
                    is BlockProperties.ViewProperties -> defaultList.copy(
                        scrollType = fromProps.scrollType,
                        overflow = fromProps.overflow
                    )
                    else -> defaultList
                }
            }

            UIBlockType.COMPONENT -> {
                val defaultView = BlockProperties.ViewProperties()
                when (fromProps) {
                    is BlockProperties.ListProperties -> defaultView.copy(
                        scrollType = fromProps.scrollType,
                        overflow = fromProps.overflow
                    )
                    else -> defaultView
                }
            }

            UIBlockType.PROGRESS_BAR -> {
                val defaultProgress = BlockProperties.ProgressBarProperties()
                when (fromProps) {
                    is BlockProperties.SliderProperties -> defaultProgress.copy(
                        max = fromProps.max.coerceAtLeast(1.0),
                        value = fromProps.value.coerceIn(0.0, fromProps.max.coerceAtLeast(1.0))
                    )
                    else -> defaultProgress
                }
            }

            UIBlockType.SLIDER -> {
                val defaultSlider = BlockProperties.SliderProperties()
                when (fromProps) {
                    is BlockProperties.ProgressBarProperties -> defaultSlider.copy(
                        max = fromProps.max.coerceAtLeast(1.0),
                        value = fromProps.value.coerceIn(0.0, fromProps.max.coerceAtLeast(1.0))
                    )
                    else -> defaultSlider
                }
            }

            else -> createDefaultPropertiesForType(targetType)
        }
        return if (fromProps != null) applyCommon(converted, fromProps.common) else converted
    }

    private fun applyCommon(
        props: BlockProperties,
        common: CommonElementProperties
    ): BlockProperties {
        return when (props) {
            is BlockProperties.ImageProperties -> props.copy(common = common)
            is BlockProperties.ButtonProperties -> props.copy(common = common)
            is BlockProperties.ViewProperties -> props.copy(common = common)
            is BlockProperties.TextProperties -> props.copy(common = common)
            is BlockProperties.InputProperties -> props.copy(common = common)
            is BlockProperties.ListProperties -> props.copy(common = common)
            is BlockProperties.ProgressBarProperties -> props.copy(common = common)
            is BlockProperties.SliderProperties -> props.copy(common = common)
            is BlockProperties.ComboBoxProperties -> props.copy(common = common)
            is BlockProperties.LoaderProperties -> props.copy(common = common)
            is BlockProperties.SpineProperties -> props.copy(common = common)
            is BlockProperties.ScrollBarProperties -> props.copy(common = common)
            is BlockProperties.GraphProperties -> props.copy(common = common)
            is BlockProperties.GroupProperties -> props.copy(common = common)
            is BlockProperties.MovieClipProperties -> props.copy(common = common)
            is BlockProperties.FlexboxProperties -> props.copy(common = common)
            is BlockProperties.LabelProperties -> props.copy(common = common)
            is BlockProperties.TreeProperties -> props.copy(common = common)
            is BlockProperties.ShaderGraphProperties -> props.copy(common = common)
        }
    }

    /**
     * 解析或保留切换后应绑定的资产哈希。
     * 若原图元已有 [UIStudioBlock.url] 则予以保留；
     * 若从带有 `url` 的 `LOADER` 切换至 `IMAGE`/`BUTTON` 且原 `url` 为空，尝试按文件名匹配资产库。
     */
    fun resolveAssetHash(
        fromBlock: UIStudioBlock,
        targetType: UIBlockType,
        assetItems: List<UIAssetItem>
    ): String? {
        if (!fromBlock.url.isNullOrBlank()) return fromBlock.url
        if (targetType == UIBlockType.IMAGE || targetType == UIBlockType.BUTTON || targetType == UIBlockType.LOADER) {
            val loaderUrl = (fromBlock.properties as? BlockProperties.LoaderProperties)?.url?.trim().orEmpty()
            if (loaderUrl.isNotEmpty()) {
                val targetName = loaderUrl.substringAfterLast('/').substringAfterLast('\\')
                val matched = assetItems.find { item ->
                    val fileName = item.relativePath.substringAfterLast('/').substringAfterLast('\\')
                    fileName.equals(targetName, ignoreCase = true) || item.name.equals(targetName, ignoreCase = true)
                }
                if (matched != null) return matched.hash
            }
        }
        return fromBlock.url
    }

    private fun resolveAssetFileName(
        fromBlock: UIStudioBlock,
        assetItems: List<UIAssetItem>
    ): String {
        val existingUrl = (fromBlock.properties as? BlockProperties.LoaderProperties)?.url?.trim()
        if (!existingUrl.isNullOrEmpty()) return existingUrl

        val hash = fromBlock.url ?: return ""
        val asset = assetItems.find { it.hash == hash } ?: return ""
        val path = asset.relativePath.ifBlank { asset.name }
        return path.substringAfterLast('/').substringAfterLast('\\')
    }
}
