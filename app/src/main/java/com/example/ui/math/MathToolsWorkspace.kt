package com.example.ui.math

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.core.engine.ComplexNum
import com.example.core.math.EquationAndLinearAlgebra
import com.example.ui.AxiomViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.BigInteger
import kotlin.math.*
import kotlin.random.Random

private enum class MathSubTab(val label: String) {
    EQUATION("方程·微积分"),
    MATRIX("矩阵·向量"),
    COMPLEX("复数 (a+bi)"),
    PROBABILITY("概率·蒙特卡洛"),
    BASEN("进制·数论"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MathToolsWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }
    val preset by viewModel.presetConfig.collectAsState()
    var subTab by remember { mutableStateOf(MathSubTab.EQUATION) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("方程·矩阵·统计工作区") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 28.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MathSubTab.entries.forEach { t ->
                        FilterChip(selected = subTab == t, onClick = { subTab = t }, label = { Text(t.label) })
                    }
                }
            }

            when (subTab) {
                MathSubTab.EQUATION -> item { EquationSection(preset) }
                MathSubTab.MATRIX -> item { MatrixVectorSection() }
                MathSubTab.COMPLEX -> item { ComplexNumberSection(preset) }
                MathSubTab.PROBABILITY -> item { ProbabilitySection() }
                MathSubTab.BASEN -> item { BaseNPrimeSection() }
            }
        }
    }
}

@Composable
private fun EquationSection(preset: com.example.core.engine.CalcPresetConfig) {
    var eqExpr by remember { mutableStateOf("x^3 - 2*x - 5") }
    var xMinStr by remember { mutableStateOf("-5") }
    var xMaxStr by remember { mutableStateOf("5") }
    var trace by remember { mutableStateOf(EquationAndLinearAlgebra.solveEquation("x^3 - 2*x - 5", -5.0, 5.0, preset)) }

    var calcExpr by remember { mutableStateOf("3*x^2 + 2*x - 5") }
    var x0Str by remember { mutableStateOf("2") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("方程数值求解 f(x) = 0", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = eqExpr,
                    onValueChange = { eqExpr = it },
                    label = { Text("f(x) 表达式 (默认 = 0)") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = xMinStr, onValueChange = { xMinStr = it }, label = { Text("下界") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = xMaxStr, onValueChange = { xMaxStr = it }, label = { Text("上界") }, modifier = Modifier.weight(1f))
                    Button(
                        onClick = {
                            val lo = xMinStr.toDoubleOrNull() ?: -10.0
                            val hi = xMaxStr.toDoubleOrNull() ?: 10.0
                            trace = EquationAndLinearAlgebra.solveEquation(eqExpr, min(lo, hi), max(lo, hi), preset)
                        },
                        modifier = Modifier.height(54.dp)
                    ) { Text("求解") }
                }
                Text("方法: ${trace.method}", style = MaterialTheme.typography.labelSmall)
                Text("定义域: ${trace.domain}", style = MaterialTheme.typography.labelSmall)
                if (trace.roots.isEmpty()) {
                    Text(trace.note, color = MaterialTheme.colorScheme.secondary)
                } else {
                    trace.roots.forEachIndexed { i, r ->
                        Text(
                            "根 x${i + 1} = ${String.format("%.8f", r)}   |   残差 |f(x)| = ${String.format("%.2e", trace.residualErrors[i])}",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("符号求导与数值微积分", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = calcExpr, onValueChange = { calcExpr = it }, label = { Text("表达式 f(x)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = x0Str, onValueChange = { x0Str = it }, label = { Text("求值点 x₀") }, modifier = Modifier.fillMaxWidth())
                val x0 = x0Str.toDoubleOrNull() ?: 0.0
                val sym = EquationAndLinearAlgebra.symbolicDerivativeHint(calcExpr)
                val numD = EquationAndLinearAlgebra.numericalDerivative(calcExpr, x0, preset)
                val numInt = EquationAndLinearAlgebra.numericalIntegralSimpson(calcExpr, 0.0, x0, 200, preset)
                Text("多项式符号导数: $sym", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                Text("数值导数 f'($x0) ≈ ${String.format("%.6f", numD)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                Text("辛普森定积分 ∫[0, $x0] f(x)dx ≈ ${String.format("%.6f", numInt)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
            }
        }
    }
}

@Composable
private fun MatrixVectorSection() {
    var matStr by remember { mutableStateOf("2 1; 1 3") }
    var bStr by remember { mutableStateOf("5; 5") }
    var vecA by remember { mutableStateOf("1, 2, 3") }
    var vecB by remember { mutableStateOf("4, 5, 6") }

    val parsedMat = remember(matStr) {
        runCatching {
            val rows = matStr.split(";").map { r -> r.trim().split(Regex("[\\s,]+")).filter { it.isNotEmpty() }.map { it.toDouble() }.toDoubleArray() }
            require(rows.isNotEmpty() && rows.all { it.size == rows[0].size })
            rows.toTypedArray()
        }.getOrNull()
    }
    val parsedB = remember(bStr) {
        runCatching {
            bStr.split(Regex("[;\\s,]+")).filter { it.isNotEmpty() }.map { it.toDouble() }.toDoubleArray()
        }.getOrNull()
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("矩阵分析与线性方程组 Ax = b", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = matStr, onValueChange = { matStr = it }, label = { Text("矩阵 A (行间用分号 ;)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = bStr, onValueChange = { bStr = it }, label = { Text("右端向量 b (可选)") }, modifier = Modifier.fillMaxWidth())
                if (parsedMat != null) {
                    val res = EquationAndLinearAlgebra.analyzeMatrix(parsedMat, parsedB)
                    Text(res.summary, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                    res.linearSolution?.let { sol ->
                        Text("线性方程组解 x = [${sol.joinToString(", ") { String.format("%.5g", it) }}]", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                    }
                    res.inverse?.let { inv ->
                        Text(
                            "逆矩阵 A⁻¹:\n" + inv.joinToString("\n") { row -> row.joinToString("  ") { String.format("%.4f", it) } },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                        )
                    }
                } else {
                    Text("矩阵格式无效，示例: 2 1; 1 3", color = MaterialTheme.colorScheme.error)
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("三维向量点积、叉积与夹角", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = vecA, onValueChange = { vecA = it }, label = { Text("向量 u") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = vecB, onValueChange = { vecB = it }, label = { Text("向量 v") }, modifier = Modifier.fillMaxWidth())
                val u = vecA.split(",").mapNotNull { it.trim().toDoubleOrNull() }
                val v = vecB.split(",").mapNotNull { it.trim().toDoubleOrNull() }
                if (u.size == 3 && v.size == 3) {
                    val dot = u[0] * v[0] + u[1] * v[1] + u[2] * v[2]
                    val nu = sqrt(u.sumOf { it * it })
                    val nv = sqrt(v.sumOf { it * it })
                    val cross = listOf(u[1] * v[2] - u[2] * v[1], u[2] * v[0] - u[0] * v[2], u[0] * v[1] - u[1] * v[0])
                    val angleDeg = Math.toDegrees(acos((dot / (nu * nv).coerceAtLeast(1e-12)).coerceIn(-1.0, 1.0)))
                    Text("u·v = ${String.format("%.4g", dot)} | |u|=${String.format("%.4g", nu)} | 夹角=${String.format("%.2f", angleDeg)}°", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                    Text("u×v = (${cross.joinToString(", ") { String.format("%.4g", it) }})", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                }
            }
        }
    }
}

@Composable
private fun ComplexNumberSection(preset: com.example.core.engine.CalcPresetConfig) {
    var aRe by remember { mutableStateOf("3") }
    var aIm by remember { mutableStateOf("4") }
    var bRe by remember { mutableStateOf("1") }
    var bIm by remember { mutableStateOf("-2") }

    val z1 = remember(aRe, aIm) {
        val r = aRe.trim().toBigDecimalOrNull()
        val i = aIm.trim().toBigDecimalOrNull()
        if (r != null && i != null) ComplexNum(r, i) else null
    }
    val z2 = remember(bRe, bIm) {
        val r = bRe.trim().toBigDecimalOrNull()
        val i = bIm.trim().toBigDecimalOrNull()
        if (r != null && i != null) ComplexNum(r, i) else null
    }
    val mc = preset.mathContext

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("复数四则运算 · 极坐标与欧拉形式", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = aRe, onValueChange = { aRe = it }, label = { Text("z₁ 实部 a") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = aIm, onValueChange = { aIm = it }, label = { Text("z₁ 虚部 b") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bRe, onValueChange = { bRe = it }, label = { Text("z₂ 实部 c") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = bIm, onValueChange = { bIm = it }, label = { Text("z₂ 虚部 d") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                if (z1 != null && z2 != null) {
                    val sum = z1 + z2
                    val diff = z1 - z2
                    val prod = z1.multiply(z2, mc)
                    val quotText = runCatching { z1.divide(z2, mc).format(mc) }.getOrElse { "除数不能为 0" }
                    val conj1 = ComplexNum(z1.re, z1.im.negate())
                    val mod1 = z1.modulus()
                    val argDeg1 = z1.angleDeg()
                    val argRad1 = Math.toRadians(argDeg1)

                    Text("z₁ + z₂ = ${sum.format(mc)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                    Text("z₁ - z₂ = ${diff.format(mc)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                    Text("z₁ × z₂ = ${prod.format(mc)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                    Text("z₁ ÷ z₂ = $quotText", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                    HorizontalDivider()
                    Text("z₁ 共轭 z̄₁ = ${conj1.format(mc)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                    Text(
                        "模长 |z₁| = ${String.format("%.6g", mod1)}  |  辐角 θ = ${String.format("%.3f", argDeg1)}° (${String.format("%.4f", argRad1)} rad)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                    )
                    Text(
                        "极坐标: ${String.format("%.5g", mod1)} ∠ ${String.format("%.2f", argDeg1)}°  |  欧拉式: ${String.format("%.5g", mod1)}·e^(${String.format("%.4f", argRad1)}i)",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.secondary
                    )
                } else {
                    Text("请输入有效十进制实部与虚部数值", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun ProbabilitySection() {
    var xStr by remember { mutableStateOf("1.96") }
    var muStr by remember { mutableStateOf("0") }
    var sigmaStr by remember { mutableStateOf("1") }

    var seedStr by remember { mutableStateOf("42") }
    var samplesStr by remember { mutableStateOf("10000") }
    var mcPi by remember { mutableStateOf<Double?>(null) }
    var mcRunning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("正态分布 N(μ, σ²) 与离散分布", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = xStr, onValueChange = { xStr = it }, label = { Text("x") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = muStr, onValueChange = { muStr = it }, label = { Text("μ") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = sigmaStr, onValueChange = { sigmaStr = it }, label = { Text("σ") }, modifier = Modifier.weight(1f))
                }
                val x = xStr.toDoubleOrNull() ?: 0.0
                val mu = muStr.toDoubleOrNull() ?: 0.0
                val sigma = (sigmaStr.toDoubleOrNull() ?: 1.0).coerceAtLeast(1e-6)
                Text("PDF f(x) = ${String.format("%.6f", EquationAndLinearAlgebra.normalPdf(x, mu, sigma))}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                Text("CDF P(X ≤ x) = ${String.format("%.6f", EquationAndLinearAlgebra.normalCdf(x, mu, sigma))}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                Text("泊松 P(X=3, λ=2.5) = ${String.format("%.6f", EquationAndLinearAlgebra.poissonPmf(3, 2.5))} | 二项 B(10,0.5,k=5) = ${String.format("%.6f", EquationAndLinearAlgebra.binomialPmf(5, 10, 0.5))}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("可复现随机种子 · 蒙特卡洛估算 π", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = seedStr, onValueChange = { seedStr = it }, label = { Text("随机种子") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = samplesStr, onValueChange = { samplesStr = it }, label = { Text("采样次数") }, modifier = Modifier.weight(1f))
                    Button(
                        enabled = !mcRunning,
                        onClick = {
                            val seed = seedStr.toLongOrNull() ?: 42L
                            val n = (samplesStr.toIntOrNull() ?: 10000).coerceIn(100, 500000)
                            scope.launch {
                                mcRunning = true
                                mcPi = withContext(Dispatchers.Default) {
                                    val rng = Random(seed)
                                    var inside = 0
                                    repeat(n) {
                                        val px = rng.nextDouble()
                                        val py = rng.nextDouble()
                                        if (px * px + py * py <= 1.0) inside++
                                    }
                                    4.0 * inside / n
                                }
                                mcRunning = false
                            }
                        },
                        modifier = Modifier.height(54.dp)
                    ) { Text(if (mcRunning) "计算中" else "模拟") }
                }
                mcPi?.let { est ->
                    Text(
                        "估算结果 π ≈ ${String.format("%.6f", est)} (种子=${seedStr}，仅蒙特卡洛统计估算)",
                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }
        }
    }
}

@Composable
private fun BaseNPrimeSection() {
    var decInput by remember { mutableStateOf("255") }
    var bitA by remember { mutableStateOf("10110") }
    var bitB by remember { mutableStateOf("11001") }
    var primeNumStr by remember { mutableStateOf("360") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("大整数进制转换 (Bin / Oct / Dec / Hex)", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = decInput, onValueChange = { decInput = it }, label = { Text("十进制大整数") }, modifier = Modifier.fillMaxWidth())
                val bi = decInput.trim().toBigIntegerOrNull()
                if (bi != null) {
                    Text("BIN: ${bi.toString(2)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                    Text("OCT: ${bi.toString(8)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                    Text("HEX: 0x${bi.toString(16).uppercase()}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("二进制位运算 (AND / OR / XOR)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = bitA, onValueChange = { bitA = it }, label = { Text("A (二进制)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = bitB, onValueChange = { bitB = it }, label = { Text("B (二进制)") }, modifier = Modifier.weight(1f))
                }
                val a = bitA.trim().toBigIntegerOrNull(2)
                val b = bitB.trim().toBigIntegerOrNull(2)
                if (a != null && b != null) {
                    Text("AND: ${(a and b).toString(2)}  |  OR: ${(a or b).toString(2)}  |  XOR: ${(a xor b).toString(2)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("素数判定与质因数分解", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = primeNumStr, onValueChange = { primeNumStr = it }, label = { Text("正整数 (≤ 10¹²)") }, modifier = Modifier.fillMaxWidth())
                val n = primeNumStr.trim().toLongOrNull()
                if (n != null && n in 2L..1_000_000_000_000L) {
                    val factors = remember(n) { factorize(n) }
                    val isPrime = factors.size == 1 && factors[0].second == 1
                    Text(if (isPrime) "$n 是素数" else "$n = ${factors.joinToString(" × ") { if (it.second == 1) "${it.first}" else "${it.first}^${it.second}" }}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                } else if (n != null && n > 1_000_000_000_000L) {
                    val bi = BigInteger.valueOf(n)
                    val probable = bi.isProbablePrime(20)
                    Text("超出实时试除法上限 (10¹²)：概率素性检验结果 = ${if (probable) "极大概率为素数" else "合数"}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}

private fun factorize(nIn: Long): List<Pair<Long, Int>> {
    var n = nIn
    val out = mutableListOf<Pair<Long, Int>>()
    var d = 2L
    while (d * d <= n) {
        if (n % d == 0L) {
            var cnt = 0
            while (n % d == 0L) {
                n /= d
                cnt++
            }
            out += d to cnt
        }
        d += if (d == 2L) 1L else 2L
    }
    if (n > 1L) out += n to 1
    return out
}
