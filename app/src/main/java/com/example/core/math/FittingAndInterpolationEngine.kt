package com.example.core.math

import kotlin.math.*

enum class MissingValuePolicy(val label: String) {
    SKIP("跳过缺失行"),
    IMPUTE_MEAN("均值插补"),
    ERROR("遇到缺失即报错"),
}

enum class FitModelType(val label: String, val formulaHint: String) {
    LINEAR("线性拟合", "y = a·x + b"),
    POLYNOMIAL("多项式拟合", "y = Σ cₖ·(x - x̄)ᵏ"),
    EXPONENTIAL("指数拟合", "y = a·e^(b·x)"),
    LOGARITHMIC("对数拟合", "y = a·ln(x) + b"),
    POWER("幂函数拟合", "y = a·x^b"),
    MOVING_AVERAGE("移动平均平滑", "yᵢ = mean(window)"),
    ROBUST_LINEAR("稳健线性拟合 (Huber IRLS)", "y = a·x + b (抗异常值)"),
}

enum class InterpMethod(val label: String) {
    LINEAR("分段线性插值"),
    NEAREST("最近邻插值"),
    CUBIC_SPLINE("自然三次样条插值"),
}

data class DataPoint2D(
    val index: Int,
    val x: Double?,
    val y: Double?,
    val weight: Double = 1.0,
    val excludedByUser: Boolean = false,
)

data class ResidualRow(
    val index: Int,
    val x: Double,
    val yActual: Double,
    val yPred: Double,
    val residual: Double,
    val isOutlier: Boolean,
)

data class FitResult(
    val modelType: FitModelType,
    val degree: Int,
    val formulaDisplay: String,
    val coefficients: List<Double>,
    val coefficientUncertainties: List<Double>,
    val rSquared: Double,
    val rmse: Double,
    val residuals: List<ResidualRow>,
    val xMin: Double,
    val xMax: Double,
    val xUnitLabel: String,
    val yUnitLabel: String,
    val warnings: List<String>,
    val auditRecord: String,
    val predict: (Double) -> Double,
    val graphExpression: String?,
) {
    fun predictWithExtrapolationCheck(x: Double): Pair<Double, Boolean> {
        val y = predict(x)
        val isExtrapolated = x < xMin || x > xMax
        return y to isExtrapolated
    }
}

data class InterpResult(
    val method: InterpMethod,
    val pointCount: Int,
    val xMin: Double,
    val xMax: Double,
    val warnings: List<String>,
    val evaluate: (Double) -> Pair<Double, Boolean>, // (y, isOutOfBounds)
)

object FittingAndInterpolationEngine {

    fun fit(
        rawPoints: List<DataPoint2D>,
        modelType: FitModelType,
        polyDegree: Int = 2,
        missingPolicy: MissingValuePolicy = MissingValuePolicy.SKIP,
        useWeights: Boolean = false,
        xUnitLabel: String = "",
        yUnitLabel: String = "",
        presetSummary: String = "",
    ): Result<FitResult> {
        val warnings = mutableListOf<String>()
        val excludedIndices = rawPoints.filter { it.excludedByUser }.map { it.index + 1 }
        if (excludedIndices.isNotEmpty()) {
            warnings += "已人工剔除异常点序号: ${excludedIndices.joinToString(", ")}（保留在审计记录中）"
        }

        val activeRaw = rawPoints.filter { !it.excludedByUser }
        val cleanPoints = mutableListOf<Triple<Int, Double, Double>>() // (origIdx, x, y) + weights tracked separately
        val weights = mutableListOf<Double>()

        val validXs = activeRaw.mapNotNull { it.x }.filter { it.isFinite() }
        val validYs = activeRaw.mapNotNull { it.y }.filter { it.isFinite() }
        val meanX = if (validXs.isNotEmpty()) validXs.average() else 0.0
        val meanY = if (validYs.isNotEmpty()) validYs.average() else 0.0

        for (pt in activeRaw) {
            val x = pt.x
            val y = pt.y
            val xValid = x != null && x.isFinite()
            val yValid = y != null && y.isFinite()
            if (!xValid || !yValid) {
                when (missingPolicy) {
                    MissingValuePolicy.ERROR -> return Result.failure(IllegalArgumentException("第 ${pt.index + 1} 行存在缺失或无效数值"))
                    MissingValuePolicy.SKIP -> continue
                    MissingValuePolicy.IMPUTE_MEAN -> {
                        if (validXs.isEmpty() || validYs.isEmpty()) continue
                        cleanPoints += Triple(pt.index, if (xValid) x else meanX, if (yValid) y else meanY)
                        weights += pt.weight.coerceAtLeast(1e-6)
                    }
                }
            } else {
                cleanPoints += Triple(pt.index, x, y)
                weights += if (useWeights) pt.weight.coerceAtLeast(1e-6) else 1.0
            }
        }

        if (cleanPoints.size < 2) {
            return Result.failure(IllegalArgumentException("有效数据点不足 2 个，无法执行拟合"))
        }

        val xs = cleanPoints.map { it.second }
        val ys = cleanPoints.map { it.third }
        val xMin = xs.min()
        val xMax = xs.max()

        return runCatching {
            when (modelType) {
                FitModelType.LINEAR -> fitLinear(cleanPoints, weights, false, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary)
                FitModelType.ROBUST_LINEAR -> fitLinear(cleanPoints, weights, true, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary)
                FitModelType.POLYNOMIAL -> {
                    val deg = polyDegree.coerceIn(2, 5)
                    if (cleanPoints.size <= deg) {
                        throw IllegalArgumentException("${deg} 次多项式至少需要 ${deg + 1} 个数据点")
                    }
                    if (deg >= 4 || cleanPoints.size - deg <= 2) {
                        warnings += "警告：高阶多项式 (${deg}次) 存在过拟合风险，区间外推极其不可靠"
                    }
                    fitPolynomialCentered(cleanPoints, weights, deg, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary)
                }
                FitModelType.EXPONENTIAL -> {
                    if (ys.any { it <= 0.0 }) throw IllegalArgumentException("指数拟合要求所有 y > 0")
                    val lnYs = ys.map { ln(it) }
                    val linearPts = cleanPoints.mapIndexed { idx, p -> Triple(p.first, p.second, lnYs[idx]) }
                    val lin = fitLinear(linearPts, weights, false, xMin, xMax, "", "", mutableListOf(), presetSummary)
                    val b = lin.coefficients[0]
                    val a = exp(lin.coefficients[1])
                    val predictFn: (Double) -> Double = { x -> a * exp(b * x) }
                    buildResult(
                        modelType, 1,
                        "y = ${fmt(a)} · e^(${fmt(b)}·x)",
                        listOf(a, b), lin.coefficientUncertainties,
                        cleanPoints, predictFn, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary,
                        "${fmtRaw(a)}*exp(${fmtRaw(b)}*x)"
                    )
                }
                FitModelType.LOGARITHMIC -> {
                    if (xs.any { it <= 0.0 }) throw IllegalArgumentException("对数拟合要求所有 x > 0")
                    val logPts = cleanPoints.map { Triple(it.first, ln(it.second), it.third) }
                    val lin = fitLinear(logPts, weights, false, xs.minOf { ln(it) }, xs.maxOf { ln(it) }, "", "", mutableListOf(), presetSummary)
                    val a = lin.coefficients[0]
                    val b = lin.coefficients[1]
                    val predictFn: (Double) -> Double = { x -> if (x <= 0.0) Double.NaN else a * ln(x) + b }
                    buildResult(
                        modelType, 1,
                        "y = ${fmt(a)} · ln(x) + ${fmt(b)}",
                        listOf(a, b), lin.coefficientUncertainties,
                        cleanPoints, predictFn, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary,
                        "${fmtRaw(a)}*ln(x)+${fmtRaw(b)}"
                    )
                }
                FitModelType.POWER -> {
                    if (xs.any { it <= 0.0 } || ys.any { it <= 0.0 }) {
                        throw IllegalArgumentException("幂函数拟合要求所有 x > 0 且 y > 0")
                    }
                    val logPts = cleanPoints.map { Triple(it.first, ln(it.second), ln(it.third)) }
                    val lin = fitLinear(logPts, weights, false, xs.minOf { ln(it) }, xs.maxOf { ln(it) }, "", "", mutableListOf(), presetSummary)
                    val b = lin.coefficients[0]
                    val a = exp(lin.coefficients[1])
                    val predictFn: (Double) -> Double = { x -> if (x <= 0.0) Double.NaN else a * x.pow(b) }
                    buildResult(
                        modelType, 1,
                        "y = ${fmt(a)} · x^${fmt(b)}",
                        listOf(a, b), lin.coefficientUncertainties,
                        cleanPoints, predictFn, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary,
                        "${fmtRaw(a)}*x^(${fmtRaw(b)})"
                    )
                }
                FitModelType.MOVING_AVERAGE -> {
                    val sorted = cleanPoints.sortedBy { it.second }
                    val window = min(3, sorted.size)
                    val smoothed = sorted.mapIndexed { idx, p ->
                        val lo = max(0, idx - window / 2)
                        val hi = min(sorted.lastIndex, idx + window / 2)
                        val avg = (lo..hi).map { sorted[it].third }.average()
                        p.second to avg
                    }
                    val predictFn: (Double) -> Double = { x ->
                        val nearest = smoothed.minBy { abs(it.first - x) }
                        nearest.second
                    }
                    buildResult(
                        modelType, 1,
                        "移动平均平滑 (窗口=$window)",
                        emptyList(), emptyList(),
                        cleanPoints, predictFn, xMin, xMax, xUnitLabel, yUnitLabel, warnings, presetSummary, null
                    )
                }
            }
        }
    }

    fun interpolate(
        rawPoints: List<DataPoint2D>,
        method: InterpMethod,
    ): Result<InterpResult> {
        val valid = rawPoints
            .filter { !it.excludedByUser && it.x != null && it.y != null && it.x.isFinite() && it.y.isFinite() }
            .map { it.x!! to it.y!! }
            .sortedBy { it.first }
        if (valid.size < 2) return Result.failure(IllegalArgumentException("插值至少需要 2 个有效坐标点"))
        for (i in 1 until valid.size) {
            if (abs(valid[i].first - valid[i - 1].first) < 1e-12) {
                return Result.failure(IllegalArgumentException("存在重复 x 值 (${valid[i].first})，无法构造单值插值函数"))
            }
        }
        val xMin = valid.first().first
        val xMax = valid.last().first
        val warnings = listOf("插值曲线严格经过所有样本点；超出 [${fmt(xMin)}, ${fmt(xMax)}] 为外推，误差不可控")

        val evalFn: (Double) -> Pair<Double, Boolean> = when (method) {
            InterpMethod.NEAREST -> { x ->
                val out = x < xMin || x > xMax
                valid.minBy { abs(it.first - x) }.second to out
            }
            InterpMethod.LINEAR -> { x ->
                val out = x < xMin || x > xMax
                val idx = valid.indexOfLast { it.first <= x }.coerceIn(0, valid.size - 2)
                val (x0, y0) = valid[idx]
                val (x1, y1) = valid[idx + 1]
                val y = y0 + (y1 - y0) * ((x - x0) / (x1 - x0))
                y to out
            }
            InterpMethod.CUBIC_SPLINE -> {
                val spline = buildNaturalCubicSpline(valid)
                val evalSpline: (Double) -> Pair<Double, Boolean> = { x ->
                    val out = x < xMin || x > xMax
                    spline(x) to out
                }
                evalSpline
            }
        }

        return Result.success(InterpResult(method, valid.size, xMin, xMax, warnings, evalFn))
    }

    private fun buildNaturalCubicSpline(pts: List<Pair<Double, Double>>): (Double) -> Double {
        val n = pts.size - 1
        val x = DoubleArray(n + 1) { pts[it].first }
        val a = DoubleArray(n + 1) { pts[it].second }
        val h = DoubleArray(n) { x[it + 1] - x[it] }
        val alpha = DoubleArray(n)
        for (i in 1 until n) {
            alpha[i] = (3.0 / h[i]) * (a[i + 1] - a[i]) - (3.0 / h[i - 1]) * (a[i] - a[i - 1])
        }
        val l = DoubleArray(n + 1)
        val mu = DoubleArray(n + 1)
        val z = DoubleArray(n + 1)
        l[0] = 1.0
        for (i in 1 until n) {
            l[i] = 2.0 * (x[i + 1] - x[i - 1]) - h[i - 1] * mu[i - 1]
            mu[i] = h[i] / l[i]
            z[i] = (alpha[i] - h[i - 1] * z[i - 1]) / l[i]
        }
        l[n] = 1.0
        val c = DoubleArray(n + 1)
        val b = DoubleArray(n)
        val d = DoubleArray(n)
        for (j in n - 1 downTo 0) {
            c[j] = z[j] - mu[j] * c[j + 1]
            b[j] = (a[j + 1] - a[j]) / h[j] - h[j] * (c[j + 1] + 2.0 * c[j]) / 3.0
            d[j] = (c[j + 1] - c[j]) / (3.0 * h[j])
        }
        return { xv ->
            val i = when {
                xv <= x[0] -> 0
                xv >= x[n] -> n - 1
                else -> (0 until n).last { x[it] <= xv }
            }
            val dx = xv - x[i]
            a[i] + b[i] * dx + c[i] * dx * dx + d[i] * dx * dx * dx
        }
    }

    private fun fitLinear(
        pts: List<Triple<Int, Double, Double>>,
        baseWeights: List<Double>,
        robust: Boolean,
        xMin: Double,
        xMax: Double,
        xUnitLabel: String,
        yUnitLabel: String,
        warnings: MutableList<String>,
        presetSummary: String,
    ): FitResult {
        val w = baseWeights.toDoubleArray()
        var slope = 0.0
        var intercept = 0.0
        val iterations = if (robust) 12 else 1

        repeat(iterations) { iter ->
            val sumW = w.sum()
            val xBar = pts.indices.sumOf { w[it] * pts[it].second } / sumW
            val yBar = pts.indices.sumOf { w[it] * pts[it].third } / sumW
            val sxx = pts.indices.sumOf { w[it] * (pts[it].second - xBar).pow(2) }
            if (sxx < 1e-18) throw IllegalArgumentException("所有样本 x 值几乎相同，无法确定斜率")
            val sxy = pts.indices.sumOf { w[it] * (pts[it].second - xBar) * (pts[it].third - yBar) }
            slope = sxy / sxx
            intercept = yBar - slope * xBar

            if (robust && iter < iterations - 1) {
                val resids = pts.map { abs(it.third - (slope * it.second + intercept)) }
                val med = resids.sorted()[resids.size / 2].coerceAtLeast(1e-6)
                val delta = 1.345 * (med / 0.6745).coerceAtLeast(1e-6)
                for (i in pts.indices) {
                    val r = resids[i]
                    w[i] = baseWeights[i] * if (r <= delta) 1.0 else (delta / r)
                }
            }
        }

        val n = pts.size
        val sumW = w.sum()
        val xBar = pts.indices.sumOf { w[it] * pts[it].second } / sumW
        val sxx = pts.indices.sumOf { w[it] * (pts[it].second - xBar).pow(2) }
        val rss = pts.indices.sumOf { w[it] * (pts[it].third - (slope * pts[it].second + intercept)).pow(2) }
        val sigma2 = if (n > 2) rss / (n - 2) else 0.0
        val seSlope = sqrt(sigma2 / sxx)
        val seIntercept = sqrt(sigma2 * (1.0 / sumW + xBar * xBar / sxx))

        val slopeUnit = if (xUnitLabel.isNotEmpty() || yUnitLabel.isNotEmpty()) " (${yUnitLabel.ifEmpty { "1" }}/${xUnitLabel.ifEmpty { "1" }})" else ""
        val formula = "y = ${fmt(slope)}·x + ${fmt(intercept)}$slopeUnit"
        val predictFn: (Double) -> Double = { x -> slope * x + intercept }

        return buildResult(
            if (robust) FitModelType.ROBUST_LINEAR else FitModelType.LINEAR,
            1,
            formula,
            listOf(slope, intercept),
            listOf(seSlope, seIntercept),
            pts,
            predictFn,
            xMin,
            xMax,
            xUnitLabel,
            yUnitLabel,
            warnings,
            presetSummary,
            "${fmtRaw(slope)}*x+${fmtRaw(intercept)}"
        )
    }

    private fun fitPolynomialCentered(
        pts: List<Triple<Int, Double, Double>>,
        weights: List<Double>,
        degree: Int,
        xMin: Double,
        xMax: Double,
        xUnitLabel: String,
        yUnitLabel: String,
        warnings: MutableList<String>,
        presetSummary: String,
    ): FitResult {
        // Center & scale x into [-1, 1] before Vandermonde normal equations to avoid numerical ill-conditioning
        val xMean = pts.map { it.second }.average()
        val xScale = (xMax - xMin).let { if (it < 1e-12) 1.0 else it / 2.0 }
        val m = degree + 1
        val aMat = Array(m) { DoubleArray(m) }
        val bVec = DoubleArray(m)

        for (i in pts.indices) {
            val z = (pts[i].second - xMean) / xScale
            val y = pts[i].third
            val wi = weights[i]
            val zPow = DoubleArray(2 * degree + 1)
            zPow[0] = 1.0
            for (p in 1 until zPow.size) zPow[p] = zPow[p - 1] * z
            for (r in 0 until m) {
                bVec[r] += wi * zPow[r] * y
                for (c in 0 until m) {
                    aMat[r][c] += wi * zPow[r + c]
                }
            }
        }

        val centeredCoeffs = solveLinearSystemGaussian(aMat, bVec)
            ?: throw IllegalArgumentException("多项式矩阵奇异，请降低阶数或检查 x 坐标")

        val predictFn: (Double) -> Double = { x ->
            val z = (x - xMean) / xScale
            var sum = 0.0
            var zp = 1.0
            for (k in centeredCoeffs.indices) {
                sum += centeredCoeffs[k] * zp
                zp *= z
            }
            sum
        }

        val terms = centeredCoeffs.mapIndexed { k, c ->
            when (k) {
                0 -> fmt(c)
                1 -> "${fmt(c)}·u"
                else -> "${fmt(c)}·u^$k"
            }
        }.reversed().joinToString(" + ")
        val formula = "y = $terms  [中心化 u = (x - ${fmt(xMean)}) / ${fmt(xScale)}]"

        val graphExpr = centeredCoeffs.mapIndexed { k, c ->
            val uExpr = "((x-${fmtRaw(xMean)})/${fmtRaw(xScale)})"
            if (k == 0) fmtRaw(c) else "${fmtRaw(c)}*$uExpr^$k"
        }.joinToString("+")

        return buildResult(
            FitModelType.POLYNOMIAL,
            degree,
            formula,
            centeredCoeffs.toList(),
            List(centeredCoeffs.size) { 0.0 },
            pts,
            predictFn,
            xMin,
            xMax,
            xUnitLabel,
            yUnitLabel,
            warnings,
            presetSummary,
            graphExpr
        )
    }

    private fun buildResult(
        modelType: FitModelType,
        degree: Int,
        formula: String,
        coeffs: List<Double>,
        uncertainties: List<Double>,
        pts: List<Triple<Int, Double, Double>>,
        predictFn: (Double) -> Double,
        xMin: Double,
        xMax: Double,
        xUnitLabel: String,
        yUnitLabel: String,
        warnings: MutableList<String>,
        presetSummary: String,
        graphExpr: String?,
    ): FitResult {
        val yMean = pts.map { it.third }.average()
        var ssRes = 0.0
        var ssTot = 0.0
        val rawResids = pts.map { (idx, x, y) ->
            val pred = predictFn(x)
            if (pred.isNaN() || pred.isInfinite()) {
                throw IllegalArgumentException("拟合计算产生无效值 (NaN/Inf)")
            }
            val r = y - pred
            ssRes += r * r
            ssTot += (y - yMean) * (y - yMean)
            ResidualRow(idx + 1, x, y, pred, r, false)
        }
        val rmse = sqrt(ssRes / pts.size)
        val r2 = if (ssTot < 1e-18) 1.0 else (1.0 - ssRes / ssTot)
        val flagged = rawResids.map { row ->
            row.copy(isOutlier = rmse > 1e-12 && abs(row.residual) > 2.2 * rmse)
        }
        if (flagged.any { it.isOutlier }) {
            warnings += "检测到疑似异常残差点（|残差| > 2.2·RMSE），建议尝试“稳健线性拟合”或人工标记剔除"
        }
        val audit = "拟合类型:${modelType.label} | 样本数:${pts.size} | R²=${fmt(r2)} | RMSE=${fmt(rmse)} | 单位:[x=$xUnitLabel, y=$yUnitLabel] | $presetSummary"
        return FitResult(
            modelType = modelType,
            degree = degree,
            formulaDisplay = formula,
            coefficients = coeffs,
            coefficientUncertainties = uncertainties,
            rSquared = r2,
            rmse = rmse,
            residuals = flagged,
            xMin = xMin,
            xMax = xMax,
            xUnitLabel = xUnitLabel,
            yUnitLabel = yUnitLabel,
            warnings = warnings,
            auditRecord = audit,
            predict = predictFn,
            graphExpression = graphExpr,
        )
    }

    fun solveLinearSystemGaussian(aIn: Array<DoubleArray>, bIn: DoubleArray): DoubleArray? {
        val n = bIn.size
        val a = Array(n) { r -> aIn[r].clone() }
        val b = bIn.clone()
        for (col in 0 until n) {
            var pivot = col
            for (r in col + 1 until n) {
                if (abs(a[r][col]) > abs(a[pivot][col])) pivot = r
            }
            if (abs(a[pivot][col]) < 1e-14) return null
            val tmpRow = a[col]; a[col] = a[pivot]; a[pivot] = tmpRow
            val tmpB = b[col]; b[col] = b[pivot]; b[pivot] = tmpB
            for (r in col + 1 until n) {
                val factor = a[r][col] / a[col][col]
                for (c in col until n) a[r][c] -= factor * a[col][c]
                b[r] -= factor * b[col]
            }
        }
        val x = DoubleArray(n)
        for (i in n - 1 downTo 0) {
            var s = b[i]
            for (j in i + 1 until n) s -= a[i][j] * x[j]
            x[i] = s / a[i][i]
        }
        return x
    }

    private fun fmt(v: Double): String = if (abs(v) >= 1e6 || (abs(v) > 0 && abs(v) < 1e-4)) {
        String.format("%.4e", v)
    } else {
        String.format("%.5f", v).trimEnd('0').trimEnd('.')
    }

    private fun fmtRaw(v: Double): String = String.format(java.util.Locale.US, "%.8g", v)
}
