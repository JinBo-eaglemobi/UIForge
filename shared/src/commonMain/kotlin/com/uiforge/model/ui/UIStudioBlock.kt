package com.uiforge.model.ui

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonNames
import androidx.compose.runtime.Stable

/**
 * UI Studio 专用图元 (UIStudioBlock)
 *
 * UI Studio 独立工程的最小排版单元，继承公用父类 [BaseBlock]（几何/层级/结构）。
 *
 * 架构铁律：图元图片/资源引用唯一走 [url] 字段 —— 内部存素材库 SHA-256 文件哈希（或外部自定义 URL），
 * 素材库 relativePath 是哈希的「当前路径账本」；输入框填写资源路径且校验存在时自动转为对应 hash 存入 [url]，
 * 导出 Game UI JSON 时再解析回 `assets/<文件名>`，从根本上杜绝双字段冲突与引用断链。
 * 反序列化通过 `@JsonNames("assetHash")` 无损兼容历史 JSON 文件；序列化仅写出 `url`。
 *
 * @property id 该图元的全局唯一标识符
 * @property type 该图元所属的功能分类
 * @property bounds 该图元相对于其直接父容器的局部相对坐标矩形（持久化保存此值）
 * @property url 唯一图片/资源引用（内部存素材 SHA-256 哈希或外部 URL，兼容反序列化旧字段 assetHash）
 * @property cropRect 相对于绑定图片的局部裁切区域坐标
 * @property children 嵌套在其内部的子图元列表
 * @property isVisible 图层当前是否在画布和预览中可见
 * @property isLocked 图层是否锁定（锁定后在画布上禁止选中和拖动）
 * @property properties 不同类型图元的专属附加属性
 * @property clipOverflow 是否裁剪超出范围的子内容（overflow: hidden）
 * @property scaleX 独立水平缩放变换因数
 * @property scaleY 独立垂直缩放变换因数
 * @property opacity 独立不透明度（范围 0.0~1.0）
 * @property targetPageId 绑定的独立子页面 ID
 * @property relations 该图元与其他图元或父容器的关联对齐规则列表
 * @property gears 该图元的控制器联动规则列表（JsonObject 原样保真）
 * @property parent 运行时持有的直接父级引用（@Transient 阻断序列化，copy() 自动继承）
 */
@OptIn(ExperimentalSerializationApi::class)
@Stable
@Serializable
data class UIStudioBlock(
    override val id: String,
    override val type: UIBlockType,
    override val bounds: SerialRect,
    @JsonNames("assetHash")
    val url: String? = null, // ★ 唯一图片/资源引用：内部存素材 SHA-256 哈希（路径由素材库账本动态解析，导出转回 assets/<文件名>）
    override val cropRect: SerialRect? = null,
    override val children: List<UIStudioBlock> = emptyList(),
    override val isVisible: Boolean = true,
    override val isLocked: Boolean = false,
    override val properties: BlockProperties? = null,
    override val clipOverflow: Boolean = false,
    override val scaleX: Float = 1.0f,
    override val scaleY: Float = 1.0f,
    override val opacity: Float = 1.0f,
    val targetPageId: String? = null, // ★ 绑定的独立子页面 ID（若该图元为复合组件/界面实例，对应其在 studioPages 中的独立页面）
    val relations: List<BlockRelation> = emptyList(), // ★ FairyGUI 关联规则列表（可关联父容器或同级兄弟图元）
    val gears: List<JsonObject> = emptyList(), // ★ FairyGUI/UIFactory 控制器联动规则列表（JsonObject 原样保真）
    // ★ 运行时持有直接父级引用，主构造函数声明 + @Transient 阻断 JSON 序列化，copy() 自动继承，永不断裂！
    @Transient
    override val parent: UIStudioBlock? = null
) : BaseBlock() {

    /** 树重建协议：以新子图元列表重建副本（树内类型同质，过滤收敛安全） */
    override fun withChildren(children: List<BaseBlock>): BaseBlock {
        return copy(children = children.filterIsInstance<UIStudioBlock>())
    }

    /** 树重建协议：以新父级引用重建副本（树内类型同质，收敛转换安全） */
    override fun withParent(parent: BaseBlock?): BaseBlock {
        return copy(parent = parent as? UIStudioBlock)
    }
}
