package com.example.ui.calculator

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.core.engine.*
import com.example.ui.AxiomViewModel
import com.example.ui.WorkspaceDestination
import com.example.ui.components.HistoryAuditSheet
import com.example.ui.components.PresetSettingsSheet
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.launch

private enum class KeypadTab(val label: String) {
    BASIC("标准"),
    SCIENTIFIC("科学"),
    UNITS_CN("万进/单位"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalculatorScreen(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    val expression by viewModel.expression.collectAsState()
    val result by viewModel.calcResult.collectAsState()
    val livePreview by viewModel.livePreview.collectAsState()
    val ambiguities by viewModel.pendingAmbiguities.collectAsState()
    val isEvaluating by viewModel.isEvaluating.collectAsState()
    val preset by viewModel.presetConfig.collectAsState()
    val themePref by viewModel.themePreference.collectAsState()
    val history by viewModel.historyList.collectAsState()
    val lastAns by viewModel.lastAnsQuantity.collectAsState()
    val sessionVars by viewModel.sessionVariables.collectAsState()

    var keypadTab by remember { mutableStateOf(KeypadTab.BASIC) }
    var showPresetsSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSteps by remember { mutableStateOf(false) }
    var showFullDigitsDialog by remember { mutableStateOf<String?>(null) }

    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
                        Text(
                            stringResource(R.string.app_subtitle),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showHistorySheet = true },
                        modifier = Modifier.testTag("history_button")
                    ) {
                        Icon(Icons.Default.History, contentDescription = "历史与审计")
                    }
                    IconButton(
                        onClick = { showPresetsSheet = true },
                        modifier = Modifier.testTag("presets_button")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = "单位制与精度预设")
                    }
                    FilledTonalButton(
                        onClick = { viewModel.navigateTo(WorkspaceDestination.HUB) },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("open_workspaces_button"),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("工作区")
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 12.dp)
        ) {
            val isWide = maxWidth >= 680.dp

            @Composable
            fun DisplayAndResultPane(paneModifier: Modifier) {
                Column(modifier = paneModifier) {
                    // 1. Active Provenance Status Strip
                    Surface(
                        onClick = { showPresetsSheet = true },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preset_status_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${preset.zhaoDefinition.label}  ·  ${preset.activeGamePresetSummary()}  ·  ${preset.angleMode.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "${preset.precisionDigits}位精度",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    // 2. Scrollable Display & Diagnostic Region
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val quickExamples = listOf(
                            "3公斤加200克等于多少磅",
                            "1兆 + 5000亿",
                            "5分",
                            "1.5aa * 20",
                            "10^48 * 10^4",
                            "1/3 + 2/3",
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (lastAns != null) {
                                AssistChip(
                                    onClick = { viewModel.appendToken("Ans") },
                                    label = { Text("Ans", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary) }
                                )
                            }
                            sessionVars.keys.forEach { varName ->
                                AssistChip(
                                    onClick = { viewModel.appendToken(varName) },
                                    label = { Text(varName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary) }
                                )
                            }
                            if (lastAns != null || sessionVars.isNotEmpty()) {
                                AssistChip(
                                    onClick = { viewModel.clearSessionVariables() },
                                    label = { Text("清除变量", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            quickExamples.forEach { sample ->
                                SuggestionChip(
                                    onClick = {
                                        viewModel.updateExpression(sample)
                                        viewModel.submitEvaluation()
                                    },
                                    label = { Text(sample, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = expression,
                            onValueChange = { viewModel.updateExpression(it) },
                            placeholder = {
                                Text(
                                    "输入表达式、自然语言或变量赋值（如 r = 5 cm）",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            textStyle = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 20.sp
                            ),
                            trailingIcon = {
                                Row {
                                    IconButton(onClick = {
                                        scope.launch {
                                            val clipText = clipboard.getClipEntry()
                                                ?.clipData
                                                ?.takeIf { it.itemCount > 0 }
                                                ?.getItemAt(0)
                                                ?.text
                                                ?.toString()
                                            if (!clipText.isNullOrBlank()) {
                                                viewModel.updateExpression(clipText)
                                                viewModel.submitEvaluation()
                                            }
                                        }
                                    }) {
                                        Icon(Icons.Default.ContentPaste, contentDescription = "粘贴并解析")
                                    }
                                    if (expression.isNotEmpty()) {
                                        IconButton(onClick = { viewModel.clearAll() }) {
                                            Icon(Icons.Default.Clear, contentDescription = "清空")
                                        }
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { viewModel.submitEvaluation() }),
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("expression_input")
                        )

                        if (isEvaluating) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp))
                        }

                        if (livePreview != null && result == null) {
                            Text(
                                text = livePreview!!,
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .padding(horizontal = 4.dp)
                            )
                        }

                        ambiguities.forEach { amb ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ambiguity_card_${amb.type.name}")
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.WarningAmber,
                                            contentDescription = "歧义确认",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            amb.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Text(
                                        amb.explanation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        amb.options.forEach { opt ->
                                            OutlinedButton(
                                                onClick = { viewModel.resolveAmbiguity(amb.type, opt.id) },
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Column(modifier = Modifier.fillMaxWidth()) {
                                                    Text(opt.label, fontWeight = FontWeight.SemiBold)
                                                    Text(
                                                        opt.detail,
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

                        when (val res = result) {
                            is EvaluationResult.Success -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surface
                                    ),
                                    border = CardDefaults.outlinedCardBorder(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("result_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    if (res.quantity.isApproximate) Icons.Default.Info else Icons.Default.Verified,
                                                    contentDescription = null,
                                                    tint = if (res.quantity.isApproximate) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    if (res.quantity.isApproximate) "估算/无理数结果" else "精确计算结果",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = if (res.quantity.isApproximate) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary
                                                )
                                            }
                                            IconButton(onClick = {
                                                scope.launch {
                                                    clipboard.setClipEntry(
                                                        ClipEntry(ClipData.newPlainText("JiCalc", res.formatted.primaryText))
                                                    )
                                                }
                                            }) {
                                                Icon(Icons.Default.ContentCopy, contentDescription = "复制结果")
                                            }
                                        }

                                        val primaryLen = res.formatted.primaryText.length
                                        val dynamicFontSize = when {
                                            primaryLen <= 16 -> 28.sp
                                            primaryLen <= 28 -> 22.sp
                                            else -> 18.sp
                                        }
                                        SelectionContainer {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                            ) {
                                                Text(
                                                    text = res.formatted.primaryText,
                                                    style = MaterialTheme.typography.displayMedium.copy(
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = dynamicFontSize,
                                                        lineHeight = (dynamicFontSize.value + 6).sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    modifier = Modifier.testTag("result_primary_text")
                                                )
                                            }
                                        }
                                        if (res.formatted.exactRawText.length > 36) {
                                            TextButton(
                                                onClick = { showFullDigitsDialog = res.formatted.exactRawText },
                                                contentPadding = PaddingValues(0.dp)
                                            ) {
                                                Text("查看完整数值 (${res.formatted.exactRawText.length} 字符)")
                                            }
                                        }

                                        if (res.formatted.exceededJiLimit) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    "数值已超出传统上限“极”(10⁴⁸)，按精确科学计数法展示，未静默截断。",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }

                                        if (res.formatted.belowMoLimit) {
                                            Surface(
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    "数值小于传统下限“漠”(10⁻¹²)，按精确科学计数法展示，未静默归零。",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                                )
                                            }
                                        }

                                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            if (res.formatted.exactRawText != res.formatted.primaryText) {
                                                ResultMetaRow("精确展开", res.formatted.exactRawText)
                                            }
                                            res.formatted.fractionText?.let { frac ->
                                                ResultMetaRow("精确分数", frac)
                                            }
                                            res.formatted.traditionalChineseText?.let { zh ->
                                                ResultMetaRow("传统万进", zh)
                                            }
                                            res.formatted.gameSuffixText?.let { gm ->
                                                ResultMetaRow("游戏预设", gm)
                                            }
                                            ResultMetaRow("科学计数", res.formatted.scientificText)
                                            if (!res.quantity.dimension.isDimensionless) {
                                                ResultMetaRow("量纲校验", res.quantity.dimension.readableName())
                                            }
                                        }

                                        TextButton(
                                            onClick = { showSteps = !showSteps },
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text(if (showSteps) "收起计算步骤与预设快照" else "展开计算步骤与预设快照")
                                            Icon(
                                                if (showSteps) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                                contentDescription = null
                                            )
                                        }
                                        AnimatedVisibility(visible = showSteps) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                                                    .padding(10.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Text("预设: ${res.presetSummary}", style = MaterialTheme.typography.labelSmall)
                                                res.quantity.provenanceNotes.forEach { note ->
                                                    Text("• $note", style = MaterialTheme.typography.labelSmall)
                                                }
                                                res.steps.forEach { st ->
                                                    Text(
                                                        "${st.stepIndex}. ${st.description} (${st.detail})",
                                                        style = MaterialTheme.typography.labelSmall
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            is EvaluationResult.Error -> {
                                Card(
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("error_card")
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.ErrorOutline,
                                                contentDescription = "计算错误",
                                                tint = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                res.message,
                                                style = MaterialTheme.typography.titleMedium,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                        res.suggestion?.let {
                                            Text(
                                                it,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onErrorContainer
                                            )
                                        }
                                        res.autoFixExpression?.let { fixed ->
                                            Button(
                                                onClick = {
                                                    viewModel.updateExpression(fixed)
                                                    viewModel.submitEvaluation()
                                                }
                                            ) {
                                                Text("一键修正为: $fixed")
                                            }
                                        }
                                    }
                                }
                            }
                            null -> Unit
                        }
                    }
                }
            }

            @Composable
            fun KeypadPane(paneModifier: Modifier) {
                Column(modifier = paneModifier) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        KeypadTab.entries.forEach { tab ->
                            FilterChip(
                                selected = keypadTab == tab,
                                onClick = { keypadTab = tab },
                                label = { Text(tab.label) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    when (keypadTab) {
                        KeypadTab.BASIC -> BasicKeypad(
                            onKey = { viewModel.appendToken(it) },
                            onBackspace = { viewModel.backspace() },
                            onClear = { viewModel.clearAll() },
                            onEquals = { viewModel.submitEvaluation() }
                        )
                        KeypadTab.SCIENTIFIC -> ScientificKeypad(
                            onKey = { viewModel.appendToken(it) },
                            onBackspace = { viewModel.backspace() },
                            onEquals = { viewModel.submitEvaluation() }
                        )
                        KeypadTab.UNITS_CN -> UnitsChineseKeypad(
                            onKey = { viewModel.appendToken(it) },
                            onEquals = { viewModel.submitEvaluation() }
                        )
                    }
                    Spacer(Modifier.navigationBarsPadding().height(6.dp))
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    DisplayAndResultPane(Modifier.weight(1.15f).fillMaxHeight())
                    KeypadPane(Modifier.weight(1f))
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    DisplayAndResultPane(Modifier.weight(1f).fillMaxWidth())
                    KeypadPane(Modifier.fillMaxWidth())
                }
            }
        }
    }

    if (showPresetsSheet) {
        PresetSettingsSheet(
            viewModel = viewModel,
            preset = preset,
            themePreference = themePref,
            onDismiss = { showPresetsSheet = false }
        )
    }

    if (showHistorySheet) {
        HistoryAuditSheet(
            history = history,
            preset = preset,
            repository = viewModel.repository,
            onSelectExpression = { viewModel.updateExpression(it) },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onDeleteItem = { viewModel.deleteHistory(it) },
            onClearHistory = { viewModel.clearHistory() },
            onDismiss = { showHistorySheet = false }
        )
    }

    showFullDigitsDialog?.let { fullStr ->
        AlertDialog(
            onDismissRequest = { showFullDigitsDialog = null },
            title = { Text("完整精确数值 (${fullStr.length} 字符)") },
            text = {
                SelectionContainer {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            fullStr,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily)
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        clipboard.setClipEntry(
                            ClipEntry(ClipData.newPlainText("JiCalc", fullStr))
                        )
                    }
                    showFullDigitsDialog = null
                }) { Text("复制全部") }
            },
            dismissButton = {
                TextButton(onClick = { showFullDigitsDialog = null }) { Text("关闭") }
            }
        )
    }
}

@Composable
private fun ResultMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(76.dp)
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(rememberScrollState()),
            contentAlignment = Alignment.CenterEnd
        ) {
            SelectionContainer {
                Text(
                    value,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun BasicKeypad(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit,
) {
    val rows = listOf(
        listOf("C", "(", ")", "÷"),
        listOf("7", "8", "9", "×"),
        listOf("4", "5", "6", "-"),
        listOf("1", "2", "3", "+"),
        listOf("0", ".", "^", "="),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "-", "+", "^")
                    val isEq = key == "="
                    val isClear = key == "C"
                    val containerColor = when {
                        isEq -> MaterialTheme.colorScheme.primary
                        isClear -> MaterialTheme.colorScheme.errorContainer
                        isOp -> MaterialTheme.colorScheme.primaryContainer
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    }
                    val contentColor = when {
                        isEq -> MaterialTheme.colorScheme.onPrimary
                        isClear -> MaterialTheme.colorScheme.onErrorContainer
                        isOp -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    Button(
                        onClick = {
                            when (key) {
                                "C" -> onClear()
                                "=" -> onEquals()
                                "÷" -> onKey("/")
                                "×" -> onKey("*")
                                else -> onKey(key)
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("key_$key")
                    ) {
                        Text(key, style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily))
                    }
                }
                if (row.first() == "C") {
                    FilledTonalIconButton(
                        onClick = onBackspace,
                        modifier = Modifier
                            .size(50.dp)
                            .testTag("key_backspace")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "退格")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScientificKeypad(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onEquals: () -> Unit,
) {
    val rows = listOf(
        listOf("sin(", "cos(", "tan(", "ln(", "log10("),
        listOf("sqrt(", "cbrt(", "abs(", "exp(", "!"),
        listOf("pi", "e", "nCr(", "nPr(", "mod"),
        listOf("gcd(", "lcm(", "%", ",", "⌫"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    FilledTonalButton(
                        onClick = {
                            if (k == "⌫") onBackspace() else onKey(k)
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(k, style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily), maxLines = 1)
                    }
                }
            }
        }
        Button(
            onClick = onEquals,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("计算 =", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun UnitsChineseKeypad(
    onKey: (String) -> Unit,
    onEquals: () -> Unit,
) {
    val rows = listOf(
        listOf("万", "亿", "兆", "京", "极"),
        listOf("分", "厘", "毫", "微", "漠"),
        listOf("aa", "ab", "K", "M", "B"),
        listOf("kg", "g", "lb", "m", "km"),
        listOf(" to ", "°C", "°F", "CNY", "USD"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    FilledTonalButton(
                        onClick = { onKey(k) },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(2.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text(k.trim(), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
        Button(
            onClick = onEquals,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
        ) {
            Text("换算 / 求值 =", style = MaterialTheme.typography.titleMedium)
        }
    }
}
