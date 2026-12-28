package com.uiforge.service.atlas

/**
 * 矩形装箱算法输入尺寸条目。
 *
 * @property name 切片唯一名称
 * @property width 切片像素宽度（若已裁切，为裁切后的实际宽度）
 * @property height 切片像素高度（若已裁切，为裁切后的实际高度）
 * @property trimmed 是否裁切了透明边框
 * @property offsetX 裁切区域在原图中的左上角 X 偏移
 * @property offsetY 裁切区域在原图中的左上角 Y 偏移
 * @property origWidth 裁切前的原始像素宽度
 * @property origHeight 裁切前的原始像素高度
 */
data class AtlasSizeItem(
    val name: String,
    val width: Int,
    val height: Int,
    val trimmed: Boolean = false,
    val offsetX: Int = 0,
    val offsetY: Int = 0,
    val origWidth: Int = width,
    val origHeight: Int = height
)
