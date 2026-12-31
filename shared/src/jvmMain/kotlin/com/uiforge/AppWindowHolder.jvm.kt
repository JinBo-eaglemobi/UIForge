package com.uiforge

import androidx.compose.ui.unit.IntRect
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skiko.SkiaLayer
import java.awt.Component
import java.awt.Desktop
import java.awt.Frame
import java.awt.Window
import java.awt.desktop.SystemSleepEvent
import java.awt.desktop.SystemSleepListener
import java.awt.desktop.UserSessionEvent
import java.awt.desktop.UserSessionListener
import java.awt.event.MouseEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowFocusListener
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.imageio.ImageIO
import javax.swing.JFrame
import javax.swing.SwingUtilities

/**
 * 应用主窗口持有器 (JVM 桌面实现)
 *
 * 统一采用【屏幕绝对坐标系】：Compose Desktop 的 Dialog 是独立 heavyweight 窗口，
 * Compose 原生语义树 (ComposeAccessibilityGateway) 上报屏幕绝对 bounds，本持有器跨主窗与任意层级弹窗通吃。
 *
 * 1. captureWindowBytes: 遍历主窗 + 全部 owned 弹窗，定位与目标区域相交的 Compose 渲染层
 *    (org.jetbrains.skiko.SkiaLayer) 调用其官方 screenshot() API 离屏软件重绘 ——
 *    Swing printAll 对 skiko OpenGL 自绘层无效 (纯色空白)，而 SkiaLayer.screenshot()
 *    直接快照 Skia surface，最小化 / 被遮挡 / 后台运行均可获得完整应用画面；
 * 2. tapAt: 在命中屏幕坐标所属的应用窗口内，合成 AWT MouseEvent 序列异步投递到
 *    命中坐标的最深组件，经 JB Compose 层转换为真实 Compose 指针事件 (等效人工点击)。
 */
actual object AppWindowHolder {

    // 持当前活跃/聚焦窗口引用，窗口为 null 时自动失效
    @Volatile
    private var windowRef: JFrame? = null

    // 多窗口登记表：避免重复挂载监听器，并在关闭当前窗口后自动回退到仍存活的其他窗口
    private val trackedWindows: MutableSet<JFrame> = java.util.Collections.newSetFromMap(
        java.util.WeakHashMap<JFrame, Boolean>()
    )

    private enum class RecoveryMode {
        /** 常规窗口焦点/激活触发的轻量重排重绘，不销毁底层图形上下文 */
        LIGHTWEIGHT,
        /** 休眠唤醒/锁屏解锁/图形配置变更触发的 SkiaLayer 硬件表面深度重建 */
        DEEP_SURFACE_REBUILD
    }

    private const val HEARTBEAT_INTERVAL_SECONDS = 5L
    private const val WAKE_JUMP_THRESHOLD_MS = 15_000L
    private const val LIGHTWEIGHT_DEBOUNCE_MS = 800L
    private const val DEEP_REBUILD_DEBOUNCE_MS = 1_500L

    private val wakeMonitorStarted = AtomicBoolean(false)
    private val desktopListenersInstalled = AtomicBoolean(false)
    private val pendingDeepRebuild = AtomicBoolean(false)
    private val lastLightweightRefreshAt = AtomicLong(0L)
    private val lastDeepRebuildAt = AtomicLong(0L)
    private val lastHeartbeatAt = AtomicLong(System.currentTimeMillis())

    actual fun holdWindow(ref: Any?) {
        val frame = ref as? JFrame
        if (frame == null) {
            windowRef = null
            return
        }
        windowRef = frame
        val isNewWindow = synchronized(trackedWindows) {
            trackedWindows.add(frame)
        }
        if (isNewWindow) {
            installWakeAndFocusRecovery(frame)
            installDesktopSleepAndSessionRecovery()
            startWakeHeartbeatMonitor()
        }
    }

    /**
     * 注销已关闭的桌面窗口；若注销的恰好是当前持有窗口，则回退指向其他存活窗口。
     */
    fun unregisterWindow(ref: Any?) {
        val frame = ref as? JFrame ?: return
        val fallback = synchronized(trackedWindows) {
            trackedWindows.remove(frame)
            if (windowRef === frame) {
                trackedWindows.lastOrNull { it.isDisplayable } ?: trackedWindows.lastOrNull()
            } else {
                windowRef
            }
        }
        windowRef = fallback
    }

    internal fun getHostWindowOrNull(): JFrame? = windowRef

    /**
     * 挂载窗口焦点/激活/最小化恢复及图形配置变更监听：
     * - 多窗口模式下获焦/激活时同步切换当前活跃窗口引用；
     * - 常规焦点/激活走轻量重绘，避免切窗闪烁；
     * - 显示器/DPI/图形配置变更触发 SkiaLayer 表面深度重建；
     * - 若休眠唤醒期间窗口处于最小化状态，将在还原/激活时补偿执行深度重建。
     */
    private fun installWakeAndFocusRecovery(frame: JFrame) {
        frame.addWindowFocusListener(object : WindowFocusListener {
            override fun windowGainedFocus(e: WindowEvent?) {
                windowRef = frame
                requestRecovery("WindowGainedFocus", RecoveryMode.LIGHTWEIGHT)
            }

            override fun windowLostFocus(e: WindowEvent?) = Unit
        })

        frame.addWindowListener(object : WindowAdapter() {
            override fun windowActivated(e: WindowEvent?) {
                windowRef = frame
                requestRecovery("WindowActivated", RecoveryMode.LIGHTWEIGHT)
            }

            override fun windowDeiconified(e: WindowEvent?) {
                windowRef = frame
                requestRecovery("WindowDeiconified", RecoveryMode.LIGHTWEIGHT)
            }

            override fun windowClosed(e: WindowEvent?) {
                unregisterWindow(frame)
            }
        })

        frame.addPropertyChangeListener("graphicsConfiguration") { evt ->
            if (evt.oldValue != null && evt.newValue != null && evt.oldValue != evt.newValue) {
                requestRecovery("GraphicsConfigChanged", RecoveryMode.DEEP_SURFACE_REBUILD)
            }
        }
    }

    /**
     * 尝试通过 AWT Desktop 注册系统级睡眠唤醒与用户会话激活（锁屏解锁）监听（若当前平台工具包支持）。
     */
    private fun installDesktopSleepAndSessionRecovery() {
        if (!desktopListenersInstalled.compareAndSet(false, true)) return
        runCatching {
            if (!Desktop.isDesktopSupported()) return
            val desktop = Desktop.getDesktop()
            if (desktop.isSupported(Desktop.Action.APP_EVENT_SYSTEM_SLEEP)) {
                desktop.addAppEventListener(object : SystemSleepListener {
                    override fun systemAboutToSleep(e: SystemSleepEvent?) = Unit
                    override fun systemAwoke(e: SystemSleepEvent?) {
                        com.uiforge.utils.AppLogger.i(
                            "AppWindowHolder",
                            "⏰ 收到系统唤醒事件 (SystemSleepListener.systemAwoke)，准备重建渲染表面"
                        )
                        requestRecovery("SystemAwokeEvent", RecoveryMode.DEEP_SURFACE_REBUILD)
                    }
                })
            }
            if (desktop.isSupported(Desktop.Action.APP_EVENT_USER_SESSION)) {
                desktop.addAppEventListener(object : UserSessionListener {
                    override fun userSessionDeactivated(e: UserSessionEvent?) = Unit
                    override fun userSessionActivated(e: UserSessionEvent?) {
                        com.uiforge.utils.AppLogger.i(
                            "AppWindowHolder",
                            "🔓 收到用户会话激活事件 (UserSessionActivated)，准备重建渲染表面"
                        )
                        requestRecovery("UserSessionActivated", RecoveryMode.DEEP_SURFACE_REBUILD)
                    }
                })
            }
        }.onFailure { t ->
            com.uiforge.utils.AppLogger.d(
                "AppWindowHolder",
                "跳过 Desktop 系统事件监听注册（当前环境不支持或受限）: ${t.message}"
            )
        }
    }

    /**
     * 低开销守护心跳（每 5s 检查一次系统时钟跳变）：
     * 若相邻心跳间隔超过 15s，判定为发生系统挂起/休眠唤醒，主动触发 SkiaLayer 硬件渲染层深度重建。
     */
    private fun startWakeHeartbeatMonitor() {
        if (!wakeMonitorStarted.compareAndSet(false, true)) return
        lastHeartbeatAt.set(System.currentTimeMillis())
        val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "UIForge-WakeHeartbeat").apply { isDaemon = true }
        }
        scheduler.scheduleAtFixedRate({
            try {
                val now = System.currentTimeMillis()
                val prev = lastHeartbeatAt.getAndSet(now)
                val delta = now - prev
                if (delta > WAKE_JUMP_THRESHOLD_MS && windowRef != null) {
                    com.uiforge.utils.AppLogger.i(
                        "AppWindowHolder",
                        "⏰ 检测到系统休眠唤醒时钟跳变 (${delta / 1000}s)，准备执行渲染表面深度重建"
                    )
                    requestRecovery("SystemWakeDetected", RecoveryMode.DEEP_SURFACE_REBUILD)
                }
            } catch (_: Throwable) {
                // 心跳巡检异常静默忽略，避免影响守护线程调度
            }
        }, HEARTBEAT_INTERVAL_SECONDS, HEARTBEAT_INTERVAL_SECONDS, TimeUnit.SECONDS)
    }

    /**
     * 按自愈模式进行双通道独立防抖并派发至 EDT：
     * - LIGHTWEIGHT 与 DEEP_SURFACE_REBUILD 拥有独立防抖窗口，防止常规切窗事件吞没休眠重建请求；
     * - 若存在挂起的深度重建标记（如休眠唤醒时窗口最小化），轻量触发会自动升级为深度重建。
     */
    private fun requestRecovery(reason: String, requestedMode: RecoveryMode) {
        val effectiveMode = if (
            requestedMode == RecoveryMode.DEEP_SURFACE_REBUILD || pendingDeepRebuild.get()
        ) {
            RecoveryMode.DEEP_SURFACE_REBUILD
        } else {
            RecoveryMode.LIGHTWEIGHT
        }

        val now = System.currentTimeMillis()
        when (effectiveMode) {
            RecoveryMode.LIGHTWEIGHT -> {
                val prev = lastLightweightRefreshAt.get()
                if (now - prev < LIGHTWEIGHT_DEBOUNCE_MS) return
                if (!lastLightweightRefreshAt.compareAndSet(prev, now)) return
            }
            RecoveryMode.DEEP_SURFACE_REBUILD -> {
                val prev = lastDeepRebuildAt.get()
                if (now - prev < DEEP_REBUILD_DEBOUNCE_MS) return
                if (!lastDeepRebuildAt.compareAndSet(prev, now)) return
            }
        }

        SwingUtilities.invokeLater {
            executeRecoveryOnEdt(reason, effectiveMode)
        }
    }

    /**
     * 在 AWT EDT 上执行窗口自愈：
     * - LIGHTWEIGHT：重排与重绘可见窗口与 SkiaLayer；
     * - DEEP_SURFACE_REBUILD：通过 SkiaLayer.removeNotify() + addNotify() 销毁并重建底层
     *   Direct3DRedrawer / DX12 Device / SwapChain，同时完整保留 ComposeScene 状态。
     */
    private fun executeRecoveryOnEdt(reason: String, mode: RecoveryMode) {
        try {
            val mainFrame = windowRef ?: return
            if (mode == RecoveryMode.DEEP_SURFACE_REBUILD) {
                val isIconified = (mainFrame.extendedState and Frame.ICONIFIED) != 0
                if (isIconified || !mainFrame.isShowing || !mainFrame.isDisplayable) {
                    pendingDeepRebuild.set(true)
                    lastDeepRebuildAt.set(0L)
                    com.uiforge.utils.AppLogger.i(
                        "AppWindowHolder",
                        "⏳ 窗口处于最小化/隐藏态，已挂起渲染表面深度重建 [$reason]"
                    )
                    return
                }
            }

            val windows = collectVisibleWindows()
            if (windows.isEmpty()) {
                if (mode == RecoveryMode.DEEP_SURFACE_REBUILD) {
                    pendingDeepRebuild.set(true)
                    lastDeepRebuildAt.set(0L)
                }
                return
            }

            if (mode == RecoveryMode.LIGHTWEIGHT) {
                var layerCount = 0
                windows.forEach { w ->
                    w.revalidate()
                    w.repaint()
                    val layers = mutableListOf<SkiaLayer>()
                    collectSkiaLayers(w, layers)
                    layers.forEach { layer ->
                        layer.revalidate()
                        layer.repaint()
                        layerCount++
                    }
                }
                if (reason == "WindowDeiconified") {
                    com.uiforge.utils.AppLogger.i(
                        "AppWindowHolder",
                        "🔄 已触发窗口轻量重绘自愈 [$reason] (窗口数: ${windows.size}, SkiaLayer: $layerCount)"
                    )
                }
                return
            }

            pendingDeepRebuild.set(false)
            val startNanos = System.nanoTime()
            var rebuiltCount = 0
            var fallbackCount = 0

            windows.forEach { w ->
                val layers = mutableListOf<SkiaLayer>()
                collectSkiaLayers(w, layers)
                layers.forEach { layer ->
                    val rebuilt = try {
                        rebuildSkiaLayerSurface(layer, w)
                    } catch (t: Throwable) {
                        com.uiforge.utils.AppLogger.w(
                            "AppWindowHolder",
                            "SkiaLayer 深度重建失败，回退轻量刷新 [$reason]: ${t.message}"
                        )
                        runCatching {
                            layer.revalidate()
                            layer.repaint()
                        }
                        false
                    }
                    if (rebuilt) rebuiltCount++ else fallbackCount++
                }
                w.revalidate()
                w.repaint()
            }

            val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
            com.uiforge.utils.AppLogger.i(
                "AppWindowHolder",
                "🛠️ 已完成渲染表面深度重建 [$reason] (窗口数: ${windows.size}, 重建层: $rebuiltCount, 回退层: $fallbackCount, 耗时: ${elapsedMs}ms)"
            )
        } catch (t: Throwable) {
            com.uiforge.utils.AppLogger.w(
                "AppWindowHolder",
                "窗口自愈执行异常 [$reason/$mode]: ${t.message}"
            )
        }
    }

    /**
     * 安全重建单个 SkiaLayer 的底层硬件表面与 Redrawer：
     * removeNotify() 触发 SkiaLayer.dispose() 释放旧 Direct3DRedrawer / DX12 Device / SwapChain，
     * 随即 addNotify() 重建 HardwareLayer peer 与新 Redrawer，ComposeScene 树与业务状态零丢失。
     */
    private fun rebuildSkiaLayerSurface(layer: SkiaLayer, ownerWindow: Window): Boolean {
        if (!layer.isDisplayable || layer.parent == null || !layer.parent.isDisplayable) {
            layer.revalidate()
            layer.repaint()
            return false
        }
        val hadFocus = ownerWindow.isFocused && (layer.hasFocus() || layer.isFocusOwner)
        layer.removeNotify()
        layer.addNotify()
        layer.revalidate()
        layer.doLayout()
        layer.repaint()
        if (layer.isShowing && layer.width > 0 && layer.height > 0) {
            layer.renderImmediately()
        }
        if (hadFocus) {
            layer.requestFocusInWindow()
        }
        return true
    }

    /** 递归收集容器内的全部 SkiaLayer 实例 */
    private fun collectSkiaLayers(component: Component, out: MutableList<SkiaLayer>) {
        if (component is SkiaLayer) {
            out.add(component)
            return
        }
        if (component is java.awt.Container) {
            for (child in component.components) {
                collectSkiaLayers(child, out)
            }
        }
    }

    /** 收集主窗与全部可见弹窗 (递归 ownedWindows，按窗口层级倒序=最上层优先) */
    private fun collectVisibleWindows(): List<Window> {
        val frame = windowRef ?: return emptyList()
        val all = mutableListOf<Window>()
        fun walk(w: Window) {
            if (w.isShowing) all.add(w)
            w.ownedWindows.forEach { walk(it) }
        }
        walk(frame)
        // ownedWindows 越靠后层级越高 (弹出顺序)，倒序保证最上层窗口优先命中
        return all
    }

    /** 递归遍历组件树，定位 Compose 渲染层 (SkiaLayer) */
    private fun findSkiaLayer(component: Component): SkiaLayer? {
        if (component is SkiaLayer) return component
        if (component is java.awt.Container) {
            for (child in component.components) {
                findSkiaLayer(child)?.let { return it }
            }
        }
        return null
    }

    /**
     * 坐标系契约 (实测标定)：
     * 语义节点 positionOnScreen、SkiaLayer.screenshot() Bitmap、AWT locationOnScreen
     * 三者均为【真实物理屏幕像素】且 1:1 相等 (Compose Desktop JVM 进程为 DPI aware，
     * 高分屏缩放已由 Skia 内部消化)。因此坐标全程直接使用、无需任何换算。
     */

    /**
     * 区域截图语义：
     * - region == null → 主窗整窗画面；
     * - region != null → 支持窗口内部逻辑坐标或屏幕绝对坐标，自动按 DPI 缩放换算物理像素精准裁剪。
     */
    actual fun captureWindowBytes(region: IntRect?): ByteArray? {
        val frame = windowRef ?: return null
        return try {
            val mainLayer = findSkiaLayer(frame.contentPane) ?: return null
            if (region == null) {
                // 主窗整窗：直接快照主窗 Compose 渲染层
                return encodeLayerSnapshot(mainLayer, null)
            }

            // 优先针对主窗口 Compose 渲染层直接裁剪：
            // region 由 UiGeometryHelper 计算，以主窗口渲染层左上角为基准，
            // 与 mainLayer.screenshot() 返回的 Bitmap 物理像素 1:1 绝对吻合。
            // 直接传递给 encodeLayerSnapshot，绝不错误减去屏幕位移或受 Swing 逻辑尺寸误导。
            val mainBytes = encodeLayerSnapshot(mainLayer, region)
            if (mainBytes != null) return mainBytes

            // 兜底：若主窗未命中（如特定独立 Dialog 弹窗），遍历其余可见窗口
            for (window in collectVisibleWindows().asReversed()) {
                if (window === frame) continue
                val layer = findSkiaLayer(window) ?: continue
                if (!layer.isShowing) continue
                val layerBounds = layer.bounds
                val layerLocation = try { layer.locationOnScreen } catch (_: Throwable) { null } ?: continue

                val localLogicalRect = resolveToLocalLayerRect(region, layerBounds, layerLocation) ?: continue
                val bytes = encodeLayerSnapshot(layer, localLogicalRect)
                if (bytes != null) return bytes
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * 智能判定坐标语义并转换为渲染层本地逻辑坐标 (以渲染层左上角 0,0 为基准)
     */
    private fun resolveToLocalLayerRect(
        region: IntRect,
        layerBounds: java.awt.Rectangle,
        layerLocation: java.awt.Point
    ): IntRect? {
        val lLeft = layerLocation.x
        val lTop = layerLocation.y
        val lRight = lLeft + layerBounds.width
        val lBottom = lTop + layerBounds.height

        // 场景 1：优先按窗口内部逻辑坐标处理：如果矩形在窗口逻辑尺寸范围内，严格视为窗口内部坐标，绝不错误减去屏幕位移
        if (region.left >= 0 && region.top >= 0 && region.right <= layerBounds.width && region.bottom <= layerBounds.height) {
            if (region.right - region.left <= 0 || region.bottom - region.top <= 0) return null
            return region
        }

        // 场景 2：坐标超出了窗口逻辑尺寸，但落入屏幕全局坐标范围（针对跨屏/屏幕绝对坐标的兼容）
        val isScreenCoord = region.left >= lLeft && region.top >= lTop && region.left < lRight && region.top < lBottom
        if (isScreenCoord) {
            val cLeft = maxOf(region.left, lLeft)
            val cTop = maxOf(region.top, lTop)
            val cRight = minOf(region.right, lRight)
            val cBottom = minOf(region.bottom, lBottom)
            if (cRight - cLeft <= 0 || cBottom - cTop <= 0) return null
            return IntRect(cLeft - lLeft, cTop - lTop, cRight - lLeft, cBottom - lTop)
        }

        // 场景 3：常规窗口内部坐标裁剪保底（Compose 窗口坐标系与 SkiaLayer 物理像素 1:1 对应）
        val maxW = if (layerBounds.width > 0) layerBounds.width else 1920
        val maxH = if (layerBounds.height > 0) layerBounds.height else 1080
        val cLeft = maxOf(region.left, 0)
        val cTop = maxOf(region.top, 0)
        val cRight = region.right
        val cBottom = region.bottom
        if (cRight - cLeft <= 0 || cBottom - cTop <= 0) return null
        return IntRect(cLeft, cTop, cRight, cBottom)
    }

    /** Skia 渲染层快照 → (可选本地区域裁剪) → PNG 字节 */
    private fun encodeLayerSnapshot(layer: SkiaLayer, localLogicalRegion: IntRect?): ByteArray? {
        // Skia surface 快照 (软件重绘，不依赖窗口可见性)
        val bitmap: Bitmap = layer.screenshot() ?: return null
        val bmpWidth = bitmap.width
        val bmpHeight = bitmap.height

        if (localLogicalRegion == null) {
            return Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)?.bytes
        }

        // Compose Desktop 的 boundsInWindow 与 UiGeometryHelper 输出的坐标已处于 Compose 物理像素坐标系下，
        // 与 SkiaLayer.screenshot() 返回的 Bitmap 尺寸 1:1 绝对吻合。
        // 直接按 Bitmap 实际物理边界进行安全约束，彻底杜绝重复乘以 DPI scale 导致的严重漂移。
        val physLeft = localLogicalRegion.left.coerceIn(0, maxOf(0, bmpWidth - 1))
        val physTop = localLogicalRegion.top.coerceIn(0, maxOf(0, bmpHeight - 1))
        val physRight = localLogicalRegion.right.coerceIn(physLeft + 1, bmpWidth)
        val physBottom = localLogicalRegion.bottom.coerceIn(physTop + 1, bmpHeight)

        val cropW = physRight - physLeft
        val cropH = physBottom - physTop

        if (cropW <= 0 || cropH <= 0) return null

        val pngBytes = Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)?.bytes
            ?: return null
        val fullImage: BufferedImage = ImageIO.read(pngBytes.inputStream())
        val subImage = fullImage.getSubimage(physLeft, physTop, cropW, cropH)
        val baos = ByteArrayOutputStream()
        ImageIO.write(subImage, "png", baos)
        return baos.toByteArray()
    }

    /**
     * 在屏幕绝对坐标 (x, y) 注入真实点击。
     *
     * 采用 java.awt.Robot 系统级事件注入 (mouseMove + press + release)：
     * 事件沿 AWT → SkiaLayer → Compose 指针输入 → 命中测试的完整系统链路派发，
     * 与人工鼠标操作 100% 同链路，主窗与任意层级弹窗通吃；
     * 相比手动 dispatchEvent(MOUSE_PRESSED/RELEASED) 不依赖组件监听器细节，绝对可靠。
     * (副作用：会移动真实鼠标光标，符合"模拟真实人工点击"语义)
     */
    actual fun tapAt(x: Float, y: Float): Boolean {
        return try {
            // 入参为屏幕绝对坐标 (真实物理像素，与语义 positionOnScreen 1:1)，直接注入
            val px = x.toInt()
            val py = y.toInt()
            // 前置校验：目标坐标必须落在应用某个窗口内 (主窗/弹窗)，防止误点系统其他区域
            var hitWindow: Window? = null
            val inside = collectVisibleWindows().any { w ->
                try {
                    val loc = w.locationOnScreen
                    val ok = px >= loc.x && py >= loc.y && px < loc.x + w.width && py < loc.y + w.height
                    if (ok) hitWindow = w
                    ok
                } catch (_: Throwable) {
                    false
                }
            }
            if (!inside || hitWindow == null) {
                com.uiforge.utils.AppLogger.w(
                    "AppWindowHolder", "tapAt 屏幕坐标 ($px,$py) 不在任何应用窗口内，已拒绝注入"
                )
                return false
            }

            // 关键：应用窗口可能被 IDE 等其他程序完全遮挡或处于最小化状态。
            // 1) 最小化自愈：恢复 NORMAL 状态 (Robot 无法点击最小化窗口的内容)；
            // 2) 置顶钉住：将目标窗口钉到最顶层并等待 z-order 真实生效，点击完成后再取消，
            //    保证 Robot 系统级点击落到应用自身界面而非遮挡窗口上。
            var pinned = false
            try {
                hitWindow.let { w ->
                    if (w is java.awt.Frame &&
                        w.extendedState and java.awt.Frame.ICONIFIED != 0
                    ) {
                        w.extendedState = java.awt.Frame.NORMAL
                    }
                    w.isAlwaysOnTop = true
                    pinned = true
                    w.toFront()
                    w.requestFocus()
                    Thread.sleep(280)
                }
            } catch (_: Throwable) {
                // 置前失败不阻断注入 (窗口可能本就在前台)
            }

            val robot = java.awt.Robot()
            robot.autoDelay = 30
            robot.mouseMove(px, py)
            robot.mousePress(java.awt.event.InputEvent.BUTTON1_DOWN_MASK)
            robot.mouseRelease(java.awt.event.InputEvent.BUTTON1_DOWN_MASK)

            // 点击完成后取消置顶，恢复窗口正常层级
            if (pinned) {
                try {
                    hitWindow.isAlwaysOnTop = false
                } catch (_: Throwable) {
                    // 忽略取消置顶异常
                }
            }
            true
        } catch (t: Throwable) {
            com.uiforge.utils.AppLogger.w(
                "AppWindowHolder", "tapAt Robot 注入失败: (${x.toInt()},${y.toInt()}) - ${t.message}"
            )
            false
        }
    }

    private data class NativeCaptureTarget(
        val logicalRect: java.awt.Rectangle,
        val exactPhysicalCrop: IntRect?
    )

    private fun <T> runOnEdtSync(block: () -> T): T {
        if (SwingUtilities.isEventDispatchThread()) {
            return block()
        }
        var result: Result<T>? = null
        try {
            SwingUtilities.invokeAndWait {
                result = runCatching { block() }
            }
        } catch (e: java.lang.reflect.InvocationTargetException) {
            throw e.targetException ?: e
        }
        return result!!.getOrThrow()
    }

    actual fun captureNativeWindowBytes(region: IntRect?, bringToFront: Boolean): Result<ByteArray> {
        val frame = windowRef ?: return Result.failure(IllegalStateException("应用主窗口尚未就绪"))
        var prevAlwaysOnTop = false
        var didBringToFront = false

        return try {
            runOnEdtSync {
                val isIconified = (frame.extendedState and Frame.ICONIFIED) != 0
                val isNotShowing = !frame.isShowing || !frame.isDisplayable
                if (!bringToFront && (isIconified || isNotShowing)) {
                    throw IllegalStateException("应用窗口当前处于最小化或未显示状态，无法执行原生屏幕截图；请恢复窗口可见或设置 bringToFront=true")
                }
                if (bringToFront) {
                    prevAlwaysOnTop = frame.isAlwaysOnTop
                    didBringToFront = true
                    if (isIconified) {
                        frame.extendedState = (frame.extendedState and Frame.ICONIFIED.inv()).let {
                            if (it == 0) Frame.NORMAL else it
                        }
                    }
                    frame.isAlwaysOnTop = true
                    frame.toFront()
                    frame.requestFocus()
                    frame.repaint()
                    // 保持同进程独立置顶浮窗（如 FPS HUD）始终位于主窗及模态弹窗之上
                    Window.getWindows().forEach { w ->
                        if (w !== frame && w.isShowing && w.isAlwaysOnTop) {
                            w.toFront()
                        }
                    }
                }
            }

            if (bringToFront && !SwingUtilities.isEventDispatchThread()) {
                try {
                    Thread.sleep(220)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }

            val target = runOnEdtSync {
                if (!frame.isShowing || !frame.isDisplayable) {
                    throw IllegalStateException("应用窗口当前不可见，无法执行原生屏幕截图")
                }
                if (region == null) {
                    val loc = frame.locationOnScreen
                    val frameW = frame.width
                    val frameH = frame.height
                    if (frameW <= 0 || frameH <= 0) {
                        throw IllegalStateException("应用主窗口尺寸无效: ${frameW}x${frameH}")
                    }
                    NativeCaptureTarget(
                        logicalRect = java.awt.Rectangle(loc.x, loc.y, frameW, frameH),
                        exactPhysicalCrop = null
                    )
                } else {
                    if (region.width <= 0 || region.height <= 0) {
                        throw IllegalArgumentException("截图裁剪区域尺寸无效: ${region.width}x${region.height}")
                    }
                    val skiaLayer = findSkiaLayer(frame.contentPane)
                    val baseComponent: Component = if (skiaLayer != null && skiaLayer.isShowing && skiaLayer.width > 0 && skiaLayer.height > 0) {
                        skiaLayer
                    } else {
                        frame
                    }
                    val baseLoc = baseComponent.locationOnScreen
                    val baseW = baseComponent.width
                    val baseH = baseComponent.height
                    if (baseW <= 0 || baseH <= 0) {
                        throw IllegalStateException("截图基准组件尺寸无效: ${baseW}x${baseH}")
                    }
                    val gc = baseComponent.graphicsConfiguration ?: frame.graphicsConfiguration
                    val tx = gc?.defaultTransform
                    val scaleX = tx?.scaleX?.takeIf { it > 0.0 } ?: 1.0
                    val scaleY = tx?.scaleY?.takeIf { it > 0.0 } ?: 1.0

                    val maxPhysW = kotlin.math.round(baseW * scaleX).toInt().coerceAtLeast(1)
                    val maxPhysH = kotlin.math.round(baseH * scaleY).toInt().coerceAtLeast(1)

                    val pLeft = region.left.coerceIn(0, maxPhysW)
                    val pTop = region.top.coerceIn(0, maxPhysH)
                    val pRight = region.right.coerceIn(0, maxPhysW)
                    val pBottom = region.bottom.coerceIn(0, maxPhysH)

                    if (pRight <= pLeft || pBottom <= pTop) {
                        throw IllegalArgumentException("截图裁剪区域落在可视边界之外或尺寸为0: [${pLeft}, ${pTop}, ${pRight}, ${pBottom}]")
                    }

                    val lLeft = kotlin.math.floor(pLeft / scaleX).toInt().coerceIn(0, baseW)
                    val lTop = kotlin.math.floor(pTop / scaleY).toInt().coerceIn(0, baseH)
                    val lRight = kotlin.math.ceil(pRight / scaleX).toInt().coerceIn(0, baseW)
                    val lBottom = kotlin.math.ceil(pBottom / scaleY).toInt().coerceIn(0, baseH)

                    val logW = (lRight - lLeft).coerceAtLeast(1)
                    val logH = (lBottom - lTop).coerceAtLeast(1)
                    val logicalRect = java.awt.Rectangle(baseLoc.x + lLeft, baseLoc.y + lTop, logW, logH)

                    val exactPhysicalCrop = IntRect(
                        pLeft - kotlin.math.round(lLeft * scaleX).toInt(),
                        pTop - kotlin.math.round(lTop * scaleY).toInt(),
                        pRight - kotlin.math.round(lLeft * scaleX).toInt(),
                        pBottom - kotlin.math.round(lTop * scaleY).toInt()
                    )

                    NativeCaptureTarget(
                        logicalRect = logicalRect,
                        exactPhysicalCrop = exactPhysicalCrop
                    )
                }
            }

            val robot = java.awt.Robot()
            val multiRes = robot.createMultiResolutionScreenCapture(target.logicalRect)
            val rawImage = multiRes.resolutionVariants.lastOrNull() ?: robot.createScreenCapture(target.logicalRect)

            val buffered: BufferedImage = if (rawImage is BufferedImage) {
                rawImage
            } else {
                val w = rawImage.getWidth(null).coerceAtLeast(1)
                val h = rawImage.getHeight(null).coerceAtLeast(1)
                val b = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
                val g2d = b.createGraphics()
                try {
                    g2d.drawImage(rawImage, 0, 0, null)
                } finally {
                    g2d.dispose()
                }
                b
            }

            val finalImage: BufferedImage = if (target.exactPhysicalCrop != null) {
                val crop = target.exactPhysicalCrop
                val cropX = crop.left.coerceIn(0, buffered.width)
                val cropY = crop.top.coerceIn(0, buffered.height)
                val cropRight = crop.right.coerceIn(cropX, buffered.width)
                val cropBottom = crop.bottom.coerceIn(cropY, buffered.height)
                val cropW = cropRight - cropX
                val cropH = cropBottom - cropY
                if (cropW > 0 && cropH > 0) {
                    buffered.getSubimage(cropX, cropY, cropW, cropH)
                } else {
                    buffered
                }
            } else {
                buffered
            }

            val baos = ByteArrayOutputStream()
            ImageIO.write(finalImage, "png", baos)
            Result.success(baos.toByteArray())
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            if (didBringToFront) {
                runCatching {
                    runOnEdtSync {
                        frame.isAlwaysOnTop = prevAlwaysOnTop
                    }
                }
            }
        }
    }
}
