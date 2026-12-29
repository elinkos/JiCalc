package com.example.ui.components

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.engine.*
import com.example.data.local.HistoryEntity
import com.example.data.local.ThemePreference
import com.example.data.repository.AxiomRepository
import com.example.ui.AxiomViewModel
import com.example.ui.theme.JetBrainsMonoFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetSettingsSheet(
    viewModel: AxiomViewModel,
    preset: CalcPresetConfig,
    themePreference: ThemePreference,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("preset_settings_sheet")
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Text("记数制、精度与预设配置", style = MaterialTheme.typography.titleLarge)
                Text(
                    "所有计算结果与历史审计记录均绑定当时预设，绝不静默切换。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item {
                SectionLabel("“兆”定义 (万进至极 10⁴⁸)")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ZhaoDefinition.entries.forEach { def ->
                        FilterChip(
                            selected = preset.zhaoDefinition == def,
                            onClick = { viewModel.setZhao(def) },
                            label = { Text(def.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                SectionLabel("“billion” 英文大数尺度")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BillionScale.entries.forEach { b ->
                        FilterChip(
                            selected = preset.billionScale == b,
                            onClick = { viewModel.setBillion(b) },
                            label = { Text(b.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item {
                SectionLabel("游戏大数独立预设 (不混入物理量纲)")
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    GameSuffixPreset.entries.forEach { gp ->
                        FilterChip(
                            selected = preset.gamePreset == gp,
                            onClick = { viewModel.setGamePreset(gp) },
                            label = { Text(gp.label) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                SectionLabel("角度制与舍入策略")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AngleMode.entries.forEach { am ->
                        FilterChip(
                            selected = preset.angleMode == am,
                            onClick = { viewModel.setAngleMode(am) },
                            label = { Text("角度: ${am.label}") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    RoundingPolicy.entries.forEach { rp ->
                        FilterChip(
                            selected = preset.roundingPolicy == rp,
                            onClick = { viewModel.setRounding(rp) },
                            label = { Text(rp.label) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                SectionLabel("内部有效数字精度：${preset.precisionDigits} 位")
                Slider(
                    value = preset.precisionDigits.toFloat(),
                    onValueChange = { viewModel.setPrecision(it.roundToInt()) },
                    valueRange = 16f..100f,
                    steps = 12,
                )
            }

            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("传统小数后期扩展", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "默认最小至“漠 (10⁻¹²)”，关闭佛教大数/小数；开启后支持“模糊/逡巡/须臾”。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = preset.enableLateSmallExtensions,
                            onCheckedChange = { viewModel.setLateSmallExt(it) }
                        )
                    }
                }
            }

            item {
                SectionLabel("界面主题")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemePreference.entries.forEach { tp ->
                        FilterChip(
                            selected = themePreference == tp,
                            onClick = { viewModel.setTheme(tp) },
                            label = { Text(tp.label, maxLines = 1) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryAuditSheet(
    history: List<HistoryEntity>,
    preset: CalcPresetConfig,
    repository: AxiomRepository,
    onSelectExpression: (String) -> Unit,
    onToggleFavorite: (HistoryEntity) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }
    var favoritesOnly by remember { mutableStateOf(false) }
    var exportNotice by remember { mutableStateOf<String?>(null) }

    val filtered = remember(history, searchQuery, favoritesOnly) {
        history.filter { h ->
            (!favoritesOnly || h.isFavorite) &&
                (searchQuery.isBlank() ||
                    h.expression.contains(searchQuery, ignoreCase = true) ||
                    h.formattedResult.contains(searchQuery, ignoreCase = true))
        }
    }

    val saveJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val json = repository.exportHistoryJson(filtered, preset)
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                exportNotice = "已导出 ${filtered.size} 条审计记录到所选 JSON 文件"
            }.onFailure {
                exportNotice = "导出失败: ${it.message}"
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("history_audit_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("历史记录与审计日志", style = MaterialTheme.typography.titleLarge)
                Row {
                    IconButton(onClick = {
                        saveJsonLauncher.launch("axiom_audit_${System.currentTimeMillis()}.json")
                    }) {
                        Icon(Icons.Default.SaveAlt, contentDescription = "保存为 JSON 文件")
                    }
                    IconButton(onClick = {
                        val json = repository.exportHistoryJson(filtered, preset)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_SUBJECT, "极算 Axiom 审计记录导出")
                            putExtra(Intent.EXTRA_TEXT, json)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "分享计算与单位定义 JSON"))
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "分享审计 JSON")
                    }
                    IconButton(onClick = onClearHistory) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "清空非收藏历史")
                    }
                }
            }

            exportNotice?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("搜索表达式或结果...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                FilterChip(
                    selected = !favoritesOnly,
                    onClick = { favoritesOnly = false },
                    label = { Text("全部 (${history.size})") }
                )
                FilterChip(
                    selected = favoritesOnly,
                    onClick = { favoritesOnly = true },
                    label = { Text("已收藏 (${history.count { it.isFavorite }})") }
                )
            }

            if (filtered.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "暂无符合条件的历史记录",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        Card(
                            onClick = {
                                onSelectExpression(item.expression)
                                onDismiss()
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant
                            )
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        item.expression,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Row {
                                        IconButton(onClick = { onToggleFavorite(item) }) {
                                            Icon(
                                                if (item.isFavorite) Icons.Default.Star else Icons.Outlined.StarBorder,
                                                contentDescription = "收藏",
                                                tint = if (item.isFavorite) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { onDeleteItem(item.id) }) {
                                            Icon(Icons.Default.Close, contentDescription = "删除记录")
                                        }
                                    }
                                }
                                Text(
                                    "= ${item.formattedResult}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "预设快照: ${item.presetSnapshot}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}
