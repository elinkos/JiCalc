package com.example.core.engine

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import kotlin.math.*

data class CalculationStep(
    val stepIndex: Int,
    val description: String,
    val detail: String,
)

sealed class EvaluationResult {
    data class Success(
        val quantity: Quantity,
        val formatted: FormattedNumber,
        val steps: List<CalculationStep>,
        val presetSummary: String,
        val ambiguities: List<AmbiguityPrompt>,
        val normalizedExpression: String,
    ) : EvaluationResult()

    data class Error(
        val message: String,
        val suggestion: String? = null,
        val autoFixExpression: String? = null,
        val ambiguities: List<AmbiguityPrompt> = emptyList(),
    ) : EvaluationResult()
}

/**
 * Shared Arbitrary-Precision Expression & Natural-Language Unit Evaluator.
 */
object ExpressionEngine {

    private sealed class Token {
        data class NumberLit(val raw: String) : Token()
        data class Ident(val name: String) : Token()
        data class Op(val sym: String) : Token()
        data object ImplicitMul : Token()
        data object LParen : Token()
        data object RParen : Token()
        data object Comma : Token()
    }

    private val CONVERSION_QUERY_REGEX = Regex(
        """^(.+?)\s*(?:等于多少|是多少|换算成|换算为|转换成|转为|->|=>|\bto\b|\bin\b)\s*([^+\-*/^0-9\s][^\s]*)\s*[？?]?$""",
        RegexOption.IGNORE_CASE
    )
    private val ADD_CN_REGEX = Regex("""加(?!仑)""")

    fun evaluate(
        rawInput: String,
        preset: CalcPresetConfig = CalcPresetConfig(),
        customUnits: List<UnitDef> = emptyList(),
        variables: Map<String, Quantity> = emptyMap(),
        confirmedAmbiguities: Set<AmbiguityType> = emptySet(),
    ): EvaluationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return EvaluationResult.Error("请输入表达式或问题，例如 3公斤加200克等于多少磅")
        }

        val ambiguities = AmbiguityDetector.detect(trimmed, preset, confirmedAmbiguities)
        val convPair = splitConversionQuery(trimmed)
        val exprPart = convPair?.first ?: trimmed
        val targetUnitToken = convPair?.second
        val normalized = normalizeNaturalLanguage(exprPart)

        val openCount = normalized.count { it == '(' }
        val closeCount = normalized.count { it == ')' }
        if (openCount > closeCount) {
            val fixed = trimmed + ")".repeat(openCount - closeCount)
            return EvaluationResult.Error(
                message = "括号未闭合：缺少 ${openCount - closeCount} 个右括号 ')'",
                suggestion = "点击下方按钮可自动补全括号",
                autoFixExpression = fixed,
                ambiguities = ambiguities,
            )
        }
        if (closeCount > openCount) {
            return EvaluationResult.Error(
                message = "存在多余的右括号 ')'",
                suggestion = "请删去多余的 ')' 或检查表达式分组",
                ambiguities = ambiguities,
            )
        }

        val steps = mutableListOf<CalculationStep>()
        return try {
            if (normalized != exprPart || targetUnitToken != null) {
                val targetNote = if (targetUnitToken != null) " → 目标单位: $targetUnitToken" else ""
                recordStep(
                    steps,
                    "解析表达式",
                    "$trimmed → $normalized$targetNote"
                )
            }
            val qty = parseAndConvert(normalized, targetUnitToken, preset, customUnits, variables, steps)
            val formatted = NumberFormatter.format(qty, preset)
            if (formatted.exceededJiLimit) {
                recordStep(
                    steps,
                    "大数精度保护",
                    "数值 ≥ 10⁴⁸ (极)，未截断，以精确科学计数法输出"
                )
            }
            if (steps.isEmpty()) {
                recordStep(steps, "直接求值", "${formatStepQuantity(qty, preset.mathContext)} = ${formatted.primaryText}")
            }

            EvaluationResult.Success(
                quantity = qty,
                formatted = formatted,
                steps = steps,
                presetSummary = preset.provenanceSummary(),
                ambiguities = ambiguities,
                normalizedExpression = normalized,
            )
        } catch (e: CalcException) {
            EvaluationResult.Error(
                message = e.message ?: "计算错误",
                suggestion = e.suggestion,
                autoFixExpression = e.autoFixExpression,
                ambiguities = ambiguities,
            )
        } catch (e: ArithmeticException) {
            EvaluationResult.Error(
                message = e.message ?: "算术异常（除零或溢出）",
                suggestion = "请检查除数是否为 0 或指数是否超出范围",
                ambiguities = ambiguities,
            )
        } catch (e: Exception) {
            EvaluationResult.Error(
                message = "解析失败：${e.message ?: "语法错误"}",
                suggestion = suggestTypoFix(trimmed),
                ambiguities = ambiguities,
            )
        }
    }

    private fun parseAndConvert(
        normalized: String,
        targetUnitToken: String?,
        preset: CalcPresetConfig,
        customUnits: List<UnitDef>,
        variables: Map<String, Quantity>,
        steps: MutableList<CalculationStep>,
    ): Quantity {
        val tokens = tokenize(normalized)
        if (tokens.isEmpty()) throw CalcException("无法识别有效表达式")
        val parser = Parser(tokens, preset, customUnits, variables, steps)
        var qty = parser.parseExpression()
        if (!parser.isAtEnd()) {
            throw CalcException(
                "意外的符号 '${parser.peek()}'",
                suggestion = "请检查运算符或单位名称是否正确"
            )
        }
        if (targetUnitToken != null) {
            val targetUnit = UnitRegistry.findUnit(targetUnitToken, preset, customUnits)
                ?: throw CalcException(
                    "未找到目标单位 “$targetUnitToken”",
                    suggestion = "可在单位注册表中查看支持的标准/传统/自定义单位"
                )
            val beforeText = formatStepQuantity(qty, preset.mathContext)
            val converted = qty.convertTo(targetUnit, preset.mathContext)
            val afterText = formatStepQuantity(converted, preset.mathContext)
            recordStep(
                steps,
                "单位换算 → ${targetUnit.nameZh} (${targetUnit.symbol})",
                "$beforeText = $afterText"
            )
            qty = converted
        }
        return qty
    }

    private const val MAX_RECORDED_STEPS = 40

    private fun recordStep(steps: MutableList<CalculationStep>, description: String, detail: String) {
        if (steps.size < MAX_RECORDED_STEPS) {
            steps += CalculationStep(steps.size + 1, description, detail)
        }
    }

    private fun formatStepQuantity(q: Quantity, mc: MathContext): String {
        val v = q.displayValue(mc)
        val numStr = formatStepNumber(v)
        val unit = q.displayUnit?.symbol
        return if (!unit.isNullOrBlank()) "$numStr $unit" else numStr
    }

    private fun formatStepNumber(bd: BigDecimal): String {
        val s = if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.stripTrailingZeros().toPlainString()
        return if (s.length <= 18) s else {
            val clean = bd.stripTrailingZeros()
            val exp = clean.precision() - clean.scale() - 1
            val mantissa = clean.movePointLeft(exp).toPlainString()
            val shortM = if (mantissa.length > 8) mantissa.take(8) else mantissa
            "${shortM}×10^$exp"
        }
    }

    fun evaluateReal(
        expression: String,
        xValue: Double,
        preset: CalcPresetConfig = CalcPresetConfig(),
        extraVariables: Map<String, Double> = emptyMap(),
    ): Double {
        val trimmed = expression.trim()
        if (trimmed.isEmpty()) return Double.NaN
        val vars = buildMap {
            put("x", Quantity(BigDecimal.valueOf(xValue)))
            extraVariables.forEach { (k, v) ->
                if (v.isFinite()) put(k, Quantity(BigDecimal.valueOf(v)))
            }
        }
        return try {
            val convPair = splitConversionQuery(trimmed)
            val normalized = normalizeNaturalLanguage(convPair?.first ?: trimmed)
            val qty = parseAndConvert(normalized, convPair?.second, preset, emptyList(), vars, mutableListOf())
            if (!qty.dimension.isDimensionless) Double.NaN else qty.baseValue.toDouble()
        } catch (_: Exception) {
            Double.NaN
        }
    }

    private fun splitConversionQuery(input: String): Pair<String, String>? {
        val m = CONVERSION_QUERY_REGEX.matchEntire(input) ?: return null
        return m.groupValues[1].trim() to m.groupValues[2].trim()
    }

    private fun normalizeNaturalLanguage(input: String): String {
        var s = input
            .replace("（", "(")
            .replace("）", ")")
            .replace("，", ",")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(ADD_CN_REGEX, " + ")
            .replace("减去", " - ")
            .replace("减", " - ")
            .replace("乘以", " * ")
            .replace("乘", " * ")
            .replace("除以", " / ")
            .replace("除", " / ")
            .replace("π", "pi")
            .replace("√", "sqrt")
        // Convert compound unit shortcuts like km/h -> kmh when followed by space or end
        s = s.replace("km/h", "kmh").replace("m/s", "mps")
        return s.trim()
    }

    private fun suggestTypoFix(expr: String): String? {
        val lower = expr.lowercase()
        return when {
            lower.contains("sni(") -> "您是否想输入 sin(...)？"
            lower.contains("cs(") -> "您是否想输入 cos(...)？"
            lower.contains("sqt(") || lower.contains("srt(") -> "您是否想输入 sqrt(...)？"
            else -> "请检查运算符、括号或单位名称拼写"
        }
    }

    private fun tokenize(input: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        val n = input.length
        while (i < n) {
            val c = input[i]
            when {
                c.isWhitespace() -> i++
                c.isDigit() || (c == '.' && i + 1 < n && input[i + 1].isDigit()) -> {
                    val start = i
                    while (i < n && (input[i].isDigit() || input[i] == '.')) i++
                    // Scientific notation inside number literal (e.g. 1.5e-3 or 1E12)
                    if (i < n && (input[i] == 'e' || input[i] == 'E') &&
                        (i + 1 < n && (input[i + 1].isDigit() || ((input[i + 1] == '+' || input[i + 1] == '-') && i + 2 < n && input[i + 2].isDigit())))
                    ) {
                        i++
                        if (i < n && (input[i] == '+' || input[i] == '-')) i++
                        while (i < n && input[i].isDigit()) i++
                    }
                    tokens += Token.NumberLit(input.substring(start, i))
                }
                c == '(' -> {
                    tokens += Token.LParen
                    i++
                }
                c == ')' -> {
                    tokens += Token.RParen
                    i++
                }
                c == ',' -> {
                    tokens += Token.Comma
                    i++
                }
                c in charArrayOf('+', '-', '*', '/', '^', '%', '!') -> {
                    tokens += Token.Op(c.toString())
                    i++
                }
                isIdentChar(c) -> {
                    val start = i
                    while (i < n && isIdentBodyChar(input[i])) i++
                    tokens += Token.Ident(input.substring(start, i))
                }
                else -> throw CalcException("无法识别字符 '$c'", suggestion = "请删除或替换不支持的符号")
            }
        }
        return insertImplicitMultiplication(tokens)
    }

    private fun isIdentChar(c: Char): Boolean =
        c.isLetter() || c == '_' || c == '°' || c == '$' || c == '€' || c == '£' || c == '¥' || c == 'Ω' || c == 'μ'

    private fun isIdentBodyChar(c: Char): Boolean =
        isIdentChar(c) || c == '²' || c == '³' || c.isDigit()

    private fun insertImplicitMultiplication(raw: List<Token>): List<Token> {
        val out = mutableListOf<Token>()
        for (idx in raw.indices) {
            val cur = raw[idx]
            if (idx > 0) {
                val prev = raw[idx - 1]
                val needsMul = when {
                    prev is Token.NumberLit && (cur is Token.Ident || cur is Token.LParen) -> true
                    prev is Token.RParen && (cur is Token.NumberLit || cur is Token.Ident || cur is Token.LParen) -> true
                    prev is Token.Op && prev.sym == "!" && (cur is Token.NumberLit || cur is Token.Ident || cur is Token.LParen) -> true
                    else -> false
                }
                if (needsMul) out += Token.ImplicitMul
            }
            out += cur
        }
        return out
    }

    private class Parser(
        private val tokens: List<Token>,
        private val preset: CalcPresetConfig,
        private val customUnits: List<UnitDef>,
        private val variables: Map<String, Quantity>,
        private val steps: MutableList<CalculationStep>,
    ) {
        private var pos = 0
        private val mc: MathContext = preset.mathContext

        fun isAtEnd(): Boolean = pos >= tokens.size
        fun peek(): Token? = tokens.getOrNull(pos)
        private fun consume(): Token = tokens[pos++]

        fun parseExpression(): Quantity = parseAddSub()

        private fun parseAddSub(): Quantity {
            var left = parseMulDiv()
            while (true) {
                val op = (peek() as? Token.Op)?.sym ?: break
                if (op != "+" && op != "-") break
                consume()
                val right = parseMulDiv()
                val leftStr = formatStepQuantity(left, mc)
                val rightStr = formatStepQuantity(right, mc)
                left = if (op == "+") left.add(right, mc) else left.subtract(right, mc)
                val desc = if (op == "+") "加法计算" else "减法计算"
                val sym = if (op == "+") "+" else "−"
                recordStep(steps, desc, "$leftStr $sym $rightStr = ${formatStepQuantity(left, mc)}")
            }
            return left
        }

        private fun parseMulDiv(): Quantity {
            var left = parseImplicitMul()
            while (true) {
                val next = peek()
                val op = when {
                    next is Token.Op && (next.sym == "*" || next.sym == "/" || next.sym == "%") -> {
                        consume()
                        next.sym
                    }
                    next is Token.Ident && next.name.equals("mod", ignoreCase = true) -> {
                        consume()
                        "mod"
                    }
                    else -> break
                }
                val right = parseImplicitMul()
                val leftStr = formatStepQuantity(left, mc)
                val rightStr = formatStepQuantity(right, mc)
                left = when (op) {
                    "*" -> left.multiply(right, mc)
                    "/" -> left.divide(right, mc)
                    "%", "mod" -> {
                        if (!left.dimension.isDimensionless || !right.dimension.isDimensionless) {
                            throw CalcException("取模运算仅支持无量纲数值")
                        }
                        val rem = left.baseValue.remainder(right.baseValue, mc)
                        Quantity(rem, isApproximate = left.isApproximate || right.isApproximate)
                    }
                    else -> left
                }
                val (desc, sym) = when (op) {
                    "*" -> "乘法计算" to "×"
                    "/" -> "除法计算" to "÷"
                    else -> "取模运算" to "mod"
                }
                recordStep(steps, desc, "$leftStr $sym $rightStr = ${formatStepQuantity(left, mc)}")
            }
            return left
        }

        private fun parseImplicitMul(): Quantity {
            var left = parseUnary()
            while (peek() is Token.ImplicitMul) {
                consume()
                val right = parseUnary()
                val leftStr = formatStepQuantity(left, mc)
                val rightStr = formatStepQuantity(right, mc)
                val rUnit = right.displayUnit
                val isSimpleUnitAttach = rUnit != null &&
                    rUnit.fromBase(right.baseValue, mc).compareTo(BigDecimal.ONE) == 0 &&
                    left.dimension.isDimensionless
                left = left.multiply(right, mc)
                if (!isSimpleUnitAttach) {
                    recordStep(steps, "隐式乘法", "$leftStr × $rightStr = ${formatStepQuantity(left, mc)}")
                }
            }
            return left
        }

        private fun parseUnary(): Quantity {
            val next = peek()
            if (next is Token.Op && (next.sym == "+" || next.sym == "-")) {
                consume()
                val inner = parseUnary()
                return if (next.sym == "-") -inner else inner
            }
            return parsePower()
        }

        private fun parsePower(): Quantity {
            val base = parsePostfix()
            val next = peek()
            if (next is Token.Op && next.sym == "^") {
                consume()
                val expQty = parseUnary()
                if (!expQty.dimension.isDimensionless) {
                    throw CalcException("指数必须为无量纲数值", suggestion = "幂的指数不能带有物理单位")
                }
                val expDouble = expQty.baseValue.toDouble()
                val expInt = expQty.baseValue.let {
                    val stripped = if (it.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else it.stripTrailingZeros()
                    if (stripped.scale() <= 0 && stripped.abs() <= BigDecimal(1_000_000)) stripped.intValueExact() else null
                }
                val newDim = if (base.dimension.isDimensionless) {
                    Dimension.DIMENSIONLESS
                } else if (expInt != null && abs(expInt) <= 100) {
                    base.dimension.pow(expInt)
                } else {
                    throw CalcException("带单位的量仅支持绝对值 ≤ 100 的整数次幂")
                }

                val newRational = if (expInt != null && base.rational != null) {
                    val estBits = (base.rational.num.abs().bitLength() + base.rational.den.bitLength()).toLong() * abs(expInt)
                    if (estBits <= 8192L) base.rational.pow(expInt) else null
                } else null

                val resultVal = when {
                    newRational != null -> newRational.toBigDecimal(mc)
                    expInt != null -> base.baseValue.pow(expInt, mc)
                    else -> {
                        val d = base.baseValue.toDouble().pow(expDouble)
                        if (d.isNaN() || d.isInfinite()) {
                            throw CalcException("幂运算超出实数或数值范围 (指数支持至 ±1,000,000)")
                        }
                        BigDecimal(d, mc)
                    }
                }
                val approx = base.isApproximate || expQty.isApproximate || (newRational == null)
                val out = Quantity(resultVal, newDim, newRational, isApproximate = approx, isGameScaled = base.isGameScaled)
                recordStep(
                    steps,
                    "幂运算",
                    "${formatStepQuantity(base, mc)} ^ ${formatStepQuantity(expQty, mc)} = ${formatStepQuantity(out, mc)}"
                )
                return out
            }
            return base
        }

        private fun parsePostfix(): Quantity {
            var q = parsePrimary()
            while (true) {
                val next = peek()
                if (next is Token.Op && next.sym == "!") {
                    consume()
                    if (!q.dimension.isDimensionless) throw CalcException("阶乘仅支持非负整数")
                    val n = try {
                        q.baseValue.stripTrailingZeros().intValueExact()
                    } catch (_: Exception) {
                        throw CalcException("阶乘仅支持整数")
                    }
                    if (n < 0 || n > 500) throw CalcException("阶乘参数需在 0..500 之间")
                    var fact = BigInteger.ONE
                    for (k in 2..n) fact = fact.multiply(BigInteger.valueOf(k.toLong()))
                    q = Quantity(BigDecimal(fact), rational = Rational(fact, BigInteger.ONE))
                    recordStep(steps, "阶乘计算", "$n! = ${formatStepNumber(BigDecimal(fact))}")
                } else if (next is Token.Op && next.sym == "%" &&
                    (tokens.getOrNull(pos + 1) == null || tokens.getOrNull(pos + 1) is Token.Op || tokens.getOrNull(pos + 1) is Token.RParen)
                ) {
                    consume()
                    val before = formatStepQuantity(q, mc)
                    val hundred = Rational(BigInteger.valueOf(100), BigInteger.ONE)
                    val newRat = q.rational?.div(hundred)
                    q = q.copy(
                        baseValue = newRat?.toBigDecimal(mc) ?: q.baseValue.divide(BigDecimal(100), mc),
                        rational = newRat
                    )
                    recordStep(steps, "百分号换算", "$before% = ${formatStepQuantity(q, mc)}")
                } else break
            }
            return q
        }

        private fun parsePrimary(): Quantity {
            val tok = peek() ?: throw CalcException("表达式不完整，缺少操作数")
            return when (tok) {
                is Token.NumberLit -> {
                    consume()
                    val bd = try {
                        BigDecimal(tok.raw)
                    } catch (_: Exception) {
                        throw CalcException("无效数字格式 '${tok.raw}'")
                    }
                    Quantity(bd, Dimension.DIMENSIONLESS, Rational.fromBigDecimal(bd))
                }
                is Token.LParen -> {
                    consume()
                    val inner = parseExpression()
                    if (peek() !is Token.RParen) {
                        throw CalcException("缺少右括号 ')'")
                    }
                    consume()
                    inner
                }
                is Token.Ident -> {
                    consume()
                    if (peek() is Token.LParen) {
                        parseFunctionCall(tok.name)
                    } else {
                        resolveIdentifier(tok.name)
                    }
                }
                else -> throw CalcException("意外的符号 '$tok'")
            }
        }

        private fun resolveIdentifier(name: String): Quantity {
            // 1. Check user/session variables
            variables[name]?.let { return it }

            // 2. Check mathematical & physical constants
            when (name.lowercase()) {
                "pi" -> return Quantity(BigDecimal("3.14159265358979323846264338327950288419716939937510"), isApproximate = true, provenanceNotes = listOf("数学常数 π"))
                "tau" -> return Quantity(BigDecimal("6.28318530717958647692528676655900576839433879875020"), isApproximate = true, provenanceNotes = listOf("数学常数 τ = 2π"))
                "e" -> return Quantity(BigDecimal("2.71828182845904523536028747135266249775724709369995"), isApproximate = true, provenanceNotes = listOf("自然常数 e"))
                "phi" -> return Quantity(BigDecimal("1.61803398874989484820458683436563811772030917980576"), isApproximate = true, provenanceNotes = listOf("黄金比例 φ"))
                "c_const", "lightspeed" -> return Quantity(BigDecimal("299792458"), Dimension.VELOCITY, provenanceNotes = listOf("真空光速 c = 299792458 m/s"))
                "g_std" -> return Quantity(BigDecimal("9.80665"), Dimension.ACCELERATION, provenanceNotes = listOf("标准重力加速度 g₀"))
            }

            // 3. Check if it looks like an undefined game suffix (2 lowercase letters like zz)
            val unit = UnitRegistry.findUnit(name, preset, customUnits)
            if (unit != null) {
                val baseVal = unit.toBase(BigDecimal.ONE, mc)
                val rat = if (unit.offsetToBase.compareTo(BigDecimal.ZERO) == 0) {
                    Rational.fromBigDecimal(unit.factorToBase)
                } else null
                val siSym = unit.dimension.defaultSiSymbol()
                val unitDetail = if (unit.dimension.isDimensionless) {
                    "1 ${unit.symbol} = ${formatStepNumber(unit.factorToBase)}"
                } else {
                    "1 ${unit.symbol} = ${formatStepNumber(baseVal)} $siSym".trim()
                }
                recordStep(steps, "单位 ${unit.nameZh}", unitDetail)
                return Quantity(
                    baseValue = baseVal,
                    dimension = unit.dimension,
                    rational = rat,
                    displayUnit = if (unit.dimension.isDimensionless && !unit.isGameScale) null else unit,
                    isGameScaled = unit.isGameScale,
                    isApproximate = unit.isApproximate,
                    provenanceNotes = listOf(unit.sourceNote),
                )
            }

            // 4. Undefined game suffix hint
            if (Regex("""^[a-z]{2}$|^Q[ai]|^S[xp]|^Oc$|^No$""").matches(name)) {
                throw CalcException(
                    "未定义的游戏大数后缀 “$name”",
                    suggestion = "${preset.activeGamePresetSummary()}。请切换游戏预设或在“单位注册表”中自定义 “$name” 的指数映射。"
                )
            }

            throw CalcException(
                "未知符号或单位 “$name”",
                suggestion = "请检查拼写，或确认该单位是否已在当前预设中定义"
            )
        }

        private fun parseFunctionCall(name: String): Quantity {
            consume() // consume '('
            val args = mutableListOf<Quantity>()
            if (peek() !is Token.RParen) {
                args += parseExpression()
                while (peek() is Token.Comma) {
                    consume()
                    args += parseExpression()
                }
            }
            if (peek() !is Token.RParen) {
                throw CalcException("函数 $name(...) 缺少右括号 ')'")
            }
            consume()

            fun requireArgCount(expected: Int) {
                if (args.size != expected) {
                    throw CalcException("函数 $name 需要 $expected 个参数，当前传入 ${args.size} 个")
                }
            }

            fun requireDimensionless(q: Quantity): BigDecimal {
                if (!q.dimension.isDimensionless) {
                    throw CalcException("函数 $name 不接受带物理量纲的参数 (${q.dimension.readableName()})")
                }
                return q.baseValue
            }

            val lower = name.lowercase()
            val result = when (lower) {
                "sqrt" -> {
                    requireArgCount(1)
                    val a = args[0]
                    if (a.baseValue < BigDecimal.ZERO) throw CalcException("负数在实数域下不能开平方根")
                    val newDim = a.dimension.root(2) ?: throw CalcException("量纲 ${a.dimension.readableName()} 不能开平方根")
                    val res = sqrtBigDecimal(a.baseValue, mc)
                    Quantity(res, newDim, isApproximate = true)
                }
                "cbrt" -> {
                    requireArgCount(1)
                    val a = args[0]
                    val newDim = a.dimension.root(3) ?: throw CalcException("量纲 ${a.dimension.readableName()} 不能开立方根")
                    val d = cbrt(a.baseValue.toDouble())
                    Quantity(BigDecimal(d, mc), newDim, isApproximate = true)
                }
                "abs" -> {
                    requireArgCount(1)
                    val a = args[0]
                    a.copy(baseValue = a.baseValue.abs(), rational = a.rational?.let { Rational(it.num.abs(), it.den) })
                }
                "floor" -> {
                    requireArgCount(1)
                    val v = requireDimensionless(args[0])
                    val bd = v.setScale(0, java.math.RoundingMode.FLOOR)
                    Quantity(bd, rational = Rational.fromBigDecimal(bd))
                }
                "ceil" -> {
                    requireArgCount(1)
                    val v = requireDimensionless(args[0])
                    val bd = v.setScale(0, java.math.RoundingMode.CEILING)
                    Quantity(bd, rational = Rational.fromBigDecimal(bd))
                }
                "round" -> {
                    requireArgCount(1)
                    val v = requireDimensionless(args[0])
                    val bd = v.setScale(0, preset.roundingPolicy.javaMode)
                    Quantity(bd, rational = Rational.fromBigDecimal(bd))
                }
                "sin", "cos", "tan" -> {
                    requireArgCount(1)
                    val v = requireDimensionless(args[0])
                    val workMc = MathContext(mc.precision + 8, mc.roundingMode)
                    val rad = if (preset.angleMode == AngleMode.DEG) {
                        v.multiply(BigDecimalMath.pi(workMc), workMc).divide(BigDecimal(180), workMc)
                    } else v
                    val res = when (lower) {
                        "sin" -> BigDecimalMath.sin(rad, mc)
                        "cos" -> BigDecimalMath.cos(rad, mc)
                        else -> BigDecimalMath.tan(rad, mc)
                    }
                    Quantity(res, isApproximate = true, provenanceNotes = listOf("角度制: ${preset.angleMode.label} (高精度 BigDecimal 级数)"))
                }
                "asin", "acos", "atan" -> {
                    requireArgCount(1)
                    val v = requireDimensionless(args[0]).toDouble()
                    if ((lower == "asin" || lower == "acos") && (v < -1.0 || v > 1.0)) {
                        throw CalcException("$lower 定义域为 [-1, 1]，当前输入为 $v")
                    }
                    val rad = when (lower) {
                        "asin" -> asin(v)
                        "acos" -> acos(v)
                        else -> atan(v)
                    }
                    val out = if (preset.angleMode == AngleMode.DEG) Math.toDegrees(rad) else rad
                    Quantity(BigDecimal(out, mc), isApproximate = true)
                }
                "sinh", "cosh", "tanh" -> {
                    requireArgCount(1)
                    val v = requireDimensionless(args[0]).toDouble()
                    val res = when (lower) {
                        "sinh" -> sinh(v)
                        "cosh" -> cosh(v)
                        else -> tanh(v)
                    }
                    if (res.isInfinite() || res.isNaN()) throw CalcException("双曲函数溢出")
                    Quantity(BigDecimal(res, mc), isApproximate = true)
                }
                "ln" -> {
                    requireArgCount(1)
                    val bd = requireDimensionless(args[0])
                    Quantity(BigDecimalMath.ln(bd, mc), isApproximate = true)
                }
                "log", "log10" -> {
                    requireArgCount(1)
                    val bd = requireDimensionless(args[0])
                    val workMc = MathContext(mc.precision + 6, mc.roundingMode)
                    val res = BigDecimalMath.ln(bd, workMc).divide(BigDecimalMath.ln10(workMc), mc)
                    Quantity(res, isApproximate = true)
                }
                "log2" -> {
                    requireArgCount(1)
                    val bd = requireDimensionless(args[0])
                    val workMc = MathContext(mc.precision + 6, mc.roundingMode)
                    val res = BigDecimalMath.ln(bd, workMc).divide(BigDecimalMath.ln2(workMc), mc)
                    Quantity(res, isApproximate = true)
                }
                "exp" -> {
                    requireArgCount(1)
                    val bd = requireDimensionless(args[0])
                    Quantity(BigDecimalMath.exp(bd, mc), isApproximate = true)
                }
                "ncr", "c" -> {
                    requireArgCount(2)
                    val n = requireDimensionless(args[0]).toInt()
                    val r = requireDimensionless(args[1]).toInt()
                    if (n < 0 || r < 0 || r > n || n > 500) throw CalcException("组合数 C(n,r) 要求 0 ≤ r ≤ n ≤ 500")
                    val res = binomial(n, r)
                    Quantity(BigDecimal(res), rational = Rational(res, BigInteger.ONE))
                }
                "npr", "p" -> {
                    requireArgCount(2)
                    val n = requireDimensionless(args[0]).toInt()
                    val r = requireDimensionless(args[1]).toInt()
                    if (n < 0 || r < 0 || r > n || n > 500) throw CalcException("排列数 P(n,r) 要求 0 ≤ r ≤ n ≤ 500")
                    var res = BigInteger.ONE
                    for (k in (n - r + 1)..n) res = res.multiply(BigInteger.valueOf(k.toLong()))
                    Quantity(BigDecimal(res), rational = Rational(res, BigInteger.ONE))
                }
                "gcd" -> {
                    requireArgCount(2)
                    val a = requireDimensionless(args[0]).toBigIntegerExact()
                    val b = requireDimensionless(args[1]).toBigIntegerExact()
                    val g = a.gcd(b)
                    Quantity(BigDecimal(g), rational = Rational(g, BigInteger.ONE))
                }
                "lcm" -> {
                    requireArgCount(2)
                    val a = requireDimensionless(args[0]).toBigIntegerExact()
                    val b = requireDimensionless(args[1]).toBigIntegerExact()
                    val l = if (a == BigInteger.ZERO || b == BigInteger.ZERO) BigInteger.ZERO
                    else a.abs().multiply(b.abs()).divide(a.gcd(b))
                    Quantity(BigDecimal(l), rational = Rational(l, BigInteger.ONE))
                }
                "max" -> {
                    if (args.isEmpty()) throw CalcException("max 至少需要 1 个参数")
                    args.reduce { acc, q -> if (acc.baseValue >= q.baseValue) acc else q }
                }
                "min" -> {
                    if (args.isEmpty()) throw CalcException("min 至少需要 1 个参数")
                    args.reduce { acc, q -> if (acc.baseValue <= q.baseValue) acc else q }
                }
                else -> throw CalcException("未知函数 “$name”", suggestion = "支持: sin, cos, tan, ln, log10, log2, sqrt, cbrt, abs, nCr, nPr, gcd, lcm")
            }
            val argsText = args.joinToString(", ") { formatStepQuantity(it, mc) }
            val angleTag = if (lower in setOf("sin", "cos", "tan") && preset.angleMode == AngleMode.DEG) "°" else ""
            recordStep(steps, "函数计算 $name", "$name($argsText$angleTag) = ${formatStepQuantity(result, mc)}")
            return result
        }

        private fun binomial(n: Int, r: Int): BigInteger {
            val k = min(r, n - r)
            var res = BigInteger.ONE
            for (i in 1..k) {
                res = res.multiply(BigInteger.valueOf((n - k + i).toLong()))
                    .divide(BigInteger.valueOf(i.toLong()))
            }
            return res
        }

        private fun sqrtBigDecimal(value: BigDecimal, mc: MathContext): BigDecimal {
            if (value.compareTo(BigDecimal.ZERO) == 0) return BigDecimal.ZERO
            val clean = value.stripTrailingZeros()
            val exp = clean.precision() - clean.scale() - 1
            val evenExp = if (exp % 2 == 0) exp else exp - 1
            val scaledSeed = clean.movePointLeft(evenExp).toDouble().coerceAtLeast(1e-300)
            var x = BigDecimal(sqrt(scaledSeed), mc).movePointRight(evenExp / 2)
            if (x.compareTo(BigDecimal.ZERO) == 0) x = BigDecimal.ONE
            val two = BigDecimal(2)
            repeat(14) {
                x = x.add(value.divide(x, mc), mc).divide(two, mc)
            }
            return x
        }
    }
}
