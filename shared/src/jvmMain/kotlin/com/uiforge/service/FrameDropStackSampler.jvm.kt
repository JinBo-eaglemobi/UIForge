package com.uiforge.service

import com.uiforge.model.CapturedUiStack
import com.uiforge.utils.SecretRedactor
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import javax.swing.SwingUtilities

actual object FrameDropStackSampler {
    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var uiThreadRef: Thread? = null

    private val isInstalled = AtomicBoolean(false)
    private val sampleThresholdMs = AtomicReference(50.0)

    private val activeDispatchStartNanos = AtomicLong(0L)
    private val activeDispatchDepth = AtomicLong(0L)
    private val dispatchCounter = AtomicLong(0L)
    private val lastFrameTickNanos = AtomicLong(0L)
    private val lastSampledDispatchId = AtomicLong(-1L)

    private val recentStackRef = AtomicReference<CapturedUiStack?>(null)

    actual fun setEnabled(enabled: Boolean) {
        this.enabled = enabled
        if (!enabled) {
            recentStackRef.set(null)
            activeDispatchDepth.set(0L)
            activeDispatchStartNanos.set(0L)
        }
    }

    actual fun installIfNeeded() {
        if (!isInstalled.compareAndSet(false, true)) return

        val watchdogThread = Thread({
            while (true) {
                try {
                    Thread.sleep(12L)
                    if (!enabled) continue
                    checkAndSample()
                } catch (_: InterruptedException) {
                    break
                } catch (_: Throwable) {
                    // 保证 Watchdog 线程不崩溃
                }
            }
        }, "UIForge-FrameWatchdog")

        watchdogThread.isDaemon = true
        watchdogThread.priority = (Thread.MAX_PRIORITY - 1).coerceAtLeast(Thread.NORM_PRIORITY)
        watchdogThread.start()
    }

    actual fun updateSampleThresholdMs(thresholdMs: Double) {
        sampleThresholdMs.set(thresholdMs.coerceIn(16.0, 500.0))
    }

    actual fun markFrameTick() {
        if (!enabled) return
        captureUiThreadIfNeeded()
        lastFrameTickNanos.set(System.nanoTime())
    }

    actual fun beginDispatchWindow(eventDesc: String?) {
        if (!enabled) return
        captureUiThreadIfNeeded()
        if (activeDispatchDepth.incrementAndGet() == 1L) {
            dispatchCounter.incrementAndGet()
            activeDispatchStartNanos.set(System.nanoTime())
        }
    }

    actual fun endDispatchWindow() {
        val remaining = activeDispatchDepth.decrementAndGet()
        if (remaining <= 0L) {
            activeDispatchDepth.set(0L)
            activeDispatchStartNanos.set(0L)
        }
    }

    actual fun consumeRecentStackTrace(nowMs: Long, maxAgeMs: Long): CapturedUiStack? {
        val stack = recentStackRef.getAndSet(null) ?: return null
        return if (nowMs - stack.capturedAtMs <= maxAgeMs) stack else null
    }

    private fun captureUiThreadIfNeeded() {
        val current = Thread.currentThread()
        if (uiThreadRef == null || uiThreadRef !== current) {
            val name = current.name
            if (name.contains("AWT-EventQueue") || SwingUtilities.isEventDispatchThread()) {
                uiThreadRef = current
            }
        }
    }

    private fun checkAndSample() {
        if (!enabled) return
        val startNanos = activeDispatchStartNanos.get()
        if (startNanos <= 0L) return

        val nowNanos = System.nanoTime()
        val durationMs = (nowNanos - startNanos) / 1_000_000.0
        val threshold = sampleThresholdMs.get()
        if (durationMs < threshold) return

        val currentDispatchId = dispatchCounter.get()
        if (lastSampledDispatchId.get() == currentDispatchId) return

        val uiThread = uiThreadRef ?: return
        val state = uiThread.state
        if (state == Thread.State.TERMINATED) return

        val rawStackTrace = runCatching { uiThread.stackTrace }.getOrNull() ?: return
        if (rawStackTrace.isEmpty()) return

        // 仅当 EDT 处于等待下一条事件空闲泵（getNextEvent）时才跳过；
        // 若正在 dispatchEvent 中阻塞于 runBlocking / 锁 / I/O / 渲染（Unsafe.park / wait），保留完整堆栈以供排查！
        if (state == Thread.State.WAITING || state == Thread.State.TIMED_WAITING) {
            val isWaitingForNextEvent = rawStackTrace.take(8).any { isIdleEventPumpFrame(it) }
            if (isWaitingForNextEvent) {
                return
            }
        }

        // 提取前 28 行有效业务/Compose/Skiko 帧
        val validFrames = ArrayList<String>(28)
        for (element in rawStackTrace) {
            if (validFrames.size >= 28) break
            val className = element.className
            val methodName = element.methodName
            val fileName = element.fileName ?: "Unknown"
            val lineNum = element.lineNumber

            val frameString = "$className.$methodName($fileName:$lineNum)"
            val redactedFrame = SecretRedactor.redact(frameString)
            validFrames.add(redactedFrame)
        }

        if (validFrames.isEmpty()) return

        val stack = CapturedUiStack(
            threadName = uiThread.name,
            durationMs = durationMs,
            frames = validFrames,
            capturedAtMs = System.currentTimeMillis()
        )
        recentStackRef.set(stack)
        lastSampledDispatchId.set(currentDispatchId)
    }

    private fun isIdleEventPumpFrame(element: StackTraceElement): Boolean {
        val cls = element.className
        val method = element.methodName
        return (cls == "java.awt.EventQueue" && method == "getNextEvent") ||
                cls.startsWith("java.awt.WaitDispatchSupport")
    }
}
