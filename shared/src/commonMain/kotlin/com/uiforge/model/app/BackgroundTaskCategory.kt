package com.uiforge.model.app

/**
 * 后台异步任务所属业务域分类。
 */
enum class BackgroundTaskCategory(val displayName: String) {
    ENVIRONMENT("环境与依赖"),
    AI("AI 与生成"),
    ASSET("素材与切片"),
    GAME_PROJECT("游戏工程"),
    CLOUD_UPDATE("云端与更新"),
    SYSTEM("系统与沙盒")
}
