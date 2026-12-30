package com.uiforge.model.export

import kotlinx.serialization.Serializable

/**
 * UI Studio 导出工程专属持久化配置模型。
 * 记录在 template.json 中，初次使用时由融合弹窗引导用户配置，后续默认直接以此方式导出。
 *
 * @property format 导出的资源编码格式（默认 PLAIN_JSON 明文格式）
 * @property outputLayoutDir 布局文件存放相对路径（相对于 build/，默认 "res/layout"）
 * @property outputAssetDir 切片资源存放相对路径（相对于 build/，默认 "res/gameui"）
 * @property autoBundleRebuild 导出完成后是否自动执行一次轻量打包或触发通知
 * @property atlasMaxSize 单张图集最大宽高限制（像素，默认 2048，可选 256 / 512 / 1024 / 2048 / 4096 / 8192；单张放不下时自动拆分为多张图集图片）
 * @property atlasPadding 图集内切片间距（像素，默认 0）
 * @property atlasPowerOfTwo 是否将图集尺寸向上对齐至 2 的幂次方（默认 false，即默认启用紧凑 NPOT 尺寸）
 * @property atlasAutoPage 超出单张图集最大尺寸时是否自动拆分多页（默认 true）
 * @property atlasForceSquare 是否强制图集页面为正方形（默认 false）
 * @property atlasAllowRotation 装箱时是否允许将切片旋转 90 度以获得更高利用率（默认 false）
 * @property atlasTrimTransparent 是否裁切切片周边的纯透明像素空白（默认 true）
 * @property atlasMetadataFormat 图集描述文件格式（默认 JSON）
 * @property atlasSingleMetadata 是否所有图集图片共用单个坐标配置文件（默认 true：1 个配置文件 + 多张图集图片；false：每张图集图片对应 1 个配置文件）
 * @property atlasPremultipliedAlpha 是否对图集图像执行预乘 Alpha 处理（默认 false，使用 Straight / 非预乘 Alpha）
 * @property atlasExtractAlpha 是否分离 Alpha 通道并导出独立的 !a.png 灰度图（默认 false）
 * @property mainPageId 游戏启动时加载的主入口界面 ID（对应根节点 type == "panel" 的界面，默认 ""）
 * @property followActivePage 为 true 表示主入口选择「无」，每次导出/预览使用当前正在编辑的页面并同步游戏画布尺寸
 * @property previewParams 运行预览时附加到 URL 的自定义查询参数列表（默认包含 gameId=1001 与 demo=1）
 * @property useHttps 导出/预览服务是否使用 HTTPS 协议（默认 false，保持向后兼容）
 * @property previewPort 游戏 Web 预览 HTTP 自定义端口（0 表示自动随机端口，合法自定义范围 1024..65535，被占用时回退为随机端口）
 * @property previewHttpsPort 游戏 Web 预览 HTTPS 自定义端口（0 表示自动随机端口，合法自定义范围 1024..65535，被占用时回退为随机端口）
 * @property binaryCompress 二进制导出是否启用 Raw Deflate 压缩（默认 true）
 * @property binaryEncrypt 二进制导出是否启用 AES-256-ECB 加密（默认 true）
 */
@Serializable
data class UIExportConfig(
    val format: UIExportFormat = UIExportFormat.PLAIN_JSON,
    val outputLayoutDir: String = "res/layout",
    val outputAssetDir: String = "res/gameui",
    val autoBundleRebuild: Boolean = true,
    val atlasMaxSize: Int = 2048,
    val atlasPadding: Int = 0,
    val atlasPowerOfTwo: Boolean = false,
    val atlasAutoPage: Boolean = true,
    val atlasForceSquare: Boolean = false,
    val atlasAllowRotation: Boolean = false,
    val atlasTrimTransparent: Boolean = true,
    val atlasMetadataFormat: AtlasMetadataFormat = AtlasMetadataFormat.JSON,
    val atlasSingleMetadata: Boolean = true,
    val atlasPremultipliedAlpha: Boolean = false,
    val atlasExtractAlpha: Boolean = false,
    val mainPageId: String = "",
    /** 为 true 表示主入口选择「无」，每次导出/预览使用当前正在编辑的页面并同步游戏画布尺寸 */
    val followActivePage: Boolean = false,
    val previewParams: List<PreviewUrlParam> = defaultPreviewParams(),
    val useHttps: Boolean = false,
    /** 游戏 Web 预览 HTTP 自定义端口（0 表示自动随机端口，合法自定义范围 1024..65535，被占用时回退为随机端口） */
    val previewPort: Int = 0,
    /** 游戏 Web 预览 HTTPS 自定义端口（0 表示自动随机端口，合法自定义范围 1024..65535，被占用时回退为随机端口） */
    val previewHttpsPort: Int = 0,
    val binaryCompress: Boolean = true,
    val binaryEncrypt: Boolean = true
) {
    /**
     * 将已启用且键名非空的自定义参数编码并拼接到预览基础 URL 尾部。
     */
    fun buildPreviewUrl(baseUrl: String): String {
        val query = buildPreviewQueryString()
        if (query.isEmpty()) return baseUrl
        val hashIndex = baseUrl.indexOf('#')
        val mainPart = if (hashIndex >= 0) baseUrl.substring(0, hashIndex) else baseUrl
        val hashPart = if (hashIndex >= 0) baseUrl.substring(hashIndex) else ""
        val separator = when {
            mainPart.endsWith("?") || mainPart.endsWith("&") -> ""
            '?' in mainPart -> "&"
            else -> "?"
        }
        return "$mainPart$separator$query$hashPart"
    }

    /**
     * 生成不含前导 `?` 的 URL 查询参数串（供界面实时预览使用）。
     */
    fun buildPreviewQueryString(): String {
        return previewParams
            .filter { it.enabled && it.key.isNotBlank() }
            .joinToString("&") { "${encodeUrlComponent(it.key.trim())}=${encodeUrlComponent(it.value.trim())}" }
    }

    companion object {
        fun defaultPreviewParams(): List<PreviewUrlParam> = listOf(
            PreviewUrlParam(key = "gameId", value = "1001", enabled = true),
            PreviewUrlParam(key = "demo", value = "1", enabled = true)
        )

        private fun encodeUrlComponent(input: String): String {
            if (input.isEmpty()) return ""
            val bytes = input.encodeToByteArray()
            val sb = StringBuilder(bytes.size)
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                val isUnreserved = (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                if (isUnreserved) {
                    sb.append(c.toChar())
                } else {
                    sb.append('%')
                    sb.append("0123456789ABCDEF"[c ushr 4])
                    sb.append("0123456789ABCDEF"[c and 0x0F])
                }
            }
            return sb.toString()
        }
    }
}
