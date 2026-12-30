package com.uiforge.ui.uistudio.model

/**
 * UI Studio 工程数据完整性异常类型枚举
 */
enum class UIStudioDataErrorType {
    /**
     * 图元已引用独立页面 (targetPageId != null)，但自身依然包含了历史子图元 children
     * （注：LIST 预置 item 模式已全面豁免）
     */
    REFERENCE_WITH_CHILDREN,

    /**
     * 图元设置了 targetPageId，但目标页面在工程 studioPages 清单中不存在
     */
    TARGET_PAGE_NOT_FOUND,

    /**
     * 无外连引用的内嵌组件携带子树（界面级复合单元被内联，S1 核心违规，支持一键修复拆分）
     */
    INLINE_PAGE_NESTED,

    /**
     * 契约子节点形态违规（非白名单携带 children、子节点非叶子、契约命名非法、数量超标等）
     */
    CONTRACT_CHILD_INVALID,

    /**
     * 控制器或动效挂载在非根节点图元上（违背 S3 Root-Only 铁律）
     */
    CONTROLLER_ON_NON_ROOT,

    /**
     * 页面根级 controllers/transitions 配置非法或动效 target 悬空
     */
    ROOT_CONFIG_INVALID,

    /**
     * 统一布局校验器报告的 Schema/拓扑错误，ERROR 级
     */
    LAYOUT_SCHEMA_ERROR,

    /**
     * 统一布局校验器报告的布局警告，WARNING 级
     */
    LAYOUT_SCHEMA_WARNING,

    /**
     * 引用图元的 type 与被引用独立页面的 extensionType 不一致
     */
    EXTENSION_TYPE_MISMATCH,

    /** 页面引用的图片素材真实原始像素尺寸超过组件自身尺寸的 1.5 倍（+50%），WARNING 级 */
    IMAGE_OVERSIZED_WARNING,

    /** 工程素材库中存在未被任何视图图元或 LIST 列表数据引用的图片素材，WARNING 级 */
    UNUSED_ASSET_WARNING,

    /** 工程素材库中存在跨目录同名或同词干多版本冗余素材，WARNING 级 */
    DUPLICATE_ASSET_NAME_WARNING;

    companion object {
        /** 默认关闭的检查项（仅未引用素材审计默认关闭，其余全部默认开启） */
        val DEFAULT_DISABLED_TYPES: Set<String> = setOf(UNUSED_ASSET_WARNING.name)

        /** 属于 WARNING 级别的诊断项 */
        val WARNING_TYPES: Set<UIStudioDataErrorType> = setOf(
            LAYOUT_SCHEMA_WARNING,
            IMAGE_OVERSIZED_WARNING,
            UNUSED_ASSET_WARNING,
            DUPLICATE_ASSET_NAME_WARNING
        )

        /** 解析持久化配置字符串（未保存过则返回 [DEFAULT_DISABLED_TYPES]；空串表示全部开启） */
        fun parseDisabledTypes(raw: String?): Set<String> =
            when {
                raw == null -> DEFAULT_DISABLED_TYPES
                raw.isBlank() -> emptySet()
                else -> raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }.toSet()
            }
    }
}
