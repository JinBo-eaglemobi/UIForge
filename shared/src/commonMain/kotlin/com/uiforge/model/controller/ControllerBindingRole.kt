package com.uiforge.model.controller

/**
 * 图元与控制器的关联角色。
 */
enum class ControllerBindingRole {
    /** 受控制器驱动属性变化（如显隐、坐标、尺寸、透明度、颜色、文本、图标等） */
    CONTROLLED_BY,

    /** 交互触发控制器切换（如按钮 `relatedController` + `pageId`） */
    TRIGGER_SWITCH
}
