package com.uiforge.service.tool

/**
 * 工具多模态执行结果内容项中立契约。
 */
sealed class ToolContent {
    /** 纯文本内容项 */
    data class Text(val text: String) : ToolContent()

    /**
     * 图像内容项（支持原生回传给大模型做视觉审查与比对，或作为 MCP 图像产物）
     * @param base64Data 未经 URI 头包裹的纯 Base64 字符串
     * @param mimeType 图像 MIME 类型（如 image/png、image/webp、image/jpeg）
     * @param modelPreviewBase64 回传模型用的降采样缩略图纯 Base64（由执行分发器统一生成；为 null 表示尚未生成或不回传）
     * @param modelPreviewMimeType 缩略图 MIME 类型（如 image/webp）
     */
    data class Image(
        val base64Data: String,
        val mimeType: String = "image/png",
        val modelPreviewBase64: String? = null,
        val modelPreviewMimeType: String? = null
    ) : ToolContent()
}
