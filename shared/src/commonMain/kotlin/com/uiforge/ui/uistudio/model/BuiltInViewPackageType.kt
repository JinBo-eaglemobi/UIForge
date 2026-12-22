package com.uiforge.ui.uistudio.model

/**
 * 内置可编辑视图模板包枚举
 *
 * 用于在 UI Studio「+ 新建 -> 添加内置模板」中一键生成可自由编辑的自研系统级界面，
 * 替代外部二进制 .fui 包。
 */
enum class BuiltInViewPackageType(
    val packageKey: String
) {
    INIT_LAYOUT(packageKey = "init"),
    COMMON_LAYOUT(packageKey = "common"),
    GAME_COMMON_LAYOUT(packageKey = "gameCommon")
}
