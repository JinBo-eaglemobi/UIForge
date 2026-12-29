package com.uiforge.model.controller

/**
 * 控制器运行时计算解析后的最终呈现状态覆盖。
 *
 * @property isVisible 图元最终可见性（AND 语义，任一绑定判定隐藏即隐藏）
 * @property x 覆盖的 X 坐标（像素）
 * @property y 覆盖的 Y 坐标（像素）
 * @property width 覆盖的宽度（像素）
 * @property height 覆盖的高度（像素）
 * @property alpha 覆盖的不透明度（0f..1f）
 * @property colorHex 覆盖的颜色十六进制值（例如 "#FF0000"）
 * @property text 覆盖的文本内容
 * @property icon 覆盖的图标资源路径或标识
 * @property fontId 覆盖的位图字体 ID（对应 `fonts/{id}.json`）
 */
data class ResolvedControllerState(
    val isVisible: Boolean = true,
    val x: Float? = null,
    val y: Float? = null,
    val width: Float? = null,
    val height: Float? = null,
    val alpha: Float? = null,
    val colorHex: String? = null,
    val text: String? = null,
    val icon: String? = null,
    val fontId: String? = null
)
