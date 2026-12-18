package com.uiforge.ui.uistudio.delegate

import com.uiforge.model.chat.ChatToolCallRecord
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * [AiAgentToolFeedback] 单元测试：验证工具回传图片 Data URI 解码后 mimeType 与 base64Data 顺序正确。
 */
class AiAgentToolFeedbackTest {

    @Test
    fun `buildFunctionResponses decodes data uri with correct mimeType and base64Data order`() {
        val expectedBase64 = "UklGRm6HAABXRUJQ"
        val expectedMime = "image/webp"
        val record = ChatToolCallRecord(
            toolName = "capture_ui_snapshot",
            callId = "call_1",
            resultSummary = "{\"ok\":true}",
            modelImageUris = listOf("data:$expectedMime;base64,$expectedBase64")
        )

        val responses = AiAgentToolFeedback.buildFunctionResponses(listOf(record))
        assertEquals(1, responses.size)
        val images = responses.single().images
        assertEquals(1, images.size)
        assertEquals(expectedMime, images.single().mimeType)
        assertEquals(expectedBase64, images.single().base64Data)
    }
}
