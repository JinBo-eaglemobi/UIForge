package com.uiforge.service.atlas

import kotlinx.serialization.Serializable

/**
 * 图集装箱后的单个切片帧坐标信息。
 *
 * @property name 切片名称
 * @property x 在图集中的左上角 X 坐标（像素）
 * @property y 在图集中的左上角 Y 坐标（像素）
 * @property width 切片装箱实际宽度（像素，若已裁切为裁切后宽度）
 * @property height 切片装箱实际高度（像素，若已裁切为裁切后高度）
 * @property rotated 是否旋转了 90 度
 * @property trimmed 是否裁切了透明边框
 * @property offsetX 裁切区域在原图中的左上角 X 偏移
 * @property offsetY 裁切区域在原图中的左上角 Y 偏移
 * @property origWidth 裁切前的原始像素宽度
 * @property origHeight 裁切前的原始像素高度
 */
@Serializable
data class AtlasPackedFrame(
    val name: String,
    val x: Int,
    val y: Int,
    val width: Int,
    val height: Int,
    val rotated: Boolean = false,
    val trimmed: Boolean = false,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val origWidth: Int = width,
    val origHeight: Int = height
)
