package com.example.ui.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.ai.AiProviderPreset
import com.example.core.ai.AiTranslationOutcome
import com.example.core.ai.AiTranslatorEngine
import com.example.core.engine.EvaluationResult
import com.example.core.math.DataPoint2D
import com.example.ui.AxiomViewModel
import com.example.ui.WorkspaceDestination
import com.example.ui.theme.JetBrainsMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiAssistantWorkspace(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateBack() }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storedConfig by viewModel.aiConfig.collectAsState()
    val calcPreset by viewModel.presetConfig.collectAsState()
    val customUnitDefs by viewModel.customUnitDefs.collectAsState()

    var selectedPreset by remember(storedConfig.presetId) {
        mutableStateOf(AiProviderPreset.fromId(storedConfig.presetId))
    }
    var baseUrl by remember(storedConfig) {
        mutableStateOf(storedConfig.baseUrl.ifBlank { selectedPreset.defaultBaseUrl })
    }
    var modelName by remember(storedConfig) {
        mutableStateOf(storedConfig.model.ifBlank { selectedPreset.defaultModel })
    }
    var apiKey by remember(storedConfig) { mutableStateOf(storedConfig.apiKey) }
    var showApiKey by remember { mutableStateOf(false) }
    var showConfigPanel by remember { mutableStateOf(selectedPreset == AiProviderPreset.DISABLED) }
    var configNotice by remember { mutableStateOf<String?>(null) }

    var promptText by remember { mutableStateOf("我开车 380 km 消耗 28 L 汽油，92号油每升 7.85 元，请计算百公里油耗式与总油费表达式") }
    var selectedImageUri by remember { mutableStateOf<Uri?>(null) }
    var isRunning by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var outcome by remember { mutableStateOf<AiTranslationOutcome?>(null) }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) selectedImageUri = uri
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("AI 预设转译官（可选插件）", style = MaterialTheme.typography.titleLarge)
                        Text(
                            selectedPreset.label,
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
                    IconButton(onClick = { showConfigPanel = !showConfigPanel }) {
                        Icon(Icons.Default.Settings, contentDescription = "展开或收起 AI 服务预设配置")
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
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Text(
                        "可信架构说明：AI 功能默认关闭，不内置绑定谷歌服务。启用任意预设后，AI 仅负责自然语言拆解与图片识题，最终数值一律交由本地任意精度引擎校验计算。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Preset Selection Strip
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    AiProviderPreset.entries.forEach { p ->
                        FilterChip(
                            selected = selectedPreset == p,
                            onClick = {
                                selectedPreset = p
                                baseUrl = p.defaultBaseUrl
                                modelName = p.defaultModel
                                showConfigPanel = p != AiProviderPreset.DISABLED
                                viewModel.setAiConfig(p.id, baseUrl, modelName, apiKey)
                            },
                            label = { Text(p.label) }
                        )
                    }
                }
            }

            // Expandable Provider Configuration Card
            item {
                AnimatedVisibility(visible = showConfigPanel && selectedPreset != AiProviderPreset.DISABLED) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = CardDefaults.outlinedCardBorder()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("服务端点预设 (${selectedPreset.regionNote})", style = MaterialTheme.typography.titleMedium)
                            OutlinedTextField(
                                value = baseUrl,
                                onValueChange = { baseUrl = it },
                                label = { Text("Base URL (OpenAI 兼容 /v1)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = modelName,
                                onValueChange = { modelName = it },
                                label = { Text("模型名称 (Model)") },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = { apiKey = it },
                                label = { Text(if (selectedPreset.requiresApiKey) "API Key (仅存本地 DataStore)" else "API Key (可选，本地 Ollama 留空)") },
                                singleLine = true,
                                visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    Row {
                                        IconButton(onClick = { showApiKey = !showApiKey }) {
                                            Icon(
                                                if (showApiKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                                contentDescription = "显示或隐藏密钥"
                                            )
                                        }
                                        if (apiKey.isNotEmpty()) {
                                            IconButton(onClick = {
                                                apiKey = ""
                                                viewModel.setAiConfig(selectedPreset.id, baseUrl, modelName, "")
                                                configNotice = "已清除本地保存的 API Key"
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "清除密钥")
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(
                                    onClick = {
                                        viewModel.setAiConfig(selectedPreset.id, baseUrl, modelName, apiKey)
                                        configNotice = "已保存预设：${selectedPreset.label}"
                                        showConfigPanel = false
                                    },
                                    modifier = Modifier.weight(1f)
                                ) { Text("保存预设配置") }
                            }
                            configNotice?.let { msg ->
                                Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // Prompt + Zero-Permission Photo Picker Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("自然语言拆解 / 拍照识题", style = MaterialTheme.typography.titleMedium)
                        OutlinedTextField(
                            value = promptText,
                            onValueChange = { promptText = it },
                            label = { Text("输入复杂应用题、单位换算需求或图片说明") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedButton(
                                onClick = {
                                    photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                }
                            ) {
                                Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (selectedImageUri == null) "附带图片 (零权限)" else "更换图片")
                            }
                            if (selectedImageUri != null) {
                                TextButton(onClick = { selectedImageUri = null }) { Text("移除图片") }
                            }
                        }
                        if (selectedImageUri != null) {
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp)) {
                                Text(
                                    "已附带图片: ${selectedImageUri?.lastPathSegment ?: "已选择"}（将缩放至 1024px 后发送）",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(8.dp)
                                )
                            }
                        }
                        Button(
                            enabled = !isRunning && selectedPreset != AiProviderPreset.DISABLED,
                            onClick = {
                                scope.launch {
                                    isRunning = true
                                    errorMsg = null
                                    val b64 = selectedImageUri?.let { encodeUriToJpegBase64(context, it) }
                                    val cfg = PresetPreferencesStoreHolder.fromState(selectedPreset.id, baseUrl, modelName, apiKey)
                                    val res = AiTranslatorEngine.translateAndVerify(
                                        userPrompt = promptText,
                                        imageBase64Jpeg = b64,
                                        storedConfig = cfg,
                                        calcPreset = viewModel.effectivePreset(),
                                        customUnits = customUnitDefs,
                                    )
                                    res.fold(
                                        onSuccess = { outcome = it },
                                        onFailure = { errorMsg = it.message ?: "请求失败" }
                                    )
                                    isRunning = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("正在转译并由本地内核验算...")
                            } else {
                                Text(
                                    if (selectedPreset == AiProviderPreset.DISABLED) "请先在上方选择 AI 预设（当前已关闭）"
                                    else "AI 转译公式并由本地内核验算"
                                )
                            }
                        }
                    }
                }
            }

            errorMsg?.let { err ->
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.padding(12.dp))
                    }
                }
            }

            outcome?.let { out ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = CardDefaults.outlinedCardBorder()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("AI 转译与本地内核验算结果", style = MaterialTheme.typography.titleMedium)
                            Text("服务来源: ${out.providerLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                            if (out.expression.isNotBlank()) {
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        "解析表达式: ${out.expression}",
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            when (val vr = out.verifiedResult) {
                                is EvaluationResult.Success -> {
                                    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Text("本地高精度内核验算通过", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                            Text(
                                                "= ${vr.formatted.primaryText}",
                                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.onPrimaryContainer
                                            )
                                            if (!vr.quantity.dimension.isDimensionless) {
                                                Text("量纲: ${vr.quantity.dimension.readableName()}", style = MaterialTheme.typography.labelSmall)
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            viewModel.updateExpression(out.expression)
                                            viewModel.submitEvaluation()
                                            viewModel.navigateTo(WorkspaceDestination.CALCULATOR)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("填入主计算器并查看详情") }
                                }
                                is EvaluationResult.Error -> {
                                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                                        Text(
                                            "本地内核验算拦截（AI 式子有误或量纲不兼容）：${vr.message}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            modifier = Modifier.padding(10.dp)
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.updateExpression(out.expression)
                                            viewModel.navigateTo(WorkspaceDestination.CALCULATOR)
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("带回主计算器手动微调") }
                                }
                                null -> Unit
                            }

                            if (out.csv.isNotBlank()) {
                                Text("识别表格数据 CSV:", style = MaterialTheme.typography.labelLarge)
                                Text(out.csv, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily))
                                Button(
                                    onClick = {
                                        val pts = out.csv.lines().mapIndexedNotNull { i, line ->
                                            val cols = line.split(",").map { it.trim() }
                                            val x = cols.getOrNull(0)?.toDoubleOrNull()
                                            val y = cols.getOrNull(1)?.toDoubleOrNull()
                                            if (x != null && y != null) DataPoint2D(i, x, y) else null
                                        }
                                        if (pts.isNotEmpty()) viewModel.sendTableColumnsToFitting(pts)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("直接送入拟合与插值工作区") }
                            }

                            if (out.unitNote.isNotBlank()) {
                                Text("单位/假设提示: ${out.unitNote}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            if (out.explanation.isNotBlank()) {
                                Text("建模思路: ${out.explanation}", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
    }
}

private object PresetPreferencesStoreHolder {
    fun fromState(id: String, url: String, model: String, key: String) =
        com.example.data.local.PresetPreferencesStore.StoredAiConfig(id, url, model, key)
}

private suspend fun encodeUriToJpegBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
    runCatching {
        val rawBitmap = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
            ?: return@runCatching null
        val maxDim = 1024
        val scale = max(rawBitmap.width, rawBitmap.height).toFloat()
        val resized = if (scale > maxDim) {
            val ratio = maxDim / scale
            Bitmap.createScaledBitmap(
                rawBitmap,
                (rawBitmap.width * ratio).toInt().coerceAtLeast(1),
                (rawBitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else rawBitmap
        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 82, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}
