package com.example.data.repository

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.core.engine.*
import com.example.data.local.*
import com.example.data.remote.FxRateFetcher
import com.example.data.remote.FxSyncStatus
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal

class AxiomRepository(
    private val historyDao: HistoryDao,
    private val customUnitDao: CustomUnitDao,
    private val fxRateDao: OfflineFxRateDao,
    private val prefsStore: PresetPreferencesStore,
) {
    val historyFlow: Flow<List<HistoryEntity>> = historyDao.observeAll()
    val customUnitsFlow: Flow<List<CustomUnitEntity>> = customUnitDao.observeAll()
    val fxRatesFlow: Flow<List<OfflineFxRateEntity>> = fxRateDao.observeAll()
    val presetConfigFlow: Flow<CalcPresetConfig> = prefsStore.presetConfigFlow
    val themeFlow: Flow<ThemePreference> = prefsStore.themeFlow
    val aiConfigFlow: Flow<PresetPreferencesStore.StoredAiConfig> = prefsStore.aiConfigFlow

    val customUnitDefsFlow: Flow<List<UnitDef>> = customUnitsFlow.map { list ->
        list.mapNotNull { entity ->
            val factor = runCatching { BigDecimal(entity.factorStr) }.getOrNull() ?: return@mapNotNull null
            val dim = dimensionByKey(entity.dimensionKey)
            UnitDef(
                id = "custom_${entity.id}",
                symbol = entity.symbol,
                nameZh = entity.nameZh,
                aliases = listOf(entity.nameZh),
                dimension = if (entity.isGameScale) Dimension.DIMENSIONLESS else dim,
                factorToBase = factor,
                namespace = if (entity.isGameScale) UnitNamespace.GAME_SUFFIX else UnitNamespace.CUSTOM,
                isGameScale = entity.isGameScale,
                sourceNote = entity.sourceNote,
            )
        }
    }

    suspend fun seedOfflineRatesIfNeeded() {
        if (fxRateDao.count() == 0) {
            val ts = "2026-12-27 09:00 UTC"
            val src = "内置离线基准汇率 · 仅估算"
            fxRateDao.insertAll(
                listOf(
                    OfflineFxRateEntity("CNY", "人民币", "1.0000", "1.0000", "1.0000", src, ts),
                    OfflineFxRateEntity("USD", "美元", "7.2500", "7.2210", "7.2790", src, ts),
                    OfflineFxRateEntity("EUR", "欧元", "7.8500", "7.8120", "7.8880", src, ts),
                    OfflineFxRateEntity("JPY", "日元", "0.0475", "0.0471", "0.0479", src, ts),
                    OfflineFxRateEntity("GBP", "英镑", "9.1800", "9.1340", "9.2260", src, ts),
                    OfflineFxRateEntity("HKD", "港元", "0.9300", "0.9255", "0.9345", src, ts),
                    OfflineFxRateEntity("SGD", "新加坡元", "5.3800", "5.3520", "5.4080", src, ts),
                )
            )
        }
    }

    suspend fun refreshFxRatesOnline(context: Context): FxSyncStatus {
        val currentCachedTs = fxRateDao.observeAll().first().firstOrNull()?.timestampLabel
        if (!isNetworkAvailable(context)) {
            return FxSyncStatus.FallbackOffline(
                reason = "设备当前离线（未检测到可用网络），已秒切本地缓存",
                cachedTimestamp = currentCachedTs
            )
        }
        val fetched = FxRateFetcher.fetchLatestRates()
        return fetched.fold(
            onSuccess = { (entities, status) ->
                fxRateDao.insertAll(entities)
                status
            },
            onFailure = { err ->
                FxSyncStatus.FallbackOffline(
                    reason = FxRateFetcher.readableNetworkError(err),
                    cachedTimestamp = currentCachedTs
                )
            }
        )
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    suspend fun saveHistory(
        expression: String,
        result: EvaluationResult.Success,
        workspaceTag: String = "主计算器",
    ) {
        val unitLabel = result.quantity.displayUnit?.symbol
            ?: result.quantity.dimension.defaultSiSymbol().ifEmpty { "无量纲" }
        val stepsText = result.steps.joinToString(" | ") { "${it.description}: ${it.detail}" }
        historyDao.insert(
            HistoryEntity(
                expression = expression,
                formattedResult = result.formatted.primaryText,
                exactRawResult = result.formatted.exactRawText,
                unitLabel = unitLabel,
                presetSnapshot = result.presetSummary,
                stepsSummary = stepsText,
                workspaceTag = workspaceTag,
            )
        )
    }

    suspend fun toggleFavorite(id: Long, favorite: Boolean) = historyDao.setFavorite(id, favorite)
    suspend fun deleteHistory(id: Long) = historyDao.deleteById(id)
    suspend fun clearHistory() = historyDao.clearNonFavorites()

    suspend fun addCustomUnit(
        symbol: String,
        nameZh: String,
        dimensionKey: String,
        factorStr: String,
        isGameScale: Boolean,
        sourceNote: String,
    ) {
        customUnitDao.insert(
            CustomUnitEntity(
                symbol = symbol.trim(),
                nameZh = nameZh.trim(),
                dimensionKey = dimensionKey,
                factorStr = factorStr.trim(),
                isGameScale = isGameScale,
                sourceNote = sourceNote.ifBlank { "用户自定义" },
            )
        )
    }

    suspend fun deleteCustomUnit(id: Long) = customUnitDao.deleteById(id)

    suspend fun setZhao(zhao: ZhaoDefinition) = prefsStore.updateZhao(zhao)
    suspend fun setBillionScale(scale: BillionScale) = prefsStore.updateBillionScale(scale)
    suspend fun setGamePreset(preset: GameSuffixPreset) = prefsStore.updateGamePreset(preset)
    suspend fun setAngleMode(mode: AngleMode) = prefsStore.updateAngleMode(mode)
    suspend fun setRounding(policy: RoundingPolicy) = prefsStore.updateRoundingPolicy(policy)
    suspend fun setPrecision(digits: Int) = prefsStore.updatePrecision(digits)
    suspend fun setLateSmallExtensions(enabled: Boolean) = prefsStore.updateLateSmallExtensions(enabled)
    suspend fun setTheme(theme: ThemePreference) = prefsStore.updateTheme(theme)
    suspend fun setAiConfig(presetId: String, baseUrl: String, model: String, apiKey: String) =
        prefsStore.updateAiConfig(presetId, baseUrl, model, apiKey)

    fun exportCustomUnitsPackJson(units: List<CustomUnitEntity>): String {
        val root = JSONObject()
        root.put("format", "axiom-unit-pack-v1")
        root.put("exportedAt", System.currentTimeMillis())
        val arr = JSONArray()
        units.forEach { u ->
            arr.put(
                JSONObject().apply {
                    put("symbol", u.symbol)
                    put("nameZh", u.nameZh)
                    put("dimensionKey", u.dimensionKey)
                    put("factorStr", u.factorStr)
                    put("isGameScale", u.isGameScale)
                    put("sourceNote", u.sourceNote)
                }
            )
        }
        root.put("units", arr)
        return root.toString(2)
    }

    suspend fun importCustomUnitsPackJson(jsonStr: String): Result<Int> = runCatching {
        val root = JSONObject(jsonStr)
        val arr = root.getJSONArray("units")
        var imported = 0
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val symbol = obj.getString("symbol").trim()
            val nameZh = obj.optString("nameZh", symbol).trim()
            val dimKey = obj.optString("dimensionKey", "DIMENSIONLESS").trim()
            val factorStr = obj.getString("factorStr").trim()
            val isGame = obj.optBoolean("isGameScale", false)
            val source = obj.optString("sourceNote", "导入预设包")
            BigDecimal(factorStr) // validate factor format
            if (symbol.isNotEmpty()) {
                addCustomUnit(symbol, nameZh, dimKey, factorStr, isGame, source)
                imported++
            }
        }
        imported
    }

    fun exportHistoryJson(items: List<HistoryEntity>, preset: CalcPresetConfig): String {
        val root = JSONObject()
        root.put("exportedAt", System.currentTimeMillis())
        root.put("activePreset", preset.provenanceSummary())
        root.put("unitDefinitionsNote", "传统大数至极(10^48)，传统小数至漠(10^-12)，不含佛教大数；游戏大数独立缩放")
        val arr = JSONArray()
        items.forEach { h ->
            arr.put(
                JSONObject().apply {
                    put("expression", h.expression)
                    put("formattedResult", h.formattedResult)
                    put("exactRawResult", h.exactRawResult)
                    put("unit", h.unitLabel)
                    put("presetSnapshot", h.presetSnapshot)
                    put("steps", h.stepsSummary)
                    put("workspace", h.workspaceTag)
                    put("timestamp", h.timestamp)
                }
            )
        }
        root.put("records", arr)
        return root.toString(2)
    }

    companion object {
        fun dimensionByKey(key: String): Dimension = when (key) {
            "LENGTH" -> Dimension.LENGTH
            "MASS" -> Dimension.MASS
            "TIME" -> Dimension.TIME
            "AREA" -> Dimension.AREA
            "VOLUME" -> Dimension.VOLUME
            "ENERGY" -> Dimension.ENERGY
            "CURRENCY" -> Dimension.CURRENCY
            "INFO" -> Dimension.INFO
            else -> Dimension.DIMENSIONLESS
        }
    }
}
