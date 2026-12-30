package com.example.core.ai

import com.example.core.engine.CalcPresetConfig
import com.example.core.engine.EvaluationResult
import com.example.core.engine.ExpressionEngine
import com.example.core.engine.UnitDef
import com.example.data.local.PresetPreferencesStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

enum class AiProviderPreset(
    val id: String,
    val label: String,
    val defaultBaseUrl: String,
    val defaultModel: String,
    val requiresApiKey: Boolean,
    val supportsVision: Boolean,
    val regionNote: String,
) {
    DISABLED(
        id = "DISABLED",
        label = "关闭 AI（纯本地离线）",
        defaultBaseUrl = "",
        defaultModel = "",
        requiresApiKey = false,
        supportsVision = false,
        regionNote = "默认不连接任何 AI 服务，保持纯粹离线",
    ),
    DEEPSEEK(
        id = "DEEPSEEK",
        label = "DeepSeek（国内直连）",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultModel = "deepseek-chat",
        requiresApiKey = true,
        supportsVision = false,
        regionNote = "OpenAI 兼容接口，无需谷歌服务",
    ),
    QWEN(
        id = "QWEN",
        label = "通义千问 DashScope（国内直连）",
        defaultBaseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1",
        defaultModel = "qwen-plus",
        requiresApiKey = true,
        supportsVision = true,
        regionNote = "支持文本与 qwen-vl 视觉模型，无需谷歌服务",
    ),
    SILICONFLOW(
        id = "SILICONFLOW",
        label = "硅基流动 SiliconFlow（国内直连）",
        defaultBaseUrl = "https://api.siliconflow.cn/v1",
        defaultModel = "Qwen/Qwen2.5-7B-Instruct",
        requiresApiKey = true,
        supportsVision = true,
        regionNote = "支持多种开源文本/视觉模型",
    ),
    LOCAL_OLLAMA(
        id = "LOCAL_OLLAMA",
        label = "本地 Ollama（127.0.0.1 免密钥）",
        defaultBaseUrl = "http://127.0.0.1:11434/v1",
        defaultModel = "qwen2.5:7b",
        requiresApiKey = false,
        supportsVision = true,
        regionNote = "纯本地模型，零云端数据上传",
    ),
    CUSTOM_OPENAI(
        id = "CUSTOM_OPENAI",
        label = "自定义 OpenAI 兼容预设",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultModel = "gpt-4o-mini",
        requiresApiKey = false,
        supportsVision = true,
        regionNote = "可填任意兼容 /v1/chat/completions 的端点",
    );

    companion object {
        fun fromId(id: String): AiProviderPreset =
            entries.firstOrNull { it.id == id } ?: DISABLED
    }
}

data class AiTranslationOutcome(
    val mode: String,
    val expression: String,
    val csv: String,
    val unitNote: String,
    val explanation: String,
    val verifiedResult: EvaluationResult?,
    val providerLabel: String,
)

object AiTranslatorEngine {

    private val SYSTEM_PROMPT = """
你是“JiCalc”高精度计算器的语义与公式转译助手。
严禁由你直接口算或编造最终数值结果！你的职责仅仅是把用户的口语需求或图片中的数学/物理/表格问题，拆解为标准表达式或 CSV 数据表，交给本地高精度引擎计算并验证。

请严格只输出一个 JSON 对象，不要包含额外解释，格式如下：
{
  "mode": "expression" | "table_csv" | "explanation",
  "expression": "纯数学或带单位表达式（例如 (3 kg + 200 g) to lb 或 28 / 380 * 100），若为表格或纯解释则留空字符串",
  "csv": "仅当用户输入或图片为多组二维数据表时填写 x,y 多行纯数字 CSV，否则留空",
  "unitNote": "涉及的单位/假设/歧义说明（如 92号油价按7.8元/L）",
  "explanation": "简明的建模步骤说明"
}

规则：
1. 表达式只使用标准运算符 + - * / ^ % ! 和常见函数 sin/cos/tan/ln/log10/sqrt/exp/abs/nCr/nPr，以及标准单位符号（m, km, cm, kg, g, lb, L, s, min, h, CNY, USD 等）。
2. 如需单位换算，使用 `<expr> to <targetUnit>` 形式，如 `(380 km / 28 L)` 或 `500 USD to CNY`。
3. 绝不在 expression 中写入等号后的估算结果。
""".trimIndent()

    suspend fun translateAndVerify(
        userPrompt: String,
        imageBase64Jpeg: String?,
        storedConfig: PresetPreferencesStore.StoredAiConfig,
        calcPreset: CalcPresetConfig,
        customUnits: List<UnitDef>,
    ): Result<AiTranslationOutcome> = withContext(Dispatchers.IO) {
        runCatching {
            val provider = AiProviderPreset.fromId(storedConfig.presetId)
            require(provider != AiProviderPreset.DISABLED) {
                "当前处于“关闭 AI（纯本地离线）”模式。请在上方先选择一个 AI 服务预设或配置本地 Ollama。"
            }
            val baseUrl = storedConfig.baseUrl.ifBlank { provider.defaultBaseUrl }.trimEnd('/')
            val model = storedConfig.model.ifBlank { provider.defaultModel }
            val apiKey = storedConfig.apiKey.trim()

            require(baseUrl.startsWith("https://") || baseUrl.startsWith("http://127.0.0.1") || baseUrl.startsWith("http://localhost")) {
                "为保障密钥与数据安全，远程接口仅支持 HTTPS（本地 Ollama 允许 127.0.0.1 / localhost）"
            }
            require(model.isNotBlank()) { "请填写模型名称" }
            if (provider.requiresApiKey && apiKey.isBlank()) {
                throw IllegalArgumentException("${provider.label} 需要填写 API Key，或切换为免密钥的本地 Ollama 预设")
            }
            if (imageBase64Jpeg != null && !provider.supportsVision) {
                throw IllegalArgumentException("当前预设 (${provider.label}) 默认不支持图片识题，请改用通义千问(qwen-vl)/硅基流动/本地视觉模型")
            }

            val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
            val payload = buildChatCompletionPayload(model, userPrompt, imageBase64Jpeg)

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 30_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer $apiKey")
                }
            }

            val (code, responseText) = try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                val statusCode = conn.responseCode
                val stream = if (statusCode in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.bufferedReader(Charsets.UTF_8)?.use(BufferedReader::readText) ?: ""
                statusCode to body
            } finally {
                conn.disconnect()
            }

            if (code !in 200..299) {
                val hint = when (code) {
                    401, 403 -> "鉴权失败 ($code)：请检查 API Key 是否正确或余额是否充足"
                    404 -> "接口地址或模型名无效 (404)：请检查 Base URL 与模型名称"
                    429 -> "请求过于频繁或配额受限 (429)"
                    else -> "AI 服务返回 HTTP $code"
                }
                throw IllegalStateException("$hint\n${responseText.take(240)}")
            }

            val root = JSONObject(responseText)
            val content = root.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            parseAiResponseJson(
                rawContent = content,
                calcPreset = calcPreset,
                customUnits = customUnits,
                providerLabel = "${provider.label} · $model"
            )
        }
    }

    private fun buildChatCompletionPayload(
        model: String,
        userPrompt: String,
        imageBase64Jpeg: String?,
    ): JSONObject {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))

        val userMsg = JSONObject().put("role", "user")
        if (imageBase64Jpeg == null) {
            userMsg.put("content", userPrompt)
        } else {
            val parts = JSONArray()
            parts.put(
                JSONObject().put("type", "text").put(
                    "text",
                    userPrompt.ifBlank { "请识别图片中的数学式、物理题或二维数据表格，转译为精确表达式或 CSV" }
                )
            )
            parts.put(
                JSONObject().put("type", "image_url").put(
                    "image_url",
                    JSONObject().put("url", "data:image/jpeg;base64,$imageBase64Jpeg")
                )
            )
            userMsg.put("content", parts)
        }
        messages.put(userMsg)

        return JSONObject()
            .put("model", model)
            .put("temperature", 0.1)
            .put("messages", messages)
    }

    fun parseAiResponseJson(
        rawContent: String,
        calcPreset: CalcPresetConfig,
        customUnits: List<UnitDef> = emptyList(),
        providerLabel: String = "AI 预设",
    ): AiTranslationOutcome {
        val jsonText = extractJsonObject(rawContent)
        val obj = runCatching { JSONObject(jsonText) }.getOrNull()
        if (obj == null) {
            return AiTranslationOutcome(
                mode = "explanation",
                expression = "",
                csv = "",
                unitNote = "非结构化返回",
                explanation = rawContent.trim(),
                verifiedResult = null,
                providerLabel = providerLabel,
            )
        }

        val mode = obj.optString("mode", "expression")
        val expr = obj.optString("expression", "").trim()
        val csv = obj.optString("csv", "").trim()
        val unitNote = obj.optString("unitNote", "").trim()
        val explanation = obj.optString("explanation", "").trim()

        val verified = if (expr.isNotBlank()) {
            ExpressionEngine.evaluate(
                rawInput = expr,
                preset = calcPreset,
                customUnits = customUnits,
            )
        } else null

        return AiTranslationOutcome(
            mode = mode,
            expression = expr,
            csv = csv,
            unitNote = unitNote,
            explanation = explanation,
            verifiedResult = verified,
            providerLabel = providerLabel,
        )
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        val fenced = Regex("""```(?:json)?\s*(\{[\s\S]*?\})\s*```""").find(trimmed)
        if (fenced != null) return fenced.groupValues[1]
        val firstBrace = trimmed.indexOf('{')
        val lastBrace = trimmed.lastIndexOf('}')
        return if (firstBrace in 0 until lastBrace) {
            trimmed.substring(firstBrace, lastBrace + 1)
        } else trimmed
    }
}
