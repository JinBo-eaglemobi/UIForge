package com.uiforge.model.ui

import kotlinx.serialization.Serializable

/**
 * FairyGUI 关联规则类型枚举 (RelationType)
 *
 * 完整支持 22 个 FairyGUI 关联定义，用于图元相对于容器或目标图元的自动吸附、拉伸与定位联动。
 *
 * @property label 中文可读标签，用于调试及界面兜底摘要显示
 */
@Serializable
enum class RelationType(val label: String, val schemaName: String) {
    // 尺寸关联 (2)
    /** 宽->宽：自身宽度跟随目标宽度等量或等比变化 */
    WIDTH("宽->宽", "Width"),
    /** 高->高：自身高度跟随目标高度等量或等比变化 */
    HEIGHT("高->高", "Height"),

    // 居中关联 (2)
    /** 左右居中：自身在水平方向保持与目标居中对齐 */
    CENTER_H("左右居中", "Center_Center"),
    /** 上下居中：自身在垂直方向保持与目标居中对齐 */
    CENTER_V("上下居中", "Middle_Middle"),

    // 左边关联 (3)
    /** 左->左：自身左边沿跟随目标左边沿 */
    LEFT_LEFT("左->左", "Left_Left"),
    /** 左->中：自身左边沿跟随目标水平中心 */
    LEFT_CENTER("左->中", "Left_Center"),
    /** 左->右：自身左边沿跟随目标右边沿 */
    LEFT_RIGHT("左->右", "Left_Right"),

    // 右边关联 (3)
    /** 右->左：自身右边沿跟随目标左边沿 */
    RIGHT_LEFT("右->左", "Right_Left"),
    /** 右->中：自身右边沿跟随目标水平中心 */
    RIGHT_CENTER("右->中", "Right_Center"),
    /** 右->右：自身右边沿跟随目标右边沿 */
    RIGHT_RIGHT("右->右", "Right_Right"),

    // 顶边关联 (3)
    /** 顶->顶：自身顶边沿跟随目标顶边沿 */
    TOP_TOP("顶->顶", "Top_Top"),
    /** 顶->中：自身顶边沿跟随目标垂直中心 */
    TOP_MIDDLE("顶->中", "Top_Middle"),
    /** 顶->底：自身顶边沿跟随目标底边沿 */
    TOP_BOTTOM("顶->底", "Top_Bottom"),

    // 底边关联 (3)
    /** 底->顶：自身底边沿跟随目标顶边沿 */
    BOTTOM_TOP("底->顶", "Bottom_Top"),
    /** 底->中：自身底边沿跟随目标垂直中心 */
    BOTTOM_MIDDLE("底->中", "Bottom_Middle"),
    /** 底->底：自身底边沿跟随目标底边沿 */
    BOTTOM_BOTTOM("底->底", "Bottom_Bottom"),

    // 左延伸关联 (2)
    /** 左延伸->左：自身左边沿向左伸缩对齐目标左边沿（右边固定） */
    LEFT_EXT_LEFT("左延伸->左", "LeftExt_Left"),
    /** 左延伸->右：自身左边沿向右伸缩对齐目标右边沿（右边固定） */
    LEFT_EXT_RIGHT("左延伸->右", "LeftExt_Right"),

    // 右延伸关联 (2)
    /** 右延伸->左：自身右边沿向左伸缩对齐目标左边沿（左边固定） */
    RIGHT_EXT_LEFT("右延伸->左", "RightExt_Left"),
    /** 右延伸->右：自身右边沿向右伸缩对齐目标右边沿（左边固定） */
    RIGHT_EXT_RIGHT("右延伸->右", "RightExt_Right"),

    // 顶延伸关联 (2)
    /** 顶延伸->顶：自身顶边沿向上伸缩对齐目标顶边沿（底边固定） */
    TOP_EXT_TOP("顶延伸->顶", "TopExt_Top"),
    /** 顶延伸->底：自身顶边沿向下伸缩对齐目标底边沿（底边固定） */
    TOP_EXT_BOTTOM("顶延伸->底", "TopExt_Bottom"),

    // 底延伸关联 (2)
    /** 底延伸->顶：自身底边沿向上伸缩对齐目标顶边沿（顶边固定） */
    BOTTOM_EXT_TOP("底延伸->顶", "BottomExt_Top"),
    /** 底延伸->底：自身底边沿向下伸缩对齐目标底边沿（顶边固定） */
    BOTTOM_EXT_BOTTOM("底延伸->底", "BottomExt_Bottom");

    companion object {
        /**
         * 从 uifactory-layout.schema.json / FairyGUI 的关联类型名称解析为规则列表。
         * 特别支持复合简写 `"Size"` -> `[WIDTH, HEIGHT]`。
         */
        fun fromSchemaName(raw: String): List<RelationType> {
            val trimmed = raw.trim()
            if (trimmed.equals("Size", ignoreCase = true)) {
                return listOf(WIDTH, HEIGHT)
            }
            val matched = entries.firstOrNull {
                it.schemaName.equals(trimmed, ignoreCase = true) ||
                    it.name.equals(trimmed, ignoreCase = true)
            }
            return if (matched != null) listOf(matched) else emptyList()
        }
    }
}
