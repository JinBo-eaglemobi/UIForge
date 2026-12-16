package com.uiforge.service.ai

/**
 * 工具结果随回传轮内联给模型的图片载荷（映射为 Interactions `image` part，而非文本 JSON）。
 */
data class GeminiFunctionImage(
    val base64Data: String,
    val mimeType: String = "image/png"
)
