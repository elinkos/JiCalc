package com.example.ui.table

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.engine.*
import com.example.core.math.DataPoint2D
import com.example.ui.AxiomViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import java.math.BigDecimal
import java.math.MathContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }

    val preset by viewModel.presetConfig.collectAsState()
    val customUnitDefs by viewModel.customUnitDefs.collectAsState()
    val context = LocalContext.current

    var colAInput by remember { mutableStateOf("1, 2, 3, 4, 5, 6") }
    var colAUnit by remember { mutableStateOf("") }
    var colBFormula by remember { mutableStateOf("A * 2 + 0.1") }
    var colBUnit by remember { mutableStateOf("") }
    var filterExpr by remember { mutableStateOf("") } // e.g. > 2
    var sortDesc by remember { mutableStateOf(false) }

    var rangeStart by remember { mutableStateOf("0") }
    var rangeEnd by remember { mutableStateOf("10") }
    var rangeStep by remember { mutableStateOf("1") }
    var showCsvImport by remember { mutableStateOf(false) }
    var csvText by remember { mutableStateOf("1, 2.1\n2, 4.05\n3, 6.12\n4, 7.95\n5, 10.2") }
    var csvStatus by remember { mutableStateOf<String?>(null) }

    val openCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
            }.onSuccess { text ->
                if (text.isNotBlank()) {
                    csvText = text
                    showCsvImport = true
                    csvStatus = "已从文件加载 CSV (${text.lines().size} 行)"
                }
            }.onFailure {
                csvStatus = "读取 CSV 失败: ${it.message}"
            }
        }
    }

    val computedRows = remember(colAInput, colBFormula, colAUnit, colBUnit, filterExpr, sortDesc, preset, customUnitDefs) {
        val rawTokens = colAInput.split(Regex("[,\\s\\n]+")).filter { it.isNotBlank() }
        val unitA = UnitRegistry.findUnit(colAUnit, preset, customUnitDefs)
        val unitBTarget = UnitRegistry.findUnit(colBUnit, preset, customUnitDefs)

        val rows = rawTokens.mapIndexed { idx, tok ->
            val exprA = if (colAUnit.isNotBlank()) "$tok $colAUnit" else tok
            val evalA = ExpressionEngine.evaluate(exprA, preset, customUnitDefs)
            val qA = (evalA as? EvaluationResult.Success)?.quantity
            val valAStr = (evalA as? EvaluationResult.Success)?.formatted?.primaryText ?: "ERR"

            val evalB = if (qA != null) {
                val bRes = ExpressionEngine.evaluate(
                    colBFormula,
                    preset,
                    customUnitDefs,
                    variables = mapOf("A" to qA, "x" to qA)
                )
                if (bRes is EvaluationResult.Success && unitBTarget != null) {
                    try {
                        val conv = bRes.quantity.convertTo(unitBTarget, preset.mathContext)
                        EvaluationResult.Success(
                            conv,
                            NumberFormatter.format(conv, preset),
                            bRes.steps,
                            bRes.presetSummary,
                            bRes.ambiguities,
                            bRes.normalizedExpression
                        )
                    } catch (e: CalcException) {
                        EvaluationResult.Error(e.message ?: "单位转换错误")
                    }
                } else bRes
            } else {
                EvaluationResult.Error("A 列解析失败")
            }

            Triple(idx + 1, evalA, evalB)
        }.let { list ->
            val f = filterExpr.trim()
            if (f.startsWith(">")) {
                val thresh = f.drop(1).trim().toBigDecimalOrNull()
                if (thresh != null) list.filter { (_, a, _) -> (a as? EvaluationResult.Success)?.quantity?.baseValue?.let { it > thresh } ?: true }
                else list
            } else if (f.startsWith("<")) {
                val thresh = f.drop(1).trim().toBigDecimalOrNull()
                if (thresh != null) list.filter { (_, a, _) -> (a as? EvaluationResult.Success)?.quantity?.baseValue?.let { it < thresh } ?: true }
                else list
            } else list
        }
        if (sortDesc) rows.reversed() else rows
    }

    // Aggregate (reduce) strictly using BigDecimal (never float!)
    val aggregateSummary = remember(computedRows, preset) {
        val validB = computedRows.mapNotNull { (_, _, b) ->
            (b as? EvaluationResult.Success)?.quantity
        }
        if (validB.isEmpty()) "无有效数值" else {
            val firstDim = validB.first().dimension
            if (validB.any { it.dimension != firstDim }) {
                "聚合错误：B 列存在不一致物理量纲"
            } else {
                val sum = validB.fold(BigDecimal.ZERO) { acc, q -> acc.add(q.baseValue, preset.mathContext) }
                val mean = sum.divide(BigDecimal(validB.size), preset.mathContext)
                val minV = validB.minOf { it.baseValue }
                val maxV = validB.maxOf { it.baseValue }
                "聚合 (n=${validB.size}) | Σ=${sum.stripTrailingZeros().toPlainString()} | 均值=${mean.setScale(6, preset.roundingPolicy.javaMode).stripTrailingZeros().toPlainString()} | min=${minV.stripTrailingZeros().toPlainString()} | max=${maxV.stripTrailingZeros().toPlainString()}"
            }
        }
    }

    val saveCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val csv = buildString {
                    appendLine("# Preset: ${preset.provenanceSummary()}")
                    appendLine("Index,A(${colAUnit}),B(${colBUnit})")
                    computedRows.forEach { (idx, a, b) ->
                        val aText = (a as? EvaluationResult.Success)?.formatted?.exactRawText ?: "ERR"
                        val bText = (b as? EvaluationResult.Success)?.formatted?.exactRawText ?: "ERR"
                        appendLine("$idx,$aText,$bText")
                    }
                }
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(csv.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                csvStatus = "已保存 CSV 文件 (${computedRows.size} 行)"
            }.onFailure {
                csvStatus = "保存失败: ${it.message}"
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("数值列表与映射工作区", style = MaterialTheme.typography.titleLarge)
                        Text("精确 BigDecimal · 逐元素 map/filter/reduce · 量纲校验", style = MaterialTheme.typography.labelSmall)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = { viewModel.navigateBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = { showCsvImport = !showCsvImport }) {
                        Icon(Icons.Default.UploadFile, contentDescription = "导入 CSV")
                    }
                    IconButton(onClick = {
                        saveCsvLauncher.launch("axiom_table_${System.currentTimeMillis()}.csv")
                    }) {
                        Icon(Icons.Default.SaveAlt, contentDescription = "保存 CSV 文件")
                    }
                    IconButton(onClick = {
                        val csv = buildString {
                            appendLine("# Preset: ${preset.provenanceSummary()}")
                            appendLine("Index,A(${colAUnit}),B(${colBUnit})")
                            computedRows.forEach { (idx, a, b) ->
                                val aText = (a as? EvaluationResult.Success)?.formatted?.exactRawText ?: "ERR"
                                val bText = (b as? EvaluationResult.Success)?.formatted?.exactRawText ?: "ERR"
                                appendLine("$idx,$aText,$bText")
                            }
                        }
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/csv"
                            putExtra(Intent.EXTRA_TEXT, csv)
                        }
                        context.startActivity(Intent.createChooser(intent, "分享 CSV 数值表"))
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "分享 CSV")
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
            csvStatus?.let { msg ->
                Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
            if (showCsvImport) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("粘贴或从文件选择 CSV (第一列为 A，第二列可选导入至拟合)", style = MaterialTheme.typography.labelLarge)
                        OutlinedTextField(
                            value = csvText,
                            onValueChange = { csvText = it },
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = {
                                openCsvLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*"))
                            }) { Text("选文件") }
                            Button(onClick = {
                                val parsed = csvText.lines().filterNot { it.trim().startsWith("#") }.mapNotNull { line ->
                                    val cols = line.split(",").map { it.trim() }
                                    cols.firstOrNull()?.toDoubleOrNull()?.let { x ->
                                        DataPoint2D(0, x, cols.getOrNull(1)?.toDoubleOrNull())
                                    }
                                }
                                colAInput = parsed.mapNotNull { it.x }.joinToString(", ") { it.toString() }
                                showCsvImport = false
                            }) { Text("导入到列表") }
                            OutlinedButton(onClick = {
                                val parsed = csvText.lines().filterNot { it.trim().startsWith("#") }.mapIndexedNotNull { i, line ->
                                    val cols = line.split(",").map { it.trim() }
                                    DataPoint2D(i, cols.getOrNull(0)?.toDoubleOrNull(), cols.getOrNull(1)?.toDoubleOrNull())
                                }.filter { it.x != null && it.y != null }
                                if (parsed.isNotEmpty()) viewModel.sendTableColumnsToFitting(parsed)
                            }) { Text("送入拟合") }
                        }
                    }
                }
            }

            // Inputs & Formula
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = colAInput,
                    onValueChange = { colAInput = it },
                    label = { Text("A 列数值 (逗号分隔，支持大数)") },
                    modifier = Modifier.weight(2f),
                    maxLines = 2
                )
                OutlinedTextField(
                    value = colAUnit,
                    onValueChange = { colAUnit = it },
                    label = { Text("A 单位") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = colBFormula,
                    onValueChange = { colBFormula = it },
                    label = { Text("B = map(f, A) 公式") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    singleLine = true,
                    modifier = Modifier.weight(2f)
                )
                OutlinedTextField(
                    value = colBUnit,
                    onValueChange = { colBUnit = it },
                    label = { Text("转为单位") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            // Sequence Generator & Filter/Sort
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedTextField(value = rangeStart, onValueChange = { rangeStart = it }, label = { Text("起") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = rangeEnd, onValueChange = { rangeEnd = it }, label = { Text("止") }, modifier = Modifier.weight(1f), singleLine = true)
                OutlinedTextField(value = rangeStep, onValueChange = { rangeStep = it }, label = { Text("步长") }, modifier = Modifier.weight(1f), singleLine = true)
                FilledTonalButton(onClick = {
                    val s = rangeStart.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    val e = rangeEnd.toBigDecimalOrNull() ?: BigDecimal.TEN
                    val st = (rangeStep.toBigDecimalOrNull() ?: BigDecimal.ONE).let { if (it <= BigDecimal.ZERO) BigDecimal.ONE else it }
                    val seq = mutableListOf<String>()
                    var cur = s
                    while (cur <= e && seq.size < 100) {
                        seq += cur.stripTrailingZeros().toPlainString()
                        cur = cur.add(st)
                    }
                    colAInput = seq.joinToString(", ")
                }) { Text("生成") }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = filterExpr,
                    onValueChange = { filterExpr = it },
                    label = { Text("Filter (如 >2)") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = sortDesc,
                    onClick = { sortDesc = !sortDesc },
                    label = { Text(if (sortDesc) "降序" else "原序") }
                )
                Button(onClick = {
                    val pts = computedRows.mapIndexedNotNull { idx, (_, a, b) ->
                        val xv = (a as? EvaluationResult.Success)?.quantity?.baseValue?.toDouble()
                        val yv = (b as? EvaluationResult.Success)?.quantity?.baseValue?.toDouble()
                        if (xv != null && yv != null) DataPoint2D(idx, xv, yv) else null
                    }
                    if (pts.isNotEmpty()) viewModel.sendTableColumnsToFitting(pts)
                }) {
                    Text("送去拟合")
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    aggregateSummary,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(10.dp)
                )
            }

            // Table rows
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(bottom = 20.dp)
            ) {
                itemsIndexed(computedRows) { _, (idx, aRes, bRes) ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("#$idx", style = MaterialTheme.typography.labelSmall, modifier = Modifier.width(34.dp))
                            Text(
                                (aRes as? EvaluationResult.Success)?.formatted?.primaryText ?: "错误",
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                when (bRes) {
                                    is EvaluationResult.Success -> bRes.formatted.primaryText
                                    is EvaluationResult.Error -> "⚠ ${bRes.message}"
                                },
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = if (bRes is EvaluationResult.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1.4f)
                            )
                        }
                    }
                }
            }
        }
    }
}
