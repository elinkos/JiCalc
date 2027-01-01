package com.example

import com.example.core.engine.*
import com.example.core.math.*
import com.example.core.tools.DomainToolsEngine
import com.example.core.tools.SandboxScriptEngine
import org.junit.Assert.*
import org.junit.Test
import java.math.BigDecimal

class AxiomEngineTest {

    @Test
    fun `arbitrary precision and exact rational prevent silent float drift`() {
        val r1 = ExpressionEngine.evaluate("0.1 + 0.2") as EvaluationResult.Success
        assertEquals("0.3", r1.formatted.primaryText)

        val r2 = ExpressionEngine.evaluate("1/3 + 2/3") as EvaluationResult.Success
        assertEquals("1", r2.formatted.primaryText)
    }

    @Test
    fun `natural language weight conversion 3kg + 200g to lb`() {
        val res = ExpressionEngine.evaluate("3公斤加200克等于多少磅") as EvaluationResult.Success
        val valDouble = res.quantity.displayValue(CalcPresetConfig().mathContext).toDouble()
        assertEquals(3.2 / 0.45359237, valDouble, 1e-6)
        assertEquals("lb", res.quantity.displayUnit?.symbol)
    }

    @Test
    fun `incompatible physical dimensions must fail explicitly`() {
        val res = ExpressionEngine.evaluate("3 m + 2 kg")
        assertTrue(res is EvaluationResult.Error)
        assertTrue((res as EvaluationResult.Error).message.contains("量纲不兼容"))
    }

    @Test
    fun `zhao ambiguity detected and respects 10^12 vs 10^6 presets`() {
        val amb = AmbiguityDetector.detect("1兆 + 5000亿", CalcPresetConfig())
        assertTrue(amb.any { it.type == AmbiguityType.ZHAO })

        val wanjin = ExpressionEngine.evaluate(
            "1兆",
            CalcPresetConfig(zhaoDefinition = ZhaoDefinition.WANJIN_1E12)
        ) as EvaluationResult.Success
        assertEquals(0, wanjin.quantity.baseValue.compareTo(BigDecimal.TEN.pow(12)))

        val modern = ExpressionEngine.evaluate(
            "1兆",
            CalcPresetConfig(zhaoDefinition = ZhaoDefinition.MODERN_1E6)
        ) as EvaluationResult.Success
        assertEquals(0, modern.quantity.baseValue.compareTo(BigDecimal.TEN.pow(6)))
    }

    @Test
    fun `5 fen triggers ambiguity prompt and obeys override`() {
        val amb = AmbiguityDetector.detect("5分", CalcPresetConfig())
        assertTrue(amb.any { it.type == AmbiguityType.FEN })

        val dec = ExpressionEngine.evaluate("5分", CalcPresetConfig()) as EvaluationResult.Success
        assertEquals(0, dec.quantity.baseValue.compareTo(BigDecimal("0.5")))

        val dm = ExpressionEngine.evaluate(
            "5分",
            CalcPresetConfig(fenOverride = FenInterpretation.LENGTH_DM)
        ) as EvaluationResult.Success
        assertEquals(Dimension.LENGTH, dm.quantity.dimension)
        assertEquals(0, dm.quantity.baseValue.compareTo(BigDecimal("0.5")))
    }

    @Test
    fun `game suffix aa requires preset, errors when undefined, and cannot mix with meters`() {
        val amb = AmbiguityDetector.detect("1.5aa * 2", CalcPresetConfig())
        assertTrue(amb.any { it.type == AmbiguityType.GAME_SUFFIX_CONFIRM })

        val gameOk = ExpressionEngine.evaluate("1.5aa * 2", CalcPresetConfig()) as EvaluationResult.Success
        assertEquals(0, gameOk.quantity.baseValue.compareTo(BigDecimal("3").multiply(BigDecimal.TEN.pow(15))))

        val undefinedErr = ExpressionEngine.evaluate("5zz", CalcPresetConfig())
        assertTrue(undefinedErr is EvaluationResult.Error)

        val mixErr = ExpressionEngine.evaluate("1aa + 1m", CalcPresetConfig())
        assertTrue(mixErr is EvaluationResult.Error)
    }

    @Test
    fun `numbers exceeding ji 10^48 never truncate silently`() {
        val res = ExpressionEngine.evaluate("10^48 * 10^4") as EvaluationResult.Success
        assertTrue(res.formatted.exceededJiLimit)
        assertTrue(res.formatted.scientificText.contains("10^52"))
    }

    @Test
    fun `traditional chinese numerals strictly capped at ji and mo by default`() {
        val large = UnitRegistry.traditionalLargeNumerals(ZhaoDefinition.WANJIN_1E12)
        assertEquals("万", large.first().symbol)
        assertEquals("极", large.last().symbol)
        assertEquals(48, large.last().exponent)

        val smallDefault = UnitRegistry.traditionalSmallNumerals(includeLateExtensions = false)
        assertEquals("分", smallDefault.first().symbol)
        assertEquals("漠", smallDefault.last().symbol)
        assertEquals(-12, smallDefault.last().exponent)
    }

    @Test
    fun `fitting returns R2, RMSE, residuals, and flags extrapolation and spline passes through points`() {
        val pts = listOf(
            DataPoint2D(0, 1.0, 2.0),
            DataPoint2D(1, 2.0, 4.0),
            DataPoint2D(2, 3.0, 6.0),
            DataPoint2D(3, 4.0, 8.0),
        )
        val fit = FittingAndInterpolationEngine.fit(pts, FitModelType.LINEAR).getOrThrow()
        assertEquals(1.0, fit.rSquared, 1e-9)
        assertEquals(0.0, fit.rmse, 1e-9)
        assertEquals(4, fit.residuals.size)

        val (yExtrap, isExtrap) = fit.predictWithExtrapolationCheck(10.0)
        assertTrue(isExtrap)
        assertEquals(20.0, yExtrap, 1e-6)

        val spline = FittingAndInterpolationEngine.interpolate(pts, InterpMethod.CUBIC_SPLINE).getOrThrow()
        assertEquals(4.0, spline.evaluate(2.0).first, 1e-9)
    }

    @Test
    fun `kinship graph, financial rmb uppercase, and sandbox script work accurately`() {
        val kin = DomainToolsEngine.resolveKinship(
            listOf(DomainToolsEngine.KinRelation.FATHER, DomainToolsEngine.KinRelation.ELDER_BROTHER)
        )
        assertTrue(kin.primaryTitle.contains("伯父"))

        val rmb = DomainToolsEngine.toFinancialChineseRmb("1234.56").getOrThrow()
        assertEquals("壹仟贰佰叁拾肆元伍角陆分", rmb)

        val log = SandboxScriptEngine.execute("a = 10\nfor i in 1..3\nprint a * i\nend", CalcPresetConfig())
        assertNull(log.error)
        assertEquals(3, log.outputs.size)

        val nestedLog = SandboxScriptEngine.execute(
            "for i in 1..3\nfor j in 1..2\nprint i * j\nend\nend",
            CalcPresetConfig()
        )
        assertNull(nestedLog.error)
        assertEquals(6, nestedLog.outputs.size)
        assertTrue(nestedLog.outputs.last().endsWith("= 6"))

        val overflowLog = SandboxScriptEngine.execute(
            "for i in 1..100\nfor j in 1..100\nprint 1\nend\nend",
            CalcPresetConfig()
        )
        assertNotNull(overflowLog.error)

        val missingEndLog = SandboxScriptEngine.execute(
            "for i in 1..2\nprint i",
            CalcPresetConfig()
        )
        assertNotNull(missingEndLog.error)
    }

    @Test
    fun `natural language conversion preserves gallon and handles inch arithmetic`() {
        val galToL = ExpressionEngine.evaluate("1加仑 to L") as EvaluationResult.Success
        assertEquals(3.785411784, galToL.quantity.displayValue(CalcPresetConfig().mathContext).toDouble(), 1e-6)

        val inchAdd = ExpressionEngine.evaluate("5 in +3")
        assertTrue(inchAdd is EvaluationResult.Error)
        assertFalse((inchAdd as EvaluationResult.Error).message.contains("未找到目标单位"))

        val cmToM = ExpressionEngine.evaluate("500 cm 等于多少 m") as EvaluationResult.Success
        assertEquals(5.0, cmToM.quantity.displayValue(CalcPresetConfig().mathContext).toDouble(), 1e-9)

        val realSin = ExpressionEngine.evaluateReal("sin(pi/2)", 0.0, CalcPresetConfig(angleMode = AngleMode.RAD))
        assertEquals(1.0, realSin, 1e-9)

        val invalidLunar = DomainToolsEngine.toLunarDate(2026, 2, 30)
        assertNotNull(invalidLunar.boundaryNote)
        assertTrue(invalidLunar.lunarText.contains("无效"))
    }

    @Test
    fun `expression engine records ordered calculation and parsing steps`() {
        val arith = ExpressionEngine.evaluate("2 + 3 * 4") as EvaluationResult.Success
        assertEquals("14", arith.formatted.primaryText)
        assertTrue(arith.steps.size >= 2)
        assertTrue(arith.steps[0].detail.contains("3 × 4 = 12"))
        assertTrue(arith.steps[1].detail.contains("2 + 12 = 14"))

        val nlConv = ExpressionEngine.evaluate("3公斤加200克等于多少磅") as EvaluationResult.Success
        assertTrue(nlConv.steps.any { it.description.contains("解析") })
        assertTrue(nlConv.steps.any { it.description.contains("单位换算") })

        val trig = ExpressionEngine.evaluate("sin(30)", CalcPresetConfig(angleMode = AngleMode.DEG)) as EvaluationResult.Success
        assertTrue(trig.steps.any { it.description.contains("sin") && it.detail.contains("30°") })
    }

    @Test
    fun `big number mixed with normal and small decimals preserves exactness and warns on absorption`() {
        // Exact Rational keeps (10^100 + 1) - 10^100 = 1 without float/50-digit loss!
        val cancel = ExpressionEngine.evaluate("(10^100 + 1) - 10^100") as EvaluationResult.Success
        assertEquals("1", cancel.formatted.primaryText)

        // 10^48 + 1 preserves exact 49-digit representation in exactRawText
        val jiPlusOne = ExpressionEngine.evaluate("10^48 + 1") as EvaluationResult.Success
        assertTrue(jiPlusOne.formatted.exactRawText.endsWith("0001"))

        // Non-rational extreme scale mixing flags precision absorption instead of silent loss
        val absorbed = ExpressionEngine.evaluate("10^100 + sqrt(2)") as EvaluationResult.Success
        assertTrue(absorbed.quantity.isApproximate)
        assertTrue(absorbed.quantity.provenanceNotes.any { it.contains("数量级差") })

        // Extreme power, sqrt, log10 beyond Double.MAX_VALUE (~10^308)
        val bigLog = ExpressionEngine.evaluate("log10(10^5000)") as EvaluationResult.Success
        assertEquals("5000", bigLog.formatted.primaryText)

        val bigSqrt = ExpressionEngine.evaluate("sqrt(10^1000)") as EvaluationResult.Success
        assertTrue(bigSqrt.formatted.scientificText.contains("10^500"))

        // Below 漠 (10^-12) flags belowMoLimit without silent zeroing
        val tiny = ExpressionEngine.evaluate("10^-15") as EvaluationResult.Success
        assertTrue(tiny.formatted.belowMoLimit)
        assertTrue(tiny.formatted.scientificText.contains("10^-15"))

        // Year > 9999 returns explicit out-of-range note before calling Android ICU
        val outOfRangeLunar = DomainToolsEngine.toLunarDate(12000, 1, 1)
        assertNotNull(outOfRangeLunar.boundaryNote)
    }

    @Test
    fun `bigdecimal trig exp ln and complex arithmetic maintain high precision`() {
        val mc = CalcPresetConfig(angleMode = AngleMode.RAD, precisionDigits = 32).mathContext

        val sinPi = ExpressionEngine.evaluate("sin(pi)", CalcPresetConfig(angleMode = AngleMode.RAD)) as EvaluationResult.Success
        assertEquals(0, sinPi.quantity.baseValue.compareTo(BigDecimal.ZERO))

        // 10^20 * 2 * pi or large angle remains finite and bounded in [-1, 1]
        val sinLarge = BigDecimalMath.sin(BigDecimal("1e20"), mc)
        assertTrue(sinLarge.abs() <= BigDecimal.ONE)

        val exp100 = BigDecimalMath.exp(BigDecimal("100"), mc)
        val roundTrip = BigDecimalMath.ln(exp100, mc)
        assertEquals(100.0, roundTrip.toDouble(), 1e-12)

        val z1 = ComplexNum(BigDecimal("3"), BigDecimal("4"))
        val z2 = ComplexNum(BigDecimal("1"), BigDecimal("-2"))
        val q = z1.divide(z2, mc)
        assertEquals(-1.0, q.re.toDouble(), 1e-12)
        assertEquals(2.0, q.im.toDouble(), 1e-12)
        assertEquals("-1 + 2i", q.format(mc))
    }

    @Test
    fun `qr matrix generator produces valid ISO sizes and finder patterns and supports graph slider vars`() {
        val qr1 = DomainToolsEngine.generateQrMatrix("AxiomCalc")
        assertEquals(21, qr1.size)
        assertTrue(qr1.all { it.size == 21 })
        // Top-left 7x7 finder outer border & inner 3x3 dark block
        assertTrue(qr1[0][0] && qr1[0][6] && qr1[6][0] && qr1[3][3])
        // Separator around finder must be white
        assertFalse(qr1[7][0])
        assertFalse(qr1[0][7])
        // Mandatory dark module at (4*V + 9, 8) -> (13, 8) for V1
        assertTrue(qr1[13][8])

        val qrLong = DomainToolsEngine.generateQrMatrix("https://example.com/axiom-calc-arbitrary-precision-verifier")
        assertTrue(qrLong.size in listOf(25, 29, 33))

        val sliderVal = ExpressionEngine.evaluateReal(
            "a * cos(theta)",
            0.0,
            CalcPresetConfig(angleMode = AngleMode.RAD),
            mapOf("a" to 2.5, "theta" to 0.0)
        )
        assertEquals(2.5, sliderVal, 1e-9)
    }

    @Test
    fun `session variables and Ans preserve units and precision across evaluations`() {
        val preset = CalcPresetConfig()
        val first = ExpressionEngine.evaluate("5 cm", preset) as EvaluationResult.Success
        val second = ExpressionEngine.evaluate(
            "Ans * 2 to m",
            preset,
            variables = mapOf("Ans" to first.quantity, "r" to first.quantity)
        ) as EvaluationResult.Success
        assertEquals(Dimension.LENGTH, second.quantity.dimension)
        assertEquals("0.1 m", second.formatted.primaryText)
    }
}
