package com.example.ui.calculator

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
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
    var showSteps by remember { mutableStateOf(true) }
    var showFullDigitsDialog by remember { mutableStateOf<String?>(null) }

    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                title = {
                    Column {
                        Text(
                            stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                        )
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
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("工作区", style = MaterialTheme.typography.labelLarge)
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
                    // 1. Compact active preset status pill
                    Surface(
                        onClick = { showPresetsSheet = true },
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("preset_status_banner")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${preset.zhaoDefinition.label} · ${preset.activeGamePresetSummary()} · ${preset.angleMode.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    "${preset.precisionDigits}位精度",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // 2. Scrollable display, result & step-by-step solving area
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Sleek borderless calculator input card
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
                                TextField(
                                    value = expression,
                                    onValueChange = { viewModel.updateExpression(it) },
                                    placeholder = {
                                        Text(
                                            "输入算式、自然语言换算或变量 (如 r = 5 cm)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                                        )
                                    },
                                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 21.sp,
                                        lineHeight = 28.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface
                                    ),
                                    colors = TextFieldDefaults.colors(
                                        focusedContainerColor = Color.Transparent,
                                        unfocusedContainerColor = Color.Transparent,
                                        focusedIndicatorColor = Color.Transparent,
                                        unfocusedIndicatorColor = Color.Transparent,
                                        disabledIndicatorColor = Color.Transparent,
                                    ),
                                    trailingIcon = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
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
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ContentPaste,
                                                    contentDescription = "粘贴并解析",
                                                    modifier = Modifier.size(18.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (expression.isNotEmpty()) {
                                                IconButton(
                                                    onClick = { viewModel.clearAll() },
                                                    modifier = Modifier.size(36.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Clear,
                                                        contentDescription = "清空",
                                                        modifier = Modifier.size(18.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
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
                                    LinearProgressIndicator(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 10.dp)
                                            .height(2.dp)
                                    )
                                }

                                if (livePreview != null && result == null) {
                                    Text(
                                        text = livePreview ?: "",
                                        style = MaterialTheme.typography.titleLarge.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontWeight = FontWeight.SemiBold
                                        ),
                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.End,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 14.dp, bottom = 10.dp)
                                    )
                                }
                            }
                        }

                        // Session variables strip (only visible when variables exist)
                        if (lastAns != null || sessionVars.isNotEmpty()) {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (lastAns != null) {
                                    AssistChip(
                                        onClick = { viewModel.appendToken("Ans") },
                                        label = {
                                            Text(
                                                "Ans",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                    )
                                }
                                sessionVars.keys.forEach { varName ->
                                    AssistChip(
                                        onClick = { viewModel.appendToken(varName) },
                                        label = {
                                            Text(
                                                varName,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    )
                                }
                                AssistChip(
                                    onClick = { viewModel.clearSessionVariables() },
                                    label = { Text("清除变量", style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        // Ambiguity confirmation prompts
                        ambiguities.forEach { amb ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ambiguity_card_${amb.type.name}")
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.WarningAmber,
                                            contentDescription = "歧义确认",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(18.dp)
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
                                                shape = RoundedCornerShape(12.dp),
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

                        // Result + Always-accessible Step-by-Step Solving Timeline
                        when (val res = result) {
                            is EvaluationResult.Success -> {
                                ResultAndStepsSection(
                                    res = res,
                                    showSteps = showSteps,
                                    onToggleSteps = { showSteps = !showSteps },
                                    onCopy = {
                                        scope.launch {
                                            clipboard.setClipEntry(
                                                ClipEntry(ClipData.newPlainText("JiCalc", res.formatted.primaryText))
                                            )
                                        }
                                    },
                                    onShowFullDigits = { showFullDigitsDialog = res.formatted.exactRawText }
                                )
                            }
                            is EvaluationResult.Error -> {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.errorContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("error_card")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.ErrorOutline,
                                                contentDescription = "计算错误",
                                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.size(20.dp)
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
                                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                                            )
                                        }
                                        res.autoFixExpression?.let { fixed ->
                                            Button(
                                                onClick = {
                                                    viewModel.updateExpression(fixed)
                                                    viewModel.submitEvaluation()
                                                },
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Text("一键修正为: $fixed")
                                            }
                                        }
                                    }
                                }
                            }
                            null -> {
                                if (expression.isBlank() && ambiguities.isEmpty()) {
                                    QuickExamplesWelcome(
                                        onPick = { sample ->
                                            viewModel.updateExpression(sample)
                                            viewModel.submitEvaluation()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            @Composable
            fun KeypadPane(paneModifier: Modifier) {
                Column(
                    modifier = paneModifier,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Clean centered segmented tab switcher
                    SegmentedKeypadTabs(
                        selected = keypadTab,
                        onSelect = { keypadTab = it }
                    )

                    when (keypadTab) {
                        KeypadTab.BASIC -> BasicKeypad(
                            hasAns = lastAns != null,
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
                            onBackspace = { viewModel.backspace() },
                            onEquals = { viewModel.submitEvaluation() }
                        )
                    }
                    Spacer(Modifier.navigationBarsPadding().height(4.dp))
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
private fun QuickExamplesWelcome(onPick: (String) -> Unit) {
    val examples = listOf(
        "2 + 3 * 4" to "分步优先级",
        "3公斤加200克等于多少磅" to "自然语言换算",
        "1兆 + 5000亿" to "大数歧义确认",
        "1/3 + 2/3" to "精确有理数",
        "sin(30)" to "高精度三角",
        "10^48 * 10^4" to "超“极”保护",
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "试试这些示例（点击直接查看结果与分步过程）",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        examples.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                pair.forEach { (expr, tag) ->
                    Surface(
                        onClick = { onPick(expr) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                expr,
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultAndStepsSection(
    res: EvaluationResult.Success,
    showSteps: Boolean,
    onToggleSteps: () -> Unit,
    onCopy: () -> Unit,
    onShowFullDigits: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // Primary Result Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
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
                    val isApprox = res.quantity.isApproximate
                    val badgeBg = if (isApprox) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer
                    val badgeFg = if (isApprox) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeBg
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                if (isApprox) Icons.Default.Info else Icons.Default.Verified,
                                contentDescription = null,
                                tint = badgeFg,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                if (isApprox) "估算 / 无理数结果" else "精确计算结果",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = badgeFg
                            )
                        }
                    }
                    IconButton(onClick = onCopy, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Default.ContentCopy,
                            contentDescription = "复制结果",
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                val primaryLen = res.formatted.primaryText.length
                val dynamicFontSize = when {
                    primaryLen <= 14 -> 32.sp
                    primaryLen <= 24 -> 25.sp
                    else -> 20.sp
                }
                SelectionContainer {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        contentAlignment = Alignment.CenterEnd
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
                        onClick = onShowFullDigits,
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("查看完整数值 (${res.formatted.exactRawText.length} 字符)")
                    }
                }

                if (res.formatted.exceededJiLimit) {
                    LimitWarningBanner("数值已超出传统上限“极”(10⁴⁸)，按精确科学计数法展示，未静默截断。")
                }
                if (res.formatted.belowMoLimit) {
                    LimitWarningBanner("数值小于传统下限“漠”(10⁻¹²)，按精确科学计数法展示，未静默归零。")
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (res.formatted.exactRawText != res.formatted.primaryText) {
                        ResultMetaRow("精确展开", res.formatted.exactRawText)
                    }
                    res.formatted.fractionText?.let { ResultMetaRow("精确分数", it) }
                    res.formatted.traditionalChineseText?.let { ResultMetaRow("传统万进", it) }
                    res.formatted.gameSuffixText?.let { ResultMetaRow("游戏预设", it) }
                    ResultMetaRow("科学计数", res.formatted.scientificText)
                    if (!res.quantity.dimension.isDimensionless) {
                        ResultMetaRow("量纲校验", res.quantity.dimension.readableName())
                    }
                }
            }
        }

        // Dedicated Step-by-Step Solving & Parsing Card (Expanded by default!)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("steps_card")
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleSteps() },
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.FormatListNumbered,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            "解析与计算过程",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "共 ${res.steps.size} 步",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Icon(
                        if (showSteps) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (showSteps) "收起过程" else "展开过程",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                AnimatedVisibility(visible = showSteps) {
                    Column(
                        modifier = Modifier.padding(top = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(0.dp)
                    ) {
                        res.steps.forEachIndexed { idx, step ->
                            val isLast = idx == res.steps.lastIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                            ) {
                                // Timeline indicator column
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.width(26.dp)
                                ) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    ) {
                                        Text(
                                            "${step.stepIndex}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                    }
                                    if (!isLast) {
                                        Box(
                                            modifier = Modifier
                                                .width(2.dp)
                                                .weight(1f)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                        )
                                    }
                                }
                                Spacer(Modifier.width(10.dp))
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(bottom = if (isLast) 4.dp else 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        step.description,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 10.dp, vertical = 6.dp)
                                        ) {
                                            Text(
                                                step.detail,
                                                style = MaterialTheme.typography.bodyMedium.copy(
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontSize = 12.5.sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (res.quantity.provenanceNotes.isNotEmpty() || res.presetSummary.isNotBlank()) {
                            Spacer(Modifier.height(6.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "预设快照: ${res.presetSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            res.quantity.provenanceNotes.forEach { note ->
                                Text(
                                    "• $note",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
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
private fun LimitWarningBanner(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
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
            modifier = Modifier.width(68.dp)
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
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun SegmentedKeypadTabs(
    selected: KeypadTab,
    onSelect: (KeypadTab) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            KeypadTab.entries.forEach { tab ->
                val isSelected = selected == tab
                Surface(
                    onClick = { onSelect(tab) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    tonalElevation = if (isSelected) 2.dp else 0.dp,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BasicKeypad(
    hasAns: Boolean,
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onClear: () -> Unit,
    onEquals: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        // Slim quick-access row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val quickTokens = listOf(
                "(" to "(",
                ")" to ")",
                "^" to "^",
                "√" to "sqrt(",
                if (hasAns) "Ans" else "π" to if (hasAns) "Ans" else "pi",
            )
            quickTokens.forEach { (label, token) ->
                Surface(
                    onClick = { onKey(token) },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier
                        .weight(1f)
                        .height(34.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Perfectly aligned 4-column grid
        val rows = listOf(
            listOf("C", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "-", "+", "%")
                    val isClear = key == "C"
                    val isBack = key == "⌫"
                    val containerColor = when {
                        isClear -> MaterialTheme.colorScheme.errorContainer
                        isOp -> MaterialTheme.colorScheme.primaryContainer
                        isBack -> MaterialTheme.colorScheme.surfaceVariant
                        else -> MaterialTheme.colorScheme.surface
                    }
                    val contentColor = when {
                        isClear -> MaterialTheme.colorScheme.onErrorContainer
                        isOp -> MaterialTheme.colorScheme.onPrimaryContainer
                        else -> MaterialTheme.colorScheme.onSurface
                    }
                    val tag = if (isBack) "key_backspace" else "key_$key"
                    Surface(
                        onClick = {
                            when (key) {
                                "C" -> onClear()
                                "⌫" -> onBackspace()
                                "÷" -> onKey("/")
                                "×" -> onKey("*")
                                else -> onKey(key)
                            }
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = containerColor,
                        border = if (!isOp && !isClear && !isBack) {
                            BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                        } else null,
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .testTag(tag)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = "退格",
                                    tint = contentColor,
                                    modifier = Modifier.size(21.dp)
                                )
                            } else {
                                Text(
                                    key,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = if (isOp || isClear) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = 20.sp
                                    ),
                                    color = contentColor
                                )
                            }
                        }
                    }
                }
            }
        }

        // Bottom row: 0, ., and wide primary '='
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            listOf("0", ".").forEach { key ->
                Surface(
                    onClick = { onKey(key) },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("key_$key")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            key,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 20.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Button(
                onClick = onEquals,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .weight(2f)
                    .height(52.dp)
                    .testTag("key_=")
            ) {
                Text(
                    "=",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp
                    )
                )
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
        listOf("gcd(", "lcm(", "(", ")", ","),
    )
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    Surface(
                        onClick = { onKey(k) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                k,
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMonoFamily),
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            FilledTonalIconButton(
                onClick = onBackspace,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .width(64.dp)
                    .height(48.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "退格")
            }
            Button(
                onClick = onEquals,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Text("计算并展开步骤 =", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun UnitsChineseKeypad(
    onKey: (String) -> Unit,
    onBackspace: () -> Unit,
    onEquals: () -> Unit,
) {
    val rows = listOf(
        listOf("万", "亿", "兆", "京", "极"),
        listOf("分", "厘", "毫", "微", "漠"),
        listOf("aa", "ab", "K", "M", "B"),
        listOf("kg", "g", "lb", "m", "km"),
        listOf(" to ", "°C", "°F", "CNY", "USD"),
    )
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { k ->
                    Surface(
                        onClick = { onKey(k) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                k.trim(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            FilledTonalIconButton(
                onClick = onBackspace,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .width(64.dp)
                    .height(46.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "退格")
            }
            Button(
                onClick = onEquals,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
            ) {
                Text("换算 / 求值并展开步骤 =", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
