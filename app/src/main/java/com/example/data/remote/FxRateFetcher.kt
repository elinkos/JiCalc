package com.example.data.remote

import com.example.data.local.OfflineFxRateEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class FxSyncStatus {
    data object Idle : FxSyncStatus()
    data object Loading : FxSyncStatus()
    data class OnlineSuccess(val source: String, val timestamp: String) : FxSyncStatus()
    data class FallbackOffline(val reason: String, val cachedTimestamp: String?) : FxSyncStatus()
}

/**
 * Fetches live FX rates (CNY base) with strict 5s timeouts and dual-endpoint fallback.
 * Never throws uncaught network exceptions; degrades gracefully to Room offline cache.
 */
object FxRateFetcher {

    private val TARGET_CURRENCIES = mapOf(
        "CNY" to "人民币",
        "USD" to "美元",
        "EUR" to "欧元",
        "JPY" to "日元",
        "GBP" to "英镑",
        "HKD" to "港元",
        "SGD" to "新加坡元",
        "AUD" to "澳元",
        "CAD" to "加元",
    )

    suspend fun fetchLatestRates(): Result<Pair<List<OfflineFxRateEntity>, FxSyncStatus.OnlineSuccess>> =
        withContext(Dispatchers.IO) {
            // Primary: open.er-api.com (no key required)
            val primary = tryFetchFromErApi()
            if (primary.isSuccess) return@withContext primary

            // Secondary fallback: api.frankfurter.app
            val secondary = tryFetchFromFrankfurter()
            if (secondary.isSuccess) return@withContext secondary

            val err = primary.exceptionOrNull() ?: secondary.exceptionOrNull()
            Result.failure(err ?: IOException("所有汇率数据源均不可达"))
        }

    private fun tryFetchFromErApi(): Result<Pair<List<OfflineFxRateEntity>, FxSyncStatus.OnlineSuccess>> =
        runCatching {
            val json = httpGetJson("https://open.er-api.com/v6/latest/CNY")
            if (json.optString("result") != "success") {
                throw IOException("ER-API 返回状态异常")
            }
            val ratesObj = json.getJSONObject("rates")
            val nowLabel = currentTimeLabel()
            val sourceLabel = "open.er-api.com (实时中间价)"
            val entities = parseRatesToCnyBase(ratesObj, sourceLabel, nowLabel)
            entities to FxSyncStatus.OnlineSuccess(sourceLabel, nowLabel)
        }

    private fun tryFetchFromFrankfurter(): Result<Pair<List<OfflineFxRateEntity>, FxSyncStatus.OnlineSuccess>> =
        runCatching {
            val json = httpGetJson("https://api.frankfurter.app/latest?from=CNY")
            val ratesObj = json.getJSONObject("rates")
            val dateStr = json.optString("date", currentTimeLabel())
            val sourceLabel = "frankfurter.app (ECB 基准)"
            val entities = parseRatesToCnyBase(ratesObj, sourceLabel, dateStr)
            entities to FxSyncStatus.OnlineSuccess(sourceLabel, dateStr)
        }

    private fun parseRatesToCnyBase(
        ratesObj: JSONObject,
        sourceLabel: String,
        tsLabel: String,
    ): List<OfflineFxRateEntity> {
        val list = mutableListOf<OfflineFxRateEntity>()
        TARGET_CURRENCIES.forEach { (code, nameZh) ->
            if (code == "CNY") {
                list += OfflineFxRateEntity("CNY", nameZh, "1.0000", "1.0000", "1.0000", sourceLabel, tsLabel)
            } else if (ratesObj.has(code)) {
                val cnyToForeign = ratesObj.optDouble(code, Double.NaN)
                if (cnyToForeign.isFinite() && cnyToForeign > 0.0) {
                    val midToCny = 1.0 / cnyToForeign
                    val buyToCny = midToCny * 0.996 // Estimated 0.4% bank spread
                    val sellToCny = midToCny * 1.004
                    list += OfflineFxRateEntity(
                        code = code,
                        nameZh = nameZh,
                        midRateToCny = String.format(Locale.US, "%.6f", midToCny),
                        buyRateToCny = String.format(Locale.US, "%.6f", buyToCny),
                        sellRateToCny = String.format(Locale.US, "%.6f", sellToCny),
                        sourceLabel = sourceLabel,
                        timestampLabel = tsLabel,
                    )
                }
            }
        }
        if (list.size <= 1) throw IOException("汇率响应缺少有效币种数据")
        return list
    }

    private fun httpGetJson(urlStr: String): JSONObject {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 5000
            readTimeout = 5000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    fun readableNetworkError(t: Throwable?): String = when (t) {
        is UnknownHostException -> "无网络连接或 DNS 不可达"
        is SocketTimeoutException -> "汇率服务请求超时 (>5s)"
        is IOException -> "接口暂不可用 (${t.message ?: "I/O 错误"})"
        else -> "在线更新失败 (${t?.message ?: "未知错误"})"
    }

    private fun currentTimeLabel(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date())
}
