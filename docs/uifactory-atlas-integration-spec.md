# UIFactory 图集（Texture Atlas）加载与还原改造规范

> **目标受众**：`@boge-mvp/game-lib`（`UIFactory` / `tsCore.js`）维护方  
> **关联工程**：UIForge 导出管线（`AtlasPackerService` + `GameUiExportService`）  
> **问题背景**：UIForge 默认已开启图集打包（`packAtlas = true`、`atlasTrimTransparent = true`、`atlasAutoPage = true`），导出后产物为 `atlas_0.png ... atlas_N.png` 与坐标描述文件 `atlas.json`（默认共用单配置）或 `atlas_0.json ...`。当前 `@boge-mvp/game-lib@2.7.3` 运行时尚未接入图集帧解析，导致页面仍请求原始散图 URL 并出现大量 `404 Not Found`。

---

## 一、现状与根因定位

### 1.1 实测现象（以 `New_UI_Project2_Runtime` 为例）
- `atlas_0.png` ~ `atlas_3.png` 均返回 **`200 OK`**；
- 布局中引用的 19 张散图（如 `bg_beach_soccer.jpg`、`reel_frame.png`、`sym_crest_red_gold.png` 等）均返回 **`404 Not Found`**；
- UIForge 已在 `GameUiExportService.purgeLegacyExportArtifacts` 修复了 `BINARY` 模式下误删 `atlas.json` / `atlas_*.json` 的问题，并在 `syncExportAssetsToResJs` 中同步注册了图集图片与描述文件。

### 1.2 `@boge-mvp/game-lib@2.7.3` 代码定位
在 `dist/tsCore.js` 中，当前资源加载链路为：

1. **`UIFactoryPipeline` 图片加载（约 `tsCore.js:7557-7577`）**：
   ```js
   if (imgConf.url) {
       const tex = UIFactory.getFguiTexture(imgConf.url);
       if (tex && node.image) {
           UIFactoryPipeline.applyImageTexture(node, tex, imgConf);
       } else {
           const formattedUrl = UIFactory.formatResUrl(imgConf.url);
           // 直接走散图缓存/加载，未查询图集元数据
           fgui.AssetProxy.inst.load(formattedUrl, ..., undefined, Laya.Loader.IMAGE);
       }
   }
   ```
2. **`UIFactory.getFguiTexture(url)`（约 `tsCore.js:9792-9799`）**：
   仅查询 `fgui.UIPackage.getItemAssetByURL("ui://" + url)`，未查询 UIForge 导出的 JSON 图集。
3. **其他图片消费点**：
   `GButton`（`icon` / `selectedIcon`，约 `7728`/`7732`）、`GLabel`（`icon`，约 `7768`）、`GComboBox`（`icons`，约 `6715`/`7786`）、`GTree` 节点图标（约 `6857`）、`GMovieClip`（`frames`，约 `7833`）均直接调用 `UIFactory.formatResUrl(url)`。

---

## 二、UIForge 导出产物与元数据协议

### 2.1 `res.js` 注册清单
UIForge 的 `GameUiExportService.syncExportAssetsToResJs` 会将导出目录中的以下文件自动写入 `build/assets/<subDir>/res.js`：
- 布局文件：`type: "arraybuffer"`（BINARY 模式）或 `type: "json"`（JSON 模式）
- 图集图片：`atlas_0.png`, `atlas_1.png`, ...（`type: "image"`）
- 图集描述文件：
  - 默认共用单配置模式：`atlas.json`（`type: "json"`）或 `atlas.atlas`（`type: "text"`）
  - 一图一配置模式：`atlas_0.json`, `atlas_1.json`, ...（`type: "json"`）或 `atlas_0.atlas`, ...（`type: "text"`）

### 2.2 格式 A（默认）：单配置多页 JSON（`atlas.json`）
兼容 TexturePacker MultiAtlas / Phaser 3：
```json
{
  "textures": [
    {
      "image": "atlas_0.png",
      "format": "RGBA8888",
      "size": { "w": 2048, "h": 1024 },
      "scale": 1,
      "frames": [
        {
          "filename": "sym_crest_red_gold.png",
          "frame": { "x": 2, "y": 2, "w": 180, "h": 176 },
          "rotated": false,
          "trimmed": true,
          "spriteSourceSize": { "x": 10, "y": 12, "w": 180, "h": 176 },
          "sourceSize": { "w": 200, "h": 200 }
        }
      ]
    }
  ],
  "meta": {
    "app": "UIForge",
    "version": "1.0"
  }
}
```

### 2.3 格式 B：一图一配置 JSON Hash（`atlas_0.json`、`atlas_1.json` ...）
兼容 TexturePacker / PixiJS / LayaAir：
```json
{
  "frames": {
    "sym_crest_red_gold.png": {
      "frame": { "x": 2, "y": 2, "w": 180, "h": 176 },
      "rotated": false,
      "trimmed": true,
      "spriteSourceSize": { "x": 10, "y": 12, "w": 180, "h": 176 },
      "sourceSize": { "w": 200, "h": 200 }
    }
  },
  "meta": {
    "app": "UIForge",
    "version": "1.0",
    "image": "atlas_0.png",
    "format": "RGBA8888",
    "size": { "w": 2048, "h": 1024 },
    "scale": "1"
  }
}
```

### 2.4 格式 C（可选）：libGDX / Spine 文本（`.atlas`）
```text
atlas_0.png
size: 2048,1024
format: RGBA8888
filter: Linear,Linear
repeat: none
sym_crest_red_gold
  rotate: false
  xy: 2, 2
  size: 180, 176
  orig: 200, 200
  offset: 10, 12
  index: -1
```
> 注意：`.atlas` 中 `offset` 的 Y 轴遵循 libGDX 规范（自底向上），计算公式为 `origHeight - trimY - trimH`；**Web/Laya 端推荐默认使用 JSON 格式（格式 A / B）**。

---

## 三、关键几何与像素还原规则（务必对齐）

1. **`frame` 尺寸含义**：
   - `frame.x`, `frame.y`：切片在图集 PNG 中的左上角坐标。
   - `frame.w`, `frame.h`：**未旋转的裁切后尺寸**（与 `spriteSourceSize.w`、`spriteSourceSize.h` 一致）。
   - **重要**：当 `rotated === true` 时，该切片在图集 PNG 上实际占据的矩形区域为 **`width = frame.h`、`height = frame.w`**。
2. **旋转方向（`rotated === true`）**：
   - UIForge 使用 Skia 在屏幕坐标系（左上角为原点，Y 轴向下）执行**顺时针旋转 90°** 绘制：
     ```kotlin
     canvas.translate((frame.x + frame.height).toFloat(), frame.y.toFloat())
     canvas.rotate(90f)
     canvas.drawImageRect(srcImage, srcRect, Rect.makeWH(frame.width.toFloat(), frame.height.toFloat()), ...)
     ```
   - 运行时还原时需执行**逆时针旋转 90°**（若使用的 LayaAir 版本不直接支持 `Laya.Texture` 的 90° 旋转 UV 标记，可在首次取帧时通过离屏 `<canvas>` 旋正生成并缓存 `Laya.Texture`）。
3. **透明边缘裁切还原（`trimmed === true`）**：
   - `sourceSize = { w: origW, h: origH }`：原始图片完整尺寸。
   - `spriteSourceSize = { x: offsetX, y: offsetY, w: trimW, h: trimH }`：有效非透明区域在原图中的左上角偏移与宽高。
   - 全透明图片会回退为 `1x1`（`trimmed: true`）。
   - 构造 Laya 子纹理时务必传入完整偏移与原始尺寸：
     ```ts
     const subTex = Laya.Texture.createFromTexture(
         baseTex,
         frame.x, frame.y, frame.w, frame.h,
         spriteSourceSize.x, spriteSourceSize.y,
         sourceSize.w, sourceSize.h
     );
     ```
     这样布局节点无需感知裁切，仍按原始宽高与锚点正确渲染。

---

## 四、`UIFactory` 改造清单与参考实现

### 4.1 需新增的能力
1. **图集帧索引注册表**：
   - 维护 `Map<string, AtlasFrameRecord>`（按规范化文件名及相对路径双键索引，统一将 `\` 转为 `/`）。
   - 提供静态方法：
     - `UIFactory.registerAtlas(atlasJson: any, baseDir?: string): void`：同时兼容格式 A（`Array.isArray(data.textures)`）与格式 B（`data.frames && data.meta?.image`）。
     - `UIFactory.getAtlasTexture(urlOrName: string): Laya.Texture | null`：
       - 按以下优先级匹配帧 key：`原始串` -> `去 query/hash` -> `反斜杠转正斜杠` -> `去除 resBasePath 前缀` -> `仅 basename`（如 `sym_crest_red_gold.png`）。
       - 找到元数据后，按 `baseDir + pageImage` 从 `Laya.loader.getRes(...)` 或 `fgui.AssetProxy.inst.getRes(...)` 获取大图 `Laya.Texture`，切出并缓存子纹理 `Laya.Texture`。
2. **自动发现与注册入口**：
   - 在 `UIFactory.loadBundle` / 资源预加载完成回调中，若 `res.js` 或 bundle 已加载 `atlas.json` 或 `atlas_*.json`，自动调用 `UIFactory.registerAtlas(json, dirOfMeta)`。
   - 兼容异步兜底：若 `atlas.json` 已注册但大图尚未完成加载，挂起加载大图完成后再 `applyImageTexture(node, subTex, imgConf)`（注意检查 `!node.isDisposed`）。
3. **接入图片渲染链路**：
   - **`UIFactoryPipeline`（`GImage`，约 `tsCore.js:7557-7577`）**：
     查帧优先级调整为：
     1. `UIFactory.getFguiTexture(imgConf.url)`（FGUI 二进制包内纹理）
     2. `UIFactory.getAtlasTexture(imgConf.url)`（UIForge 导出图集子纹理）
     3. 兜底散图加载：`UIFactory.formatResUrl(imgConf.url)` + `fgui.AssetProxy.inst.load(...)`
   - **可选同步改造（推荐）**：
     对于 `GButton`（`icon`/`selectedIcon`）、`GLabel`（`icon`）、`GComboBox`（`icons`）、`GTree` 图标与 `GMovieClip`（`frames`），同样优先尝试命中图集帧后再回退 `formatResUrl`。
4. **九宫格（`scale9Grid`）与平铺（`scaleByTile`）兼容**：
   - `Laya.Texture.createFromTexture` 产生的子纹理配合 `node.image.scale9Grid` 需实测验证裁切后偏移；若 Laya 在 `trimmed === true` 且开启 `scale9Grid` 时出现九宫格偏移，可对带 `scale9Grid` 的图元在离屏 `<canvas>` 还原为完整 `sourceSize` 尺寸后缓存纹理。

### 4.2 最小参考伪代码
```ts
// 1. 解析并注册（兼容单配置多页 & 一图一配置）
static registerAtlas(meta: any, baseDir = ""): void {
    if (!meta || typeof meta !== "object") return;
    const prefix = baseDir ? baseDir.replace(/\/+$/, "") + "/" : "";

    if (Array.isArray(meta.textures)) {
        // 格式 A: MultiAtlas (atlas.json)
        for (const page of meta.textures) {
            const pageUrl = prefix + page.image;
            for (const f of page.frames || []) {
                this.storeAtlasFrame(f.filename, pageUrl, f);
            }
        }
    } else if (meta.frames && meta.meta && meta.meta.image) {
        // 格式 B: JSON Hash (atlas_0.json)
        const pageUrl = prefix + meta.meta.image;
        for (const [name, f] of Object.entries(meta.frames)) {
            this.storeAtlasFrame(name, pageUrl, f);
        }
    }
}

// 2. 获取子纹理（支持裁切偏移还原与旋转旋正）
static getAtlasTexture(urlOrName: string): Laya.Texture | null {
    const rec = this.findAtlasFrame(urlOrName);
    if (!rec) return null;
    if (this._atlasTexCache.has(rec.cacheKey)) {
        return this._atlasTexCache.get(rec.cacheKey)!;
    }
    const baseTex = Laya.loader.getRes(rec.pageUrl) || fgui.AssetProxy.inst.getRes(rec.pageUrl);
    if (!baseTex) return null;

    const { frame, spriteSourceSize, sourceSize, rotated } = rec.data;
    const subTex = rotated
        ? this.createUnrotatedSubTexture(baseTex, frame, spriteSourceSize, sourceSize) // 逆时针 90° 旋正
        : Laya.Texture.createFromTexture(
              baseTex,
              frame.x, frame.y, frame.w, frame.h,
              spriteSourceSize?.x ?? 0,
              spriteSourceSize?.y ?? 0,
              sourceSize?.w ?? frame.w,
              sourceSize?.h ?? frame.h
          );
    this._atlasTexCache.set(rec.cacheKey, subTex);
    return subTex;
}
```

---

## 五、联调与验收清单

- [ ] **网络请求零 404**：打开预览页后，Network 面板仅请求 `atlas_0.png ... atlas_N.png` 与 `atlas.json`（或 `atlas_*.json`），不再发起散图请求。
- [ ] **多页分页图集**：当存在 `atlas_0.png` ~ `atlas_3.png` 时，跨页的所有图片均能正确渲染。
- [ ] **透明边缘裁切对齐**：开启 `atlasTrimTransparent = true` 导出的图片，渲染位置、宽高、中心点与未裁切时完全一致。
- [ ] **允许旋转对齐**：开启 `atlasAllowRotation = true` 导出且 `rotated: true` 的切片，朝向正确、无拉伸变形。
- [ ] **九宫格与图标**：`scale9Grid` 拉伸边框无错位；`GButton` / `GLabel` 图标正常显示。
- [ ] **关闭图集回归兼容**：当 UIForge 端设置 `packAtlas = false` 导出散图时，未命中图集注册表能无缝回退到 `formatResUrl` 散图加载。
