package com.example.ui.graph

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.engine.AngleMode
import com.example.core.engine.ExpressionEngine
import com.example.core.math.EquationAndLinearAlgebra
import com.example.ui.AxiomViewModel
import com.example.ui.GraphPlotMode
import com.example.ui.theme.GraphSeriesColors
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GraphWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }

    val functions by viewModel.graphFunctions.collectAsState()
    val scatterPoints by viewModel.sharedGraphScatterPoints.collectAsState()
    val preset by viewModel.presetConfig.collectAsState()

    var plotMode by remember { mutableStateOf(GraphPlotMode.CARTESIAN) }
    var newExpr by remember { mutableStateOf("a * cos(x)") }
    var newYExpr by remember { mutableStateOf("sin(t)") }
    var centerX by remember { mutableFloatStateOf(0f) }
    var centerY by remember { mutableFloatStateOf(0f) }
    var spanX by remember { mutableFloatStateOf(12f) }
    var tracedX by remember { mutableStateOf<Double?>(1.0) }
    var showEvalTable by remember { mutableStateOf(false) }
    var showTangentAndIntegral by remember { mutableStateOf(false) }
    var showParamSlider by remember { mutableStateOf(false) }
    var paramA by remember { mutableFloatStateOf(1.0f) }
    var integralA by remember { mutableStateOf("0") }
    var integralB by remember { mutableStateOf("3.14159") }

    val gridColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
    val axisColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
    val traceColor = MaterialTheme.colorScheme.secondary
    val scatterColor = MaterialTheme.colorScheme.tertiary

    // Precompute sampled curves off the UI draw thread for smooth 60fps pan/zoom
    var sampledSeries by remember { mutableStateOf<List<List<Pair<Double, Double>>>>(emptyList()) }
    LaunchedEffect(functions, centerX, spanX, preset, paramA) {
        val active = functions.filter { it.visible }
        val xMin = centerX - spanX / 2.0
        val xMax = centerX + spanX / 2.0
        val samples = 240
        val extraVars = mapOf("a" to paramA.toDouble())
        sampledSeries = withContext(Dispatchers.Default) {
            active.map { item ->
                when (item.mode) {
                    GraphPlotMode.CARTESIAN -> (0..samples).map { s ->
                        val x = xMin + (xMax - xMin) * s / samples
                        val y = ExpressionEngine.evaluateReal(item.expression, x, preset, extraVars)
                        x to y
                    }
                    GraphPlotMode.POLAR -> {
                        val tMax = if (preset.angleMode == AngleMode.DEG) 360.0 else 2.0 * PI
                        val polarSamples = 320
                        (0..polarSamples).map { s ->
                            val theta = tMax * s / polarSamples
                            val r = ExpressionEngine.evaluateReal(
                                item.expression,
                                theta,
                                preset,
                                extraVars + mapOf("theta" to theta, "th" to theta)
                            )
                            val rad = if (preset.angleMode == AngleMode.DEG) Math.toRadians(theta) else theta
                            if (r.isFinite()) (r * cos(rad)) to (r * sin(rad)) else Double.NaN to Double.NaN
                        }
                    }
                    GraphPlotMode.PARAMETRIC -> {
                        val tMax = 2.0 * PI
                        val paramSamples = 280
                        (0..paramSamples).map { s ->
                            val t = tMax * s / paramSamples
                            val vars = extraVars + mapOf("t" to t)
                            val px = ExpressionEngine.evaluateReal(item.expression, t, preset, vars)
                            val py = ExpressionEngine.evaluateReal(item.yExpression, t, preset, vars)
                            px to py
                        }
                    }
                }
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("函数图像工作区", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "直角/极坐标/参数方程 · 参数滑块 a · 间断点不硬连",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        centerX = 0f; centerY = 0f; spanX = 12f
                    }) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = "重置视图")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Canvas Plotter
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newSpan = (spanX / zoom).coerceIn(0.5f, 200f)
                            val unitsPerPx = newSpan / size.width.coerceAtLeast(1)
                            centerX -= pan.x * unitsPerPx
                            centerY += pan.y * unitsPerPx
                            spanX = newSpan
                        }
                    }
                    .pointerInput(centerX, spanX) {
                        detectTapGestures { offset ->
                            val xMin = centerX - spanX / 2f
                            val x = xMin + (offset.x / size.width.coerceAtLeast(1)) * spanX
                            tracedX = x.toDouble()
                        }
                    }
                    .testTag("graph_canvas")
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height
                    val xMin = centerX - spanX / 2.0
                    val xMax = centerX + spanX / 2.0
                    val spanY = spanX * (h / w.coerceAtLeast(1f))
                    val yMin = centerY - spanY / 2.0
                    val yMax = centerY + spanY / 2.0

                    fun toScreenX(x: Double): Float = ((x - xMin) / (xMax - xMin) * w).toFloat()
                    fun toScreenY(y: Double): Float = (h - (y - yMin) / (yMax - yMin) * h).toFloat()

                    // Grid lines
                    val step = 10.0.pow(floor(log10(spanX.toDouble() / 5.0)))
                    var gx = ceil(xMin / step) * step
                    while (gx <= xMax) {
                        val sx = toScreenX(gx)
                        drawLine(gridColor, Offset(sx, 0f), Offset(sx, h), strokeWidth = 1f)
                        gx += step
                    }
                    var gy = ceil(yMin / step) * step
                    while (gy <= yMax) {
                        val sy = toScreenY(gy)
                        drawLine(gridColor, Offset(0f, sy), Offset(w, sy), strokeWidth = 1f)
                        gy += step
                    }

                    // Axes
                    if (0.0 in xMin..xMax) {
                        val sx = toScreenX(0.0)
                        drawLine(axisColor, Offset(sx, 0f), Offset(sx, h), strokeWidth = 2.5f)
                    }
                    if (0.0 in yMin..yMax) {
                        val sy = toScreenY(0.0)
                        drawLine(axisColor, Offset(0f, sy), Offset(w, sy), strokeWidth = 2.5f)
                    }

                    // Plot precomputed functions WITHOUT connecting discontinuities / asymptotes
                    val activeFuncs = functions.filter { it.visible }
                    sampledSeries.forEachIndexed { idx, pts ->
                        val color = GraphSeriesColors[idx % GraphSeriesColors.size]
                        var currentPath: Path? = null
                        var prevX = Double.NaN
                        var prevY = Double.NaN

                        for ((x, y) in pts) {
                            val valid = x.isFinite() && y.isFinite() && abs(x) < 1e9 && abs(y) < 1e9
                            val jumpDist = if (valid && prevX.isFinite() && prevY.isFinite()) hypot(x - prevX, y - prevY) else 0.0
                            val isJumpDiscontinuity = valid && prevY.isFinite() &&
                                (jumpDist > spanY * 2.2 && (y * prevY < 0.0 || abs(y - prevY) > spanY * 3.0))

                            if (!valid || isJumpDiscontinuity) {
                                currentPath?.let { drawPath(it, color = color, style = Stroke(width = 4f)) }
                                currentPath = null
                                if (valid) {
                                    currentPath = Path().apply { moveTo(toScreenX(x), toScreenY(y)) }
                                }
                            } else {
                                val sx = toScreenX(x)
                                val sy = toScreenY(y)
                                if (currentPath == null) {
                                    currentPath = Path().apply { moveTo(sx, sy) }
                                } else {
                                    currentPath.lineTo(sx, sy)
                                }
                            }
                            prevX = x
                            prevY = y
                        }
                        currentPath?.let { drawPath(it, color = color, style = Stroke(width = 4f)) }
                    }

                    // Scatter sample points overlaid from Fitting workspace
                    scatterPoints.forEach { (sxVal, syVal) ->
                        if (sxVal.isFinite() && syVal.isFinite()) {
                            drawCircle(
                                color = scatterColor,
                                radius = 9f,
                                center = Offset(toScreenX(sxVal), toScreenY(syVal))
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 4f,
                                center = Offset(toScreenX(sxVal), toScreenY(syVal))
                            )
                        }
                    }

                    // Tracer & Optional Tangent (for first visible Cartesian function)
                    val firstCartesian = activeFuncs.firstOrNull { it.mode == GraphPlotMode.CARTESIAN }
                    tracedX?.let { tx ->
                        if (tx in xMin..xMax && firstCartesian != null) {
                            val sx = toScreenX(tx)
                            drawLine(traceColor.copy(alpha = 0.6f), Offset(sx, 0f), Offset(sx, h), strokeWidth = 2f)
                            val ty = ExpressionEngine.evaluateReal(firstCartesian.expression, tx, preset, mapOf("a" to paramA.toDouble()))
                            if (ty.isFinite()) {
                                val sy = toScreenY(ty)
                                drawCircle(traceColor, radius = 9f, center = Offset(sx, sy))
                                if (showTangentAndIntegral) {
                                    val slope = EquationAndLinearAlgebra.numericalDerivative(firstCartesian.expression, tx, preset)
                                    if (slope.isFinite()) {
                                        val x1 = xMin
                                        val y1 = ty + slope * (x1 - tx)
                                        val x2 = xMax
                                        val y2 = ty + slope * (x2 - tx)
                                        drawLine(
                                            Color(0xFFEC4899),
                                            Offset(toScreenX(x1), toScreenY(y1)),
                                            Offset(toScreenX(x2), toScreenY(y2)),
                                            strokeWidth = 2.5f
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Overlay tracer readout
                tracedX?.let { tx ->
                    val firstExpr = functions.firstOrNull { it.visible && it.mode == GraphPlotMode.CARTESIAN }?.expression
                    val ty = firstExpr?.let { ExpressionEngine.evaluateReal(it, tx, preset, mapOf("a" to paramA.toDouble())) } ?: Double.NaN
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = if (firstExpr != null) {
                                "追踪 x=${String.format("%.3f", tx)}  y=${if (ty.isFinite()) String.format("%.4f", ty) else "未定义(间断)"}"
                            } else {
                                "当前视图中心 (${String.format("%.2f", centerX)}, ${String.format("%.2f", centerY)})"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Plot mode selector
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                GraphPlotMode.entries.forEach { mode ->
                    FilterChip(
                        selected = plotMode == mode,
                        onClick = {
                            plotMode = mode
                            when (mode) {
                                GraphPlotMode.CARTESIAN -> newExpr = "a * cos(x)"
                                GraphPlotMode.POLAR -> newExpr = "2 * (1 + a * cos(theta))"
                                GraphPlotMode.PARAMETRIC -> {
                                    newExpr = "a * cos(t) * 3"
                                    newYExpr = "sin(t) * 3"
                                }
                            }
                        },
                        label = { Text(mode.label) }
                    )
                }
            }

            // Function input bar
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedTextField(
                    value = newExpr,
                    onValueChange = { newExpr = it },
                    label = {
                        Text(
                            when (plotMode) {
                                GraphPlotMode.CARTESIAN -> "y = f(x) (可含参数 a)"
                                GraphPlotMode.POLAR -> "r = f(theta)"
                                GraphPlotMode.PARAMETRIC -> "x(t)"
                            }
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier.weight(1f)
                )
                if (plotMode == GraphPlotMode.PARAMETRIC) {
                    OutlinedTextField(
                        value = newYExpr,
                        onValueChange = { newYExpr = it },
                        label = { Text("y(t)") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                        modifier = Modifier.weight(1f)
                    )
                }
                Button(
                    onClick = {
                        viewModel.addGraphFunction(newExpr, newYExpr, plotMode)
                        newExpr = ""
                        if (plotMode == GraphPlotMode.PARAMETRIC) newYExpr = ""
                    },
                    modifier = Modifier.height(52.dp)
                ) {
                    Text("叠加")
                }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showParamSlider,
                    onClick = { showParamSlider = !showParamSlider },
                    label = { Text("参数 a = ${String.format("%.2f", paramA)}") }
                )
                FilterChip(
                    selected = showEvalTable,
                    onClick = { showEvalTable = !showEvalTable },
                    label = { Text("求值表") }
                )
                FilterChip(
                    selected = showTangentAndIntegral,
                    onClick = { showTangentAndIntegral = !showTangentAndIntegral },
                    label = { Text("切线与积分") }
                )
                if (scatterPoints.isNotEmpty()) {
                    AssistChip(
                        onClick = { viewModel.clearGraphScatterPoints() },
                        label = { Text("清除散点 (${scatterPoints.size})") }
                    )
                }
                AssistChip(
                    onClick = { spanX = (spanX * 0.7f).coerceAtLeast(0.5f) },
                    label = { Text("放大") }
                )
                AssistChip(
                    onClick = { spanX = (spanX * 1.4f).coerceAtMost(200f) },
                    label = { Text("缩小") }
                )
            }

            if (showParamSlider) {
                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "a = ${String.format("%.2f", paramA)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                            modifier = Modifier.width(86.dp)
                        )
                        Slider(
                            value = paramA,
                            onValueChange = { paramA = it },
                            valueRange = -5f..5f,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (showTangentAndIntegral) {
                val firstExpr = functions.firstOrNull { it.visible && it.mode == GraphPlotMode.CARTESIAN }?.expression
                val a = integralA.toDoubleOrNull() ?: 0.0
                val b = integralB.toDoubleOrNull() ?: 1.0
                val area = firstExpr?.let { EquationAndLinearAlgebra.numericalIntegralSimpson(it, a, b, 200, preset) }
                val deriv = firstExpr?.let { tx -> tracedX?.let { EquationAndLinearAlgebra.numericalDerivative(tx, it, preset) } }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = integralA,
                                onValueChange = { integralA = it },
                                label = { Text("积分下限 a") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = integralB,
                                onValueChange = { integralB = it },
                                label = { Text("积分上限 b") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            "∫[$a, $b] f(x)dx ≈ ${area?.let { String.format("%.6f", it) } ?: "N/A"}  |  f'(x_trace) ≈ ${deriv?.let { String.format("%.6f", it) } ?: "N/A"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.heightIn(max = if (showEvalTable) 170.dp else 120.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(functions, key = { it.id }) { fn ->
                    val idx = functions.indexOf(fn)
                    val color = GraphSeriesColors[idx % GraphSeriesColors.size]
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(RoundedCornerShape(4.dp))
                                    .background(color)
                            )
                            Spacer(Modifier.width(10.dp))
                            val labelStr = when (fn.mode) {
                                GraphPlotMode.CARTESIAN -> "y = ${fn.expression}"
                                GraphPlotMode.POLAR -> "r(θ) = ${fn.expression}"
                                GraphPlotMode.PARAMETRIC -> "(${fn.expression}, ${fn.yExpression})"
                            } + if (fn.isFitOverlay) " [拟合叠加]" else ""
                            Text(
                                labelStr,
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.toggleGraphFunction(fn.id) }) {
                                Icon(
                                    if (fn.visible) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = "显示或隐藏"
                                )
                            }
                            IconButton(onClick = { viewModel.removeGraphFunction(fn.id) }) {
                                Icon(Icons.Default.Delete, contentDescription = "移除函数")
                            }
                        }
                    }
                }
                if (showEvalTable) {
                    val expr = functions.firstOrNull { it.visible && it.mode == GraphPlotMode.CARTESIAN }?.expression
                    if (expr != null) {
                        val xs = (-4..4).map { it.toDouble() }
                        items(xs) { xv ->
                            val yv = ExpressionEngine.evaluateReal(expr, xv, preset, mapOf("a" to paramA.toDouble()))
                            Text(
                                "x = $xv  ->  y = ${if (yv.isFinite()) String.format("%.6g", yv) else "未定义(奇点/越界)"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                            )
                        }
                    }
                }
            }
        }
    }
}
