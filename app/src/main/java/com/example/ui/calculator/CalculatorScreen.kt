package com.example.ui.calculator

import android.content.ClipData
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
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
    var keypadExpanded by remember { mutableStateOf(true) }
    var showPresetsSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showSteps by remember { mutableStateOf(true) }
    var showPresetFooter by remember { mutableStateOf(false) }
    var showFullDigitsDialog by remember { mutableStateOf<String?>(null) }

    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    Surface(
        modifier = modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 10.dp)
        ) {
            val isWide = maxWidth >= 680.dp

            @Composable
            fun DisplayAndResultPane(paneModifier: Modifier) {
                Column(modifier = paneModifier) {
                    // Single compact header row (~48dp total, merges title + status pill + actions!)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .padding(horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp
                                ),
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1
                            )
                            Surface(
                                onClick = { showPresetsSheet = true },
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                                modifier = Modifier.testTag("preset_status_banner")
                            ) {
                                Text(
                                    text = "${preset.precisionDigits}位 · ${preset.angleMode.label}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showHistorySheet = true },
                                modifier = Modifier.size(36.dp).testTag("history_button")
                            ) {
                                Icon(Icons.Default.History, contentDescription = "历史与审计", modifier = Modifier.size(20.dp))
                            }
                            IconButton(
                                onClick = { showPresetsSheet = true },
                                modifier = Modifier.size(36.dp).testTag("presets_button")
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = "单位制与精度预设", modifier = Modifier.size(20.dp))
                            }
                            Spacer(Modifier.width(2.dp))
                            Surface(
                                onClick = { viewModel.navigateTo(WorkspaceDestination.HUB) },
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.testTag("open_workspaces_button")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Apps,
                                        contentDescription = null,
                                        modifier = Modifier.size(15.dp),
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        "工作区",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }
                    }

                    // Main spacious scrollable workspace
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(top = 4.dp, bottom = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Unified Expression + Result Sheet (one cohesive card instead of two stacked boxes!)
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("result_card")
                        ) {
                            Column(modifier = Modifier.padding(bottom = 10.dp)) {
                                // Expression input row
                                TextField(
                                    value = expression,
                                    onValueChange = { viewModel.updateExpression(it) },
                                    placeholder = {
                                        Text(
                                            "输入算式或自然语言 (如 3公斤加200克等于多少磅)",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                        )
                                    },
                                    textStyle = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = if (expression.length > 26) 17.sp else 20.sp,
                                        lineHeight = 25.sp,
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
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(
                                                    Icons.Default.ContentPaste,
                                                    contentDescription = "粘贴并解析",
                                                    modifier = Modifier.size(17.dp),
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (expression.isNotEmpty()) {
                                                IconButton(
                                                    onClick = {
                                                        viewModel.clearAll()
                                                        keypadExpanded = true
                                                    },
                                                    modifier = Modifier.size(34.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.Clear,
                                                        contentDescription = "清空",
                                                        modifier = Modifier.size(17.dp),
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
                                            .padding(horizontal = 14.dp)
                                            .height(2.dp)
                                    )
                                }

                                // Live preview or final result inside the SAME card
                                when (val res = result) {
                                    is EvaluationResult.Success -> {
                                        HorizontalDivider(
                                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.16f),
                                            modifier = Modifier.padding(horizontal = 14.dp)
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            val isApprox = res.quantity.isApproximate
                                            val badgeBg = if (isApprox) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer
                                            val badgeFg = if (isApprox) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onTertiaryContainer
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Surface(shape = RoundedCornerShape(6.dp), color = badgeBg) {
                                                    Text(
                                                        if (isApprox) "近似" else "精确",
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 10.5.sp
                                                        ),
                                                        color = badgeFg,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                                if (!res.quantity.dimension.isDimensionless) {
                                                    Text(
                                                        res.quantity.dimension.readableName(),
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                if (res.formatted.exactRawText.length > 36) {
                                                    Text(
                                                        "完整(${res.formatted.exactRawText.length})",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .clip(RoundedCornerShape(6.dp))
                                                            .clickable { showFullDigitsDialog = res.formatted.exactRawText }
                                                            .padding(horizontal = 6.dp, vertical = 3.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = {
                                                        scope.launch {
                                                            clipboard.setClipEntry(
                                                                ClipEntry(ClipData.newPlainText("JiCalc", res.formatted.primaryText))
                                                            )
                                                        }
                                                    },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.ContentCopy,
                                                        contentDescription = "复制结果",
                                                        modifier = Modifier.size(16.dp),
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        }

                                        val primaryLen = res.formatted.primaryText.length
                                        val dynamicFontSize = when {
                                            primaryLen <= 12 -> 34.sp
                                            primaryLen <= 20 -> 26.sp
                                            else -> 20.sp
                                        }
                                        SelectionContainer {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .horizontalScroll(rememberScrollState())
                                                    .padding(horizontal = 14.dp, vertical = 2.dp),
                                                contentAlignment = Alignment.CenterEnd
                                            ) {
                                                Text(
                                                    text = res.formatted.primaryText,
                                                    style = MaterialTheme.typography.displayMedium.copy(
                                                        fontFamily = JetBrainsMonoFamily,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = dynamicFontSize,
                                                        lineHeight = (dynamicFontSize.value + 4).sp
                                                    ),
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    modifier = Modifier.testTag("result_primary_text")
                                                )
                                            }
                                        }

                                        // Horizontal scrollable alternate-format pills (saves ~100dp of vertical space!)
                                        val metaItems = buildList {
                                            res.formatted.fractionText?.let { add("分数 $it") }
                                            res.formatted.traditionalChineseText?.let { add("万进 $it") }
                                            res.formatted.gameSuffixText?.let { add("游戏 $it") }
                                            if (res.formatted.exactRawText != res.formatted.primaryText) {
                                                val short = if (res.formatted.exactRawText.length > 26) {
                                                    res.formatted.exactRawText.take(26) + "…"
                                                } else res.formatted.exactRawText
                                                add("展开 $short")
                                            }
                                            add("科学 ${res.formatted.scientificText}")
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState())
                                                .padding(horizontal = 14.dp, vertical = 4.dp),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            metaItems.forEach { chipText ->
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                                ) {
                                                    SelectionContainer {
                                                        Text(
                                                            chipText,
                                                            style = MaterialTheme.typography.labelSmall.copy(
                                                                fontFamily = JetBrainsMonoFamily,
                                                                fontSize = 11.sp
                                                            ),
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        if (res.formatted.exceededJiLimit) {
                                            LimitWarningStrip("已超出“极”(10⁴⁸)，按科学计数精确展示")
                                        }
                                        if (res.formatted.belowMoLimit) {
                                            LimitWarningStrip("已小于“漠”(10⁻¹²)，按科学计数精确展示")
                                        }
                                    }
                                    is EvaluationResult.Error -> Unit
                                    null -> {
                                        if (livePreview != null) {
                                            Text(
                                                text = livePreview ?: "",
                                                style = MaterialTheme.typography.headlineMedium.copy(
                                                    fontFamily = JetBrainsMonoFamily,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 24.sp
                                                ),
                                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.78f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                textAlign = TextAlign.End,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Compact error strip if evaluation failed
                        val errRes = result as? EvaluationResult.Error
                        if (errRes != null) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("error_card")
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.ErrorOutline,
                                            contentDescription = "计算错误",
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            errRes.message,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                    }
                                    errRes.suggestion?.let {
                                        Text(
                                            it,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                                        )
                                    }
                                    errRes.autoFixExpression?.let { fixed ->
                                        Button(
                                            onClick = {
                                                viewModel.updateExpression(fixed)
                                                viewModel.submitEvaluation()
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                            modifier = Modifier.height(34.dp)
                                        ) {
                                            Text("一键修正: $fixed", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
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
                                    CompactVarChip("Ans", MaterialTheme.colorScheme.primary) { viewModel.appendToken("Ans") }
                                }
                                sessionVars.keys.forEach { varName ->
                                    CompactVarChip(varName, MaterialTheme.colorScheme.secondary) { viewModel.appendToken(varName) }
                                }
                                CompactVarChip("清除变量", MaterialTheme.colorScheme.onSurfaceVariant) { viewModel.clearSessionVariables() }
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
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.WarningAmber,
                                            contentDescription = "歧义确认",
                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            amb.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                        )
                                    }
                                    Text(
                                        amb.explanation,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                    amb.options.forEach { opt ->
                                        Surface(
                                            onClick = { viewModel.resolveAmbiguity(amb.type, opt.id) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(opt.label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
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

                        // Compact, scannable Step-by-Step Solving Panel (NO nested wireframe boxes!)
                        val okRes = result as? EvaluationResult.Success
                        if (okRes != null) {
                            StepsListPanel(
                                res = okRes,
                                showSteps = showSteps,
                                showPresetFooter = showPresetFooter,
                                isKeypadExpanded = keypadExpanded,
                                onToggleSteps = { showSteps = !showSteps },
                                onTogglePresetFooter = { showPresetFooter = !showPresetFooter },
                                onToggleFullView = { keypadExpanded = !keypadExpanded }
                            )
                        } else if (expression.isBlank() && ambiguities.isEmpty()) {
                            QuickExamplesWelcome(
                                onPick = { sample ->
                                    viewModel.updateExpression(sample)
                                    viewModel.submitEvaluation()
                                    if (!isWide) keypadExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            @Composable
            fun KeypadPane(paneModifier: Modifier) {
                Column(
                    modifier = paneModifier,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (!isWide && !keypadExpanded) {
                        // Slim docked bar when keypad is collapsed (~85%+ of screen is now display & steps!)
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 2.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Button(
                                    onClick = { keypadExpanded = true },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(40.dp)
                                        .testTag("expand_keypad_button")
                                ) {
                                    Icon(Icons.Default.Keyboard, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("展开键盘继续计算", style = MaterialTheme.typography.labelLarge)
                                }
                                FilledTonalIconButton(
                                    onClick = {
                                        viewModel.clearAll()
                                        keypadExpanded = true
                                    },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "新建计算", modifier = Modifier.size(20.dp))
                                }
                            }
                        }
                    } else {
                        // Compact tab bar + one-tap collapse button
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SegmentedKeypadTabs(
                                selected = keypadTab,
                                onSelect = { keypadTab = it },
                                modifier = Modifier.weight(1f)
                            )
                            if (!isWide) {
                                Surface(
                                    onClick = { keypadExpanded = false },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .size(34.dp)
                                        .testTag("collapse_keypad_button")
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Default.KeyboardArrowDown,
                                            contentDescription = "收起键盘查看完整过程",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = isWide || keypadExpanded,
                            enter = expandVertically(),
                            exit = shrinkVertically()
                        ) {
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
                        }
                    }
                    Spacer(Modifier.navigationBarsPadding().height(4.dp))
                }
            }

            if (isWide) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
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
private fun CompactVarChip(label: String, tint: Color, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = tint,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun LimitWarningStrip(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun QuickExamplesWelcome(onPick: (String) -> Unit) {
    val examples = listOf(
        "2 + 3 * 4" to "优先级步骤",
        "3公斤加200克等于多少磅" to "自然语言换算",
        "1兆 + 5000亿" to "大数歧义确认",
        "1/3 + 2/3" to "精确有理数",
        "sin(30)" to "高精度三角",
        "10^48 * 10^4" to "超“极”保护",
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "常用示例 · 点击直看结果与过程",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp)
        )
        examples.chunked(2).forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                pair.forEach { (expr, tag) ->
                    Surface(
                        onClick = { onPick(expr) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Text(
                                expr,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.5.sp
                                ),
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                tag,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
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
private fun StepsListPanel(
    res: EvaluationResult.Success,
    showSteps: Boolean,
    showPresetFooter: Boolean,
    isKeypadExpanded: Boolean,
    onToggleSteps: () -> Unit,
    onTogglePresetFooter: () -> Unit,
    onToggleFullView: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("steps_card")
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onToggleSteps() },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Default.FormatListNumbered,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "解题过程",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.sp),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            "${res.steps.size} 步",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Icon(
                        if (showSteps) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    if (isKeypadExpanded) "全屏" else "键盘",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onToggleFullView() }
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }

            AnimatedVisibility(visible = showSteps) {
                Column(modifier = Modifier.padding(top = 8.dp)) {
                    res.steps.forEachIndexed { idx, step ->
                        val isLast = idx == res.steps.lastIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .padding(top = 1.dp)
                                    .size(19.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.9f))
                            ) {
                                Text(
                                    "${step.stepIndex}",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 10.sp
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Spacer(Modifier.width(9.dp))
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(1.dp)
                            ) {
                                Text(
                                    step.description,
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState())
                                ) {
                                    Text(
                                        step.detail,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 13.sp,
                                            lineHeight = 17.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                        if (!isLast) {
                            HorizontalDivider(
                                color = MaterialTheme.colorScheme.outline.copy(alpha = 0.14f),
                                modifier = Modifier.padding(start = 28.dp)
                            )
                        }
                    }

                    // Collapsible subtle provenance/preset note so math steps stay front and center
                    if (res.presetSummary.isNotBlank() || res.quantity.provenanceNotes.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (showPresetFooter) "▾ 预设与溯源: ${res.presetSummary}" else "▸ 预设快照与单位来源",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable { onTogglePresetFooter() }
                                .padding(vertical = 2.dp)
                        )
                        if (showPresetFooter) {
                            res.quantity.provenanceNotes.forEach { note ->
                                Text(
                                    "• $note",
                                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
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
private fun SegmentedKeypadTabs(
    selected: KeypadTab,
    onSelect: (KeypadTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            KeypadTab.entries.forEach { tab ->
                val isSelected = selected == tab
                Surface(
                    onClick = { onSelect(tab) },
                    shape = RoundedCornerShape(8.dp),
                    color = if (isSelected) MaterialTheme.colorScheme.surface else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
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
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        // Slim quick-access row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            val quickTokens = listOf(
                "(" to "(",
                ")" to ")",
                "^" to "^",
                "√" to "sqrt(",
                if (hasAns) ("Ans" to "Ans") else ("π" to "pi"),
            )
            quickTokens.forEach { (label, token) ->
                Surface(
                    onClick = { onKey(token) },
                    shape = RoundedCornerShape(9.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                    modifier = Modifier
                        .weight(1f)
                        .height(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontSize = 12.5.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Borderless tonal 4-column grid (crisp, airy, modern!)
        val rows = listOf(
            listOf("C", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "-"),
            listOf("1", "2", "3", "+"),
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                row.forEach { key ->
                    val isOp = key in listOf("÷", "×", "-", "+", "%")
                    val isClear = key == "C"
                    val isBack = key == "⌫"
                    val containerColor = when {
                        isClear -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.9f)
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
                        shape = RoundedCornerShape(14.dp),
                        color = containerColor,
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                            .testTag(tag)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isBack) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Backspace,
                                    contentDescription = "退格",
                                    tint = contentColor,
                                    modifier = Modifier.size(19.dp)
                                )
                            } else {
                                Text(
                                    key,
                                    style = MaterialTheme.typography.titleLarge.copy(
                                        fontFamily = JetBrainsMonoFamily,
                                        fontWeight = if (isOp || isClear) FontWeight.Bold else FontWeight.SemiBold,
                                        fontSize = 19.sp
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
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            listOf("0", ".").forEach { key ->
                Surface(
                    onClick = { onKey(key) },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .weight(1f)
                        .height(46.dp)
                        .testTag("key_$key")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            key,
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = JetBrainsMonoFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 19.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            Button(
                onClick = onEquals,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .weight(2f)
                    .height(46.dp)
                    .testTag("key_=")
            ) {
                Text(
                    "=",
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = JetBrainsMonoFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp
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
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { k ->
                    Surface(
                        onClick = { onKey(k) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .height(41.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                k,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = JetBrainsMonoFamily,
                                    fontSize = 12.sp
                                ),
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
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                onClick = onBackspace,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .width(60.dp)
                    .height(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "退格", modifier = Modifier.size(19.dp))
                }
            }
            Button(
                onClick = onEquals,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
            ) {
                Text("计算 =", style = MaterialTheme.typography.titleMedium)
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
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        rows.forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                row.forEach { k ->
                    Surface(
                        onClick = { onKey(k) },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                k.trim(),
                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.5.sp),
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
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                onClick = onBackspace,
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .width(60.dp)
                    .height(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.AutoMirrored.Filled.Backspace, contentDescription = "退格", modifier = Modifier.size(19.dp))
                }
            }
            Button(
                onClick = onEquals,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
            ) {
                Text("换算 / 求值 =", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
