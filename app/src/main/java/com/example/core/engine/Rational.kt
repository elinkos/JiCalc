package com.example.core.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext

/**
 * Exact arbitrary-precision rational number (p / q) for zero-floating-point-error arithmetic.
 */
data class Rational(val num: BigInteger, val den: BigInteger) {
    init {
        require(den != BigInteger.ZERO) { "分母不能为零" }
    }

    fun normalized(): Rational {
        if (num == BigInteger.ZERO) return ZERO
        var n = num
        var d = den
        if (d < BigInteger.ZERO) {
            n = n.negate()
            d = d.negate()
        }
        val g = n.abs().gcd(d)
        return Rational(n / g, d / g)
    }

    operator fun plus(other: Rational): Rational =
        Rational(num * other.den + other.num * den, den * other.den).normalized()

    operator fun minus(other: Rational): Rational =
        Rational(num * other.den - other.num * den, den * other.den).normalized()

    operator fun times(other: Rational): Rational =
        Rational(num * other.num, den * other.den).normalized()

    operator fun div(other: Rational): Rational {
        if (other.num == BigInteger.ZERO) throw ArithmeticException("除数不能为零")
        return Rational(num * other.den, den * other.num).normalized()
    }

    operator fun unaryMinus(): Rational = Rational(num.negate(), den)

    fun pow(exp: Int): Rational {
        return when {
            exp == 0 -> ONE
            exp > 0 -> Rational(num.pow(exp), den.pow(exp)).normalized()
            else -> {
                if (num == BigInteger.ZERO) throw ArithmeticException("0 的负指数幂未定义")
                Rational(den.pow(-exp), num.pow(-exp)).normalized()
            }
        }
    }

    fun isInteger(): Boolean = normalized().den == BigInteger.ONE

    fun toBigDecimal(mc: MathContext): BigDecimal =
        BigDecimal(num).divide(BigDecimal(den), mc)

    fun toReadableFraction(): String? {
        val norm = normalized()
        if (norm.den == BigInteger.ONE) return null
        if (norm.num.abs().toString().length > 18 || norm.den.toString().length > 18) return null
        return "${norm.num}/${norm.den}"
    }

    companion object {
        val ZERO = Rational(BigInteger.ZERO, BigInteger.ONE)
        val ONE = Rational(BigInteger.ONE, BigInteger.ONE)

        fun fromBigDecimal(bd: BigDecimal): Rational? {
            val scale = bd.scale()
            if (scale > 200 || scale < -2000) return null
            return if (scale >= 0) {
                Rational(bd.unscaledValue(), BigInteger.TEN.pow(scale)).normalized()
            } else {
                Rational(bd.unscaledValue() * BigInteger.TEN.pow(-scale), BigInteger.ONE).normalized()
            }
        }
    }
}
