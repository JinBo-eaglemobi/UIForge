package com.uiforge.service.tool.ai.exclusive

import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult

import kotlinx.serialization.json.*
import com.uiforge.manager.UiStudioSkillManager

/**
 * 读取已启用技能规范元工具
 * 【安全红线门禁】未启用的技能（Disabled）严禁读取其执行规范
 */
class ReadSkillSpecTool : ToolDefinition {
    override val name: String = "read_skill_spec"
    override val description: String = "Read execution instructions (SKILL.md) and available reference files for an enabled skill, or read a specific reference file via resourcePath (progressive disclosure)."
    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject("skillId") {
                put("type", "string")
                put("description", "Required: Unique skill ID to read.")
            }
            putJsonObject("resourcePath") {
                put("type", "string")
                put("description", "Optional: Relative path under references/, docs/, scripts/, or assets/ (e.g. 'references/02_framework_api_reuse.md'). Omit to read SKILL.md and list availableResources.")
            }
        }
        putJsonArray("required") {
            add("skillId")
        }
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val skillId = arguments["skillId"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
        val resourcePath = arguments["resourcePath"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()

        if (skillId.isBlank()) {
            return ToolResult.error("缺少必填参数 'skillId'")
        }

        // 校验技能是否已启用
        if (!UiStudioSkillManager.isSkillEnabled(skillId)) {
            val response = buildJsonObject {
                put("status", "DENIED")
                put("skillId", skillId)
                put("message", "技能 '$skillId' 当前处于停用状态或不存在，系统已安全隔离其规范。请直接基于你的自主意图推断和工作区核心工具执行操作。")
            }
            return ToolResult.success(response.toString())
        }

        val skill = UiStudioSkillManager.getEnabledSkills().firstOrNull { it.id == skillId }
        if (skill == null) {
            return ToolResult.error("未找到已启用的技能: $skillId")
        }

        if (resourcePath.isNotEmpty()) {
            val content = UiStudioSkillManager.readSkillResourceFile(skillId, resourcePath)
                ?: return ToolResult.error("未找到或不允许访问技能 '$skillId' 的附随资源: $resourcePath（仅允许 references/、docs/、scripts/、assets/ 目录下的相对路径）")
            val response = buildJsonObject {
                put("status", "SUCCESS")
                put("skillId", skill.id)
                put("resourcePath", resourcePath)
                put("content", content)
            }
            return ToolResult.success(response.toString())
        }

        val availableResources = UiStudioSkillManager.listSkillResourceFiles(skill.id)
        val response = buildJsonObject {
            put("status", "SUCCESS")
            put("skillId", skill.id)
            put("name", skill.name)
            put("description", skill.description)
            put("instructions", skill.effectiveInstructions)
            put("recommendedTools", buildJsonArray { skill.effectiveTools.forEach { add(it) } })
            put("availableResources", buildJsonArray { availableResources.forEach { add(it) } })
        }

        return ToolResult.success(response.toString())
    }
}

