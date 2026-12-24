package com.uiforge.model.ai

import com.uiforge.service.ai.AiModelRegistry

/**
 * 通用 AI 模型能力探测与自适应解析中心。
 *
 * 运行时直接从 [AiModelRegistry] 管理的外部缓存模型列表中动态筛选、分组与排序，
 * 自动过滤纯语音 (TTS)、向量 (Embedding) 等无关模型。
 */
object AiModelResolver {

    // 过滤噪声模型的正则（语音合成、向量嵌入、Gemma 微模型、问答模型）
    private val NOISE_MODEL_REGEX = Regex("""(tts|embedding|gemma|aqa)""", RegexOption.IGNORE_CASE)

    // 生图专属特征探测正则
    private val IMAGE_SPECIALIZED_REGEX = Regex("""(image|imagen|banana)""", RegexOption.IGNORE_CASE)

    // 视觉工作室核心可用模型特征正则（包含版本号模式 \d+(\.\d+)?，以及 flash/pro 核心主干）
    private val CANDIDATE_FEATURE_REGEX = Regex("""(image|banana|flash|pro|\bv?\d+(\.\d+)?)""", RegexOption.IGNORE_CASE)

    // 版本号抽取正则（如 3.8, 3.1, 2.5）
    private val VERSION_EXTRACT_REGEX = Regex("""(?:gemini[-_]?)?(\d+(?:\.\d+)?)""", RegexOption.IGNORE_CASE)

    /**
     * 从指定模型列表（缺省读取 [AiModelRegistry.getModels]）解析适合视觉工作室的模型元数据。
     */
    fun resolveModels(models: List<AiModelInfo> = AiModelRegistry.getModels()): List<AiModelMeta> {
        return models
            .filter { model ->
                // 1. 必须支持内容生成 (generateContent)
                val supportsGen = model.supportsMethod("generateContent")
                // 2. 正则过滤无关噪声
                val isNoise = NOISE_MODEL_REGEX.containsMatchIn(model.modelName)
                // 3. 必须符合工作室候选特征
                supportsGen && !isNoise && isCandidateModel(model)
            }
            .map { model ->
                buildModelMeta(model)
            }
            .sortedWith(
                // 先按分组排序（MULTIMODAL_REASONING 在前，IMAGE_SPECIALIZED 在后）
                compareBy<AiModelMeta> { it.group.ordinal }
                    // 再按版本与旗舰优先级动态降序排序
                    .thenByDescending { getModelPriority(it.model) }
            )
    }

    /**
     * 判定是否属于视觉工作室候选模型
     */
    private fun isCandidateModel(model: AiModelInfo): Boolean {
        val name = model.modelName
        val display = model.displayName
        return CANDIDATE_FEATURE_REGEX.containsMatchIn(name) || CANDIDATE_FEATURE_REGEX.containsMatchIn(display)
    }

    /**
     * 模型优先级权重计算（用于排序：基于正则提取的主版本号与特性权重综合打分）
     */
    private fun getModelPriority(model: AiModelInfo): Int {
        val name = model.modelName.lowercase()
        val display = model.displayName.lowercase()

        // 1. 提取版本号基础分（例如 3.8 -> 380, 3.1 -> 310, 2.5 -> 250）
        val versionMatch = VERSION_EXTRACT_REGEX.find(name)
        val versionScore = versionMatch?.groupValues?.get(1)?.toDoubleOrNull()?.let { (it * 100).toInt() } ?: 200

        // 2. 特性加权（最新/预览/旗舰增加权重分）
        var bonus = 0
        if (name.contains("latest") || display.contains("latest")) bonus += 30
        if (name.contains("pro") || display.contains("pro")) bonus += 25
        if (name.contains("flash") || display.contains("flash")) bonus += 15
        if (name.contains("preview") || display.contains("preview")) bonus += 10
        if (name.contains("image") || display.contains("banana")) bonus += 5

        return versionScore + bonus
    }

    /**
     * 当外部配置缺失或指定模型不在列表内时，按模型能力元数据规则动态推导各角色默认模型。
     * 不依赖任何硬编码模型 ID。
     */
    fun resolveDefaultModel(
        role: AiModelRole,
        models: List<AiModelInfo> = AiModelRegistry.getModels()
    ): AiModelInfo? {
        if (models.isEmpty()) return null
        val resolved = resolveModels(models)
        val reasoning = resolved.filter { it.group == AiModelGroup.MULTIMODAL_REASONING }
        val image = resolved.filter { it.group == AiModelGroup.IMAGE_SPECIALIZED }

        val picked = when (role) {
            AiModelRole.CHAT -> {
                reasoning.firstOrNull {
                    it.model.supportsThinking &&
                        !it.model.modelName.contains("preview", ignoreCase = true) &&
                        !it.model.modelName.contains("lite", ignoreCase = true)
                } ?: reasoning.firstOrNull { it.model.supportsThinking }
                    ?: reasoning.firstOrNull()
                    ?: resolved.firstOrNull()
            }
            AiModelRole.FAST -> {
                reasoning.firstOrNull {
                    it.model.modelName.contains("flash", ignoreCase = true) &&
                        !it.model.modelName.contains("preview", ignoreCase = true) &&
                        !it.model.modelName.contains("live", ignoreCase = true)
                } ?: reasoning.firstOrNull {
                    it.model.modelName.contains("flash", ignoreCase = true)
                } ?: reasoning.firstOrNull()
                    ?: resolved.firstOrNull()
            }
            AiModelRole.PRO -> {
                reasoning.firstOrNull {
                    it.model.modelName.contains("pro", ignoreCase = true)
                } ?: reasoning.firstOrNull()
                    ?: resolved.firstOrNull()
            }
            AiModelRole.IMAGE -> {
                image.firstOrNull {
                    it.model.modelName.contains("flash", ignoreCase = true)
                } ?: image.firstOrNull {
                    !it.model.modelName.contains("pro", ignoreCase = true)
                } ?: image.firstOrNull()
            }
        }
        return picked?.model ?: models.firstOrNull { it.supportsMethod("generateContent") } ?: models.firstOrNull()
    }

    /**
     * 动态组装单个模型的元数据（全部字段源自缓存数据，按名称规则自适应推导）
     */
    fun buildModelMeta(model: AiModelInfo): AiModelMeta {
        // 1. 判定分组体系（生图专属 vs 多模态推理）
        val isImageSpecialized = IMAGE_SPECIALIZED_REGEX.containsMatchIn(model.modelName) ||
            IMAGE_SPECIALIZED_REGEX.containsMatchIn(model.displayName)
        val group = if (isImageSpecialized) AiModelGroup.IMAGE_SPECIALIZED else AiModelGroup.MULTIMODAL_REASONING

        // 2. 按特征推导标签徽标
        val n = model.modelName.lowercase()
        val badge = when {
            n.contains("pro") -> "旗舰"
            n.contains("lite") -> "轻量"
            n.contains("latest") || n.contains("preview") -> "最新"
            else -> "通用"
        }

        // 3. 特性说明直接采用模型描述
        val summary = model.description.ifBlank { "${model.modelName} 多模态模型" }

        return AiModelMeta(
            model = model,
            group = group,
            badge = badge,
            summaryZh = summary
        )
    }
}
