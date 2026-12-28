package com.uiforge.service.controller

import com.uiforge.model.controller.ControllerBinding
import com.uiforge.model.controller.ControllerBindingRole
import com.uiforge.model.controller.ControllerDef
import com.uiforge.model.controller.ControllerPageDef
import com.uiforge.model.ui.BlockProperties
import com.uiforge.model.ui.SerialRect
import com.uiforge.model.ui.UIBlockType
import com.uiforge.model.ui.UIStudioBlock
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * [ControllerLogicEngine] 单元测试。
 *
 * 覆盖：
 * 1. [ControllerLogicEngine.parseControllers] 与 [ControllerLogicEngine.parseControllersFromRoot] 多格式解析与越界钳位；
 * 2. [ControllerLogicEngine.parseActivePages] 映射产出；
 * 3. [ControllerLogicEngine.extractBindingsFromJson] 提取 relatedController / gears / gearDisplay 简写；
 * 4. [ControllerLogicEngine.extractBindingsFromBlock] 提取 block.gears 与 ButtonProperties.relatedController；
 * 5. [ControllerLogicEngine.resolveNodeState] 基础显隐、多控制器 AND 语义、属性解析与越界钳位、以及空/未命中回退。
 */
class ControllerLogicEngineTest {

    @Test
    fun testParseControllers_formatsAndClamp() {
        val ctrlJson = buildJsonObject {
            put("name", "modeCtrl")
            put("selectedIndex", 99) // 越界，应钳位到最大有效索引 2
            put("pages", buildJsonArray {
                add("0,默认")
                add("tab1")
                addJsonObject {
                    put("id", "2")
                    put("name", "设置")
                }
            })
        }

        val controllers = ControllerLogicEngine.parseControllers(listOf(ctrlJson))
        assertEquals(1, controllers.size)
        val ctrl = controllers.first()
        assertEquals("modeCtrl", ctrl.name)
        assertEquals(2, ctrl.selectedIndex)
        assertEquals(3, ctrl.pages.size)

        assertEquals(ControllerPageDef(index = 0, name = "默认", rawEntry = "0,默认"), ctrl.pages[0])
        assertEquals(ControllerPageDef(index = 1, name = "tab1", rawEntry = "tab1"), ctrl.pages[1])
        assertEquals(ControllerPageDef(index = 2, name = "设置", rawEntry = "2,设置"), ctrl.pages[2])

        // 负数越界钳位至 0
        val ctrlNegativeJson = buildJsonObject {
            put("name", "negCtrl")
            put("selectedIndex", -5)
            put("pages", buildJsonArray {
                add("0,A")
                add("1,B")
            })
        }
        val negResult = ControllerLogicEngine.parseControllers(listOf(ctrlNegativeJson))
        assertEquals(0, negResult.first().selectedIndex)

        // parseControllersFromRoot
        val rootObj = buildJsonObject {
            put("controllers", buildJsonArray {
                add(ctrlJson)
            })
        }
        val rootControllers = ControllerLogicEngine.parseControllersFromRoot(rootObj)
        assertEquals(1, rootControllers.size)
        assertEquals("modeCtrl", rootControllers.first().name)
        assertEquals(2, rootControllers.first().selectedIndex)
    }

    @Test
    fun testParseActivePages() {
        val controllers = listOf(
            ControllerDef(
                name = "tabCtrl",
                pages = listOf(
                    ControllerPageDef(0, "Page0", "0,Page0"),
                    ControllerPageDef(1, "Page1", "1,Page1")
                ),
                selectedIndex = 1
            ),
            ControllerDef(
                name = "stateCtrl",
                pages = listOf(
                    ControllerPageDef(0, "Normal", "0,Normal"),
                    ControllerPageDef(1, "Hover", "1,Hover"),
                    ControllerPageDef(2, "Pressed", "2,Pressed")
                ),
                selectedIndex = 2
            )
        )

        val activePages = ControllerLogicEngine.parseActivePages(controllers)
        assertEquals(2, activePages.size)
        assertEquals(1, activePages["tabCtrl"])
        assertEquals(2, activePages["stateCtrl"])
    }

    @Test
    fun testExtractBindingsFromJson() {
        val controllers = listOf(
            ControllerDef(
                name = "c1",
                pages = listOf(
                    ControllerPageDef(0, "Norm", "0,Norm"),
                    ControllerPageDef(1, "Active", "1,Active")
                ),
                selectedIndex = 0
            )
        )

        val nodeJson = buildJsonObject {
            // 1. relatedController 触发绑定
            put("relatedController", "c1")
            put("pageId", "1")
            // 2. gears 显式数组
            put("gears", buildJsonArray {
                addJsonObject {
                    put("controller", "c1")
                    put("type", "gearXY")
                    put("values", buildJsonObject {
                        put("0", "10,20")
                        put("1", "30,40")
                    })
                }
            })
            // 3. gearDisplay 简写
            put("gearDisplay", buildJsonObject {
                put("controller", "c1")
                put("pages", buildJsonArray {
                    add("0")
                })
            })
        }

        val bindings = ControllerLogicEngine.extractBindingsFromJson(nodeJson, controllers)
        assertEquals(3, bindings.size)

        val triggerBinding = bindings.find { it.role == ControllerBindingRole.TRIGGER_SWITCH }
        assertNotNull(triggerBinding)
        assertEquals("c1", triggerBinding.controllerName)
        assertEquals("controller.switch", triggerBinding.propertyLabel)
        assertEquals("1", triggerBinding.triggerPageId)

        val xyBinding = bindings.find { it.propertyLabel == "gearXY" }
        assertNotNull(xyBinding)
        assertEquals(ControllerBindingRole.CONTROLLED_BY, xyBinding.role)
        assertEquals("10,20", xyBinding.pageValues[0])
        assertEquals("30,40", xyBinding.pageValues[1])

        val displayBinding = bindings.find { it.propertyLabel == "gearDisplay" }
        assertNotNull(displayBinding)
        assertEquals(ControllerBindingRole.CONTROLLED_BY, displayBinding.role)
        assertEquals("VISIBLE", displayBinding.pageValues[0])
        assertEquals("HIDDEN", displayBinding.pageValues[1])
    }

    @Test
    fun testExtractBindingsFromBlock() {
        val controllers = listOf(
            ControllerDef(
                name = "c1",
                pages = listOf(
                    ControllerPageDef(0, "Tab0", "0,Tab0"),
                    ControllerPageDef(1, "Tab1", "1,Tab1")
                ),
                selectedIndex = 0
            )
        )

        val gearObj = buildJsonObject {
            put("controller", "c1")
            put("type", "gearSize")
            put("values", buildJsonObject {
                put("0", "100,50")
                put("1", "200,80")
            })
        }

        val block = UIStudioBlock(
            id = "btn_1",
            type = UIBlockType.BUTTON,
            bounds = SerialRect(0f, 0f, 100f, 50f),
            gears = listOf(gearObj),
            properties = BlockProperties.ButtonProperties(
                relatedController = "c1",
                pageId = "1"
            )
        )

        val bindings = ControllerLogicEngine.extractBindingsFromBlock(block, controllers)
        assertEquals(2, bindings.size)

        val sizeBinding = bindings.find { it.propertyLabel == "gearSize" }
        assertNotNull(sizeBinding)
        assertEquals(ControllerBindingRole.CONTROLLED_BY, sizeBinding.role)
        assertEquals("100,50", sizeBinding.pageValues[0])
        assertEquals("200,80", sizeBinding.pageValues[1])

        val triggerBinding = bindings.find { it.role == ControllerBindingRole.TRIGGER_SWITCH }
        assertNotNull(triggerBinding)
        assertEquals("c1", triggerBinding.controllerName)
        assertEquals("controller.switch", triggerBinding.propertyLabel)
        assertEquals("1", triggerBinding.triggerPageId)
    }

    @Test
    fun testResolveNodeState_baseVisibleFalse() {
        val bindings = listOf(
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearDisplay",
                pageValues = mapOf(0 to "VISIBLE")
            )
        )
        val state = ControllerLogicEngine.resolveNodeState(
            baseVisible = false,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 0)
        )
        assertFalse(state.isVisible)
    }

    @Test
    fun testResolveNodeState_gearDisplayMultiControllerAnd() {
        val bindings = listOf(
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearDisplay",
                pageValues = mapOf(0 to "VISIBLE", 1 to "HIDDEN")
            ),
            ControllerBinding(
                controllerName = "c2",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearDisplay",
                pageValues = mapOf(0 to "VISIBLE", 1 to "HIDDEN")
            )
        )

        // c1:0(VISIBLE), c2:0(VISIBLE) -> 可见
        val stateAllVisible = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 0, "c2" to 0)
        )
        assertTrue(stateAllVisible.isVisible)

        // c1:0(VISIBLE), c2:1(HIDDEN) -> 任意一个隐藏则隐藏 (AND 语义)
        val stateOneHidden = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 0, "c2" to 1)
        )
        assertFalse(stateOneHidden.isVisible)

        // c1:1(HIDDEN), c2:1(HIDDEN) -> 隐藏
        val stateAllHidden = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 1, "c2" to 1)
        )
        assertFalse(stateAllHidden.isVisible)
    }

    @Test
    fun testResolveNodeState_propertyOverridesAndClamping() {
        val bindings = listOf(
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearXY",
                pageValues = mapOf(0 to "10,20", 1 to "x=30, y=40")
            ),
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearSize",
                pageValues = mapOf(0 to "100,50")
            ),
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearLook",
                pageValues = mapOf(0 to "0.5", 1 to "1.5", 2 to "-0.2")
            ),
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearColor",
                pageValues = mapOf(0 to "#FF0000", 1 to "color=#00FF00")
            ),
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearText",
                pageValues = mapOf(0 to "Hello", 1 to "text=World")
            ),
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearIcon",
                pageValues = mapOf(0 to "assets/icon.png", 1 to "icon=assets/btn.png")
            )
        )

        // 状态 0: 基础覆盖验证
        val state0 = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 0)
        )
        assertTrue(state0.isVisible)
        assertEquals(10f, state0.x)
        assertEquals(20f, state0.y)
        assertEquals(100f, state0.width)
        assertEquals(50f, state0.height)
        assertEquals(0.5f, state0.alpha)
        assertEquals("#FF0000", state0.colorHex)
        assertEquals("Hello", state0.text)
        assertEquals("assets/icon.png", state0.icon)

        // 状态 1: 键值对解析与 alpha 上限钳位 (1.5 -> 1.0f)
        val state1 = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 1)
        )
        assertEquals(30f, state1.x)
        assertEquals(40f, state1.y)
        assertEquals(1.0f, state1.alpha)
        assertEquals("#00FF00", state1.colorHex)
        assertEquals("World", state1.text)
        assertEquals("assets/btn.png", state1.icon)

        // 状态 2: alpha 下限钳位 (-0.2 -> 0.0f)
        val state2 = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("c1" to 2)
        )
        assertEquals(0.0f, state2.alpha)
    }

    @Test
    fun testResolveNodeState_emptyOrUnmatched() {
        val bindings = listOf(
            ControllerBinding(
                controllerName = "c1",
                role = ControllerBindingRole.CONTROLLED_BY,
                propertyLabel = "gearXY",
                pageValues = mapOf(0 to "10,20")
            )
        )

        // activeControllerPages 为空时
        val emptyState = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = emptyMap()
        )
        assertTrue(emptyState.isVisible)
        assertNull(emptyState.x)
        assertNull(emptyState.y)
        assertNull(emptyState.width)
        assertNull(emptyState.height)
        assertNull(emptyState.alpha)
        assertNull(emptyState.colorHex)
        assertNull(emptyState.text)
        assertNull(emptyState.icon)

        // activeControllerPages 未命中控制器时
        val unmatchedState = ControllerLogicEngine.resolveNodeState(
            baseVisible = true,
            bindings = bindings,
            activeControllerPages = mapOf("unmatchedCtrl" to 0)
        )
        assertTrue(unmatchedState.isVisible)
        assertNull(unmatchedState.x)
        assertNull(unmatchedState.y)
        assertNull(unmatchedState.width)
        assertNull(unmatchedState.height)
        assertNull(unmatchedState.alpha)
        assertNull(unmatchedState.colorHex)
        assertNull(unmatchedState.text)
        assertNull(unmatchedState.icon)
    }
}
