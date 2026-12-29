package com.uiforge.model.ui

import kotlinx.serialization.Serializable
import com.uiforge.model.export.UIExportConfig
import com.uiforge.model.font.BitmapFontIndexItem

/**
 * UI Studio 项目级公用配置文件数据模型 (template.json)
 *
 * 专职承载整个工程的全局公用元信息与页面文件索引清单。
 * 彻底剥离一切界面专属的私有字段（如单个界面的特定宽高、画布背景色、图元 blocks 等，全部 100% 独立保存在对应的 pages/{pageId}.json 中）。
 *
 * @property projectId 工程全局唯一标识符
 * @property projectName 工程名称
 * @property formatVersion 配置文件格式版本（当前规范为 "2.0"）
 * @property createdAt 项目创建时间戳（毫秒）
 * @property updatedAt 项目最后修改时间戳（毫秒）
 * @property gameProjectPath 关联的游戏代码工程物理路径
 * @property pageIndex 项目包含的所有页面轻量索引清单
 * @property exportConfig 专属定制化导出配置（导出格式三态、输出目录与选项，首次由弹窗引导记录）
 * @property viewFolders 项目视图分组文件夹清单
 * @property projectDir 工程自定义物理存储根目录（为 null 时默认落盘于全局数据根目录的 templates/{projectId} 下）
 * @property fontIndex 项目包含的位图字体轻量索引清单
 */
@Serializable
data class UIStudioProjectConfig(
    val projectId: String,
    val projectName: String,
    val formatVersion: String = "2.0",
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
    val gameProjectPath: String? = null,
    val pageIndex: List<UIStudioPageIndexItem> = emptyList(),
    val exportConfig: UIExportConfig? = null,
    val viewFolders: List<UIViewFolder> = emptyList(),
    /** 工程自定义物理存储根目录（为 null 时默认落盘于全局数据根目录的 templates/{projectId} 下） */
    val projectDir: String? = null,
    val fontIndex: List<BitmapFontIndexItem> = emptyList()
)
