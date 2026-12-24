package com.uiforge.data.remote

import com.uiforge.model.ai.AiModelRole
import com.uiforge.service.ai.AiModelRegistry

/**
 * 集中管理和配置应用内使用到的所有网络 API 地址
 */
object ApiConfig {
    /**
     * Gemini API 的基础 URL
     */
    const val BASE_URL = "https://generativelanguage.googleapis.com"

    /**
     * 获取 Gemini 流式生成 Endpoint URL (SSE)
     * @param apiKey 用于认证的 API 密钥
     * @param modelName 选用的 Gemini 文本/多模态模型名称
     */
    fun getStreamGenerateContentEndpoint(apiKey: String, modelName: String = AiModelRegistry.getDefaultModelId(AiModelRole.IMAGE)): String {
        return "$BASE_URL/v1beta/models/$modelName:streamGenerateContent?alt=sse&key=$apiKey"
    }

    /**
     * 获取 Gemini 非流式生成 Endpoint URL
     * @param apiKey 用于认证的 API 密钥
     * @param modelName 选用的 Gemini 文本/多模态模型名称
     */
    fun getGenerateContentEndpoint(apiKey: String, modelName: String = AiModelRegistry.getDefaultModelId(AiModelRole.PRO)): String {
        return "$BASE_URL/v1beta/models/$modelName:generateContent?key=$apiKey"
    }

    /**
     * 获取上传文件的 Endpoint URL
     * @param apiKey API 密钥
     */
    fun getUploadFileEndpoint(apiKey: String): String {
        return "$BASE_URL/upload/v1beta/files?key=$apiKey" // 注意：根据官方文档，上传需要用到 upload 前缀
    }

    /**
     * 获取列出文件的 Endpoint URL
     * @param apiKey API 密钥
     */
    fun getListFilesEndpoint(apiKey: String): String {
        return "$BASE_URL/v1beta/files?key=$apiKey"
    }

    /**
     * 获取文件详情或删除文件的 Endpoint URL
     * @param fileName 文件的唯一标识符 (格式为 "files/xxx")
     * @param apiKey API 密钥
     */
    fun getFileEndpoint(fileName: String, apiKey: String): String {
        return "$BASE_URL/v1beta/$fileName?key=$apiKey"
    }

    /**
     * 获取 Google Interactions API 端点 URL
     * @param apiKey API 密钥
     * @param sse 是否使用 SSE 流式
     */
    fun getInteractionsEndpoint(apiKey: String, sse: Boolean = false): String {
        val sseParam = if (sse) "&alt=sse" else ""
        return "$BASE_URL/v1beta/interactions?key=$apiKey$sseParam"
    }
}
