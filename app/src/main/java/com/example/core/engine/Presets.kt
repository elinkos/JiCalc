package com.example.core.engine

import java.math.MathContext
import java.math.RoundingMode

enum class ZhaoDefinition(val label: String, val exponent: Int) {
    WANJIN_1E12("传统万进 (兆 = 10¹²)", 12),
    MODERN_1E6("现代常用 (兆 = 10⁶)", 6),
}

enum class BillionScale(val label: String, val exponent: Int) {
    SHORT_1E9("Short Scale (10⁹)", 9),
    LONG_1E12("Long Scale (10¹²)", 12),
}

enum class GameSuffixPreset(val id: String, val label: String, val mapping: Map<String, Int>) {
    IDLE_AA(
        id = "idle_aa",
        label = "放置常规 (K/M/B/T/aa=10¹⁵)",
        mapping = mapOf(
            "K" to 3, "M" to 6, "B" to 9, "T" to 12,
            "aa" to 15, "ab" to 18, "ac" to 21, "ad" to 24, "ae" to 27, "af" to 30, "ag" to 33
        )
    ),
    NAMED_SHORT(
        id = "named_short",
        label = "英文短级 (Qa=10¹⁵/Qi=10¹⁸)",
        mapping = mapOf(
            "K" to 3, "M" to 6, "B" to 9, "T" to 12,
            "Qa" to 15, "Qi" to 18, "Sx" to 21, "Sp" to 24, "Oc" to 27, "No" to 30, "Dc" to 33
        )
    ),
    CUSTOM(
        id = "custom",
        label = "自定义游戏后缀表",
        mapping = mapOf("K" to 3, "M" to 6, "B" to 9, "T" to 12, "aa" to 15)
    ),
}

enum class AngleMode(val label: String) {
    RAD("RAD"),
    DEG("DEG"),
}

enum class RoundingPolicy(val label: String, val javaMode: RoundingMode) {
    HALF_EVEN("银行家舍入 (HALF_EVEN)", RoundingMode.HALF_EVEN),
    HALF_UP("四舍五入 (HALF_UP)", RoundingMode.HALF_UP),
    FLOOR("向下取整 (FLOOR)", RoundingMode.FLOOR),
    CEILING("向上取整 (CEILING)", RoundingMode.CEILING),
}

enum class FenInterpretation(val label: String) {
    TRADITIONAL_DECIMAL("传统小数 (分 = 10⁻¹)"),
    LENGTH_DM("长度 (分米 dm = 0.1m)"),
    CURRENCY_CENT("货币 (分 = 0.01元)"),
    TIME_MINUTE("时间 (分钟 = 60s)"),
    AREA_FEN("地积 (分 = 1/10亩)"),
}

enum class WeiInterpretation(val label: String) {
    TRADITIONAL_SMALL("传统小数 (微 = 10⁻⁶)"),
    SI_MICRO_PREFIX("SI 词头 (μ = 10⁻⁶)"),
}

data class CalcPresetConfig(
    val zhaoDefinition: ZhaoDefinition = ZhaoDefinition.WANJIN_1E12,
    val billionScale: BillionScale = BillionScale.SHORT_1E9,
    val gamePreset: GameSuffixPreset = GameSuffixPreset.IDLE_AA,
    val customGameSuffixes: Map<String, Int> = emptyMap(),
    val angleMode: AngleMode = AngleMode.RAD,
    val roundingPolicy: RoundingPolicy = RoundingPolicy.HALF_EVEN,
    val precisionDigits: Int = 50,
    val displayDecimalPlaces: Int = 16,
    val enableLateSmallExtensions: Boolean = false, // 模糊/逡巡/须臾 default OFF
    val fenOverride: FenInterpretation? = null,
    val weiOverride: WeiInterpretation? = null,
) {
    val mathContext: MathContext
        get() = MathContext(precisionDigits.coerceIn(16, 128), roundingPolicy.javaMode)

    fun effectiveGameMapping(): Map<String, Int> =
        if (gamePreset == GameSuffixPreset.CUSTOM && customGameSuffixes.isNotEmpty()) {
            customGameSuffixes
        } else {
            gamePreset.mapping + customGameSuffixes
        }

    fun activeGamePresetSummary(): String {
        val map = effectiveGameMapping()
        val aaExp = map["aa"] ?: map["Qa"]
        return if (gamePreset == GameSuffixPreset.IDLE_AA || map.containsKey("aa")) {
            "当前预设：${gamePreset.label} (aa=10^${aaExp ?: 15})"
        } else {
            "当前预设：${gamePreset.label}"
        }
    }

    fun provenanceSummary(): String = buildString {
        append(zhaoDefinition.label)
        append(" | ")
        append(billionScale.label)
        append(" | ")
        append(activeGamePresetSummary())
        append(" | 角度:${angleMode.label}")
        append(" | 精度:${precisionDigits}位")
        append(" | ${roundingPolicy.name}")
    }
}
