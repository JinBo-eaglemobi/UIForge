package com.uiforge.service.chat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

/**
 * [ChatErrorClassifier] 单元测试：验证错误分类准确性与客观提示文案规范。
 */
class ChatErrorClassifierTest {

    @Test
    fun `400 bad request input image error classifies as INVALID_REQUEST without protocol switching guidance`() {
        val classified = ChatErrorClassifier.classify("400 Bad Request Unable to process input image")

        assertEquals(ChatErrorType.INVALID_REQUEST, classified.type)
        val combinedText = "${classified.friendlyTitle}\n${classified.friendlyAdvice}"
        assertFalse(combinedText.contains("切换"))
        assertFalse(combinedText.contains("协议"))
        assertFalse(combinedText.contains("GenerateContent"))
        assertFalse(combinedText.contains("重新生成"))
    }

    @Test
    fun `unknown error classifies as UNKNOWN without regenerate guidance`() {
        val classified = ChatErrorClassifier.classify("unexpected upstream failure")

        assertEquals(ChatErrorType.UNKNOWN, classified.type)
        val combinedText = "${classified.friendlyTitle}\n${classified.friendlyAdvice}"
        assertFalse(combinedText.contains("重新生成"))

        val blankClassified = ChatErrorClassifier.classify("   ")
        assertEquals(ChatErrorType.UNKNOWN, blankClassified.type)
        assertFalse(blankClassified.friendlyAdvice.contains("重新生成"))
    }
}
