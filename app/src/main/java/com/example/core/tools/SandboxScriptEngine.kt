package com.example.core.tools

import com.example.core.engine.CalcPresetConfig
import com.example.core.engine.ExpressionEngine
import com.example.core.engine.EvaluationResult
import com.example.core.engine.Quantity
import java.math.BigDecimal

data class ScriptExecutionLog(
    val outputs: List<String>,
    val auditTrail: List<String>,
    val error: String? = null,
)

/**
 * Pure math sandboxed batch script interpreter.
 * Strictly isolated: no file I/O, no network, no reflection, bounded loop iterations (max 2000).
 */
object SandboxScriptEngine {

    private const val MAX_STEPS = 2000

    fun execute(script: String, preset: CalcPresetConfig): ScriptExecutionLog {
        val lines = script.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("//") }
        val vars = mutableMapOf<String, Quantity>()
        val outputs = mutableListOf<String>()
        val audit = mutableListOf(
            "沙箱权限：纯数学计算（禁止网络/文件系统/系统调用）",
            "使用预设：${preset.provenanceSummary()}"
        )
        var stepCounter = 0

        try {
            var idx = 0
            while (idx < lines.size) {
                if (++stepCounter > MAX_STEPS) throw IllegalStateException("超出安全步数上限 ($MAX_STEPS 步)，已中止以防死循环")
                val line = lines[idx]

                when {
                    line.startsWith("for ") -> {
                        // Syntax: for i in 1..10 { ... } or single line until "end"
                        val m = Regex("""^for\s+([a-zA-Z_]\w*)\s+in\s+(-?\d+)\.\.(-?\d+)$""").matchEntire(line)
                            ?: throw IllegalArgumentException("第 ${idx + 1} 行循环语法错误，示例：for i in 1..5")
                        val varName = m.groupValues[1]
                        val start = m.groupValues[2].toInt()
                        val end = m.groupValues[3].toInt()
                        val endIdx = findMatchingEnd(lines, idx + 1)
                        val body = lines.subList(idx + 1, endIdx)
                        val range = if (start <= end) start..end else start downTo end
                        for (v in range) {
                            if (++stepCounter > MAX_STEPS) throw IllegalStateException("循环迭代超出安全上限 ($MAX_STEPS)")
                            vars[varName] = Quantity(BigDecimal(v))
                            for (bLine in body) {
                                runSingleLine(bLine, vars, preset, outputs, audit)
                            }
                        }
                        idx = endIdx + 1
                    }
                    line == "end" -> idx++
                    else -> {
                        runSingleLine(line, vars, preset, outputs, audit)
                        idx++
                    }
                }
            }
            return ScriptExecutionLog(outputs, audit, null)
        } catch (e: Exception) {
            return ScriptExecutionLog(outputs, audit, e.message ?: "脚本执行失败")
        }
    }

    private fun findMatchingEnd(lines: List<String>, fromIdx: Int): Int {
        var depth = 1
        for (i in fromIdx until lines.size) {
            if (lines[i].startsWith("for ")) depth++
            else if (lines[i] == "end") {
                depth--
                if (depth == 0) return i
            }
        }
        throw IllegalArgumentException("for 循环缺少对应的 'end'")
    }

    private fun runSingleLine(
        line: String,
        vars: MutableMap<String, Quantity>,
        preset: CalcPresetConfig,
        outputs: MutableList<String>,
        audit: MutableList<String>,
    ) {
        if (line.startsWith("print ")) {
            val expr = line.removePrefix("print ").trim()
            val res = evalOrThrow(expr, vars, preset)
            outputs += "$expr = ${res.formatted.primaryText}"
            return
        }
        val assignMatch = Regex("""^([a-zA-Z_]\w*)\s*=\s*(.+)$""").matchEntire(line)
        if (assignMatch != null) {
            val name = assignMatch.groupValues[1]
            val expr = assignMatch.groupValues[2]
            val res = evalOrThrow(expr, vars, preset)
            vars[name] = res.quantity
            audit += "赋值 $name = ${res.formatted.primaryText}"
        } else {
            val res = evalOrThrow(line, vars, preset)
            outputs += "$line = ${res.formatted.primaryText}"
        }
    }

    private fun evalOrThrow(expr: String, vars: Map<String, Quantity>, preset: CalcPresetConfig): EvaluationResult.Success {
        return when (val r = ExpressionEngine.evaluate(expr, preset, variables = vars)) {
            is EvaluationResult.Success -> r
            is EvaluationResult.Error -> throw IllegalArgumentException("$expr -> ${r.message}")
        }
    }
}
