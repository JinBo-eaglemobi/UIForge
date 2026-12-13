package com.uiforge.model.export

/**
 * 外部导出工程 `src` 目录扫描结果。
 *
 * @property sourceDirLabel 实际映射的相对源码目录标签（如 `game/src` 或 `src`）
 * @property entries 扫描到的全部目录与源码文件节点
 */
data class ExportSrcDirectoryResult(
    val sourceDirLabel: String,
    val entries: List<ExportSrcEntry>
)
