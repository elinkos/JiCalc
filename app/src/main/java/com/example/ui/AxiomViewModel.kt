package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.engine.*
import com.example.core.math.*
import com.example.data.local.*
import com.example.data.remote.FxSyncStatus
import com.example.data.repository.AxiomRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class WorkspaceDestination(val title: String, val subtitle: String) {
    CALCULATOR("主计算器", "任意精度 · 单位量纲 · 歧义确认"),
    HUB("工作区模块", "按需启用高级工作区"),
    GRAPH("函数图像", "采样绘图 · 间断点识别 · 切线积分"),
    TABLE("数值列表", "列公式 · map/filter · CSV 导入导出"),
    FITTING("拟合与插值", "最小二乘 · R²/RMSE · 样条插值"),
    MATH_TOOLS("方程·矩阵·概率", "数值/符号求解 · 线性代数 · 蒙特卡洛"),
    DOMAIN_TOOLS("单位·工程·金融·生活", "单位注册表 · 离线汇率 · 农历亲戚"),
    TECH_SCRIPT("技术·网络·脚本", "子网/GPS · 编码条码 · 沙箱批处理"),
    AI_ASSISTANT("AI 预设转译官", "可选扩展 · 不绑定谷歌 · AI只出式子内核验算"),
}

enum class GraphPlotMode(val label: String) {
    CARTESIAN("直角 y=f(x)"),
    POLAR("极坐标 r=f(θ)"),
    PARAMETRIC("参数 (x(t),y(t))"),
}

data class GraphFunctionItem(
    val id: Int,
    val expression: String,
    val visible: Boolean = true,
    val isFitOverlay: Boolean = false,
    val mode: GraphPlotMode = GraphPlotMode.CARTESIAN,
    val yExpression: String = "",
)

class AxiomViewModel(application: Application) : AndroidViewModel(application) {

    private val db = AxiomDatabase.getInstance(application)
    private val prefs = PresetPreferencesStore(application)
    val repository = AxiomRepository(
        db.historyDao(),
        db.customUnitDao(),
        db.offlineFxRateDao(),
        prefs
    )

    val presetConfig: StateFlow<CalcPresetConfig> = repository.presetConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalcPresetConfig())

    val themePreference: StateFlow<ThemePreference> = repository.themeFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ThemePreference.DARK)

    val aiConfig: StateFlow<PresetPreferencesStore.StoredAiConfig> = repository.aiConfigFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), PresetPreferencesStore.StoredAiConfig())

    val historyList: StateFlow<List<HistoryEntity>> = repository.historyFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customUnits: StateFlow<List<CustomUnitEntity>> = repository.customUnitsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val fxRates: StateFlow<List<OfflineFxRateEntity>> = repository.fxRatesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customUnitDefs: StateFlow<List<UnitDef>> = combine(
        repository.customUnitDefsFlow,
        fxRates
    ) { customs, rates ->
        val fxUnitDefs = rates.mapNotNull { r ->
            val mid = runCatching { java.math.BigDecimal(r.midRateToCny) }.getOrNull() ?: return@mapNotNull null
            val aliases = when (r.code) {
                "CNY" -> listOf("元", "人民币", "块", "cny", "rmb")
                "USD" -> listOf("美元", "美金", "usd", "$")
                "EUR" -> listOf("欧元", "eur", "€")
                "JPY" -> listOf("日元", "jpy", "¥")
                "GBP" -> listOf("英镑", "gbp", "£")
                "HKD" -> listOf("港币", "港元", "hkd")
                "SGD" -> listOf("新加坡元", "新元", "sgd")
                "AUD" -> listOf("澳元", "aud")
                "CAD" -> listOf("加元", "cad")
                else -> emptyList()
            }
            UnitDef(
                id = r.code,
                symbol = r.code,
                nameZh = r.nameZh,
                aliases = aliases,
                dimension = Dimension.CURRENCY,
                factorToBase = mid,
                namespace = UnitNamespace.FINANCIAL,
                isApproximate = true,
                sourceNote = "${r.sourceLabel} (${r.timestampLabel})",
            )
        }
        customs + fxUnitDefs
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Navigation state with backstack support
    private val _currentDestination = MutableStateFlow(WorkspaceDestination.CALCULATOR)
    val currentDestination: StateFlow<WorkspaceDestination> = _currentDestination.asStateFlow()

    // Main calculator state
    private val _expression = MutableStateFlow("")
    val expression: StateFlow<String> = _expression.asStateFlow()

    private val _confirmedAmbiguities = MutableStateFlow<Set<AmbiguityType>>(emptySet())
    private val _sessionFenOverride = MutableStateFlow<FenInterpretation?>(null)
    private val _sessionWeiOverride = MutableStateFlow<WeiInterpretation?>(null)
    private val _sessionCustomGameMap = MutableStateFlow<Map<String, Int>>(emptyMap())

    private val _calcResult = MutableStateFlow<EvaluationResult?>(null)
    val calcResult: StateFlow<EvaluationResult?> = _calcResult.asStateFlow()

    private val _livePreview = MutableStateFlow<String?>(null)
    val livePreview: StateFlow<String?> = _livePreview.asStateFlow()

    private val _pendingAmbiguities = MutableStateFlow<List<AmbiguityPrompt>>(emptyList())
    val pendingAmbiguities: StateFlow<List<AmbiguityPrompt>> = _pendingAmbiguities.asStateFlow()

    private val _isEvaluating = MutableStateFlow(false)
    val isEvaluating: StateFlow<Boolean> = _isEvaluating.asStateFlow()

    private val _lastAnsQuantity = MutableStateFlow<Quantity?>(null)
    val lastAnsQuantity: StateFlow<Quantity?> = _lastAnsQuantity.asStateFlow()

    private val _sessionVariables = MutableStateFlow<Map<String, Quantity>>(emptyMap())
    val sessionVariables: StateFlow<Map<String, Quantity>> = _sessionVariables.asStateFlow()

    private val _fxSyncStatus = MutableStateFlow<FxSyncStatus>(FxSyncStatus.Idle)
    val fxSyncStatus: StateFlow<FxSyncStatus> = _fxSyncStatus.asStateFlow()

    private var evalJob: Job? = null

    // Shared Graph state (so Fitting can overlay curves onto Graph!)
    private val _graphFunctions = MutableStateFlow(
        listOf(
            GraphFunctionItem(1, "sin(x)", true),
            GraphFunctionItem(2, "1/x", true),
        )
    )
    val graphFunctions: StateFlow<List<GraphFunctionItem>> = _graphFunctions.asStateFlow()

    private val _sharedGraphScatterPoints = MutableStateFlow<List<Pair<Double, Double>>>(emptyList())
    val sharedGraphScatterPoints: StateFlow<List<Pair<Double, Double>>> = _sharedGraphScatterPoints.asStateFlow()

    // Shared Data Points for Table -> Fitting bridge
    private val _sharedFittingPoints = MutableStateFlow(
        listOf(
            DataPoint2D(0, 1.0, 2.1),
            DataPoint2D(1, 2.0, 4.05),
            DataPoint2D(2, 3.0, 6.12),
            DataPoint2D(3, 4.0, 7.95),
            DataPoint2D(4, 5.0, 10.2),
            DataPoint2D(5, 6.0, 12.1),
        )
    )
    val sharedFittingPoints: StateFlow<List<DataPoint2D>> = _sharedFittingPoints.asStateFlow()

    init {
        viewModelScope.launch {
            repository.seedOfflineRatesIfNeeded()
        }
        // Merge custom game suffixes from Room into effective preset
        viewModelScope.launch {
            customUnits.collect { units ->
                val map = units.filter { it.isGameScale }
                    .mapNotNull { u ->
                        runCatching {
                            val bd = java.math.BigDecimal(u.factorStr)
                            if (bd.signum() <= 0) return@mapNotNull null
                            val stripped = bd.stripTrailingZeros()
                            val exp = stripped.precision() - stripped.scale() - 1
                            if (exp !in -1000..1000) return@mapNotNull null
                            u.symbol to exp
                        }.getOrNull()
                    }.toMap()
                _sessionCustomGameMap.value = map
            }
        }
    }

    fun effectivePreset(): CalcPresetConfig = presetConfig.value.copy(
        customGameSuffixes = _sessionCustomGameMap.value,
        fenOverride = _sessionFenOverride.value,
        weiOverride = _sessionWeiOverride.value,
    )

    fun navigateTo(dest: WorkspaceDestination) {
        _currentDestination.value = dest
    }

    fun navigateBack(): Boolean {
        return when (_currentDestination.value) {
            WorkspaceDestination.CALCULATOR -> false
            WorkspaceDestination.HUB -> {
                _currentDestination.value = WorkspaceDestination.CALCULATOR
                true
            }
            else -> {
                _currentDestination.value = WorkspaceDestination.HUB
                true
            }
        }
    }

    fun updateExpression(newExpr: String) {
        _expression.value = newExpr
        _confirmedAmbiguities.value = emptySet()
        _sessionFenOverride.value = null
        _sessionWeiOverride.value = null
        evaluateLive(newExpr)
    }

    fun appendToken(token: String) {
        updateExpression(_expression.value + token)
    }

    fun backspace() {
        val cur = _expression.value
        if (cur.isNotEmpty()) updateExpression(cur.dropLast(1))
    }

    fun clearAll() {
        evalJob?.cancel()
        _isEvaluating.value = false
        _expression.value = ""
        _calcResult.value = null
        _livePreview.value = null
        _pendingAmbiguities.value = emptyList()
        _confirmedAmbiguities.value = emptySet()
        _sessionFenOverride.value = null
        _sessionWeiOverride.value = null
    }

    private fun activeVariablesMap(): Map<String, Quantity> = buildMap {
        putAll(_sessionVariables.value)
        _lastAnsQuantity.value?.let { ans ->
            put("ans", ans)
            put("Ans", ans)
            put("ANS", ans)
        }
    }

    private fun parseAssignment(raw: String): Pair<String, String>? {
        val m = ASSIGNMENT_REGEX.matchEntire(raw.trim()) ?: return null
        return m.groupValues[1].trim() to m.groupValues[2].trim()
    }

    fun clearSessionVariables() {
        _sessionVariables.value = emptyMap()
        _lastAnsQuantity.value = null
    }

    private fun evaluateLive(expr: String) {
        evalJob?.cancel()
        if (expr.isBlank()) {
            _livePreview.value = null
            _pendingAmbiguities.value = emptyList()
            _calcResult.value = null
            _isEvaluating.value = false
            return
        }
        val preset = effectivePreset()
        val customs = customUnitDefs.value
        val confirmed = _confirmedAmbiguities.value
        val vars = activeVariablesMap()
        evalJob = viewModelScope.launch {
            delay(50) // debounce rapid keystrokes
            _isEvaluating.value = true
            val (ambiguities, preview) = withContext(Dispatchers.Default) {
                val targetExpr = parseAssignment(expr)?.second ?: expr
                val amb = AmbiguityDetector.detect(targetExpr, preset, confirmed)
                val res = ExpressionEngine.evaluate(
                    rawInput = targetExpr,
                    preset = preset,
                    customUnits = customs,
                    variables = vars,
                    confirmedAmbiguities = confirmed,
                )
                val p = when (res) {
                    is EvaluationResult.Success -> "= ${res.formatted.primaryText}"
                    is EvaluationResult.Error -> null
                }
                amb to p
            }
            _pendingAmbiguities.value = ambiguities
            _livePreview.value = preview
            _isEvaluating.value = false
        }
    }

    fun submitEvaluation() {
        val expr = _expression.value.trim()
        if (expr.isEmpty()) return
        evalJob?.cancel()
        val preset = effectivePreset()
        val customs = customUnitDefs.value
        val confirmed = _confirmedAmbiguities.value
        val vars = activeVariablesMap()
        evalJob = viewModelScope.launch {
            _isEvaluating.value = true
            val assignment = parseAssignment(expr)
            val reservedNames = setOf("pi", "tau", "e", "phi", "ans", "sin", "cos", "tan", "ln", "log", "sqrt", "exp")
            if (assignment != null) {
                val varName = assignment.first
                if (varName.lowercase() in reservedNames || UnitRegistry.findUnit(varName, preset, customs) != null) {
                    _calcResult.value = EvaluationResult.Error(
                        message = "变量名 “$varName” 与内置常数/单位冲突",
                        suggestion = "请改用其他名称，例如 v_$varName"
                    )
                    _isEvaluating.value = false
                    return@launch
                }
            }
            val targetExpr = assignment?.second ?: expr
            val (ambiguities, res) = withContext(Dispatchers.Default) {
                val amb = AmbiguityDetector.detect(targetExpr, preset, confirmed)
                val evalRes = ExpressionEngine.evaluate(
                    rawInput = targetExpr,
                    preset = preset,
                    customUnits = customs,
                    variables = vars,
                    confirmedAmbiguities = confirmed,
                )
                amb to evalRes
            }
            _pendingAmbiguities.value = ambiguities
            _calcResult.value = res
            _isEvaluating.value = false
            if (res is EvaluationResult.Success) {
                _lastAnsQuantity.value = res.quantity
                if (assignment != null) {
                    _sessionVariables.value = _sessionVariables.value + (assignment.first to res.quantity)
                }
                if (ambiguities.isEmpty()) {
                    repository.saveHistory(expr, res, "主计算器")
                }
            }
        }
    }

    fun refreshFxRates() {
        viewModelScope.launch {
            _fxSyncStatus.value = FxSyncStatus.Loading
            _fxSyncStatus.value = repository.refreshFxRatesOnline(getApplication())
        }
    }

    fun resolveAmbiguity(type: AmbiguityType, optionId: String) {
        viewModelScope.launch {
            when (type) {
                AmbiguityType.ZHAO -> {
                    val def = if (optionId == "MODERN_1E6") ZhaoDefinition.MODERN_1E6 else ZhaoDefinition.WANJIN_1E12
                    repository.setZhao(def)
                }
                AmbiguityType.BILLION -> {
                    val scale = if (optionId == "LONG_1E12") BillionScale.LONG_1E12 else BillionScale.SHORT_1E9
                    repository.setBillionScale(scale)
                }
                AmbiguityType.FEN -> {
                    _sessionFenOverride.value = runCatching { FenInterpretation.valueOf(optionId) }.getOrNull()
                        ?: FenInterpretation.TRADITIONAL_DECIMAL
                }
                AmbiguityType.WEI -> {
                    _sessionWeiOverride.value = runCatching { WeiInterpretation.valueOf(optionId) }.getOrNull()
                        ?: WeiInterpretation.TRADITIONAL_SMALL
                }
                AmbiguityType.GAME_SUFFIX_CONFIRM -> {
                    when (optionId) {
                        "SWITCH_IDLE_AA" -> repository.setGamePreset(GameSuffixPreset.IDLE_AA)
                        "SWITCH_NAMED_SHORT" -> repository.setGamePreset(GameSuffixPreset.NAMED_SHORT)
                    }
                }
            }
            _confirmedAmbiguities.value = _confirmedAmbiguities.value + type
            evalJob?.cancel()
            // Re-evaluate immediately with the confirmed interpretation
            val expr = _expression.value.trim()
            if (expr.isNotEmpty()) {
                val preset = effectivePreset()
                val assignment = parseAssignment(expr)
                val targetExpr = assignment?.second ?: expr
                val vars = activeVariablesMap()
                val confirmed = _confirmedAmbiguities.value
                _pendingAmbiguities.value = AmbiguityDetector.detect(targetExpr, preset, confirmed)
                val res = ExpressionEngine.evaluate(
                    rawInput = targetExpr,
                    preset = preset,
                    customUnits = customUnitDefs.value,
                    variables = vars,
                    confirmedAmbiguities = confirmed,
                )
                _calcResult.value = res
                _livePreview.value = (res as? EvaluationResult.Success)?.let { "= ${it.formatted.primaryText}" }
                if (res is EvaluationResult.Success) {
                    _lastAnsQuantity.value = res.quantity
                    if (assignment != null) {
                        _sessionVariables.value = _sessionVariables.value + (assignment.first to res.quantity)
                    }
                    if (_pendingAmbiguities.value.isEmpty()) {
                        repository.saveHistory(expr, res, "主计算器")
                    }
                }
            }
        }
    }

    // Graph helpers
    fun addGraphFunction(
        expr: String,
        yExpr: String = "",
        mode: GraphPlotMode = GraphPlotMode.CARTESIAN,
        isFitOverlay: Boolean = false,
    ) {
        val clean = expr.trim()
        val cleanY = yExpr.trim()
        if (clean.isEmpty()) return
        if (mode == GraphPlotMode.PARAMETRIC && cleanY.isEmpty()) return
        val nextId = (_graphFunctions.value.maxOfOrNull { it.id } ?: 0) + 1
        _graphFunctions.value = _graphFunctions.value + GraphFunctionItem(
            id = nextId,
            expression = clean,
            visible = true,
            isFitOverlay = isFitOverlay,
            mode = mode,
            yExpression = cleanY,
        )
    }

    fun removeGraphFunction(id: Int) {
        _graphFunctions.value = _graphFunctions.value.filterNot { it.id == id }
    }

    fun toggleGraphFunction(id: Int) {
        _graphFunctions.value = _graphFunctions.value.map {
            if (it.id == id) it.copy(visible = !it.visible) else it
        }
    }

    fun overlayFitOnGraph(
        expr: String,
        scatterPoints: List<Pair<Double, Double>> = emptyList(),
    ) {
        val withoutOldFit = _graphFunctions.value.filterNot { it.isFitOverlay }
        val nextId = (withoutOldFit.maxOfOrNull { it.id } ?: 0) + 1
        _graphFunctions.value = withoutOldFit + GraphFunctionItem(nextId, expr, true, isFitOverlay = true)
        _sharedGraphScatterPoints.value = scatterPoints
        _currentDestination.value = WorkspaceDestination.GRAPH
    }

    fun clearGraphScatterPoints() {
        _sharedGraphScatterPoints.value = emptyList()
    }

    fun sendTableColumnsToFitting(points: List<DataPoint2D>) {
        _sharedFittingPoints.value = points
        _currentDestination.value = WorkspaceDestination.FITTING
    }

    // Preset setters
    fun setZhao(zhao: ZhaoDefinition) = viewModelScope.launch { repository.setZhao(zhao) }
    fun setBillion(b: BillionScale) = viewModelScope.launch { repository.setBillionScale(b) }
    fun setGamePreset(g: GameSuffixPreset) = viewModelScope.launch { repository.setGamePreset(g) }
    fun setAngleMode(a: AngleMode) = viewModelScope.launch { repository.setAngleMode(a) }
    fun setRounding(r: RoundingPolicy) = viewModelScope.launch { repository.setRounding(r) }
    fun setPrecision(p: Int) = viewModelScope.launch { repository.setPrecision(p) }
    fun setLateSmallExt(e: Boolean) = viewModelScope.launch { repository.setLateSmallExtensions(e) }
    fun setTheme(t: ThemePreference) = viewModelScope.launch { repository.setTheme(t) }
    fun setAiConfig(presetId: String, baseUrl: String, model: String, apiKey: String) = viewModelScope.launch {
        repository.setAiConfig(presetId, baseUrl, model, apiKey)
    }

    fun toggleFavorite(item: HistoryEntity) = viewModelScope.launch {
        repository.toggleFavorite(item.id, !item.isFavorite)
    }

    fun deleteHistory(id: Long) = viewModelScope.launch { repository.deleteHistory(id) }
    fun clearHistory() = viewModelScope.launch { repository.clearHistory() }

    fun addCustomUnit(
        symbol: String,
        nameZh: String,
        dimensionKey: String,
        factorStr: String,
        isGameScale: Boolean,
        sourceNote: String,
    ) = viewModelScope.launch {
        repository.addCustomUnit(symbol, nameZh, dimensionKey, factorStr, isGameScale, sourceNote)
    }

    fun deleteCustomUnit(id: Long) = viewModelScope.launch { repository.deleteCustomUnit(id) }

    companion object {
        private val ASSIGNMENT_REGEX = Regex("""^([a-zA-Z\u4e00-\u9fa5][a-zA-Z0-9_\u4e00-\u9fa5]{0,15})\s*=\s*([^=>].*)$""")
    }
}
