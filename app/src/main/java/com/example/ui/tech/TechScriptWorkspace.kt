package com.example.ui.tech

import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.core.tools.DomainToolsEngine
import com.example.core.tools.SandboxScriptEngine
import com.example.core.tools.ScriptExecutionLog
import com.example.ui.AxiomViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import org.json.JSONObject
import java.util.UUID

private enum class TechTab(val label: String) {
    CN_RMB("金融大写"),
    CRYPTO_CODE("编码·哈希·条码"),
    NET_GEO("子网·GPS"),
    SCRIPT("沙箱脚本批处理"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TechScriptWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }
    val preset by viewModel.presetConfig.collectAsState()
    var tab by remember { mutableStateOf(TechTab.CN_RMB) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("技术·网络·沙箱脚本") },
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
                    TechTab.entries.forEach { t ->
                        FilterChip(selected = tab == t, onClick = { tab = t }, label = { Text(t.label) })
                    }
                }
            }

            when (tab) {
                TechTab.CN_RMB -> item { RmbUppercaseSection() }
                TechTab.CRYPTO_CODE -> item { CryptoAndBarcodeSection() }
                TechTab.NET_GEO -> item { NetAndGeoSection() }
                TechTab.SCRIPT -> item { SandboxScriptSection(preset) }
            }
        }
    }
}

@Composable
private fun RmbUppercaseSection() {
    var rmbStr by remember { mutableStateOf("123456.78") }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("金融大写金额转换 (壹贰叁·元角分)", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = rmbStr, onValueChange = { rmbStr = it }, label = { Text("金额 (数字)") }, modifier = Modifier.fillMaxWidth())
            val res = DomainToolsEngine.toFinancialChineseRmb(rmbStr)
            Text(
                res.getOrElse { "格式错误: ${it.message}" },
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun CryptoAndBarcodeSection() {
    var rawText by remember { mutableStateOf("AxiomCalc-2026") }
    var uuid by remember { mutableStateOf(UUID.randomUUID().toString()) }
    var genPwd by remember { mutableStateOf(DomainToolsEngine.generatePassword(16)) }
    var jsonInput by remember { mutableStateOf("{\"app\":\"Axiom\",\"precision\":50}") }
    var regexPattern by remember { mutableStateOf("\\d+") }
    var showQrCode by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("编码、哈希与标准二维 QR / 条形码生成", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = rawText, onValueChange = { rawText = it }, label = { Text("输入文本 (QR 最多支持 62 UTF-8 字节)") }, modifier = Modifier.fillMaxWidth())
                val b64 = Base64.encodeToString(rawText.toByteArray(), Base64.NO_WRAP)
                val sha = DomainToolsEngine.hashText(rawText, "SHA-256")
                val md5 = DomainToolsEngine.hashText(rawText, "MD5")
                Text("Base64: $b64", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                Text("SHA-256: $sha", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                Text("MD5: $md5", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = showQrCode, onClick = { showQrCode = true }, label = { Text("二维 QR 码 (ECC-M)") })
                    FilterChip(selected = !showQrCode, onClick = { showQrCode = false }, label = { Text("一维条码") })
                }

                if (showQrCode) {
                    val qr = remember(rawText) { DomainToolsEngine.generateQrMatrix(rawText) }
                    Text(
                        "标准 ISO/IEC 18004 QR 矩阵 (${qr.size}×${qr.size} 模块 · 版本 ${(qr.size - 17) / 4} · 纠错等级 M)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Box(
                        modifier = Modifier
                            .size(196.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White)
                            .padding(12.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val n = qr.size
                            val cell = size.width / n
                            for (r in 0 until n) {
                                for (c in 0 until n) {
                                    if (qr[r][c]) {
                                        drawRect(
                                            Color.Black,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell + 0.4f, cell + 0.4f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val bits = remember(rawText) { DomainToolsEngine.encodeCode128Pattern(rawText) }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White)
                            .padding(8.dp)
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val barW = size.width / bits.size.coerceAtLeast(1)
                            bits.forEachIndexed { idx, isBar ->
                                if (isBar) {
                                    drawRect(Color.Black, topLeft = Offset(idx * barW, 0f), size = Size(barW + 0.5f, size.height))
                                }
                            }
                        }
                    }
                }
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("UUID / 安全密码 / 正则与 JSON 校验", style = MaterialTheme.typography.titleMedium)
                Text("UUID: $uuid", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                Text("密码: $genPwd", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { uuid = UUID.randomUUID().toString() }) { Text("新 UUID") }
                    OutlinedButton(onClick = { genPwd = DomainToolsEngine.generatePassword(16) }) { Text("新密码") }
                }
                OutlinedTextField(value = regexPattern, onValueChange = { regexPattern = it }, label = { Text("正则表达式 (测试于输入文本)") }, modifier = Modifier.fillMaxWidth())
                val matches = runCatching { Regex(regexPattern).findAll(rawText).map { it.value }.toList() }.getOrNull()
                Text("正则匹配: ${matches?.joinToString(", ") ?: "语法错误"}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                OutlinedTextField(value = jsonInput, onValueChange = { jsonInput = it }, label = { Text("JSON 校验格式化") }, modifier = Modifier.fillMaxWidth())
                val pretty = runCatching { JSONObject(jsonInput).toString(2) }.getOrElse { "JSON 无效: ${it.message}" }
                Text(pretty, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
            }
        }
    }
}

@Composable
private fun NetAndGeoSection() {
    var cidrStr by remember { mutableStateOf("192.168.10.25/24") }
    var lat1 by remember { mutableStateOf("39.9042") }
    var lon1 by remember { mutableStateOf("116.4074") }
    var lat2 by remember { mutableStateOf("31.2304") }
    var lon2 by remember { mutableStateOf("121.4737") }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("IPv4 子网与 CIDR 掩码计算", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = cidrStr, onValueChange = { cidrStr = it }, label = { Text("IPv4 / CIDR") }, modifier = Modifier.fillMaxWidth())
                DomainToolsEngine.calculateSubnet(cidrStr).fold(
                    onSuccess = { s ->
                        Text("网络地址: ${s.networkAddress}  |  广播地址: ${s.broadcastAddress}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                        Text("子网掩码: ${s.subnetMask}  |  可用主机数: ${s.usableHosts}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                        Text("主机范围: ${s.firstHost} ~ ${s.lastHost}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                    },
                    onFailure = { Text(it.message ?: "格式错误", color = MaterialTheme.colorScheme.error) }
                )
            }
        }

        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("经纬度球面距离与方位角 (Haversine)", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = lat1, onValueChange = { lat1 = it }, label = { Text("起点纬度") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = lon1, onValueChange = { lon1 = it }, label = { Text("起点经度") }, modifier = Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(value = lat2, onValueChange = { lat2 = it }, label = { Text("终点纬度") }, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = lon2, onValueChange = { lon2 = it }, label = { Text("终点经度") }, modifier = Modifier.weight(1f))
                }
                val (distKm, bearing) = DomainToolsEngine.haversineKmAndBearing(
                    lat1.toDoubleOrNull() ?: 39.9, lon1.toDoubleOrNull() ?: 116.4,
                    lat2.toDoubleOrNull() ?: 31.2, lon2.toDoubleOrNull() ?: 121.4
                )
                Text("球面大圆距离: ${String.format("%.3f", distKm)} km  |  初始方位角: ${String.format("%.2f", bearing)}°", style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun SandboxScriptSection(preset: com.example.core.engine.CalcPresetConfig) {
    var scriptText by remember {
        mutableStateOf(
            """
            # 纯数学沙箱脚本示例
            base = 100
            for i in 1..4
            val = base * i^2
            print val
            end
            """.trimIndent()
        )
    }
    var log by remember { mutableStateOf<ScriptExecutionLog?>(null) }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("沙箱化批处理脚本工作区", style = MaterialTheme.typography.titleMedium)
            Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(8.dp)) {
                Text(
                    "权限提示：脚本运行于隔离纯数学沙箱，步数上限 2000，无文件读写、无网络访问权限，每次执行记录可审计。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(8.dp)
                )
            }
            OutlinedTextField(
                value = scriptText,
                onValueChange = { scriptText = it },
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                minLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = { log = SandboxScriptEngine.execute(scriptText, preset) },
                modifier = Modifier.fillMaxWidth()
            ) { Text("在沙箱中执行脚本") }

            log?.let { l ->
                l.error?.let { err -> Text("错误: $err", color = MaterialTheme.colorScheme.error) }
                if (l.outputs.isNotEmpty()) {
                    Text("输出:", style = MaterialTheme.typography.labelLarge)
                    l.outputs.forEach { o ->
                        Text(o, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily), color = MaterialTheme.colorScheme.primary)
                    }
                }
                Text("审计日志:", style = MaterialTheme.typography.labelLarge)
                l.auditTrail.forEach { a ->
                    Text("• $a", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
