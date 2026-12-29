package com.example.core.engine

enum class AmbiguityType {
    ZHAO,
    BILLION,
    FEN,
    WEI,
    GAME_SUFFIX_CONFIRM,
}

data class AmbiguityOption(
    val id: String,
    val label: String,
    val detail: String,
)

data class AmbiguityPrompt(
    val type: AmbiguityType,
    val token: String,
    val title: String,
    val explanation: String,
    val options: List<AmbiguityOption>,
)

object AmbiguityDetector {

    private val gameSuffixRegex = Regex("""(?<![A-Za-z_])[0-9]+(?:\.[0-9]+)?\s*([a-z]{2}|Qa|Qi|Sx|Sp|Oc|No|Dc)(?![A-Za-z_])""")

    fun detect(
        expression: String,
        preset: CalcPresetConfig,
        confirmedTokens: Set<AmbiguityType> = emptySet(),
    ): List<AmbiguityPrompt> {
        val prompts = mutableListOf<AmbiguityPrompt>()

        // 1. 兆 (when not preceded by 兆帕/兆瓦/兆赫/兆字节, or even standalone 兆)
        val hasPureZhao = Regex("""兆(?![帕瓦赫字节比特])""").containsMatchIn(expression)
        if (hasPureZhao && AmbiguityType.ZHAO !in confirmedTokens) {
            prompts += AmbiguityPrompt(
                type = AmbiguityType.ZHAO,
                token = "兆",
                title = "检测到歧义单位“兆”",
                explanation = "“兆”在传统万进/港台日本记数中为 10¹²，在大陆现代科技词头中常为 10⁶。当前预设：${preset.zhaoDefinition.label}。",
                options = listOf(
                    AmbiguityOption("WANJIN_1E12", "传统万进 10¹²", "亿 → 兆(10¹²) → 京"),
                    AmbiguityOption("MODERN_1E6", "现代常用 10⁶", "百万 = 10⁶"),
                )
            )
        }

        // 2. billion
        if (Regex("""\bbillion\b""", RegexOption.IGNORE_CASE).containsMatchIn(expression) &&
            AmbiguityType.BILLION !in confirmedTokens
        ) {
            prompts += AmbiguityPrompt(
                type = AmbiguityType.BILLION,
                token = "billion",
                title = "检测到歧义词“billion”",
                explanation = "美式/现代国际 Short Scale 为 10⁹，传统英式/欧陆 Long Scale 为 10¹²。当前：${preset.billionScale.label}。",
                options = listOf(
                    AmbiguityOption("SHORT_1E9", "Short Scale (10⁹)", "十亿"),
                    AmbiguityOption("LONG_1E12", "Long Scale (10¹²)", "万亿"),
                )
            )
        }

        // 3. 分 (e.g., 5分) — skip if 分钟/分米 already written explicitly
        val hasAmbiguousFen = Regex("""(?<![十百千万亿兆\d.])\d+(?:\.\d+)?\s*分(?![钟米秒钱厘毫])""")
            .containsMatchIn(expression) ||
            (expression.contains("分") && !expression.contains("分钟") && !expression.contains("分米") && !expression.contains("公分"))
        if (hasAmbiguousFen && AmbiguityType.FEN !in confirmedTokens && preset.fenOverride == null) {
            prompts += AmbiguityPrompt(
                type = AmbiguityType.FEN,
                token = "分",
                title = "检测到多义单位“分”",
                explanation = "“分”可表示传统小数 10⁻¹（5分=0.5）、长度分米（0.1m）、货币分（0.01元）、时间分钟或地积分。",
                options = listOf(
                    AmbiguityOption("TRADITIONAL_DECIMAL", "传统小数 (10⁻¹)", "5分 = 0.5"),
                    AmbiguityOption("LENGTH_DM", "长度 (分米 dm)", "5分 = 5 dm = 0.5 m"),
                    AmbiguityOption("CURRENCY_CENT", "货币 (分)", "5分 = 0.05 元"),
                    AmbiguityOption("TIME_MINUTE", "时间 (分钟)", "5分 = 5 min = 300 s"),
                    AmbiguityOption("AREA_FEN", "地积 (市分)", "5分 = 0.5 亩"),
                )
            )
        }

        // 4. 微 (standalone 微, not 微米/微克/微秒)
        val hasAmbiguousWei = Regex("""微(?![米克秒伏安法亨])""").containsMatchIn(expression)
        if (hasAmbiguousWei && AmbiguityType.WEI !in confirmedTokens && preset.weiOverride == null) {
            prompts += AmbiguityPrompt(
                type = AmbiguityType.WEI,
                token = "微",
                title = "检测到“微”含义确认",
                explanation = "“微”在数值与单位系统中对应 10⁻⁶，可作为中国传统小数“微 (10⁻⁶)”或 SI 微前缀“μ (10⁻⁶)”。",
                options = listOf(
                    AmbiguityOption("TRADITIONAL_SMALL", "传统小数 (微 = 10⁻⁶)", "纯数值比例 10⁻⁶"),
                    AmbiguityOption("SI_MICRO_PREFIX", "SI 前缀 (μ = 10⁻⁶)", "国际单位制微词头"),
                )
            )
        }

        // 5. Game suffixes (aa, ab, Qa...)
        val gameMatch = gameSuffixRegex.find(expression)
        if (gameMatch != null && AmbiguityType.GAME_SUFFIX_CONFIRM !in confirmedTokens) {
            val suffix = gameMatch.groupValues[1]
            val mapping = preset.effectiveGameMapping()
            val exp = mapping[suffix]
            if (exp != null) {
                prompts += AmbiguityPrompt(
                    type = AmbiguityType.GAME_SUFFIX_CONFIRM,
                    token = suffix,
                    title = "游戏大数后缀“$suffix”已绑定预设",
                    explanation = "${preset.activeGamePresetSummary()}（$suffix = 10^$exp）。游戏大数仅作数值缩放，不参与物理量纲计算。",
                    options = listOf(
                        AmbiguityOption("KEEP_CURRENT", "确认使用当前预设 ($suffix = 10^$exp)", preset.gamePreset.label),
                        AmbiguityOption("SWITCH_IDLE_AA", "切换为放置常规 (aa = 10¹⁵)", "K/M/B/T/aa/ab..."),
                        AmbiguityOption("SWITCH_NAMED_SHORT", "切换为英文短级 (Qa = 10¹⁵)", "K/M/B/T/Qa/Qi..."),
                    )
                )
            }
        }

        return prompts
    }
}
