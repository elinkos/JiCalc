package com.example.core.engine

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.abs

/**
 * Arbitrary-precision transcendental functions (pi, sin, cos, tan, exp, ln) using BigDecimal.
 * Eliminates Double overflow/underflow and small/large-angle precision loss.
 */
object BigDecimalMath {

    private const val PI_120 =
        "3.1415926535897932384626433832795028841971693993751058209749445923078164062862089986280348253421170679821480865132823066470938446"
    private const val LN2_120 =
        "0.6931471805599453094172321214581765680755001343602552541206800094933936219696947156058633269964186875420014810205706857336855202"
    private const val LN10_120 =
        "2.3025850929940456840179914546843642076011014886287729760333279009675726096773524802359972050895982983419677840422862486334095254"

    fun pi(mc: MathContext): BigDecimal = BigDecimal(PI_120).round(mc)
    fun ln2(mc: MathContext): BigDecimal = BigDecimal(LN2_120).round(mc)
    fun ln10(mc: MathContext): BigDecimal = BigDecimal(LN10_120).round(mc)

    fun exp(x: BigDecimal, mc: MathContext): BigDecimal {
        if (x.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ONE
        if (x.abs() > BigDecimal(100_000)) {
            throw CalcException("exp(x) 指数过大 (|x| > 100,000)", suggestion = "请缩小指数规模")
        }
        val workMc = MathContext(mc.precision + 14, RoundingMode.HALF_EVEN)
        val ln2Val = ln2(workMc)
        // Argument reduction: x = k * ln(2) + r, with |r| <= ln(2)/2
        val k = x.divide(ln2Val, 0, RoundingMode.HALF_EVEN).toInt()
        val r = x.subtract(ln2Val.multiply(BigDecimal(k), workMc), workMc)

        // Taylor series for exp(r)
        var sum = BigDecimal.ONE
        var term = BigDecimal.ONE
        val eps = BigDecimal.ONE.movePointLeft(workMc.precision)
        for (n in 1..200) {
            term = term.multiply(r, workMc).divide(BigDecimal(n), workMc)
            sum = sum.add(term, workMc)
            if (term.abs() < eps) break
        }

        // Multiply by 2^k
        val twoPowK = if (k >= 0) {
            BigDecimal(2).pow(k, workMc)
        } else {
            BigDecimal.ONE.divide(BigDecimal(2).pow(-k, workMc), workMc)
        }
        return sum.multiply(twoPowK, mc)
    }

    fun ln(x: BigDecimal, mc: MathContext): BigDecimal {
        if (x <= BigDecimal.ZERO) throw CalcException("ln(x) 定义域要求 x > 0")
        if (x.compareTo(BigDecimal.ONE) == 0) return BigDecimal.ZERO

        val workMc = MathContext(mc.precision + 14, RoundingMode.HALF_EVEN)
        val clean = x.stripTrailingZeros()
        val exp10 = clean.precision() - clean.scale() - 1
        // Bring mantissa m into [1, 10), then adjust by factors of 2 into [0.7, 1.4]
        var m = BigDecimal(clean.unscaledValue(), clean.precision() - 1)
        var pow2 = 0
        val two = BigDecimal(2)
        val sqrt2 = BigDecimal("1.414213562373095")
        while (m > sqrt2) {
            m = m.divide(two, workMc)
            pow2++
        }
        // atanh series: ln(m) = 2 * sum_{k=0..} u^(2k+1)/(2k+1), where u = (m-1)/(m+1)
        val u = m.subtract(BigDecimal.ONE, workMc).divide(m.add(BigDecimal.ONE, workMc), workMc)
        val u2 = u.multiply(u, workMc)
        var sum = u
        var term = u
        val eps = BigDecimal.ONE.movePointLeft(workMc.precision)
        for (k in 1..250) {
            term = term.multiply(u2, workMc)
            val delta = term.divide(BigDecimal(2 * k + 1), workMc)
            sum = sum.add(delta, workMc)
            if (delta.abs() < eps) break
        }
        val lnM = sum.multiply(two, workMc)
        val total = lnM
            .add(ln2(workMc).multiply(BigDecimal(pow2), workMc), workMc)
            .add(ln10(workMc).multiply(BigDecimal(exp10), workMc), workMc)
        return total.round(mc)
    }

    fun sin(xRad: BigDecimal, mc: MathContext): BigDecimal {
        if (xRad.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
        val clean = xRad.stripTrailingZeros()
        val magExp = (clean.precision() - clean.scale() - 1).coerceAtLeast(0)
        if (magExp > 100) {
            throw CalcException("三角函数周期归约角度过大 (|x| > 10¹⁰⁰)", suggestion = "请先对角度取 2π 模或缩小范围")
        }
        val workPrec = mc.precision + magExp + 16
        val workMc = MathContext(workPrec, RoundingMode.HALF_EVEN)
        val piVal = if (workPrec <= 120) pi(workMc) else computePiMachin(workMc)
        val twoPi = piVal.multiply(BigDecimal(2), workMc)

        // Reduce x mod 2π into [-π, π]
        val k = xRad.divide(twoPi, 0, RoundingMode.HALF_EVEN)
        var r = xRad.subtract(k.multiply(twoPi, workMc), workMc)

        // Further reduce into [-π/2, π/2] using sin(π - r) = sin(r)
        val halfPi = piVal.divide(BigDecimal(2), workMc)
        if (r > halfPi) r = piVal.subtract(r, workMc)
        else if (r < halfPi.negate()) r = piVal.negate().subtract(r, workMc)

        val evalMc = MathContext(mc.precision + 12, RoundingMode.HALF_EVEN)
        val rr = r.round(evalMc)
        val r2 = rr.multiply(rr, evalMc)
        var sum = rr
        var term = rr
        val eps = BigDecimal.ONE.movePointLeft(evalMc.precision)
        for (n in 1..200) {
            val denom = BigDecimal((2L * n) * (2L * n + 1))
            term = term.multiply(r2, evalMc).negate().divide(denom, evalMc)
            sum = sum.add(term, evalMc)
            if (term.abs() < eps) break
        }
        val final = sum.round(mc)
        return if (final.abs() < BigDecimal.ONE.movePointLeft(mc.precision - 2)) BigDecimal.ZERO else final
    }

    fun cos(xRad: BigDecimal, mc: MathContext): BigDecimal {
        val clean = xRad.stripTrailingZeros()
        val magExp = if (clean.compareTo(BigDecimal.ZERO) == 0) 0 else (clean.precision() - clean.scale() - 1).coerceAtLeast(0)
        if (magExp > 100) {
            throw CalcException("三角函数周期归约角度过大 (|x| > 10¹⁰⁰)", suggestion = "请先对角度取 2π 模或缩小范围")
        }
        val workPrec = mc.precision + magExp + 16
        val workMc = MathContext(workPrec, RoundingMode.HALF_EVEN)
        val piVal = if (workPrec <= 120) pi(workMc) else computePiMachin(workMc)
        val halfPi = piVal.divide(BigDecimal(2), workMc)
        return sin(halfPi.subtract(xRad, workMc), mc)
    }

    fun tan(xRad: BigDecimal, mc: MathContext): BigDecimal {
        val workMc = MathContext(mc.precision + 10, RoundingMode.HALF_EVEN)
        val c = cos(xRad, workMc)
        if (c.abs() < BigDecimal.ONE.movePointLeft(mc.precision - 2)) {
            throw CalcException("tan 在 π/2 + kπ 处存在奇点/未定义")
        }
        val s = sin(xRad, workMc)
        return s.divide(c, mc)
    }

    private fun computePiMachin(mc: MathContext): BigDecimal {
        val workMc = MathContext(mc.precision + 8, RoundingMode.HALF_EVEN)
        fun arccot(invX: Int): BigDecimal {
            val invX2 = BigDecimal(invX.toLong() * invX.toLong())
            var term = BigDecimal.ONE.divide(BigDecimal(invX), workMc)
            var sum = term
            val eps = BigDecimal.ONE.movePointLeft(workMc.precision)
            var k = 1
            while (term.abs() >= eps && k < 1000) {
                term = term.divide(invX2, workMc).negate()
                val delta = term.divide(BigDecimal(2 * k + 1), workMc)
                sum = sum.add(delta, workMc)
                k++
            }
            return sum
        }
        val p = arccot(5).multiply(BigDecimal(16), workMc)
            .subtract(arccot(239).multiply(BigDecimal(4), workMc), workMc)
        return p.round(mc)
    }
}

data class ComplexNum(val re: BigDecimal, val im: BigDecimal) {
    operator fun plus(o: ComplexNum) = ComplexNum(re.add(o.re), im.add(o.im))
    operator fun minus(o: ComplexNum) = ComplexNum(re.subtract(o.re), im.subtract(o.im))
    fun multiply(o: ComplexNum, mc: MathContext) = ComplexNum(
        re.multiply(o.re, mc).subtract(im.multiply(o.im, mc), mc),
        re.multiply(o.im, mc).add(im.multiply(o.re, mc), mc),
    )
    fun divide(o: ComplexNum, mc: MathContext): ComplexNum {
        val denom = o.re.multiply(o.re, mc).add(o.im.multiply(o.im, mc), mc)
        if (denom.compareTo(BigDecimal.ZERO) == 0) throw ArithmeticException("复数除数不能为零")
        return ComplexNum(
            re.multiply(o.re, mc).add(im.multiply(o.im, mc), mc).divide(denom, mc),
            im.multiply(o.re, mc).subtract(re.multiply(o.im, mc), mc).divide(denom, mc),
        )
    }
    fun modulus(): Double = kotlin.math.hypot(re.toDouble(), im.toDouble())
    fun angleDeg(): Double = Math.toDegrees(kotlin.math.atan2(im.toDouble(), re.toDouble()))
    fun format(mc: MathContext): String {
        val r = re.round(mc).stripTrailingZeros().toPlainString()
        val iAbs = im.abs().round(mc).stripTrailingZeros()
        if (iAbs.compareTo(BigDecimal.ZERO) == 0) return r
        val sign = if (im.signum() < 0) " - " else " + "
        return if (re.compareTo(BigDecimal.ZERO) == 0) {
            "${if (im.signum() < 0) "-" else ""}${iAbs.toPlainString()}i"
        } else {
            "$r$sign${iAbs.toPlainString()}i"
        }
    }
}
