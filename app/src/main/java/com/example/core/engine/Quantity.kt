package com.example.core.engine

import java.math.BigDecimal
import java.math.MathContext

class CalcException(
    message: String,
    val suggestion: String? = null,
    val autoFixExpression: String? = null,
) : RuntimeException(message)

/**
 * Physical / numeric quantity with strict dimensional analysis and provenance flags.
 */
data class Quantity(
    val baseValue: BigDecimal,
    val dimension: Dimension = Dimension.DIMENSIONLESS,
    val rational: Rational? = null,
    val displayUnit: UnitDef? = null,
    val isGameScaled: Boolean = false,
    val isApproximate: Boolean = false,
    val provenanceNotes: List<String> = emptyList(),
) {
    fun displayValue(mc: MathContext): BigDecimal =
        displayUnit?.fromBase(baseValue, mc) ?: baseValue

    fun convertTo(targetUnit: UnitDef, mc: MathContext): Quantity {
        if (isGameScaled && !targetUnit.isGameScale && !targetUnit.dimension.isDimensionless) {
            throw CalcException(
                "游戏大数不可直接换算为物理单位 (${targetUnit.symbol})",
                suggestion = "游戏后缀仅用于数值缩放，不可混入物理量纲"
            )
        }
        if (targetUnit.isGameScale && !dimension.isDimensionless) {
            throw CalcException(
                "物理量纲 (${dimension.readableName()}) 不可换算为游戏大数 (${targetUnit.symbol})",
                suggestion = "请先消去物理单位或使用纯数值"
            )
        }
        if (dimension != targetUnit.dimension) {
            throw CalcException(
                "量纲不兼容：无法将 ${dimension.readableName()} 转换为 ${targetUnit.nameZh} (${targetUnit.dimension.readableName()})",
                suggestion = "请检查两侧单位是否属于同一物理量纲"
            )
        }
        val notes = (provenanceNotes + targetUnit.sourceNote).distinct()
        return Quantity(
            baseValue = baseValue,
            dimension = dimension,
            rational = if (targetUnit.offsetToBase.compareTo(BigDecimal.ZERO) == 0 && rational != null) {
                Rational.fromBigDecimal(targetUnit.factorToBase)?.let { rational / it }
            } else {
                null
            },
            displayUnit = targetUnit,
            isGameScaled = isGameScaled || targetUnit.isGameScale,
            isApproximate = isApproximate || targetUnit.isApproximate,
            provenanceNotes = notes,
        )
    }

    operator fun unaryMinus(): Quantity = copy(
        baseValue = baseValue.negate(),
        rational = rational?.unaryMinus(),
    )

    fun add(other: Quantity, mc: MathContext): Quantity {
        ensureSameScaleFamily(other, "相加")
        if (dimension != other.dimension) {
            throw CalcException(
                "量纲不兼容：无法将 ${dimension.readableName()} 与 ${other.dimension.readableName()} 相加",
                suggestion = "不同量纲只能相乘或相除，不能直接相加减"
            )
        }
        // Affine temperature addition (e.g., 20°C + 10°C -> treat second as delta or warn)
        if (dimension == Dimension.TEMPERATURE &&
            (displayUnit?.offsetToBase?.compareTo(BigDecimal.ZERO) != 0 ||
                other.displayUnit?.offsetToBase?.compareTo(BigDecimal.ZERO) != 0)
        ) {
            throw CalcException(
                "摄氏度/华氏度为温标，不能直接作为绝对温度相加",
                suggestion = "如需温差计算，请使用开尔文 (K) 或先转为 K"
            )
        }
        val newRational = if (rational != null && other.rational != null &&
            displayUnit?.id == other.displayUnit?.id && displayUnit == null
        ) {
            rational + other.rational
        } else null
        val absorptionNote = if (newRational == null &&
            baseValue.compareTo(BigDecimal.ZERO) != 0 &&
            other.baseValue.compareTo(BigDecimal.ZERO) != 0
        ) {
            val expA = baseValue.precision() - baseValue.scale()
            val expB = other.baseValue.precision() - other.baseValue.scale()
            if (kotlin.math.abs(expA - expB) >= mc.precision) {
                "数值数量级差超过当前 ${mc.precision} 位有效精度，低位可能被舍入吸收（可调高精度或使用纯分数/整数）"
            } else null
        } else null
        val newBase = newRational?.toBigDecimal(mc) ?: baseValue.add(other.baseValue, mc)
        val chosenUnit = displayUnit ?: other.displayUnit
        return Quantity(
            baseValue = newBase,
            dimension = dimension,
            rational = newRational,
            displayUnit = chosenUnit,
            isGameScaled = isGameScaled || other.isGameScaled,
            isApproximate = isApproximate || other.isApproximate || absorptionNote != null,
            provenanceNotes = (provenanceNotes + other.provenanceNotes + listOfNotNull(absorptionNote)).distinct(),
        )
    }

    fun subtract(other: Quantity, mc: MathContext): Quantity {
        ensureSameScaleFamily(other, "相减")
        if (dimension != other.dimension) {
            throw CalcException(
                "量纲不兼容：无法将 ${dimension.readableName()} 与 ${other.dimension.readableName()} 相减",
                suggestion = "请确保减法两侧具有相同量纲"
            )
        }
        val newRational = if (rational != null && other.rational != null && displayUnit == null && other.displayUnit == null) {
            rational - other.rational
        } else null
        val absorptionNote = if (newRational == null &&
            baseValue.compareTo(BigDecimal.ZERO) != 0 &&
            other.baseValue.compareTo(BigDecimal.ZERO) != 0
        ) {
            val expA = baseValue.precision() - baseValue.scale()
            val expB = other.baseValue.precision() - other.baseValue.scale()
            if (kotlin.math.abs(expA - expB) >= mc.precision) {
                "数值数量级差超过当前 ${mc.precision} 位有效精度，低位可能被舍入吸收"
            } else null
        } else null
        val newBase = newRational?.toBigDecimal(mc) ?: baseValue.subtract(other.baseValue, mc)
        val chosenUnit = if (dimension == Dimension.TEMPERATURE) null else (displayUnit ?: other.displayUnit)
        return Quantity(
            baseValue = newBase,
            dimension = dimension,
            rational = newRational,
            displayUnit = chosenUnit,
            isGameScaled = isGameScaled || other.isGameScaled,
            isApproximate = isApproximate || other.isApproximate || absorptionNote != null,
            provenanceNotes = (provenanceNotes + other.provenanceNotes + listOfNotNull(absorptionNote)).distinct(),
        )
    }

    fun multiply(other: Quantity, mc: MathContext): Quantity {
        ensureGamePhysicalIsolation(other)
        val newDim = dimension * other.dimension
        val newRational = if (rational != null && other.rational != null &&
            displayUnit == null && other.displayUnit == null
        ) {
            rational * other.rational
        } else null
        val newBase = newRational?.toBigDecimal(mc) ?: baseValue.multiply(other.baseValue, mc)
        val chosenUnit = when {
            dimension.isDimensionless && !other.dimension.isDimensionless -> other.displayUnit
            !dimension.isDimensionless && other.dimension.isDimensionless -> displayUnit
            isGameScaled && other.dimension.isDimensionless -> displayUnit
            other.isGameScaled && dimension.isDimensionless -> other.displayUnit
            else -> null
        }
        return Quantity(
            baseValue = newBase,
            dimension = newDim,
            rational = newRational,
            displayUnit = chosenUnit,
            isGameScaled = isGameScaled || other.isGameScaled,
            isApproximate = isApproximate || other.isApproximate,
            provenanceNotes = (provenanceNotes + other.provenanceNotes).distinct(),
        )
    }

    fun divide(other: Quantity, mc: MathContext): Quantity {
        ensureGamePhysicalIsolation(other)
        if (other.baseValue.compareTo(BigDecimal.ZERO) == 0) {
            throw CalcException("除数不能为零", suggestion = "请检查分母或除数表达式是否为 0")
        }
        val newDim = dimension / other.dimension
        val newRational = if (rational != null && other.rational != null &&
            displayUnit == null && other.displayUnit == null
        ) {
            rational / other.rational
        } else null
        val newBase = newRational?.toBigDecimal(mc) ?: baseValue.divide(other.baseValue, mc)
        val chosenUnit = when {
            other.dimension.isDimensionless && !dimension.isDimensionless -> displayUnit
            isGameScaled && other.dimension.isDimensionless -> displayUnit
            else -> null
        }
        return Quantity(
            baseValue = newBase,
            dimension = newDim,
            rational = newRational,
            displayUnit = chosenUnit,
            isGameScaled = isGameScaled || other.isGameScaled,
            isApproximate = isApproximate || other.isApproximate,
            provenanceNotes = (provenanceNotes + other.provenanceNotes).distinct(),
        )
    }

    private fun ensureSameScaleFamily(other: Quantity, op: String) {
        if ((isGameScaled && !other.dimension.isDimensionless) ||
            (other.isGameScaled && !dimension.isDimensionless)
        ) {
            throw CalcException(
                "游戏大数不可与物理量纲$op",
                suggestion = "游戏后缀仅作独立数值缩放预设，不能参与物理量纲计算"
            )
        }
    }

    private fun ensureGamePhysicalIsolation(other: Quantity) {
        if ((isGameScaled && !other.dimension.isDimensionless) ||
            (other.isGameScaled && !dimension.isDimensionless)
        ) {
            throw CalcException(
                "游戏大数预设不能混入物理量纲运算",
                suggestion = "请将游戏大数与物理单位分开计算"
            )
        }
    }
}
