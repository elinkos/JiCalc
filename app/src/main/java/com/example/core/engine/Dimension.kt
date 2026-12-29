package com.example.core.engine

/**
 * Dimensional vector for strict physical dimensional analysis.
 * Prevents silent unit dropping or incompatible addition (e.g. m + kg).
 */
data class Dimension(
    val length: Int = 0,       // L (m)
    val mass: Int = 0,         // M (kg)
    val time: Int = 0,         // T (s)
    val current: Int = 0,      // I (A)
    val temperature: Int = 0,  // Θ (K)
    val amount: Int = 0,       // N (mol)
    val info: Int = 0,         // Data (bit)
    val currency: Int = 0,     // Financial unit
) {
    val isDimensionless: Boolean
        get() = length == 0 && mass == 0 && time == 0 && current == 0 &&
            temperature == 0 && amount == 0 && info == 0 && currency == 0

    operator fun times(other: Dimension): Dimension = Dimension(
        length = length + other.length,
        mass = mass + other.mass,
        time = time + other.time,
        current = current + other.current,
        temperature = temperature + other.temperature,
        amount = amount + other.amount,
        info = info + other.info,
        currency = currency + other.currency,
    )

    operator fun div(other: Dimension): Dimension = Dimension(
        length = length - other.length,
        mass = mass - other.mass,
        time = time - other.time,
        current = current - other.current,
        temperature = temperature - other.temperature,
        amount = amount - other.amount,
        info = info - other.info,
        currency = currency - other.currency,
    )

    fun pow(exp: Int): Dimension = Dimension(
        length = length * exp,
        mass = mass * exp,
        time = time * exp,
        current = current * exp,
        temperature = temperature * exp,
        amount = amount * exp,
        info = info * exp,
        currency = currency * exp,
    )

    fun root(n: Int): Dimension? {
        if (n == 0) return null
        val fields = listOf(length, mass, time, current, temperature, amount, info, currency)
        if (fields.any { it % n != 0 }) return null
        return Dimension(
            length = length / n,
            mass = mass / n,
            time = time / n,
            current = current / n,
            temperature = temperature / n,
            amount = amount / n,
            info = info / n,
            currency = currency / n,
        )
    }

    fun readableName(): String {
        if (isDimensionless) return "无量纲"
        return when (this) {
            LENGTH -> "长度 (L)"
            AREA -> "面积 (L²)"
            VOLUME -> "体积 (L³)"
            MASS -> "质量 (M)"
            TIME -> "时间 (T)"
            CURRENT -> "电流 (I)"
            TEMPERATURE -> "温度 (Θ)"
            AMOUNT -> "物质的量 (N)"
            INFO -> "数据量 (Info)"
            CURRENCY -> "货币 (Currency)"
            VELOCITY -> "速度 (L·T⁻¹)"
            ACCELERATION -> "加速度 (L·T⁻²)"
            FORCE -> "力 (M·L·T⁻²)"
            PRESSURE -> "压强 (M·L⁻¹·T⁻²)"
            ENERGY -> "能量 (M·L²·T⁻²)"
            POWER -> "功率 (M·L²·T⁻³)"
            FREQUENCY -> "频率 (T⁻¹)"
            VOLTAGE -> "电压 (M·L²·T⁻³·I⁻¹)"
            RESISTANCE -> "电阻 (M·L²·T⁻³·I⁻²)"
            DATA_RATE -> "数据速率 (Info·T⁻¹)"
            else -> buildString {
                fun appendPart(sym: String, exp: Int) {
                    if (exp != 0) {
                        if (isNotEmpty()) append("·")
                        append(sym)
                        if (exp != 1) append("^$exp")
                    }
                }
                appendPart("L", length)
                appendPart("M", mass)
                appendPart("T", time)
                appendPart("I", current)
                appendPart("Θ", temperature)
                appendPart("N", amount)
                appendPart("Info", info)
                appendPart("Cur", currency)
            }
        }
    }

    fun defaultSiSymbol(): String {
        if (isDimensionless) return ""
        return when (this) {
            LENGTH -> "m"
            AREA -> "m²"
            VOLUME -> "m³"
            MASS -> "kg"
            TIME -> "s"
            CURRENT -> "A"
            TEMPERATURE -> "K"
            AMOUNT -> "mol"
            INFO -> "bit"
            CURRENCY -> "CNY"
            VELOCITY -> "m/s"
            ACCELERATION -> "m/s²"
            FORCE -> "N"
            PRESSURE -> "Pa"
            ENERGY -> "J"
            POWER -> "W"
            FREQUENCY -> "Hz"
            VOLTAGE -> "V"
            RESISTANCE -> "Ω"
            DATA_RATE -> "bps"
            else -> buildString {
                fun appendUnit(u: String, exp: Int) {
                    if (exp != 0) {
                        if (isNotEmpty()) append("·")
                        append(u)
                        if (exp != 1) append("^$exp")
                    }
                }
                appendUnit("m", length)
                appendUnit("kg", mass)
                appendUnit("s", time)
                appendUnit("A", current)
                appendUnit("K", temperature)
                appendUnit("mol", amount)
                appendUnit("bit", info)
                appendUnit("CNY", currency)
            }
        }
    }

    companion object {
        val DIMENSIONLESS = Dimension()
        val LENGTH = Dimension(length = 1)
        val AREA = Dimension(length = 2)
        val VOLUME = Dimension(length = 3)
        val MASS = Dimension(mass = 1)
        val TIME = Dimension(time = 1)
        val CURRENT = Dimension(current = 1)
        val TEMPERATURE = Dimension(temperature = 1)
        val AMOUNT = Dimension(amount = 1)
        val INFO = Dimension(info = 1)
        val CURRENCY = Dimension(currency = 1)
        val VELOCITY = Dimension(length = 1, time = -1)
        val ACCELERATION = Dimension(length = 1, time = -2)
        val FORCE = Dimension(mass = 1, length = 1, time = -2)
        val PRESSURE = Dimension(mass = 1, length = -1, time = -2)
        val ENERGY = Dimension(mass = 1, length = 2, time = -2)
        val POWER = Dimension(mass = 1, length = 2, time = -3)
        val FREQUENCY = Dimension(time = -1)
        val VOLTAGE = Dimension(mass = 1, length = 2, time = -3, current = -1)
        val RESISTANCE = Dimension(mass = 1, length = 2, time = -3, current = -2)
        val DATA_RATE = Dimension(info = 1, time = -1)
    }
}
