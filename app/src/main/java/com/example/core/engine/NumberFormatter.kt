package com.example.core.engine

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

data class FormattedNumber(
    val primaryText: String,
    val exactRawText: String,
    val scientificText: String,
    val traditionalChineseText: String?,
    val gameSuffixText: String?,
    val fractionText: String?,
    val exceededJiLimit: Boolean,
    val belowMoLimit: Boolean,
)

object NumberFormatter {

    private val JI_THRESHOLD = BigDecimal("1E48") // 极 = 10^48
    private val MO_THRESHOLD = BigDecimal("1E-12") // 漠 = 10^-12
    private val SCI_HIGH_THRESHOLD = BigDecimal("1E16")
    private val SCI_LOW_THRESHOLD = BigDecimal("1E-8")
    private val EXACT_PLAIN_HIGH = BigDecimal("1E120")
    private val EXACT_PLAIN_LOW = BigDecimal("1E-40")

    fun format(
        quantity: Quantity,
        preset: CalcPresetConfig,
    ): FormattedNumber {
        val mc = preset.mathContext
        val valToFormat = quantity.displayValue(mc).stripTrailingZerosSafe()
        val absVal = valToFormat.abs()
        val isZero = absVal.compareTo(BigDecimal.ZERO) == 0

        val exceededJi = !isZero && absVal >= JI_THRESHOLD
        val belowMo = !isZero && absVal < MO_THRESHOLD

        val sci = formatScientific(valToFormat, preset.roundingPolicy.javaMode)
        val exactRaw = when {
            isZero -> "0"
            absVal >= EXACT_PLAIN_HIGH || absVal < EXACT_PLAIN_LOW -> sci
            else -> valToFormat.toPlainString()
        }

        val unitSuffix = when {
            quantity.displayUnit != null -> " ${quantity.displayUnit.symbol}"
            !quantity.dimension.isDimensionless -> " ${quantity.dimension.defaultSiSymbol()}"
            else -> ""
        }

        val primaryNum = when {
            isZero -> "0"
            exceededJi || belowMo -> sci
            absVal >= SCI_HIGH_THRESHOLD || absVal < SCI_LOW_THRESHOLD -> sci
            else -> formatPlainRounded(valToFormat, preset.displayDecimalPlaces, preset.roundingPolicy.javaMode)
        }

        val zhText = if (quantity.dimension.isDimensionless && !quantity.isGameScaled) {
            formatTraditionalChinese(valToFormat, preset)
        } else null

        val gameText = if (quantity.isGameScaled || (quantity.dimension.isDimensionless && absVal >= BigDecimal("1000"))) {
            formatGameSuffix(valToFormat, preset)
        } else null

        return FormattedNumber(
            primaryText = "$primaryNum$unitSuffix",
            exactRawText = "$exactRaw$unitSuffix",
            scientificText = "$sci$unitSuffix",
            traditionalChineseText = zhText,
            gameSuffixText = gameText,
            fractionText = quantity.rational?.toReadableFraction()?.let { "$it$unitSuffix" },
            exceededJiLimit = exceededJi,
            belowMoLimit = belowMo,
        )
    }

    fun formatPlainRounded(bd: BigDecimal, maxDecimals: Int, roundingMode: RoundingMode): String {
        val rounded = if (bd.scale() > maxDecimals) {
            bd.setScale(maxDecimals, roundingMode)
        } else bd
        return rounded.stripTrailingZerosSafe().toPlainString()
    }

    fun formatScientific(bd: BigDecimal, roundingMode: RoundingMode = RoundingMode.HALF_EVEN): String {
        if (bd.compareTo(BigDecimal.ZERO) == 0) return "0"
        val clean = bd.stripTrailingZerosSafe()
        var exp = clean.precision().toLong() - clean.scale().toLong() - 1L
        var mantissa = BigDecimal(clean.unscaledValue(), clean.precision() - 1)
            .setScale(10, roundingMode)
            .stripTrailingZerosSafe()
        if (mantissa.abs() >= BigDecimal.TEN) {
            mantissa = mantissa.divide(BigDecimal.TEN).stripTrailingZerosSafe()
            exp += 1L
        }
        return "${mantissa.toPlainString()} × 10^$exp"
    }

    fun formatTraditionalChinese(bd: BigDecimal, preset: CalcPresetConfig): String? {
        if (bd.compareTo(BigDecimal.ZERO) == 0) return null
        val absVal = bd.abs()
        val sign = if (bd.signum() < 0) "-" else ""
        if (absVal >= JI_THRESHOLD) {
            return "超出“极”(10⁴⁸) · ${formatScientific(bd, preset.roundingPolicy.javaMode)}"
        }
        if (absVal < MO_THRESHOLD) {
            return "小于“漠”(10⁻¹²) · ${formatScientific(bd, preset.roundingPolicy.javaMode)}"
        }
        if (absVal >= BigDecimal("10000")) {
            val units = UnitRegistry.traditionalLargeNumerals(preset.zhaoDefinition).sortedByDescending { it.exponent }
            for (u in units) {
                val factor = BigDecimal.TEN.pow(u.exponent)
                if (absVal >= factor) {
                    val scaled = absVal.divide(factor, MathContext(8, preset.roundingPolicy.javaMode)).stripTrailingZerosSafe()
                    return "$sign${scaled.toPlainString()}${u.symbol}"
                }
            }
        }
        if (absVal < BigDecimal.ONE && absVal >= MO_THRESHOLD) {
            val units = UnitRegistry.traditionalSmallNumerals(preset.enableLateSmallExtensions)
                .sortedByDescending { it.exponent }
            for (u in units) {
                val factor = BigDecimal.ONE.divide(BigDecimal.TEN.pow(-u.exponent))
                if (absVal >= factor) {
                    val scaled = absVal.divide(factor, MathContext(6, preset.roundingPolicy.javaMode)).stripTrailingZerosSafe()
                    return "$sign${scaled.toPlainString()}${u.symbol}"
                }
            }
        }
        return null
    }

    fun formatGameSuffix(bd: BigDecimal, preset: CalcPresetConfig): String? {
        val absVal = bd.abs()
        if (absVal < BigDecimal("1000")) return null
        if (absVal >= JI_THRESHOLD) {
            return "超出游戏预设上限 · ${formatScientific(bd, preset.roundingPolicy.javaMode)}"
        }
        val sign = if (bd.signum() < 0) "-" else ""
        val entries = preset.effectiveGameMapping().entries.sortedByDescending { it.value }
        for ((sym, exp) in entries) {
            val factor = BigDecimal.TEN.pow(exp)
            if (absVal >= factor) {
                val scaled = absVal.divide(factor, MathContext(6, preset.roundingPolicy.javaMode)).stripTrailingZerosSafe()
                return "$sign${scaled.toPlainString()}$sym (${preset.gamePreset.label})"
            }
        }
        return null
    }

    private fun BigDecimal.stripTrailingZerosSafe(): BigDecimal {
        return if (this.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else this.stripTrailingZeros()
    }
}
