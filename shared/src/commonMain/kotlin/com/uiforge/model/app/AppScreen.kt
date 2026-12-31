package com.uiforge.model.app
/**
 * 应用中支持显示的屏幕枚举
 */
enum class AppScreen {
    /** 项目管理主视图（替代原大厅视图，PC 端独立窗口呈现，移动端/Web 端单窗默认首页） */
    PROJECT_MANAGER,
    /** 旧版首页兼容枚举（保留以兼容历史调用，运行期统一迁移至 PROJECT_MANAGER） */
    HOME,
    /** 游戏项目管理：创建向导（表单 / 凭据 / 环境检测） */
    GAME_PROJECT_MANAGER,
    /** 游戏项目专属工作台：资源树 / HTML 预览 / 调试面板 */
    GAME_PROJECT_WORKSPACE,
    /** 全新独立 UI 编辑工作室：素材驱动排版 / 智能拼凑 / 画布编辑 */
    UI_STUDIO,
    /** 外部文件只读隔离沙盒预览页（拖入 .json / .md 临时创建，关闭即焚） */
    EXTERNAL_SANDBOX
}
