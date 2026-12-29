package com.example.ui.domain

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.core.engine.*
import com.example.core.tools.DomainToolsEngine
import com.example.data.remote.FxSyncStatus
import com.example.ui.AxiomViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.*

private enum class DomainTab(val label: String) {
    REGISTRY("单位注册表"),
    ENGINEERING("工程·电路·常数"),
    FINANCE("金融·离线汇率"),
    LIFE_CALC("生活·油耗·电费·PPI"),
    LIFE_KINSHIP("农历·日期·亲戚"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DomainToolsWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }
    val preset by viewModel.presetConfig.collectAsState()
    val customUnits by viewModel.customUnits.collectAsState()
    val customUnitDefs by viewModel.customUnitDefs.collectAsState()
    val fxRates by viewModel.fxRates.collectAsState()
    val fxSyncStatus by viewModel.fxSyncStatus.collectAsState()

    var tab by remember { mutableStateOf(DomainTab.REGISTRY) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("单位·工程·金融·生活") },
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
                    DomainTab.entries.forEach { t ->
                        FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) })
                    }
                }
            }

            when (tab) {
                DomainTab.REGISTRY -> item {
                    UnitRegistrySection(
                        preset = preset,
                        customUnits = customUnits,
                        customUnitDefs = customUnitDefs,
                        repository = viewModel.repository,
                        onAddCustom = { sym, name, dim, fac, game ->
                            viewModel.addCustomUnit(sym, name, dim, fac, game, "用户自定义单位")
                        },
                        onDeleteCustom = { viewModel.deleteCustomUnit(it) }
                    )
                }
                DomainTab.ENGINEERING -> item { EngineeringSection() }
                DomainTab.FINANCE -> item {
                    FinanceSection(
                        fxRates = fxRates,
                        syncStatus = fxSyncStatus,
                        onRefreshOnline = { viewModel.refreshFxRates() }
                    )
                }
                DomainTab.LIFE_CALC -> item { LifeCalculatorsSection() }
                DomainTab.LIFE_KINSHIP -> item { LifeAndKinshipSection() }
            }
        }
    }
}

@Composable
private fun UnitRegistrySection(
    preset: CalcPresetConfig,
    customUnits: List<com.example.data.local.CustomUnitEntity>,
    customUnitDefs: List<UnitDef>,
    repository: com.example.data.repository.AxiomRepository,
    onAddCustom: (String, String, String, String, Boolean) -> Unit,
    onDeleteCustom: (Long) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedNs by remember { mutableStateOf(UnitNamespace.CHINESE_LARGE) }
    var sym by remember { mutableStateOf("zz") }
    var nameZh by remember { mutableStateOf("自定义游戏后缀 zz") }
    var factorStr by remember { mutableStateOf("1e36") }
    var dimKey by remember { mutableStateOf("DIMENSIONLESS") }
    var isGame by remember { mutableStateOf(true) }
    var packStatus by remember { mutableStateOf<String?>(null) }

    val exportPackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = repository.exportCustomUnitsPackJson(customUnits)
                context.contentResolver.openOutputStream(uri)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            }.onSuccess {
                packStatus = "已导出 ${customUnits.size} 条自定义单位预设包"
            }.onFailure {
                packStatus = "导出失败: ${it.message}"
            }
        }
    }

    val importPackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = runCatching {
                    val json = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: ""
                    repository.importCustomUnitsPackJson(json).getOrThrow()
                }
                packStatus = res.fold(
                    onSuccess = { cnt -> "已成功导入 $cnt 条单位定义" },
                    onFailure = { err -> "导入失败: ${err.message}" }
                )
            }
        }
    }

    val unitsInNs = remember(selectedNs, preset, customUnitDefs) {
        UnitRegistry.allUnits(preset, customUnitDefs).filter { it.namespace == selectedNs }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("新增自定义单位 / 预设包导入导出", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = sym, onValueChange = { sym = it }, label = { Text("符号") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = nameZh, onValueChange = { nameZh = it }, label = { Text("名称") }, modifier = Modifier.weight(1.6f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(value = factorStr, onValueChange = { factorStr = it }, label = { Text("换算倍率 (如 1e36 或 0.5)") }, modifier = Modifier.weight(1.4f))
                    FilterChip(selected = isGame, onClick = { isGame = !isGame }, label = { Text(if (isGame) "游戏后缀" else "物理量纲:$dimKey") })
                }
                if (!isGame) {
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("LENGTH", "MASS", "TIME", "ENERGY", "CURRENCY").forEach { k ->
                            FilterChip(selected = dimKey == k, onClick = { dimKey = k }, label = { Text(k) })
                        }
                    }
                }
                Button(onClick = {
                    if (sym.isNotBlank() && factorStr.isNotBlank()) onAddCustom(sym, nameZh, dimKey, factorStr, isGame)
                }, modifier = Modifier.fillMaxWidth()) { Text("保存至单位注册表") }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { exportPackLauncher.launch("axiom_units_pack.json") },
                        modifier = Modifier.weight(1f)
                    ) { Text("导出单位包") }
                    OutlinedButton(
                        onClick = { importPackLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                        modifier = Modifier.weight(1f)
                    ) { Text("导入单位包") }
                }
                packStatus?.let { msg ->
                    Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }

                customUnits.forEach { cu ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${cu.symbol} (${cu.nameZh}) = ${cu.factorStr}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                        IconButton(onClick = { onDeleteCustom(cu.id) }) { Icon(Icons.Default.Delete, contentDescription = "删除") }
                    }
                }
            }
        }

        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            UnitNamespace.entries.forEach { ns ->
                FilterChip(selected = selectedNs == ns, onClick = { selectedNs = ns }, label = { Text(ns.label) })
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${selectedNs.label} (${unitsInNs.size} 项)", style = MaterialTheme.typography.titleMedium)
                unitsInNs.forEach { u ->
                    Text(
                        "${u.symbol} · ${u.nameZh}  |  ${u.sourceNote}" + if (u.isAmbiguous) " [歧义需确认]" else "",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                    )
                }
            }
        }
    }
}

@Composable
private fun EngineeringSection() {
    var vStr by remember { mutableStateOf("12") }
    var r1Str by remember { mutableStateOf("1000") }
    var r2Str by remember { mutableStateOf("2000") }

    var xValStr by remember { mutableStateOf("10.0") }
    var dxStr by remember { mutableStateOf("0.2") }
    var yValStr by remember { mutableStateOf("5.0") }
    var dyStr by remember { mutableStateOf("0.1") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("电路计算：欧姆定律 / 串联并联 / 分压", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = vStr, onValueChange = { vStr = it }, label = { Text("电压 V") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = r1Str, onValueChange = { r1Str = it }, label = { Text("R1 (Ω)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = r2Str, onValueChange = { r2Str = it }, label = { Text("R2 (Ω)") }, modifier = Modifier.weight(1f))
                }
                val v = vStr.toDoubleOrNull() ?: 12.0
                val r1 = (r1Str.toDoubleOrNull() ?: 1000.0).coerceAtLeast(1e-9)
                val r2 = (r2Str.toDoubleOrNull() ?: 2000.0).coerceAtLeast(1e-9)
                val rSer = r1 + r2
                val rPar = (r1 * r2) / (r1 + r2)
                val vOut = v * (r2 / (r1 + r2))
                val iTotal = v / rSer
                Text("串联 R=${String.format("%.4g", rSer)} Ω | 并联 R=${String.format("%.4g", rPar)} Ω", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
                Text("分压 Vout=${String.format("%.4g", vOut)} V | 电流 I=${String.format("%.4g", iTotal * 1000)} mA", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("误差传播分析 (乘法 z = x · y 与 商 z = x / y)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = xValStr, onValueChange = { xValStr = it }, label = { Text("x") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dxStr, onValueChange = { dxStr = it }, label = { Text("Δx") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = yValStr, onValueChange = { yValStr = it }, label = { Text("y") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = dyStr, onValueChange = { dyStr = it }, label = { Text("Δy") }, modifier = Modifier.weight(1f))
                }
                val x = xValStr.toDoubleOrNull() ?: 10.0; val dx = dxStr.toDoubleOrNull() ?: 0.2
                val y = yValStr.toDoubleOrNull() ?: 5.0; val dy = dyStr.toDoubleOrNull() ?: 0.1
                val prod = x * y
                val rel = hypot(dx / abs(x).coerceAtLeast(1e-9), dy / abs(y).coerceAtLeast(1e-9))
                Text("积 x·y = ${String.format("%.4g", prod)} ± ${String.format("%.4g", abs(prod) * rel)} (相对不确定度 ${String.format("%.2f", rel * 100)}%)", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily))
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("基础物理常数库", style = MaterialTheme.typography.titleMedium)
                DomainToolsEngine.physicalConstants.forEach { c ->
                    Text("${c.symbol} (${c.name}) = ${c.value} ${c.unit} [${c.uncertainty}]", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                }
            }
        }
    }
}

@Composable
private fun FinanceSection(
    fxRates: List<com.example.data.local.OfflineFxRateEntity>,
    syncStatus: FxSyncStatus,
    onRefreshOnline: () -> Unit,
) {
    var amountStr by remember { mutableStateOf("1000") }
    var fromCode by remember { mutableStateOf("USD") }
    var toCode by remember { mutableStateOf("CNY") }
    var feePctStr by remember { mutableStateOf("0.5") }
    var useBuyRate by remember { mutableStateOf(true) }

    var principalStr by remember { mutableStateOf("500000") }
    var annualRateStr by remember { mutableStateOf("3.6") }
    var yearsStr by remember { mutableStateOf("20") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
            Text(
                "金融免责声明：汇率与贷款分期结果仅供预算估算，不构成任何交易或金融承诺。离线环境下自动降级使用本地缓存基准汇率。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(10.dp)
            )
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("汇率换算（支持实时更新 & 离线降级）", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    FilledTonalButton(
                        enabled = syncStatus !is FxSyncStatus.Loading,
                        onClick = onRefreshOnline,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(if (syncStatus is FxSyncStatus.Loading) "请求中..." else "刷新在线汇率")
                    }
                }
                when (syncStatus) {
                    is FxSyncStatus.Loading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    is FxSyncStatus.OnlineSuccess -> Text(
                        "✓ 已更新在线汇率：${syncStatus.source} · ${syncStatus.timestamp}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                    is FxSyncStatus.FallbackOffline -> Text(
                        "⚠ ${syncStatus.reason}（缓存时间: ${syncStatus.cachedTimestamp ?: "内置基准"}）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    FxSyncStatus.Idle -> Unit
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("金额") }, modifier = Modifier.weight(1.3f))
                    OutlinedTextField(value = fromCode, onValueChange = { fromCode = it.uppercase() }, label = { Text("源币种") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = toCode, onValueChange = { toCode = it.uppercase() }, label = { Text("目标") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = feePctStr, onValueChange = { feePctStr = it }, label = { Text("费率%") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = useBuyRate, onClick = { useBuyRate = true }, label = { Text("现汇买入价") })
                    FilterChip(selected = !useBuyRate, onClick = { useBuyRate = false }, label = { Text("中间价") })
                }
                val src = fxRates.firstOrNull { it.code == fromCode }
                val dst = fxRates.firstOrNull { it.code == toCode }
                if (src != null && dst != null) {
                    val amt = amountStr.toDoubleOrNull() ?: 0.0
                    val fee = (feePctStr.toDoubleOrNull() ?: 0.0) / 100.0
                    val rFrom = (if (useBuyRate) src.buyRateToCny else src.midRateToCny).toDouble()
                    val rTo = dst.midRateToCny.toDouble()
                    val out = amt * (1.0 - fee) * rFrom / rTo
                    Text(
                        "$amt $fromCode ≈ ${String.format("%.2f", out)} $toCode (已扣 ${feePctStr}% 手续费)",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text("来源: ${src.sourceLabel} · 基准时间: ${src.timestampLabel}", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("等额本息贷款 & 复利计算", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = principalStr, onValueChange = { principalStr = it }, label = { Text("本金") }, modifier = Modifier.weight(1.3f))
                    OutlinedTextField(value = annualRateStr, onValueChange = { annualRateStr = it }, label = { Text("年利率%") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = yearsStr, onValueChange = { yearsStr = it }, label = { Text("年限") }, modifier = Modifier.weight(1f))
                }
                val p = principalStr.toDoubleOrNull() ?: 0.0
                val rM = ((annualRateStr.toDoubleOrNull() ?: 0.0) / 100.0) / 12.0
                val n = ((yearsStr.toIntOrNull() ?: 1) * 12).coerceAtLeast(1)
                val emi = if (rM <= 0.0) p / n else p * rM * (1 + rM).pow(n) / ((1 + rM).pow(n) - 1)
                val totalPay = emi * n
                Text("月供: ${String.format("%.2f", emi)} | 总利息: ${String.format("%.2f", totalPay - p)}", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun LifeAndKinshipSection() {
    var date1Str by remember { mutableStateOf("2026-12-27") }
    var date2Str by remember { mutableStateOf("2027-02-06") }
    var cronStr by remember { mutableStateOf("0 9 * * 1-5") }

    var kinChain by remember { mutableStateOf(listOf(DomainToolsEngine.KinRelation.FATHER, DomainToolsEngine.KinRelation.ELDER_BROTHER)) }
    var isStepOrAdopted by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("日期差 · 工作日 · 农历生肖", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = date1Str, onValueChange = { date1Str = it }, label = { Text("日期 A (YYYY-MM-DD)") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = date2Str, onValueChange = { date2Str = it }, label = { Text("日期 B") }, modifier = Modifier.weight(1f))
                }
                val d1 = runCatching { LocalDate.parse(date1Str.trim()) }.getOrNull()
                val d2 = runCatching { LocalDate.parse(date2Str.trim()) }.getOrNull()
                if (d1 != null && d2 != null) {
                    val days = ChronoUnit.DAYS.between(d1, d2)
                    val lunar = DomainToolsEngine.toLunarDate(d1.year, d1.monthValue, d1.dayOfMonth)
                    Text("相差天数: $days 天  |  日期 A: ${lunar.lunarText} (生肖:${lunar.zodiac})", style = MaterialTheme.typography.bodyMedium)
                    lunar.boundaryNote?.let { note ->
                        Text("⚠ $note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                    }
                } else {
                    Text(
                        "日期格式或范围无效：请输入标准 YYYY-MM-DD（如 2026-12-27；公历支持至 ±999,999,999 年，农历精确支持 1900–2100 年）",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                OutlinedTextField(value = cronStr, onValueChange = { cronStr = it }, label = { Text("Cron 表达式解析") }, modifier = Modifier.fillMaxWidth())
                Text(DomainToolsEngine.explainCron(cronStr), style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("亲戚称呼关系图推理", style = MaterialTheme.typography.titleMedium)
                Text(
                    "关系链：我" + if (kinChain.isEmpty()) "" else " 的 " + kinChain.joinToString(" 的 ") { it.label },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    DomainToolsEngine.KinRelation.entries.forEach { rel ->
                        AssistChip(onClick = { kinChain = kinChain + rel }, label = { Text("+ ${rel.label}") })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { if (kinChain.isNotEmpty()) kinChain = kinChain.dropLast(1) }) { Text("退一步") }
                    OutlinedButton(onClick = { kinChain = emptyList() }) { Text("重置") }
                    FilterChip(selected = isStepOrAdopted, onClick = { isStepOrAdopted = !isStepOrAdopted }, label = { Text("继亲/收养") })
                }
                val res = DomainToolsEngine.resolveKinship(kinChain, isStepOrAdopted)
                Text("称呼: ${res.primaryTitle}", style = MaterialTheme.typography.titleMedium)
                if (res.regionalVariants.isNotEmpty()) {
                    Text("地区/别称: ${res.regionalVariants.joinToString(" / ")}", style = MaterialTheme.typography.labelSmall)
                }
                res.ambiguityNote?.let {
                    Text("⚠ $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                }
            }
        }
    }
}
