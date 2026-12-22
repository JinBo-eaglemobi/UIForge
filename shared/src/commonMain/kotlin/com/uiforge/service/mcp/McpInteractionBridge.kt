package com.uiforge.service.mcp

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import com.uiforge.getCurrentTimeMillis
import kotlin.concurrent.Volatile

/**
 * MCP 请求 UI 交互的事件对象层级
 */
sealed interface McpInteractionRequest {
    val id: Long

    /**
     * 二元确认请求：向用户展示操作确认弹窗并挂起等待用户决定
     */
    data class Confirmation(
        override val id: Long,
        val title: String,
        val message: String,
        val confirmText: String,
        val dismissText: String,
        val isDestructive: Boolean,
        val timeoutMs: Long,
        val rememberOptionLabel: String? = null
    ) : McpInteractionRequest

    /**
     * 多候选抉择请求：向用户展示选项列表并挂起等待用户单选
     */
    data class Choice(
        override val id: Long,
        val title: String,
        val message: String,
        val options: List<String>,
        val allowCancel: Boolean,
        val timeoutMs: Long
    ) : McpInteractionRequest

    /**
     * 单向通知请求：向用户触发全局 Toast 通知（无需挂起等待）
     */
    data class Notification(
        override val id: Long,
        val message: String,
        val type: String,
        val durationMillis: Long
    ) : McpInteractionRequest

    /**
     * 结构化问询请求：向用户展示带描述的选项卡片并挂起等待作答（对齐 OpenCode question 工具体验）
     */
    data class Question(
        override val id: Long,
        val header: String,
        val question: String,
        val options: List<QuestionOption>,
        val multiple: Boolean,
        val allowCustomAnswer: Boolean,
        val timeoutMs: Long
    ) : McpInteractionRequest

    /**
     * 关闭/销毁指定请求 ID 的弹窗事件：当后台等待协程因取消、中断或超时退出时，通知前台 UI 宿主立即关闭对应弹窗，杜绝残留僵尸弹窗
     */
    data class Dismiss(
        override val id: Long
    ) : McpInteractionRequest
}

/**
 * 结构化问询选项定义
 */
data class QuestionOption(
    val label: String,
    val description: String = "",
    val recommended: Boolean = false
)

/**
 * 问询交互的返回结果封装：自由输入或选项选择
 */
data class QuestionAnswer(
    val isCustom: Boolean,
    val selectedIndices: List<Int> = emptyList(),
    val selectedLabels: List<String> = emptyList(),
    val customText: String? = null,
    val isTerminated: Boolean = false
)

/**
 * 确认交互的返回结果封装
 */
data class ConfirmationResult(
    val approved: Boolean,
    val reason: String, // "user_confirmed", "user_rejected", "timeout", "ui_unreachable"
    val rememberSelected: Boolean = false
)

/**
 * 抉择交互的返回结果封装
 */
data class ChoiceResult(
    val selectedIndex: Int?, // 选中的选项索引 (0-based)，若取消或未选则为 null
    val selectedOption: String?,
    val reason: String // "user_selected", "user_cancelled", "timeout", "ui_unreachable"
)

/**
 * MCP 后台工具与 Compose 前台界面之间的双向请求-响应交互桥梁 (单例)
 *
 * 核心机制：
 * 1. 工具协程调用挂起函数 (requestConfirmation / requestChoice)；
 * 2. 桥梁生成全局自增请求 ID 与 CompletableDeferred，并将请求 emit 到 SharedFlow；
 * 3. 前台 UI 宿主 (McpInteractionHost) 订阅 SharedFlow 并渲染弹窗；
 * 4. 用户点击后，UI 宿主调用 completeConfirmation / completeChoice 解锁协程；
 * 5. 若 UI 宿主未运行或用户超时，自动安全降级并兜底拒绝。
 */
object McpInteractionBridge {
    private val _requests = MutableSharedFlow<McpInteractionRequest>(extraBufferCapacity = 32)
    val requests: SharedFlow<McpInteractionRequest> = _requests.asSharedFlow()

    private val _activeDecision = MutableStateFlow<McpInteractionRequest?>(null)
    val activeDecision: StateFlow<McpInteractionRequest?> = _activeDecision.asStateFlow()

    private val mapMutex = Mutex()
    private val confirmationDeferreds = LinkedHashMap<Long, CompletableDeferred<Pair<Boolean, Boolean>>>()
    private val choiceDeferreds = LinkedHashMap<Long, CompletableDeferred<Int?>>()
    private val questionDeferreds = LinkedHashMap<Long, CompletableDeferred<QuestionAnswer?>>()

    @Volatile
    private var isHostActive: Boolean = false

    /**
     * 标记 UI 宿主是否在线处于活跃监听状态
     */
    fun setHostActive(active: Boolean) {
        isHostActive = active
    }

    /**
     * 检查当前 UI 宿主是否在线就绪
     */
    fun isUiReachable(): Boolean = isHostActive

    /**
     * 发起用户确认请求并挂起等待结果
     */
    suspend fun requestConfirmation(
        title: String,
        message: String,
        confirmText: String = "允许执行",
        dismissText: String = "拒绝",
        isDestructive: Boolean = false,
        timeoutMs: Long = Long.MAX_VALUE,
        rememberOptionLabel: String? = null
    ): ConfirmationResult {
        if (!isHostActive) {
            return ConfirmationResult(approved = false, reason = "ui_unreachable")
        }

        val reqId = getCurrentTimeMillis()
        val deferred = CompletableDeferred<Pair<Boolean, Boolean>>()
        mapMutex.withLock {
            confirmationDeferreds[reqId] = deferred
        }

        val request = McpInteractionRequest.Confirmation(
            id = reqId,
            title = title,
            message = message,
            confirmText = confirmText,
            dismissText = dismissText,
            isDestructive = isDestructive,
            timeoutMs = timeoutMs,
            rememberOptionLabel = rememberOptionLabel
        )

        val emitted = _requests.tryEmit(request)
        if (!emitted) {
            mapMutex.withLock {
                confirmationDeferreds.remove(reqId)
            }
            return ConfirmationResult(approved = false, reason = "ui_unreachable")
        }
        _activeDecision.value = request

        return try {
            val decision = if (timeoutMs <= 0L || timeoutMs == Long.MAX_VALUE) {
                deferred.await()
            } else {
                withTimeoutOrNull(timeoutMs) {
                    deferred.await()
                }
            }
            if (decision == null) {
                ConfirmationResult(approved = false, reason = "timeout", rememberSelected = false)
            } else if (decision.first) {
                ConfirmationResult(approved = true, reason = "user_confirmed", rememberSelected = decision.second)
            } else {
                ConfirmationResult(approved = false, reason = "user_rejected", rememberSelected = false)
            }
        } finally {
            val removed = mapMutex.withLock {
                confirmationDeferreds.remove(reqId)
            }
            if (_activeDecision.value?.id == reqId) {
                _activeDecision.value = null
            }
            if (removed != null) {
                _requests.tryEmit(McpInteractionRequest.Dismiss(reqId))
            }
        }
    }

    /**
     * 发起多候选抉择请求并挂起等待用户选择
     */
    suspend fun requestChoice(
        title: String,
        message: String,
        options: List<String>,
        allowCancel: Boolean = true,
        timeoutMs: Long = Long.MAX_VALUE
    ): ChoiceResult {
        if (!isHostActive) {
            return ChoiceResult(selectedIndex = null, selectedOption = null, reason = "ui_unreachable")
        }

        val reqId = getCurrentTimeMillis()
        val deferred = CompletableDeferred<Int?>()
        mapMutex.withLock {
            choiceDeferreds[reqId] = deferred
        }

        val request = McpInteractionRequest.Choice(
            id = reqId,
            title = title,
            message = message,
            options = options,
            allowCancel = allowCancel,
            timeoutMs = timeoutMs
        )

        val emitted = _requests.tryEmit(request)
        if (!emitted) {
            mapMutex.withLock {
                choiceDeferreds.remove(reqId)
            }
            return ChoiceResult(selectedIndex = null, selectedOption = null, reason = "ui_unreachable")
        }
        _activeDecision.value = request

        return try {
            val selected = if (timeoutMs <= 0L || timeoutMs == Long.MAX_VALUE) {
                deferred.await()
            } else {
                withTimeoutOrNull(timeoutMs) {
                    deferred.await()
                }
            }
            if (selected == null && !deferred.isCompleted) {
                ChoiceResult(selectedIndex = null, selectedOption = null, reason = "timeout")
            } else if (selected != null && selected in options.indices) {
                ChoiceResult(selectedIndex = selected, selectedOption = options[selected], reason = "user_selected")
            } else {
                ChoiceResult(selectedIndex = null, selectedOption = null, reason = "user_cancelled")
            }
        } finally {
            val removed = mapMutex.withLock {
                choiceDeferreds.remove(reqId)
            }
            if (_activeDecision.value?.id == reqId) {
                _activeDecision.value = null
            }
            if (removed != null) {
                _requests.tryEmit(McpInteractionRequest.Dismiss(reqId))
            }
        }
    }

    /**
     * 发送单向用户通知 (即发即忘，不阻塞)
     */
    fun sendNotification(
        message: String,
        type: String = "INFO",
        durationMillis: Long = 3000L
    ): Boolean {
        val request = McpInteractionRequest.Notification(
            id = getCurrentTimeMillis(),
            message = message,
            type = type,
            durationMillis = durationMillis
        )
        return _requests.tryEmit(request)
    }

    /**
     * 前台 UI 宿主提交确认结果
     */
    suspend fun completeConfirmation(requestId: Long, approved: Boolean, rememberSelected: Boolean = false): Boolean {
        val deferred = mapMutex.withLock {
            confirmationDeferreds.remove(requestId)
        } ?: return false
        val completed = deferred.complete(approved to (approved && rememberSelected))
        if (_activeDecision.value?.id == requestId) {
            _activeDecision.value = null
        }
        return completed
    }

    /**
     * 前台 UI 宿主提交选项结果
     */
    suspend fun completeChoice(requestId: Long, selectedIndex: Int?): Boolean {
        val deferred = mapMutex.withLock {
            choiceDeferreds.remove(requestId)
        } ?: return false
        val completed = deferred.complete(selectedIndex)
        if (_activeDecision.value?.id == requestId) {
            _activeDecision.value = null
        }
        return completed
    }

    /**
     * 发起结构化问询请求并挂起等待用户作答
     * @return 用户答案；取消/超时/UI 不可达时返回 null
     */
    suspend fun requestQuestion(
        header: String,
        question: String,
        options: List<QuestionOption>,
        multiple: Boolean = false,
        allowCustomAnswer: Boolean = true,
        timeoutMs: Long = Long.MAX_VALUE
    ): QuestionAnswer? {
        if (!isHostActive) {
            return null
        }

        val reqId = getCurrentTimeMillis()
        val deferred = CompletableDeferred<QuestionAnswer?>()
        mapMutex.withLock {
            questionDeferreds[reqId] = deferred
        }

        val request = McpInteractionRequest.Question(
            id = reqId,
            header = header,
            question = question,
            options = options,
            multiple = multiple,
            allowCustomAnswer = allowCustomAnswer,
            timeoutMs = timeoutMs
        )

        val emitted = _requests.tryEmit(request)
        if (!emitted) {
            mapMutex.withLock {
                questionDeferreds.remove(reqId)
            }
            return null
        }
        _activeDecision.value = request

        return try {
            if (timeoutMs <= 0L || timeoutMs == Long.MAX_VALUE) {
                deferred.await()
            } else {
                withTimeoutOrNull(timeoutMs) {
                    deferred.await()
                }
            }
        } finally {
            val removed = mapMutex.withLock {
                questionDeferreds.remove(reqId)
            }
            if (_activeDecision.value?.id == reqId) {
                _activeDecision.value = null
            }
            if (removed != null) {
                _requests.tryEmit(McpInteractionRequest.Dismiss(reqId))
            }
        }
    }

    /**
     * 前台 UI 宿主提交问询结果（answer 为 null 表示用户取消）
     */
    suspend fun completeQuestion(requestId: Long, answer: QuestionAnswer?): Boolean {
        val deferred = mapMutex.withLock {
            questionDeferreds.remove(requestId)
        } ?: return false
        val completed = deferred.complete(answer)
        if (_activeDecision.value?.id == requestId) {
            _activeDecision.value = null
        }
        return completed
    }
}
