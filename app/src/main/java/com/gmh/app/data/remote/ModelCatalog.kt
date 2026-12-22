package com.gmh.app.data.remote

data class ModelTierOption(
    val suffix: String,   // "low", "medium", "high", "xhigh", "max"
    val label: String     // "Low", "Med", "High", "Extra", "Max"
)

data class ModelFamilyOption(
    val baseId: String,
    val shortName: String,
    val displayName: String,
    val subtitle: String,
    val defaultTier: String?,
    val tiers: List<ModelTierOption>
)

object ModelCatalog {
    private val TIER_LOW = ModelTierOption("low", "Low")
    private val TIER_MED = ModelTierOption("medium", "Med")
    private val TIER_HIGH = ModelTierOption("high", "High")
    private val TIER_EXTRA = ModelTierOption("xhigh", "Extra")
    private val TIER_MAX = ModelTierOption("max", "Max")

    val families: List<ModelFamilyOption> = listOf(
        ModelFamilyOption(
            baseId = "auto",
            shortName = "Auto",
            displayName = "Auto",
            subtitle = "由 Antigravity 自动路由最佳模型",
            defaultTier = null,
            tiers = emptyList()
        ),
        ModelFamilyOption(
            baseId = "gemini-4-neon",
            shortName = "4 Neon",
            displayName = "Gemini 4 Neon",
            subtitle = "Google AI Pro 默认主力 · 512K 上下文",
            defaultTier = "medium",
            tiers = listOf(TIER_LOW, TIER_MED, TIER_HIGH, TIER_EXTRA)
        ),
        ModelFamilyOption(
            baseId = "gemini-4-carbon",
            shortName = "4 Carbon",
            displayName = "Gemini 4 Carbon",
            subtitle = "高强度复杂推理与工程任务",
            defaultTier = "medium",
            tiers = listOf(TIER_LOW, TIER_MED, TIER_HIGH)
        ),
        ModelFamilyOption(
            baseId = "gemini-helium",
            shortName = "Helium",
            displayName = "Gemini Helium",
            subtitle = "高频编码与快速响应模型",
            defaultTier = "high",
            tiers = listOf(TIER_LOW, TIER_MED, TIER_HIGH, TIER_EXTRA)
        ),
        ModelFamilyOption(
            baseId = "gemini-4-hydrogen",
            shortName = "4 Hydrogen",
            displayName = "Gemini 4 Hydrogen",
            subtitle = "均衡通用日常模型",
            defaultTier = "medium",
            tiers = listOf(TIER_LOW, TIER_MED, TIER_HIGH, TIER_EXTRA)
        ),
        ModelFamilyOption(
            baseId = "claude-opus-5-5",
            shortName = "Opus 5.5",
            displayName = "Claude Opus 5.5",
            subtitle = "独立 Claude 配额池 · 深度推理",
            defaultTier = "high",
            tiers = listOf(TIER_LOW, TIER_MED, TIER_HIGH, TIER_MAX)
        ),
        ModelFamilyOption(
            baseId = "claude-sonnet-5-5",
            shortName = "Sonnet 5.5",
            displayName = "Claude Sonnet 5.5",
            subtitle = "独立 Claude 配额池 · 日常开发",
            defaultTier = "medium",
            tiers = listOf(TIER_LOW, TIER_MED, TIER_HIGH)
        )
    )

    private val knownSuffixes = listOf("xhigh", "medium", "high", "low", "max")

    fun parseSlug(modelSlug: String): Pair<String, String?> {
        val clean = modelSlug.trim().ifBlank { "auto" }
        if (clean == "auto") return "auto" to null
        for (suffix in knownSuffixes) {
            if (clean.endsWith("-$suffix")) {
                val base = clean.removeSuffix("-$suffix")
                return base to suffix
            }
        }
        val family = families.firstOrNull { it.baseId == clean }
        return clean to family?.defaultTier
    }

    fun buildSlug(baseId: String, tierSuffix: String?): String {
        if (baseId == "auto" || tierSuffix.isNullOrBlank()) return baseId
        return "$baseId-$tierSuffix"
    }

    fun formatCompactBadge(modelSlug: String): String {
        val (base, tier) = parseSlug(modelSlug)
        if (base == "auto") return "Auto"
        val family = families.firstOrNull { it.baseId == base }
        val name = family?.shortName ?: base.removePrefix("gemini-")
        val tierLabel = family?.tiers?.firstOrNull { it.suffix == tier }?.label
            ?: when (tier) {
                "low" -> "Low"
                "medium" -> "Med"
                "high" -> "High"
                "xhigh" -> "Extra"
                "max" -> "Max"
                else -> null
            }
        return if (tierLabel != null) "$name · $tierLabel" else name
    }
}
