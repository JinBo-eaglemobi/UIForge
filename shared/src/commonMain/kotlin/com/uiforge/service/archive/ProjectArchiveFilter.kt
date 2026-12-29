package com.uiforge.service.archive

/**
 * 项目打包与归档过滤器。
 * 统一管理项目导出与导入时的路径规范化、文件/目录过滤白名单与黑名单。
 */
object ProjectArchiveFilter {
    /** 清单文件名 */
    const val MANIFEST_FILE_NAME = "uiforge_package_manifest.json"

    /** 模板主配置文件名 */
    const val TEMPLATE_FILE_NAME = "template.json"

    /** 忽略规则文件名清单（按加载优先级检查） */
    val IGNORE_FILE_NAMES = listOf(".gitignore", ".ignore", ".uiforgeignore")

    /** 强制排除的目录列表（统一小写带末尾斜杠） */
    private val EXCLUDED_DIR_PREFIXES = listOf(
        ".recycle_bin/",
        ".turn_trash/",
        "assets/import/",
        "node_modules/",
        ".git/",
        ".idea/",
        ".gradle/",
        "dist/",
        "build/",
        "out/"
    )

    /** 强制排除的文件列表（统一小写文件名） */
    private val EXCLUDED_FILE_NAMES = setOf(
        "workspace_layout.json",
        "viewport_cache.json",
        "config.conf",
        "agent_pref.json",
        "agent_config.json",
        "pending_ai_turn.json",
        "import_draft.json",
        MANIFEST_FILE_NAME
    )

    /** AI 会话可选目录列表（统一小写带末尾斜杠） */
    private val AI_SESSION_DIR_PREFIXES = listOf(
        "sessions/",
        "chat_attachments/"
    )

    /**
     * 统一使用 `/` 分隔符处理相对路径，去掉前导 `/` 与 `./`。
     */
    fun normalizeRelativePath(raw: String): String {
        var path = raw.replace('\\', '/').trim()
        while (path.startsWith("./")) {
            path = path.removePrefix("./").trimStart('/')
        }
        return path.trimStart('/')
    }

    /**
     * 判断相对路径是否属于 AI 会话相关目录（`sessions/` 或 `chat_attachments/`）。
     */
    fun isAiSessionPath(relativePath: String): Boolean {
        val normalized = normalizeRelativePath(relativePath)
        return AI_SESSION_DIR_PREFIXES.any { prefix ->
            normalized.equals(prefix.trimEnd('/'), ignoreCase = true) ||
                normalized.startsWith(prefix, ignoreCase = true)
        }
    }

    /**
     * 判断相对路径是否为常规素材文件（位于 `assets/` 下且不在 `assets/import/` 中）。
     */
    fun isAssetPath(relativePath: String): Boolean {
        val normalized = normalizeRelativePath(relativePath)
        if (!normalized.startsWith("assets/", ignoreCase = true)) return false
        if (normalized.startsWith("assets/import/", ignoreCase = true)) return false
        val fileName = normalized.substringAfterLast('/')
        return fileName.isNotBlank()
    }

    /**
     * 判断相对路径是否为页面文件（位于 `pages/` 下且以 `.json` 结尾）。
     */
    fun isPagePath(relativePath: String): Boolean {
        val normalized = normalizeRelativePath(relativePath)
        if (!normalized.startsWith("pages/", ignoreCase = true)) return false
        if (!normalized.endsWith(".json", ignoreCase = true)) return false
        val fileName = normalized.substringAfterLast('/')
        return fileName.isNotBlank()
    }

    /**
     * 判断相对目录路径是否可在遍历时直接剪枝跳过。
     *
     * @param relativeDirPath 目录相对路径
     * @param includeAiSessions 用户是否勾选包含 AI 会话数据（用于跳过未勾选的 sessions/、chat_attachments/）
     * @param extraExcludedDirPrefixes 额外排除的相对目录前缀（统一按相对路径前缀匹配）
     * @return true 表示整个目录树均可直接跳过
     */
    fun shouldSkipDirectory(
        relativeDirPath: String,
        includeAiSessions: Boolean,
        extraExcludedDirPrefixes: List<String> = emptyList()
    ): Boolean {
        val normalized = normalizeRelativePath(relativeDirPath).trimEnd('/')
        if (normalized.isBlank()) return false

        val dirWithSlash = "$normalized/"
        if (EXCLUDED_DIR_PREFIXES.any { prefix ->
                dirWithSlash.equals(prefix, ignoreCase = true) ||
                    dirWithSlash.startsWith(prefix, ignoreCase = true)
            }) {
            return true
        }

        if (extraExcludedDirPrefixes.any { prefix ->
                val normPrefix = normalizeRelativePath(prefix).trimEnd('/') + "/"
                dirWithSlash.equals(normPrefix, ignoreCase = true) ||
                    dirWithSlash.startsWith(normPrefix, ignoreCase = true)
            }) {
            return true
        }

        if (!includeAiSessions && isAiSessionPath(normalized)) {
            return true
        }

        return false
    }

    /**
     * 校验相对路径文件是否应被包含在项目导出包中。
     *
     * @param relativePath 文件的相对路径
     * @param includeAiSessions 用户是否勾选包含 AI 会话数据
     * @param extraExcludedDirPrefixes 额外排除的相对目录前缀（统一按相对路径前缀匹配）
     * @return true 表示需要打包包含，false 表示排除
     */
    fun shouldInclude(
        relativePath: String,
        includeAiSessions: Boolean,
        extraExcludedDirPrefixes: List<String> = emptyList()
    ): Boolean {
        val normalized = normalizeRelativePath(relativePath)
        if (normalized.isBlank()) return false

        // 1. 强制排除黑名单目录
        if (EXCLUDED_DIR_PREFIXES.any { prefix ->
                normalized.equals(prefix.trimEnd('/'), ignoreCase = true) ||
                    normalized.startsWith(prefix, ignoreCase = true)
            }) {
            return false
        }

        // 1.1 额外排除目录
        if (extraExcludedDirPrefixes.any { prefix ->
                val normPrefix = normalizeRelativePath(prefix).trimEnd('/') + "/"
                normalized.equals(normPrefix.trimEnd('/'), ignoreCase = true) ||
                    normalized.startsWith(normPrefix, ignoreCase = true)
            }) {
            return false
        }

        // 2. 强制排除黑名单文件
        val fileName = normalized.substringAfterLast('/')
        if (EXCLUDED_FILE_NAMES.any { it.equals(fileName, ignoreCase = true) }) {
            return false
        }

        // 3. AI 会话数据按勾选项决定
        if (isAiSessionPath(normalized)) {
            return includeAiSessions
        }

        // 4. 其余常规工程文件（template.json、pages/、assets/、fonts/ 等）均包含
        return true
    }
}
