package com.example.core.math

import com.example.core.engine.CalcPresetConfig
import com.example.core.engine.ExpressionEngine
import kotlin.math.*

data class SolveTrace(
    val equation: String,
    val method: String,
    val domain: String,
    val roots: List<Double>,
    val residualErrors: List<Double>,
    val note: String,
)

data class MatrixCalcResult(
    val determinant: Double?,
    val rank: Int,
    val transpose: Array<DoubleArray>,
    val inverse: Array<DoubleArray>?,
    val linearSolution: DoubleArray?,
    val summary: String,
)

object EquationAndLinearAlgebra {

    /**
     * Numerical root finder combining scan + Bisection + Newton-Raphson for f(x) = 0.
     */
    fun solveEquation(
        lhsMinusRhsExpr: String,
        xMin: Double,
        xMax: Double,
        preset: CalcPresetConfig,
    ): SolveTrace {
        val f: (Double) -> Double = { x -> ExpressionEngine.evaluateReal(lhsMinusRhsExpr, x, preset) }
        val steps = 200
        val dx = (xMax - xMin) / steps
        val foundRoots = mutableListOf<Double>()

        var prevX = xMin
        var prevY = f(prevX)
        for (i in 1..steps) {
            val curX = xMin + i * dx
            val curY = f(curX)
            if (prevY.isFinite() && abs(prevY) < 1e-10) {
                addUniqueRoot(foundRoots, prevX)
            } else if (prevY.isFinite() && curY.isFinite() && prevY * curY < 0.0) {
                val root = refineBisectionThenNewton(f, prevX, curX)
                if (root.isFinite() && abs(f(root)) < 1e-4) {
                    addUniqueRoot(foundRoots, root)
                }
            }
            prevX = curX
            prevY = curY
        }

        // Also try Newton from midpoint if nothing found (for tangent roots like (x-2)^2 = 0)
        if (foundRoots.isEmpty()) {
            val mid = (xMin + xMax) / 2.0
            val candidate = newtonPolish(f, mid)
            if (candidate.isFinite() && candidate in xMin..xMax && abs(f(candidate)) < 1e-6) {
                addUniqueRoot(foundRoots, candidate)
            }
        }

        val residuals = foundRoots.map { abs(f(it)) }
        return SolveTrace(
            equation = "$lhsMinusRhsExpr = 0",
            method = "区间扫描 + 二分法 + 牛顿-拉夫逊抛光",
            domain = "[$xMin, $xMax] (${preset.angleMode.label})",
            roots = foundRoots,
            residualErrors = residuals,
            note = if (foundRoots.isEmpty()) "区间内未找到实数根（可尝试扩大定义域区间）" else "已验证残差 |f(x)|"
        )
    }

    private fun refineBisectionThenNewton(f: (Double) -> Double, aIn: Double, bIn: Double): Double {
        var a = aIn
        var b = bIn
        var fa = f(a)
        repeat(40) {
            val mid = 0.5 * (a + b)
            val fm = f(mid)
            if (!fm.isFinite()) return mid
            if (abs(fm) < 1e-12) return mid
            if (fa * fm <= 0) {
                b = mid
            } else {
                a = mid
                fa = fm
            }
        }
        return newtonPolish(f, 0.5 * (a + b))
    }

    private fun newtonPolish(f: (Double) -> Double, x0: Double): Double {
        var x = x0
        val h = 1e-6
        repeat(15) {
            val y = f(x)
            if (!y.isFinite() || abs(y) < 1e-12) return x
            val df = (f(x + h) - f(x - h)) / (2 * h)
            if (!df.isFinite() || abs(df) < 1e-12) return x
            x -= y / df
        }
        return x
    }

    private fun addUniqueRoot(list: MutableList<Double>, r: Double) {
        if (list.none { abs(it - r) < 1e-5 }) list += r
    }

    fun numericalDerivative(expr: String, x0: Double, preset: CalcPresetConfig): Double {
        val h = 1e-5
        val f1 = ExpressionEngine.evaluateReal(expr, x0 + h, preset)
        val f0 = ExpressionEngine.evaluateReal(expr, x0 - h, preset)
        return (f1 - f0) / (2.0 * h)
    }

    fun numericalIntegralSimpson(expr: String, a: Double, b: Double, nIn: Int = 200, preset: CalcPresetConfig): Double {
        val n = if (nIn % 2 == 0) nIn else nIn + 1
        val h = (b - a) / n
        var sum = ExpressionEngine.evaluateReal(expr, a, preset) + ExpressionEngine.evaluateReal(expr, b, preset)
        for (i in 1 until n) {
            val x = a + i * h
            val weight = if (i % 2 == 0) 2.0 else 4.0
            sum += weight * ExpressionEngine.evaluateReal(expr, x, preset)
        }
        return sum * h / 3.0
    }

    /**
     * Basic symbolic polynomial/power derivative & simplification for educational display.
     */
    fun symbolicDerivativeHint(expr: String): String {
        val clean = expr.replace(" ", "")
        // Handle simple sum of terms like 3*x^2+2*x-5
        val terms = Regex("""[+-]?[^+-]+""").findAll(clean).map { it.value }.toList()
        if (terms.isEmpty()) return "支持数值导数 f'(x)"
        val derivTerms = mutableListOf<String>()
        for (t in terms) {
            val mPow = Regex("""^([+-]?\d*(?:\.\d+)?)\*?x\^(\d+)$""").matchEntire(t)
            val mLin = Regex("""^([+-]?\d*(?:\.\d+)?)\*?x$""").matchEntire(t)
            val mConst = Regex("""^[+-]?\d+(?:\.\d+)?$""").matchEntire(t)
            when {
                mPow != null -> {
                    val cStr = mPow.groupValues[1]
                    val c = when (cStr) { "", "+" -> 1.0; "-" -> -1.0; else -> cStr.toDouble() }
                    val p = mPow.groupValues[2].toInt()
                    val nc = c * p
                    val np = p - 1
                    derivTerms += if (np == 1) "${fmtCoef(nc)}x" else if (np == 0) fmtCoef(nc) else "${fmtCoef(nc)}x^$np"
                }
                mLin != null -> {
                    val cStr = mLin.groupValues[1]
                    val c = when (cStr) { "", "+" -> 1.0; "-" -> -1.0; else -> cStr.toDouble() }
                    derivTerms += fmtCoef(c)
                }
                mConst != null -> Unit // derivative of constant is 0
                else -> return "符号求导仅覆盖基础多项式，复杂函数请使用下方数值求导"
            }
        }
        return if (derivTerms.isEmpty()) "0" else derivTerms.joinToString(" + ").replace("+ -", "- ")
    }

    private fun fmtCoef(v: Double): String = if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

    // --- Linear Algebra ---
    fun analyzeMatrix(a: Array<DoubleArray>, bVec: DoubleArray? = null): MatrixCalcResult {
        val rows = a.size
        val cols = a.firstOrNull()?.size ?: 0
        val transpose = Array(cols) { c -> DoubleArray(rows) { r -> a[r][c] } }
        val rank = computeRank(a)
        val det = if (rows == cols && rows > 0) computeDeterminant(a) else null
        val inv = if (rows == cols && det != null && abs(det) > 1e-12) invertMatrix(a) else null
        val sol = if (bVec != null && rows == cols && bVec.size == rows) {
            FittingAndInterpolationEngine.solveLinearSystemGaussian(a, bVec)
        } else null
        val summary = buildString {
            append("${rows}×${cols} 矩阵 | 秩 = $rank")
            if (det != null) append(" | 行列式 det = ${String.format("%.6g", det)}")
            if (rows == cols && inv == null) append(" | 矩阵奇异（不可逆）")
        }
        return MatrixCalcResult(det, rank, transpose, inv, sol, summary)
    }

    private fun computeRank(matrix: Array<DoubleArray>): Int {
        val m = matrix.size
        val n = matrix[0].size
        val a = Array(m) { r -> matrix[r].clone() }
        var rank = 0
        var row = 0
        for (col in 0 until n) {
            if (row >= m) break
            var pivot = row
            for (r in row + 1 until m) if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            if (abs(a[pivot][col]) < 1e-11) continue
            val tmp = a[row]; a[row] = a[pivot]; a[pivot] = tmp
            for (r in row + 1 until m) {
                val f = a[r][col] / a[row][col]
                for (c in col until n) a[r][c] -= f * a[row][c]
            }
            rank++
            row++
        }
        return rank
    }

    private fun computeDeterminant(matrix: Array<DoubleArray>): Double {
        val n = matrix.size
        val a = Array(n) { r -> matrix[r].clone() }
        var det = 1.0
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            if (abs(a[pivot][col]) < 1e-12) return 0.0
            if (pivot != col) {
                val tmp = a[col]; a[col] = a[pivot]; a[pivot] = tmp
                det = -det
            }
            det *= a[col][col]
            for (r in col + 1 until n) {
                val f = a[r][col] / a[col][col]
                for (c in col until n) a[r][c] -= f * a[col][c]
            }
        }
        return det
    }

    private fun invertMatrix(matrix: Array<DoubleArray>): Array<DoubleArray>? {
        val n = matrix.size
        val aug = Array(n) { r ->
            DoubleArray(2 * n) { c ->
                if (c < n) matrix[r][c] else if (c - n == r) 1.0 else 0.0
            }
        }
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) if (abs(aug[r][col]) > abs(aug[pivot][col])) pivot = r
            if (abs(aug[pivot][col]) < 1e-12) return null
            val tmp = aug[col]; aug[col] = aug[pivot]; aug[pivot] = tmp
            val div = aug[col][col]
            for (c in 0 until 2 * n) aug[col][c] /= div
            for (r in 0 until n) {
                if (r != col) {
                    val f = aug[r][col]
                    for (c in 0 until 2 * n) aug[r][c] -= f * aug[col][c]
                }
            }
        }
        return Array(n) { r -> DoubleArray(n) { c -> aug[r][n + c] } }
    }

    // --- Probability Distributions ---
    fun normalPdf(x: Double, mu: Double, sigma: Double): Double {
        val z = (x - mu) / sigma
        return exp(-0.5 * z * z) / (sigma * sqrt(2.0 * PI))
    }

    fun normalCdf(x: Double, mu: Double, sigma: Double): Double {
        val z = (x - mu) / (sigma * sqrt(2.0))
        return 0.5 * (1.0 + erf(z))
    }

    fun poissonPmf(k: Int, lambda: Double): Double {
        if (k < 0 || lambda <= 0.0) return 0.0
        var logP = k * ln(lambda) - lambda
        for (i in 2..k) logP -= ln(i.toDouble())
        return exp(logP)
    }

    fun binomialPmf(k: Int, n: Int, p: Double): Double {
        if (k < 0 || k > n || p < 0.0 || p > 1.0) return 0.0
        var logC = 0.0
        for (i in 1..k) logC += ln((n - k + i).toDouble()) - ln(i.toDouble())
        return exp(logC + k * ln(p.coerceAtLeast(1e-15)) + (n - k) * ln((1.0 - p).coerceAtLeast(1e-15)))
    }

    private fun erf(x: Double): Double {
        // Abramowitz & Stegun 7.1.26 approximation (error < 1.5e-7)
        val sign = if (x < 0) -1.0 else 1.0
        val ax = abs(x)
        val t = 1.0 / (1.0 + 0.3275911 * ax)
        val y = 1.0 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * exp(-ax * ax)
        return sign * y
    }
}
