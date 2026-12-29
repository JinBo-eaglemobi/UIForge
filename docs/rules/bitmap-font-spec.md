# UIForge 原生位图字体（Bitmap Font）规范

## 1. 概述与设计定位

UIForge 位图字体（Bitmap Font）采用纯原生 JSON 数据定义，与 UIForge 素材库深度集成。
- **设计态（编辑期）**：采用散图引用模式（`SPRITE_REF`），每个字形直接通过素材库中的 `assetHash` 关联独立切片图片，支持灵活增删改、无损去背与实时自愈；
- **导出态（发布期）**：字形切片遵从素材自身的 `atlasExportMode` / `atlasGroup` 规则，支持与常规 UI 图片混打入同一图集或独立导出，打包完成后自动回写图集文件名与 UV 裁剪帧信息（`ATLAS` 模式）；
- **明确非目标**：本规范**不包含**任何第三方 `.fnt`、`BMFont` 二进制或 `package.xml` 导入解析逻辑，全链路依托 UIForge 原生模型闭环。

---

## 2. 数据契约与存储结构

### 2.1 项目级轻量索引（`template.json`）

在工程全局配置文件 `template.json`（`UIStudioProjectConfig`）中登记轻量索引清单，用于工程大厅与资产面板免全量扫描快速列举：

```json
{
  "fontIndex": [
    {
      "id": "font_gold_num",
      "name": "金色战斗数字",
      "mode": "SPRITE_REF",
      "glyphCount": 10
    }
  ]
}
```

- **数据类**：`com.uiforge.model.font.BitmapFontIndexItem`
- **字段契约**：
  - `id: String` — 字体全局唯一标识符（推荐使用英文下划线，如 `font_title`）；
  - `name: String` — 显示名称；
  - `mode: BitmapFontMode` — 模式枚举（`SPRITE_REF` / `ATLAS`）；
  - `glyphCount: Int` — 字形数量。

### 2.2 字体明细定义文件（`fonts/{id}.json`）

每个位图字体全量元数据独立保存在工程目录的 `fonts/{id}.json` 中，单实体单文件持久化：

```json
{
  "id": "font_gold_num",
  "name": "金色战斗数字",
  "formatVersion": "1.0",
  "mode": "SPRITE_REF",
  "baseSize": 32,
  "lineHeight": 0,
  "baseLine": 0,
  "spaceAdvance": 12,
  "letterSpacing": 0,
  "tintable": false,
  "autoScale": true,
  "atlasAssetHash": "",
  "glyphs": [
    {
      "charCode": 48,
      "char": "0",
      "assetHash": "a1b2c3d4e5f6...",
      "imageName": "num_0.png",
      "xOffset": 0,
      "yOffset": 0,
      "xAdvance": 0,
      "region": null
    }
  ]
}
```

- **数据类**：`com.uiforge.model.font.BitmapFontDefinition`
- **字段说明**：
  - `id: String` — 字体 ID；
  - `name: String` — 字体名称；
  - `formatVersion: String` — 格式版本，当前固定为 `"1.0"`；
  - `mode: BitmapFontMode` — 工作模式：`SPRITE_REF`（散图引用）或 `ATLAS`（大图集模式）；
  - `baseSize: Int` — 设计基准字号（像素，默认 `32`）；
  - `lineHeight: Int` — 默认行高（像素，`<= 0` 时自适应已解析字形的最大高度）；
  - `baseLine: Int` — 基准线垂直对齐偏移（像素）；
  - `spaceAdvance: Int` — 空格字符（Unicode 32）的留白步进宽度（像素，默认 `12`）；
  - `letterSpacing: Int` — 字体自带的默认字间距（像素，默认 `0`）；
  - `tintable: Boolean` — 是否允许跟随文本颜色染色（`false` 时保持原图色彩，`true` 时施加文本色染色）；
  - `autoScale: Boolean` — 是否按组件 `textSize` 相对于 `baseSize` 自动缩放（`true` 缩放，`false` 保持 1:1）；
  - `atlasAssetHash: String` — `ATLAS` 模式下引用的整张字体图集资产哈希；
  - `glyphs: List<BitmapFontGlyph>` — 字形映射列表，严格按 `charCode` 去重升序排列。

### 2.3 字形映射契约（`BitmapFontGlyph`）

- **数据类**：`com.uiforge.model.font.BitmapFontGlyph`
- **字段说明**：
  - `charCode: Int` — 字符对应的 Unicode 码点（如数字 `'0'` 为 48，字母 `'A'` 为 65）；
  - `char: String` — 字符的可视化字符串（辅助展示与调试，如 `"0"`）；
  - `assetHash: String` — 素材库图片唯一资产哈希（`SPRITE_REF` 模式核心依赖）；
  - `imageName: String` — 原始图片文件名（辅助展示）；
  - `xOffset: Int` — 渲染时水平偏移像素；
  - `yOffset: Int` — 渲染时垂直偏移像素；
  - `xAdvance: Int` — 光标水平推进像素（`<= 0` 时自动回退至图片原始物理宽度）；
  - `region: SerialRect?` — 图集裁剪区域（`ATLAS` 模式或打包导出态回写的 UV 区域，设计态散图模式为 `null`）。

---

## 3. 排版计算与渲染兜底规则

| 规则项 | 计算与兜底语义 |
| :--- | :--- |
| **字符水平步进（`advanceX`）** | 若 `glyph.xAdvance > 0`，则基础步进为 `glyph.xAdvance`；<br>若 `glyph.xAdvance <= 0`，基础步进取该字形图片的实际物理宽度。<br>最终实际步进 = `基础步进 + font.letterSpacing + block.letterSpacing`。 |
| **行高（`actualLineHeight`）** | 若 `font.lineHeight > 0`，则采用 `font.lineHeight`；<br>若 `font.lineHeight <= 0`，取当前文本已解析到的所有有效字形图片的最大高度；<br>若文本为空或全部缺字，回退为 `font.baseSize`。 |
| **缩放比例（`scale`）** | 若 `font.autoScale == true`，则缩放比 `scale = block.textSize.coerceAtLeast(1) / font.baseSize.coerceAtLeast(1).toFloat()`；<br>若 `font.autoScale == false`，则强制 `scale = 1f`（不缩放）。 |
| **颜色染色（`tintable`）** | 若 `font.tintable == false`，直接原图原色渲染；<br>若 `font.tintable == true`，叠加文本颜色滤镜：`ColorFilter.tint(textColor, BlendMode.Modulate)`。 |
| **空格处理（Unicode 32）** | 空格字符固定向前推进 `(font.spaceAdvance + font.letterSpacing + block.letterSpacing) * scale` 留白宽度，无需图片资产。 |
| **缺字回退与容错** | 遇到未在 `glyphs` 中定义的未知字符时跳过渲染，仅输出一条轻量日志警告，不抛出异常、不阻断后续字符绘制。 |

---

## 4. 组件绑定与原生控制器 `gearFont` 契约

### 4.1 基础组件绑定
位图字体复用现有的 `UIBlockType.TEXT` 与 `UIBlockType.INPUT` 组件，无需新增图元类型：
- 接口 `com.uiforge.model.ui.TextStyled` 声明统一属性：
  ```kotlin
  val fontId: String get() = ""
  ```
- `BlockProperties.TextProperties` 与 `BlockProperties.InputProperties` 实现 `fontId`（默认为 `""`，为空表示使用系统默认矢量字体）；
- 属性面板提供下拉选择器：既可选用工程内已定义的位图字体，也可还原为系统默认字体。

### 4.2 原生控制器切换字体（`gearFont`）
组件支持通过控制器在不同状态页切换不同的位图字体：
- **JSON 平铺持久化格式**（与 `gearText`、`gearColor` 等现有 Gear 规范完全一致）：
  ```json
  "gearFont": {
    "controller": "c1",
    "pages": {
      "0": "font_coupon",
      "1": "font_gold"
    },
    "default": ""
  }
  ```
- **控制器引擎联动**：`ControllerLogicEngine.FLAT_GEAR_KEYS`、`resolveGearTypeLabel`、`UiStudioLayoutService.parseBlockGears` 统一注册 `"gearFont"`；
- **布局校验器契约**：`GameUiLayoutValidator.COMMON_ALLOWED_FIELDS` 与 `GEAR_FIELDS` 声明 `"gearFont"` 白名单，校验 `controller` 与 `pages` 对应键的合法性；
- **画布激活态预览**：编辑器在渲染文本时，优先检测图元 `gears["gearFont"]` 在当前激活页面的映射值；若未命中则回退到 `default` 或组件固有 `fontId`。

---

## 5. 导出期图集混打与 UV 回写规则

### 5.1 字体与字形依赖自动收集
在执行项目或页面导出（`GameUiExportService`）时，收集流程不仅收集页面内普通图片的 `assetHash`，还会深层扫描字体依赖：
1. 收集待导出页面中全部 `TEXT` / `INPUT` 组件的 `props.fontId`；
2. 扫描图元 `block.gears["gearFont"]` 的 `pages` 映射及 `default` 引用的所有非空 `fontId`（确保在非默认控制器状态下引用的字体也能被完整打包）；
3. 载入上述所有命中字体的 `BitmapFontDefinition`，将其包含的全部 `glyph.assetHash` 汇总加入待打包素材切片池。

### 5.2 图集混打与 UV 帧信息回写
- **图集混打**：位图字体切片遵从素材库中各单图自身的 `atlasExportMode` 与 `atlasGroup` 配置。默认情况下，字形图片可与界面背景、按钮底图等常规 UI 切片**混打入同一张公共图集**，也可以划入独立图集组；
- **打包回写**：`AtlasPackerService.packBundle(...)` 打包生成图集后，导出服务根据切片名称与帧映射表，为每个字形注入图集文件名及 `region`（UV / 像素裁剪坐标矩形），输出适配客户端运行时的图集态字体元数据。
