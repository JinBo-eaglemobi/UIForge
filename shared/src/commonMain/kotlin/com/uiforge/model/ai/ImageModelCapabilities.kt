package com.uiforge.model.ai

import kotlinx.serialization.Serializable

/**
 * 生图模型精细化能力元数据。
 *
 * 用于描述各生图模型在参考图输入、图像编辑、原地切分、原生透明通道、
 * 分辨率/比例支持以及交互上下文延续等方面的能力边界。
 */
@Serializable
data class ImageModelCapabilities(
    val supportsReferenceImages: Boolean = false,
    val maxReferenceImages: Int = 0,
    val supportsImageEditing: Boolean = false,
    val supportsInplaceSplit: Boolean = false,
    val supportsNativeTransparency: Boolean = false,
    val supportedImageSizes: List<String> = listOf("1k"),
    val supportedAspectRatios: List<String> = listOf("1:1", "4:3", "3:4", "16:9", "9:16", "3:2", "2:3"),
    val supportsPreviousInteractionId: Boolean = false
)
