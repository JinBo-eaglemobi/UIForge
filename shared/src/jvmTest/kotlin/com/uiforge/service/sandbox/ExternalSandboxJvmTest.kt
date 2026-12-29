package com.uiforge.service.sandbox

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import com.uiforge.model.app.AppScreen
import com.uiforge.model.app.LayoutMode
import com.uiforge.model.app.ThemeMode
import com.uiforge.model.sandbox.SandboxContentType
import com.uiforge.model.sandbox.SandboxLayoutFormat
import com.uiforge.service.game.GameUiExportService
import com.uiforge.ui.sandbox.ExternalSandboxScreen
import com.uiforge.ui.theme.AppTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Color as SkiaColor
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface as SkiaSurface
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 外部文件只读隔离沙盒全链路 JVM 集成与可视化渲染测试。
 *
 * 覆盖安全边界校验（路径穿越/超限深度/扩展名白名单）、导出布局 JSON 识别与同目录/图集/缺失资源解析、
 * Markdown 标题大纲提取，并通过 `ImageComposeScene` 离屏渲染三种视图模式输出高清截图。
 */
class ExternalSandboxJvmTest {

    @Test
    fun testSecurityTraversalAndDepthLimits(): Unit = runBlocking {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "opencode/sandbox_test_sec_${System.currentTimeMillis()}")
        tempDir.mkdirs()
        try {
            assertTrue(SandboxSecurityConfig.isTextLayoutOrDocExtension("C:\\demo\\layout.json"))
            assertTrue(SandboxSecurityConfig.isTextLayoutOrDocExtension("/tmp/readme.MD"))
            assertFalse(SandboxSecurityConfig.isTextLayoutOrDocExtension("C:\\demo\\evil.exe"))
            assertFalse(SandboxSecurityConfig.isTextLayoutOrDocExtension("C:\\demo\\image.png"))
            assertTrue(SandboxSecurityConfig.isAllowedSandboxFile("C:\\demo\\ui_bundle.bin"))
            assertFalse(SandboxSecurityConfig.isAllowedSandboxFile("   "))

            // 目录穿越与外部协议严格阻断
            assertNull(SandboxSecurityConfig.sanitizeRelativeSegments("../secret.png"))
            assertNull(SandboxSecurityConfig.sanitizeRelativeSegments("assets/../../secret.png"))
            assertNull(SandboxSecurityConfig.sanitizeRelativeSegments("C:\\Windows\\system.ini"))
            assertNull(SandboxSecurityConfig.sanitizeRelativeSegments("http://evil.example/a.png"))
            assertNull(SandboxSecurityConfig.sanitizeRelativeSegments("file:///etc/passwd"))
            val safeSegs = SandboxSecurityConfig.sanitizeRelativeSegments("assets/btn.png")
            assertNotNull(safeSegs)
            assertEquals(
                "${tempDir.absolutePath}${File.separator}assets${File.separator}btn.png",
                SandboxSecurityConfig.joinSafePath(tempDir.absolutePath, safeSegs)
            )

            // 深度超限 JSON 拦截（> 64 层）
            val deepJson = "{".repeat(70) + "\"a\":1" + "}".repeat(70)
            val outcome = SandboxJsonLayoutParser.parse(
                rawText = deepJson,
                fileName = "deep.json",
                baseDir = tempDir.absolutePath,
                assetResolver = SandboxAssetResolver(tempDir.absolutePath)
            )
            assertNotNull(outcome.errorMessage)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun testSandboxEndToEndParsingAndVisualRendering(): Unit = runBlocking {
        val outDir = File("C:\\Users\\10371\\AppData\\Local\\Temp\\opencode\\sandbox_test")
        outDir.mkdirs()

        // 1. 准备同目录测试图片资产（btn_play.png 与 atlas_0.png + atlas_0.json）
        writeSolidPng(File(outDir, "btn_play.png"), 220, 88, SkiaColor.makeRGB(34, 197, 94))
        writeAtlasPng(File(outDir, "atlas_0.png"))
        File(outDir, "atlas_0.json").writeText(
            """
            {
              "frames": {
                "badge_vip.png": {
                  "frame": { "x": 10, "y": 10, "w": 110, "h": 48 }
                }
              }
            }
            """.trimIndent()
        )

        // 2. 准备导出的 UI Studio 布局 JSON（同时覆盖同目录散图、图集切片、缺失资产红框与嵌套按钮文本）
        val layoutJsonFile = File(outDir, "sample_layout.json")
        layoutJsonFile.writeText(
            """
            {
              "type": "panel",
              "name": "MainLobbyPanel",
              "x": 0,
              "y": 0,
              "width": 1280,
              "height": 720,
              "background": { "type": "graph", "fillColor": "#1A2234" },
              "elements": [
                {
                  "type": "icon",
                  "name": "MissingHeroBanner",
                  "x": 80,
                  "y": 60,
                  "width": 520,
                  "height": 220,
                  "url": "missing_banner.png"
                },
                {
                  "type": "icon",
                  "name": "VipBadgeFromAtlas",
                  "x": 980,
                  "y": 56,
                  "width": 200,
                  "height": 88,
                  "url": "badge_vip.png"
                },
                {
                  "type": "button",
                  "name": "StartSpinButton",
                  "x": 480,
                  "y": 480,
                  "width": 320,
                  "height": 110,
                  "elements": [
                    {
                      "type": "icon",
                      "name": "StartSpinBg",
                      "x": 0,
                      "y": 0,
                      "width": 320,
                      "height": 110,
                      "url": "btn_play.png"
                    },
                    {
                      "type": "text",
                      "name": "StartSpinLabel",
                      "x": 0,
                      "y": 24,
                      "width": 320,
                      "height": 62,
                      "text": "PLAY NOW",
                      "fontSize": 32,
                      "color": "#FFFFFF",
                      "bold": true,
                      "align": "center",
                      "valign": "middle"
                    }
                  ]
                }
              ]
            }
            """.trimIndent()
        )

        // 3. 准备普通非布局 JSON
        val rawJsonFile = File(outDir, "sample_raw.json")
        rawJsonFile.writeText(
            """
            {
              "service": "SandboxVerification",
              "version": 2,
              "isolated": true,
              "nullableHint": null,
              "features": ["json-tree", "layout-auto-detect", "same-dir-assets", "markdown-outline"]
            }
            """.trimIndent()
        )

        // 4. 准备多级 Markdown 文档（含代码块伪标题屏蔽验证）
        val mdFile = File(outDir, "sample_doc.md")
        mdFile.writeText(
            """
            # 外部文件隔离沙盒规范

            欢迎使用 **UIForge** 只读隔离沙盒预览模式。

            ## 一、安全沙盒边界
            - 单文件限制 10 MB
            - 严禁 `..` 路径穿越与跨盘符访问

            ```bash
            # 这是代码块中的注释，绝对不能进入右侧标题大纲
            echo "sandbox safe"
            ```

            ### 1.1 资产查找优先级
            优先匹配同目录散图，随后匹配同目录或 `assets/` 下的图集配置。

            ## 二、渲染规则对照
            | 类型 | 规则 |
            | --- | --- |
            | 布局 JSON | 还原界面与红框缺失占位 |
            | Markdown | 正文渲染与右侧大纲跳转 |
            """.trimIndent()
        )

        // 验证 Markdown 大纲解析屏蔽了代码块内的 # 注释
        val headings = SandboxMarkdownHeadingParser.parseHeadings(mdFile.readText())
        assertEquals(4, headings.size)
        assertEquals(listOf("外部文件隔离沙盒规范", "一、安全沙盒边界", "1.1 资产查找优先级", "二、渲染规则对照"), headings.map { it.title })

        // 启动沙盒管理器载入 3 个外部文件
        val manager = ExternalSandboxManager()
        var currentScreen = AppScreen.HOME
        manager.openDroppedFiles(
            paths = listOf(layoutJsonFile.absolutePath, rawJsonFile.absolutePath, mdFile.absolutePath),
            currentScreen = currentScreen,
            onNavigateToSandbox = { currentScreen = AppScreen.EXTERNAL_SANDBOX }
        )

        // 等待异步解析完成
        repeat(40) {
            if (manager.state.value.tabs.size == 3 && manager.state.value.tabs.none { it.isLoading }) {
                return@repeat
            }
            delay(50)
        }
        assertEquals(AppScreen.EXTERNAL_SANDBOX, currentScreen)

        val tabs = manager.state.value.tabs
        assertEquals(3, tabs.size)
        val layoutTab = tabs[0]
        assertEquals(SandboxContentType.JSON_LAYOUT, layoutTab.contentType)
        assertEquals(SandboxLayoutFormat.UI_STUDIO_PANEL, layoutTab.layoutFormat)
        val page = layoutTab.layoutPages.first()
        assertEquals(2, page.resolvedAssetCount)
        assertEquals(3, page.totalAssetRefCount)
        assertEquals(listOf("missing_banner.png"), page.missingAssetUrls)

        val rawTab = tabs[1]
        assertEquals(SandboxContentType.JSON_RAW, rawTab.contentType)
        assertFalse(rawTab.isLayoutDetected)

        val mdTab = tabs[2]
        assertEquals(SandboxContentType.MARKDOWN, mdTab.contentType)
        assertEquals(4, mdTab.markdownHeadings.size)

        // 5. 使用 Compose ImageComposeScene 离屏渲染 3 个真实视图截图供视觉审查
        manager.switchTab(layoutTab.tabId)
        renderSandboxToPng(manager, File(outDir, "render_layout.png"))

        manager.switchTab(rawTab.tabId)
        renderSandboxToPng(manager, File(outDir, "render_json.png"))

        manager.switchTab(mdTab.tabId)
        renderSandboxToPng(manager, File(outDir, "render_markdown.png"))

        assertTrue(File(outDir, "render_layout.png").length() > 5_000L)
        assertTrue(File(outDir, "render_json.png").length() > 5_000L)
        assertTrue(File(outDir, "render_markdown.png").length() > 5_000L)

        // 验证关闭清理后可安全回退原始界面
        var returnedTo: AppScreen? = null
        manager.closeAllAndClear { returnedTo = it }
        assertEquals(AppScreen.HOME, returnedTo)
        assertTrue(manager.state.value.tabs.isEmpty())
    }

    @Test
    fun testUifbBinaryControllersSrcOpenAndDirectoryCheck() = runBlocking {
        val outDir = File("C:/Users/10371/AppData/Local/Temp/opencode/sandbox_v4_test")
        val emptyDir = File(outDir, "empty_sub_folder")
        outDir.mkdirs()
        emptyDir.mkdirs()
        try {
            // 1. 验证跨平台目录判定（空目录不误判为文件）
            assertTrue(com.uiforge.utils.isLocalDirectory(emptyDir.absolutePath))

            // 2. 准备子面板 SubDialog.bin (UIFB 二进制)
            val subJson = """
                {
                  "type": "panel",
                  "name": "SubDialog",
                  "width": 420,
                  "height": 260,
                  "background": { "type": "graph", "fillColor": "#FF252A36" },
                  "elements": [
                    { "type": "text", "name": "txt_sub_title", "x": 20, "y": 20, "width": 240, "height": 32, "text": "Sub Dialog Opened", "fontSize": 20, "color": "#FFFFFFFF" }
                  ]
                }
            """.trimIndent()
            val subBinFile = File(outDir, "SubDialog.bin")
            subBinFile.writeBytes(GameUiExportService.packBinaryBundle(subJson.toByteArray(Charsets.UTF_8)))

            // 3. 准备主面板 MainPanel.bin (包含 controllers, transitions, gears, relations, src 引用)
            val mainJson = """
                {
                  "type": "panel",
                  "name": "MainPanel",
                  "width": 800,
                  "height": 480,
                  "controllers": [
                    { "name": "c1", "pages": ["0,隐藏角标", "1,显示角标"], "selectedIndex": 0 }
                  ],
                  "transitions": [
                    { "name": "t_enter", "autoPlay": true, "items": [{ "target": "btn_open_sub" }] }
                  ],
                  "elements": [
                    {
                      "type": "panel",
                      "name": "sub_entry",
                      "x": 40,
                      "y": 40,
                      "width": 320,
                      "height": 180,
                      "src": "res/layout/SubDialog.json"
                    },
                    {
                      "type": "button",
                      "name": "btn_open_sub",
                      "x": 400,
                      "y": 60,
                      "width": 180,
                      "height": 56,
                      "text": "Switch State",
                      "relatedController": "c1",
                      "pageId": "1",
                      "downEffect": "scale",
                      "mode": "Common"
                    },
                    {
                      "type": "text",
                      "name": "badge_hot",
                      "x": 400,
                      "y": 140,
                      "width": 160,
                      "height": 36,
                      "text": "HOT",
                      "fontSize": 18,
                      "color": "#FFFF5252",
                      "gearDisplay": {
                        "controller": "c1",
                        "pages": ["1"]
                      }
                    }
                  ]
                }
            """.trimIndent()
            val mainBinFile = File(outDir, "MainPanel.bin")
            mainBinFile.writeBytes(GameUiExportService.packBinaryBundle(mainJson.toByteArray(Charsets.UTF_8)))

            val manager = ExternalSandboxManager()
            manager.openDroppedFiles(
                paths = listOf(mainBinFile.absolutePath),
                currentScreen = AppScreen.HOME,
                onNavigateToSandbox = {}
            )

            repeat(40) {
                val t = manager.state.value.activeTab
                if (t != null && !t.isLoading) return@repeat
                delay(50)
            }

            val mainTab = manager.state.value.activeTab
            assertNotNull(mainTab)
            assertTrue(mainTab.isUifbBinary)
            assertTrue(mainTab.isLayoutDetected)
            val page = mainTab.activeLayoutPage
            assertNotNull(page)
            assertEquals(1, page.controllers.size)
            assertEquals("c1", page.controllers.first().name)
            assertEquals(1, page.transitions.size)

            val srcNode = page.rootNodes.find { it.name == "sub_entry" }
            assertNotNull(srcNode)
            assertEquals("res/layout/SubDialog.json", srcNode.externalSrc)
            assertTrue(srcNode.relations.isNotEmpty())

            val btnNode = page.rootNodes.find { it.name == "btn_open_sub" }
            assertNotNull(btnNode)
            assertTrue(btnNode.controllerBindings.isNotEmpty())

            // 选中按钮节点，并离屏渲染三栏布局检查效果
            manager.selectLayoutNode(mainTab.tabId, btnNode.id)
            renderSandboxToPng(manager, File(outDir, "render_layout_v4.png"))

            // 4. 验证双击 src 模块直接打开 SubDialog.bin 到新页签
            manager.openExternalSrcInNewTab(mainTab.tabId, srcNode)
            repeat(40) {
                if (manager.state.value.tabs.size >= 2 &&
                    manager.state.value.activeTab?.isLoading == false
                ) return@repeat
                delay(50)
            }

            assertEquals(2, manager.state.value.tabs.size)
            val subTab = manager.state.value.activeTab
            assertNotNull(subTab)
            assertTrue(subTab.isUifbBinary)
            assertEquals("SubDialog.bin", subTab.fileName)

            // 5. 验证独立导出复合按钮组件（type = "button"，如 CouponItem.json）直接识别为界面预览
            val couponFile = File(outDir, "CouponItem.json")
            couponFile.writeText(
                """
                {
                  "type": "button",
                  "name": "CouponItem",
                  "width": 514,
                  "height": 132,
                  "mode": "Check",
                  "controllers": [
                    { "name": "button", "pages": ["0,up", "1,down", "2,over", "3,selectedOver"], "selectedIndex": 0 }
                  ],
                  "elements": [
                    { "type": "icon", "name": "bg", "x": 0, "y": 0, "width": 514, "height": 132, "url": "coupon_bg.png" },
                    { "type": "text", "name": "title", "x": 24, "y": 40, "width": 320, "height": 42, "text": "Coupon -20%", "fontSize": 28, "color": "#FFD54F" }
                  ]
                }
                """.trimIndent()
            )
            manager.openDroppedFiles(listOf(couponFile.absolutePath), AppScreen.HOME) {}
            repeat(40) {
                val active = manager.state.value.activeTab
                if (active != null && active.fileName == "CouponItem.json" && !active.isLoading) return@repeat
                delay(50)
            }
            val couponTab = manager.state.value.activeTab
            assertNotNull(couponTab)
            assertTrue(couponTab.isLayoutDetected)
            assertEquals(SandboxLayoutFormat.UI_STUDIO_PANEL, couponTab.layoutFormat)
            assertEquals(SandboxContentType.JSON_LAYOUT, couponTab.contentType)
            val couponPage = couponTab.activeLayoutPage
            assertNotNull(couponPage)
            assertEquals(514f, couponPage.width)
            assertEquals(132f, couponPage.height)
            assertEquals(1, couponPage.controllers.size)
            assertEquals(2, couponPage.rootNodes.size)

            manager.closeAllAndClear {}
        } finally {
            emptyDir.deleteRecursively()
        }
    }

    private suspend fun renderSandboxToPng(manager: ExternalSandboxManager, outputFile: File) {
        val scene = ImageComposeScene(
            width = 1440,
            height = 900,
            density = Density(1f)
        ) {
            AppTheme(
                themeMode = ThemeMode.DARK,
                layoutMode = LayoutMode.COMPACT
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val sandboxState by manager.state.collectAsState()
                    ExternalSandboxScreen(
                        state = sandboxState,
                        sandboxManager = manager,
                        onAllTabsClosed = {}
                    )
                }
            }
        }
        try {
            // 推进几帧以确保异步位图解码与 fitToViewport LaunchedEffect 完成绘制
            repeat(8) {
                scene.render(it * 16_000_000L)
                delay(40)
            }
            val image = scene.render(9 * 16_000_000L)
            val data = image.encodeToData(EncodedImageFormat.PNG)
                ?: error("Failed to encode PNG for ${outputFile.name}")
            outputFile.writeBytes(data.bytes)
        } finally {
            scene.close()
        }
    }

    private fun writeSolidPng(file: File, width: Int, height: Int, color: Int) {
        val surface = SkiaSurface.makeRasterN32Premul(width, height)
        try {
            surface.canvas.clear(color)
            val data = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!
            file.writeBytes(data.bytes)
        } finally {
            surface.close()
        }
    }

    private fun writeAtlasPng(file: File) {
        val surface = SkiaSurface.makeRasterN32Premul(256, 128)
        try {
            surface.canvas.clear(SkiaColor.TRANSPARENT)
            val paint = Paint().apply { color = SkiaColor.makeRGB(245, 158, 11) }
            surface.canvas.drawRect(Rect.makeXYWH(10f, 10f, 110f, 48f), paint)
            val data = surface.makeImageSnapshot().encodeToData(EncodedImageFormat.PNG)!!
            file.writeBytes(data.bytes)
        } finally {
            surface.close()
        }
    }
}
