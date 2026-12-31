package com.example.ui.fitting

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.math.*
import com.example.ui.AxiomViewModel
import com.example.ui.theme.JetBrainsMonoFamily

private enum class AnalysisTab(val label: String) {
    FITTING("曲线拟合 (近似趋势)"),
    INTERPOLATION("精确插值 (严格过点)"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FittingWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }

    val sharedPoints by viewModel.sharedFittingPoints.collectAsState()
    val preset by viewModel.presetConfig.collectAsState()

    var activeTab by remember { mutableStateOf(AnalysisTab.FITTING) }
    var points by remember(sharedPoints) { mutableStateOf(sharedPoints) }
    var newX by remember { mutableStateOf("7") }
    var newY by remember { mutableStateOf("14.1") }
    var xUnit by remember { mutableStateOf("s") }
    var yUnit by remember { mutableStateOf("m") }

    // Fitting options
    var modelType by remember { mutableStateOf(FitModelType.LINEAR) }
    var polyDegree by remember { mutableIntStateOf(2) }
    var missingPolicy by remember { mutableStateOf(MissingValuePolicy.SKIP) }
    var useWeights by remember { mutableStateOf(false) }

    // Interpolation options
    var interpMethod by remember { mutableStateOf(InterpMethod.CUBIC_SPLINE) }
    var queryX by remember { mutableStateOf("7.5") }

    val fitOutcome = remember(points, modelType, polyDegree, missingPolicy, useWeights, xUnit, yUnit, preset) {
        FittingAndInterpolationEngine.fit(
            rawPoints = points,
            modelType = modelType,
            polyDegree = polyDegree,
            missingPolicy = missingPolicy,
            useWeights = useWeights,
            xUnitLabel = xUnit,
            yUnitLabel = yUnit,
            presetSummary = preset.provenanceSummary()
        )
    }

    val interpOutcome = remember(points, interpMethod) {
        FittingAndInterpolationEngine.interpolate(points, interpMethod)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("拟合与插值工作区", style = MaterialTheme.typography.titleLarge)
                        Text("拟合 ≠ 插值 · 严格分离 · 含 R²/RMSE/外推预警", style = MaterialTheme.typography.labelSmall)
                    }
                },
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
            // Strict UI Separation between Fitting and Interpolation
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    AnalysisTab.entries.forEach { tab ->
                        FilterChip(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            label = { Text(tab.label) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("tab_${tab.name}")
                        )
                    }
                }
            }

            // Preview Plot Canvas
            item {
                val validPts = points.filter { !it.excludedByUser && it.x != null && it.y != null }
                val primaryColor = MaterialTheme.colorScheme.primary
                val outlierColor = MaterialTheme.colorScheme.error
                val curveColor = if (activeTab == AnalysisTab.FITTING) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                        if (validPts.size < 2) return@Canvas
                        val xs = validPts.map { it.x!! }
                        val ys = validPts.map { it.y!! }
                        val xMin = xs.min()
                        val xMax = xs.max().let { if (it - xMin < 1e-9) xMin + 1 else it }
                        val yMin = ys.min()
                        val yMax = ys.max().let { if (it - yMin < 1e-9) yMin + 1 else it }
                        val padX = (xMax - xMin) * 0.1
                        val padY = (yMax - yMin) * 0.15
                        val loX = xMin - padX; val hiX = xMax + padX
                        val loY = yMin - padY; val hiY = yMax + padY

                        fun sx(x: Double) = ((x - loX) / (hiX - loX) * size.width).toFloat()
                        fun sy(y: Double) = (size.height - (y - loY) / (hiY - loY) * size.height).toFloat()

                        // Draw Curve
                        val path = Path()
                        var started = false
                        for (i in 0..120) {
                            val x = loX + (hiX - loX) * i / 120.0
                            val y = if (activeTab == AnalysisTab.FITTING) {
                                fitOutcome.getOrNull()?.predict?.invoke(x) ?: Double.NaN
                            } else {
                                if (x in xMin..xMax) interpOutcome.getOrNull()?.evaluate?.invoke(x)?.first ?: Double.NaN
                                else Double.NaN
                            }
                            if (y.isFinite()) {
                                val px = sx(x); val py = sy(y).coerceIn(-50f, size.height + 50f)
                                if (!started) { path.moveTo(px, py); started = true }
                                else path.lineTo(px, py)
                            }
                        }
                        if (started) drawPath(path, color = curveColor, style = Stroke(width = 4f))

                        // Draw Sample Points
                        points.forEach { p ->
                            if (p.x != null && p.y != null) {
                                drawCircle(
                                    color = if (p.excludedByUser) outlierColor.copy(alpha = 0.4f) else primaryColor,
                                    radius = if (p.excludedByUser) 6f else 8f,
                                    center = Offset(sx(p.x), sy(p.y))
                                )
                            }
                        }
                    }
                }
            }

            if (activeTab == AnalysisTab.FITTING) {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FitModelType.entries.forEach { m ->
                            FilterChip(
                                selected = modelType == m,
                                onClick = { modelType = m },
                                label = { Text(m.label) }
                            )
                        }
                    }
                    if (modelType == FitModelType.POLYNOMIAL) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("多项式阶数: $polyDegree", style = MaterialTheme.typography.labelLarge)
                            (2..5).forEach { d ->
                                FilterChip(selected = polyDegree == d, onClick = { polyDegree = d }, label = { Text("${d}次") })
                            }
                        }
                    }
                }

                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = xUnit, onValueChange = { xUnit = it }, label = { Text("x 单位") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = yUnit, onValueChange = { yUnit = it }, label = { Text("y 单位") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MissingValuePolicy.entries.forEach { pol ->
                            FilterChip(
                                selected = missingPolicy == pol,
                                onClick = { missingPolicy = pol },
                                label = { Text("缺失:${pol.label}") }
                            )
                        }
                        FilterChip(
                            selected = useWeights,
                            onClick = { useWeights = !useWeights },
                            label = { Text("加权最小二乘") }
                        )
                    }
                }

                item {
                    fitOutcome.fold(
                        onSuccess = { res ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = CardDefaults.outlinedCardBorder()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(res.formulaDisplay, style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                                    Text(
                                        "R² = ${String.format("%.6f", res.rSquared)}   |   RMSE = ${String.format("%.6g", res.rmse)}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily)
                                    )
                                    res.warnings.forEach { w ->
                                        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                                            Text("⚠ $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                    Text("审计记录: ${res.auditRecord}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                    // Extrapolation Check
                                    val qx = queryX.toDoubleOrNull()
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = queryX,
                                            onValueChange = { queryX = it },
                                            label = { Text("预测 x 值") },
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        if (qx != null) {
                                            val (predY, isExtrap) = res.predictWithExtrapolationCheck(qx)
                                            Column(modifier = Modifier.weight(1.5f)) {
                                                Text(
                                                    "ŷ = ${String.format("%.5g", predY)} $yUnit",
                                                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily)
                                                )
                                                if (isExtrap) {
                                                    Text(
                                                        "⚠ 外推预测 (超出样本区间)，可信度低",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    res.graphExpression?.let { gExpr ->
                                        Button(
                                            onClick = {
                                                val rawScatter = points
                                                    .filter { !it.excludedByUser && it.x != null && it.y != null }
                                                    .map { it.x!! to it.y!! }
                                                viewModel.overlayFitOnGraph(gExpr, rawScatter)
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Icon(Icons.AutoMirrored.Filled.ShowChart, contentDescription = null)
                                            Spacer(Modifier.width(6.dp))
                                            Text("叠加拟合曲线与样本点到函数图像")
                                        }
                                    }

                                    Text("残差表 (${res.residuals.size} 行):", style = MaterialTheme.typography.labelLarge)
                                    res.residuals.take(8).forEach { r ->
                                        Text(
                                            "#${r.index} x=${r.x} | y=${r.yActual} | ŷ=${String.format("%.4g", r.yPred)} | 残差=${String.format("%.4g", r.residual)}" + if (r.isOutlier) " [异常]" else "",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                                            color = if (r.isOutlier) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        },
                        onFailure = { err ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                Text(err.message ?: "拟合失败", color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                            }
                        }
                    )
                }
            } else {
                // INTERPOLATION TAB
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        InterpMethod.entries.forEach { m ->
                            FilterChip(selected = interpMethod == m, onClick = { interpMethod = m }, label = { Text(m.label) })
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    interpOutcome.fold(
                        onSuccess = { ir ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${ir.method.label} · 样本点: ${ir.pointCount}", style = MaterialTheme.typography.titleMedium)
                                    ir.warnings.forEach { w ->
                                        Text("• $w", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(value = queryX, onValueChange = { queryX = it }, label = { Text("插值查询 x") }, singleLine = true, modifier = Modifier.weight(1f))
                                        val qx = queryX.toDoubleOrNull()
                                        if (qx != null) {
                                            val (yv, out) = ir.evaluate(qx)
                                            Column(modifier = Modifier.weight(1.4f)) {
                                                Text("y(x) = ${String.format("%.6g", yv)}", style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily))
                                                if (out) Text("⚠ 超出插值区间，外推误差极大", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onFailure = { err ->
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                Text(err.message ?: "插值失败", color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                            }
                        }
                    )
                }
            }

            // Data point adder & outlier exclusion manager
            item {
                Text("样本数据点（可标记异常点剔除并保留审计）", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = newX, onValueChange = { newX = it }, label = { Text("x") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = newY, onValueChange = { newY = it }, label = { Text("y") }, singleLine = true, modifier = Modifier.weight(1f))
                    Button(onClick = {
                        points = points + DataPoint2D(points.size, newX.toDoubleOrNull(), newY.toDoubleOrNull())
                    }) { Text("添加") }
                }
            }

            itemsIndexed(points) { idx, pt ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "#${idx + 1}  (${pt.x ?: "缺失"}, ${pt.y ?: "缺失"})" + if (pt.excludedByUser) " [已剔除]" else "",
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily)
                        )
                        Row {
                            TextButton(onClick = {
                                points = points.mapIndexed { i, p -> if (i == idx) p.copy(excludedByUser = !p.excludedByUser) else p }
                            }) {
                                Text(if (pt.excludedByUser) "恢复" else "剔除")
                            }
                            IconButton(onClick = {
                                points = points.filterIndexed { i, _ -> i != idx }.mapIndexed { i, p -> p.copy(index = i) }
                            }) {
                                Icon(Icons.Default.Delete, contentDescription = "删除样本点")
                            }
                        }
                    }
                }
            }
        }
    }
}
