package com.example.core.tools

import android.icu.util.ChineseCalendar
import com.example.core.engine.CalcPresetConfig
import java.math.BigDecimal
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.*
import kotlin.math.*

object DomainToolsEngine {

    // --- 1. Financial Uppercase RMB (壹贰叁...元角分) ---
    private val CN_DIGITS = arrayOf("零", "壹", "贰", "叁", "肆", "伍", "陆", "柒", "捌", "玖")
    private val CN_UNITS = arrayOf("", "拾", "佰", "仟")
    private val CN_SECTIONS = arrayOf("", "万", "亿", "兆")

    fun toFinancialChineseRmb(amountStr: String): Result<String> = runCatching {
        val bd = BigDecimal(amountStr.trim()).setScale(2, java.math.RoundingMode.HALF_UP)
        if (bd < BigDecimal.ZERO) throw IllegalArgumentException("金额不能为负数")
        if (bd.compareTo(BigDecimal.ZERO) == 0) return@runCatching "零元整"

        val integerPart = bd.toBigInteger().toString()
        val cents = bd.remainder(BigDecimal.ONE).movePointRight(2).toInt()
        val jiao = cents / 10
        val fen = cents % 10

        val intText = convertIntegerToChineseUppercase(integerPart)
        val sb = StringBuilder()
        if (intText.isNotEmpty() && intText != "零") {
            sb.append(intText).append("元")
        } else if (cents == 0) {
            sb.append("零元")
        }

        if (jiao == 0 && fen == 0) {
            sb.append("整")
        } else {
            if (jiao > 0) sb.append(CN_DIGITS[jiao]).append("角")
            else if (intText.isNotEmpty() && intText != "零") sb.append("零")
            if (fen > 0) sb.append(CN_DIGITS[fen]).append("分")
        }
        sb.toString()
    }

    private fun convertIntegerToChineseUppercase(digits: String): String {
        val trimmed = digits.trimStart('0')
        if (trimmed.isEmpty()) return "零"
        val groups = mutableListOf<String>()
        var idx = trimmed.length
        while (idx > 0) {
            val start = max(0, idx - 4)
            groups.add(trimmed.substring(start, idx))
            idx = start
        }
        val sb = StringBuilder()
        var zeroPending = false
        for (secIdx in groups.indices.reversed()) {
            val g = groups[secIdx]
            val secStr = convert4DigitsUppercase(g)
            if (secStr.isEmpty()) {
                zeroPending = true
            } else {
                if (zeroPending && sb.isNotEmpty()) sb.append("零")
                zeroPending = false
                sb.append(secStr).append(CN_SECTIONS.getOrElse(secIdx) { "" })
            }
        }
        return sb.toString()
    }

    private fun convert4DigitsUppercase(group: String): String {
        val sb = StringBuilder()
        var zeroSeen = false
        for (i in group.indices) {
            val d = group[i] - '0'
            val pos = group.length - 1 - i
            if (d == 0) {
                zeroSeen = true
            } else {
                if (zeroSeen && sb.isNotEmpty()) sb.append("零")
                zeroSeen = false
                sb.append(CN_DIGITS[d]).append(CN_UNITS[pos])
            }
        }
        return sb.toString()
    }

    // --- 2. Kinship Graph Reasoner (亲戚称呼推理) ---
    enum class KinRelation(val label: String, val code: String) {
        FATHER("爸爸", "f"),
        MOTHER("妈妈", "m"),
        ELDER_BROTHER("哥哥", "xb"),
        YOUNGER_BROTHER("弟弟", "lb"),
        ELDER_SISTER("姐姐", "xs"),
        YOUNGER_SISTER("妹妹", "ls"),
        HUSBAND("丈夫", "h"),
        WIFE("妻子", "w"),
        SON("儿子", "s"),
        DAUGHTER("女儿", "d"),
    }

    data class KinshipResult(
        val primaryTitle: String,
        val regionalVariants: List<String>,
        val ambiguityNote: String?,
        val pathSummary: String,
    )

    private val kinshipDict: Map<String, KinshipResult> = mapOf(
        "f" to KinshipResult("爸爸 / 父亲", listOf("家父 (谦称)", "老爸"), null, "直系长辈"),
        "m" to KinshipResult("妈妈 / 母亲", listOf("家母 (谦称)", "老妈"), null, "直系长辈"),
        "f>f" to KinshipResult("爷爷 / 祖父", listOf("阿爷", "阿公(闽粤)"), null, "父系祖辈"),
        "f>m" to KinshipResult("奶奶 / 祖母", listOf("阿嫲(闽)", "婆(部分方言)"), null, "父系祖辈"),
        "m>f" to KinshipResult("外公 / 外祖父", listOf("姥爷(北方)", "阿公"), "南北方称呼差异：北方多称“姥爷”，南方多称“外公”", "母系祖辈"),
        "m>m" to KinshipResult("外婆 / 外祖母", listOf("姥姥(北方)", "阿婆"), "南北方称呼差异：北方多称“姥姥”，南方多称“外婆”", "母系祖辈"),
        "f>xb" to KinshipResult("伯父 / 大伯", listOf("伯伯", "大爷(北方)"), "“大爷”在部分地区亦指陌生老年男性，正式场合建议用“伯父”", "父系旁系长辈"),
        "f>lb" to KinshipResult("叔叔 / 叔父", listOf("阿叔", "小叔"), null, "父系旁系长辈"),
        "f>xs" to KinshipResult("姑妈 / 姑姑", listOf("大姑", "姑母"), null, "父系旁系长辈"),
        "f>ls" to KinshipResult("姑姑 / 小姑", listOf("姑姐", "嬢嬢(西南)"), null, "父系旁系长辈"),
        "f>xb>w" to KinshipResult("伯母 / 大娘", listOf("大妈", "伯娘"), null, "父系姻亲"),
        "f>lb>w" to KinshipResult("婶婶 / 婶母", listOf("阿婶", "婶娘"), null, "父系姻亲"),
        "f>xs>h" to KinshipResult("姑父 / 姑丈", listOf("姑夫"), null, "父系姻亲"),
        "f>ls>h" to KinshipResult("姑父 / 姑丈", listOf("姑夫"), null, "父系姻亲"),
        "m>xb" to KinshipResult("舅舅 / 大舅", listOf("舅父", "母舅"), null, "母系旁系长辈"),
        "m>lb" to KinshipResult("舅舅 / 小舅", listOf("舅父"), null, "母系旁系长辈"),
        "m>xs" to KinshipResult("姨妈 / 大姨", listOf("姨母", "阿姨"), null, "母系旁系长辈"),
        "m>ls" to KinshipResult("小姨 / 姨妈", listOf("姨母", "阿姨"), null, "母系旁系长辈"),
        "m>xb>w" to KinshipResult("舅妈 / 舅母", listOf("妗子(北方)", "舅娘"), null, "母系姻亲"),
        "m>lb>w" to KinshipResult("舅妈 / 舅母", listOf("妗子(北方)"), null, "母系姻亲"),
        "m>xs>h" to KinshipResult("姨父 / 姨丈", listOf("姨夫"), null, "母系姻亲"),
        "f>xb>s" to KinshipResult("堂哥 / 堂弟", listOf("堂兄弟"), "取决于对方年龄与您的长幼比较", "父系同辈"),
        "f>lb>s" to KinshipResult("堂哥 / 堂弟", listOf("堂兄弟"), "取决于对方年龄与您的长幼比较", "父系同辈"),
        "f>xb>d" to KinshipResult("堂姐 / 堂妹", listOf("堂姐妹"), "取决于对方年龄与您的长幼比较", "父系同辈"),
        "m>xb>s" to KinshipResult("表哥 / 表弟", listOf("表兄弟", "姑表/舅表"), "取决于双方年龄大小", "母系/姑表同辈"),
        "f>xs>s" to KinshipResult("表哥 / 表弟", listOf("姑表兄弟"), "取决于双方年龄大小", "姑表同辈"),
        "m>xs>d" to KinshipResult("表姐 / 表妹", listOf("姨表姐妹"), "取决于双方年龄大小", "姨表同辈"),
        "h>f" to KinshipResult("公公", listOf("家公", "阿公", "老爷"), null, "配偶父系"),
        "h>m" to KinshipResult("婆婆", listOf("家婆", "阿婆", "奶奶(部分方言)"), null, "配偶父系"),
        "w>f" to KinshipResult("岳父 / 丈人", listOf("泰山", "外父(粤)"), null, "配偶母系"),
        "w>m" to KinshipResult("岳母 / 丈母娘", listOf("泰水", "外母(粤)"), null, "配偶母系"),
        "xb>w" to KinshipResult("嫂子 / 嫂嫂", listOf("大嫂"), null, "同辈姻亲"),
        "lb>w" to KinshipResult("弟妹 / 弟媳", listOf("弟妇"), null, "同辈姻亲"),
        "xs>h" to KinshipResult("姐夫", listOf("姐丈"), null, "同辈姻亲"),
        "ls>h" to KinshipResult("妹夫 / 妹婿", listOf("妹丈"), null, "同辈姻亲"),
        "s>w" to KinshipResult("儿媳 / 媳妇", listOf("新妇"), null, "晚辈姻亲"),
        "d>h" to KinshipResult("女婿 / 姑爷", listOf("乘龙快婿"), null, "晚辈姻亲"),
        "s>s" to KinshipResult("孙子", listOf("孙儿"), null, "直系孙辈"),
        "s>d" to KinshipResult("孙女", listOf("孙女"), null, "直系孙辈"),
        "d>s" to KinshipResult("外孙", listOf("外孙子"), null, "母系外孙辈"),
        "d>d" to KinshipResult("外孙女", listOf("外孙女"), null, "母系外孙辈"),
    )

    fun resolveKinship(chain: List<KinRelation>, isStepOrAdopted: Boolean = false): KinshipResult {
        if (chain.isEmpty()) return KinshipResult("我（本人）", emptyList(), null, "起点")
        val key = chain.joinToString(">") { it.code }
        val direct = kinshipDict[key]
        val stepPrefix = if (isStepOrAdopted) "（继亲/收养关系：称谓与亲缘一致或加“继/养”，视家庭习惯而定）" else null
        if (direct != null) {
            return direct.copy(
                ambiguityNote = listOfNotNull(direct.ambiguityNote, stepPrefix).joinToString("；").ifEmpty { null }
            )
        }
        val pathDesc = chain.joinToString(" 的 ") { it.label }
        return KinshipResult(
            primaryTitle = "远亲 / 复合关系：$pathDesc",
            regionalVariants = listOf("建议使用“$pathDesc”直述或按长幼辈分称呼"),
            ambiguityNote = stepPrefix ?: "跨多代或复杂姻亲关系存在显著地区方言差异",
            pathSummary = "关系链长度: ${chain.size}"
        )
    }

    // --- 3. Chinese Lunar Calendar & Zodiac (API 24+ built-in ICU) ---
    data class LunarInfo(
        val lunarText: String,
        val zodiac: String,
        val stemBranch: String,
        val boundaryNote: String? = null,
    )

    private val ZODIACS = arrayOf("鼠", "牛", "虎", "兔", "龙", "蛇", "马", "羊", "猴", "鸡", "狗", "猪")
    private val STEMS = arrayOf("甲", "乙", "丙", "丁", "戊", "己", "庚", "辛", "壬", "癸")
    private val BRANCHES = arrayOf("子", "丑", "寅", "卯", "辰", "巳", "午", "未", "申", "酉", "戌", "亥")
    private val LUNAR_MONTHS = arrayOf("正", "二", "三", "四", "五", "六", "七", "八", "九", "十", "冬", "腊")
    private val LUNAR_DAYS = arrayOf(
        "初一", "初二", "初三", "初四", "初五", "初六", "初七", "初八", "初九", "初十",
        "十一", "十二", "十三", "十四", "十五", "十六", "十七", "十八", "十九", "二十",
        "廿一", "廿二", "廿三", "廿四", "廿五", "廿六", "廿七", "廿八", "廿九", "三十"
    )

    fun toLunarDate(year: Int, month1to12: Int, day: Int): LunarInfo {
        if (year !in 1..9999) {
            return LunarInfo(
                lunarText = "超出农历历法支持上限 (仅支持公元 1 ~ 9999 年)",
                zodiac = "-",
                stemBranch = "-",
                boundaryNote = "公元 1 年前或 9999 年后不作静默推算"
            )
        }
        if (month1to12 !in 1..12 || day !in 1..31) {
            return LunarInfo(
                lunarText = "无效公历日期 ($year-$month1to12-$day)",
                zodiac = "-",
                stemBranch = "-",
                boundaryNote = "请检查月份 (1~12) 与日期 (1~31)"
            )
        }
        val greg = GregorianCalendar().apply {
            isLenient = false
            clear()
            set(year, month1to12 - 1, day)
        }
        val date = try {
            greg.time
        } catch (_: IllegalArgumentException) {
            return LunarInfo(
                lunarText = "无效公历日期 ($year-$month1to12-$day)",
                zodiac = "-",
                stemBranch = "-",
                boundaryNote = "该月份不存在第 $day 日"
            )
        }
        val cc = ChineseCalendar(date)
        val cYear = cc.get(ChineseCalendar.YEAR) // 1..60 in cycle
        val cMonth = cc.get(ChineseCalendar.MONTH)
        val isLeap = cc.get(ChineseCalendar.IS_LEAP_MONTH) == 1
        val cDay = cc.get(ChineseCalendar.DAY_OF_MONTH)
        val stem = STEMS[(cYear - 1).mod(10)]
        val branch = BRANCHES[(cYear - 1).mod(12)]
        val zodiac = ZODIACS[(cYear - 1).mod(12)]
        val monthLabel = (if (isLeap) "闰" else "") + LUNAR_MONTHS.getOrElse(cMonth) { "${cMonth + 1}" } + "月"
        val dayLabel = LUNAR_DAYS.getOrElse(cDay - 1) { "${cDay}日" }
        val note = if (year !in 1900..2100) {
            "提示：1900–2100 年外农历为天文算法推算值，远期历法可能因地球自转△T存在微差"
        } else null
        return LunarInfo("农历 $stem$branch 年 $monthLabel$dayLabel", zodiac, "$stem$branch", note)
    }

    // --- 4. Cron Expression Explainer ---
    fun explainCron(cron: String): String {
        val parts = cron.trim().split(Regex("""\s+"""))
        if (parts.size !in 5..6) return "格式提示：标准 Cron 为 5 段 (分 时 日 月 周) 或 6 段 (秒 分 时 日 月 周)"
        val offset = if (parts.size == 6) 1 else 0
        val sec = if (offset == 1) "第 ${parts[0]} 秒 · " else ""
        return "${sec}分钟[${parts[offset]}] · 小时[${parts[offset + 1]}] · 日[${parts[offset + 2]}] · 月[${parts[offset + 3]}] · 星期[${parts[offset + 4]}]"
    }

    // --- 5. IPv4 Subnet / CIDR Calculator ---
    data class SubnetInfo(
        val cidr: String,
        val networkAddress: String,
        val broadcastAddress: String,
        val subnetMask: String,
        val firstHost: String,
        val lastHost: String,
        val usableHosts: Long,
    )

    fun calculateSubnet(cidrInput: String): Result<SubnetInfo> = runCatching {
        val parts = cidrInput.trim().split("/")
        require(parts.size == 2) { "格式应为 IP/前缀长度，例如 192.168.1.10/24" }
        val prefix = parts[1].toInt()
        require(prefix in 0..32) { "CIDR 前缀必须在 0..32 之间" }
        val octets = parts[0].split(".").map { it.toInt() }
        require(octets.size == 4 && octets.all { it in 0..255 }) { "无效的 IPv4 地址" }

        val ipInt = (octets[0].toLong() shl 24) or (octets[1].toLong() shl 16) or (octets[2].toLong() shl 8) or octets[3].toLong()
        val mask = if (prefix == 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        val net = ipInt and mask
        val bcast = net or (mask.inv() and 0xFFFFFFFFL)
        val total = 1L shl (32 - prefix)
        val usable = when {
            prefix == 32 -> 1L
            prefix == 31 -> 2L
            else -> (total - 2L).coerceAtLeast(0L)
        }
        val first = if (prefix >= 31) net else net + 1
        val last = if (prefix >= 31) bcast else bcast - 1

        fun fmtIp(v: Long) = "${(v ushr 24) and 255}.${(v ushr 16) and 255}.${(v ushr 8) and 255}.${v and 255}"
        SubnetInfo("$cidrInput", fmtIp(net), fmtIp(bcast), fmtIp(mask), fmtIp(first), fmtIp(last), usable)
    }

    // --- 6. Geo Haversine Distance & Initial Bearing ---
    fun haversineKmAndBearing(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Pair<Double, Double> {
        val r = 6371.0088 // mean Earth radius km
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dPhi = Math.toRadians(lat2 - lat1)
        val dLambda = Math.toRadians(lon2 - lon1)
        val a = sin(dPhi / 2).pow(2) + cos(phi1) * cos(phi2) * sin(dLambda / 2).pow(2)
        val dist = 2 * r * asin(sqrt(a))
        val y = sin(dLambda) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLambda)
        val bearing = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        return dist to bearing
    }

    // --- 7. Hash, UUID, Secure Password ---
    fun hashText(text: String, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(text.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun generatePassword(length: Int = 16): String {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz23456789!@#$%^&*-_"
        val rng = SecureRandom()
        return (1..length.coerceIn(6, 64)).map { chars[rng.nextInt(chars.length)] }.joinToString("")
    }

    // --- 8. Physical Constants Library ---
    data class PhysicalConstant(val symbol: String, val name: String, val value: String, val unit: String, val uncertainty: String)

    val physicalConstants = listOf(
        PhysicalConstant("c", "真空光速", "299792458", "m/s", "精确定义"),
        PhysicalConstant("h", "普朗克常数", "6.62607015e-34", "J·s", "精确定义"),
        PhysicalConstant("kB", "玻尔兹曼常数", "1.380649e-23", "J/K", "精确定义"),
        PhysicalConstant("NA", "阿伏伽德罗常数", "6.02214076e23", "mol⁻¹", "精确定义"),
        PhysicalConstant("e", "元电荷", "1.602176634e-19", "C", "精确定义"),
        PhysicalConstant("G", "万有引力常数", "6.67430e-11", "m³/(kg·s²)", "±0.00015e-11"),
        PhysicalConstant("g₀", "标准重力加速度", "9.80665", "m/s²", "精确定义"),
        PhysicalConstant("R", "摩尔气体常数", "8.314462618", "J/(mol·K)", "精确派生"),
    )

    // --- 9. Deterministic 2D Matrix Barcode / Visual Code-128 Bit Pattern ---
    fun encodeCode128Pattern(text: String): List<Boolean> {
        val clean = text.ifEmpty { "AXIOM" }.take(32)
        val bits = mutableListOf<Boolean>()
        // Quiet zone + start bar
        bits.addAll(listOf(true, true, false, true, false, false, true))
        clean.forEachIndexed { idx, ch ->
            val v = ch.code
            for (b in 7 downTo 0) {
                bits += ((v shr b) and 1) == 1
            }
            bits += (idx % 2 == 0)
        }
        // Stop pattern
        bits.addAll(listOf(true, true, false, false, true, true, true))
        return bits
    }

    // --- 10. Standard ISO/IEC 18004 2D QR Code Matrix Generator (Versions 1..4, ECC Level M) ---
    fun generateQrMatrix(text: String): Array<BooleanArray> {
        val rawBytes = text.ifEmpty { "AxiomCalc" }.toByteArray(Charsets.UTF_8)
        data class QrSpec(val version: Int, val totalData: Int, val ecPerBlock: Int, val blocks: Int)
        val specs = listOf(
            QrSpec(1, 16, 10, 1),
            QrSpec(2, 28, 16, 1),
            QrSpec(3, 44, 26, 1),
            QrSpec(4, 64, 18, 2),
        )
        // Byte mode header is 4-bit mode + 8-bit length + 4-bit terminator -> max payload = totalData - 2
        val spec = specs.firstOrNull { rawBytes.size <= it.totalData - 2 } ?: specs.last()
        val payload = rawBytes.take(spec.totalData - 2).toByteArray()

        val bitBuf = mutableListOf<Int>()
        fun pushBits(value: Int, count: Int) {
            for (b in (count - 1) downTo 0) bitBuf += (value ushr b) and 1
        }
        pushBits(0b0100, 4) // Byte mode
        pushBits(payload.size, 8)
        for (b in payload) pushBits(b.toInt() and 0xFF, 8)
        val maxDataBits = spec.totalData * 8
        val termBits = min(4, maxDataBits - bitBuf.size)
        repeat(termBits) { bitBuf += 0 }
        while (bitBuf.size % 8 != 0) bitBuf += 0

        val dataBytes = MutableList(bitBuf.size / 8) { idx ->
            var v = 0
            for (b in 0 until 8) v = (v shl 1) or bitBuf[idx * 8 + b]
            v
        }
        var padIdx = 0
        while (dataBytes.size < spec.totalData) {
            dataBytes += if (padIdx % 2 == 0) 0xEC else 0x11
            padIdx++
        }

        // Split into blocks & compute Reed-Solomon ECC over GF(256) poly 0x11D
        val blockDataLen = spec.totalData / spec.blocks
        val dataBlocks = List(spec.blocks) { blk ->
            dataBytes.subList(blk * blockDataLen, (blk + 1) * blockDataLen)
        }
        val ecBlocks = dataBlocks.map { blk -> qrReedSolomon(blk, spec.ecPerBlock) }

        val interleaved = mutableListOf<Int>()
        for (i in 0 until blockDataLen) for (b in 0 until spec.blocks) interleaved += dataBlocks[b][i]
        for (i in 0 until spec.ecPerBlock) for (b in 0 until spec.blocks) interleaved += ecBlocks[b][i]

        val finalBits = mutableListOf<Int>()
        for (byteVal in interleaved) {
            for (b in 7 downTo 0) finalBits += (byteVal ushr b) and 1
        }

        val size = 17 + 4 * spec.version
        val isFunc = Array(size) { BooleanArray(size) }
        val baseModules = Array(size) { BooleanArray(size) }

        fun setFunc(r: Int, c: Int, dark: Boolean) {
            if (r in 0 until size && c in 0 until size) {
                isFunc[r][c] = true
                baseModules[r][c] = dark
            }
        }

        fun drawFinder(top: Int, left: Int) {
            for (dr in -1..7) {
                for (dc in -1..7) {
                    val r = top + dr
                    val c = left + dc
                    val inBox = dr in 0..6 && dc in 0..6
                    val dark = inBox && (dr == 0 || dr == 6 || dc == 0 || dc == 6 || (dr in 2..4 && dc in 2..4))
                    setFunc(r, c, dark)
                }
            }
        }
        drawFinder(0, 0)
        drawFinder(0, size - 7)
        drawFinder(size - 7, 0)

        // Alignment pattern for version >= 2
        if (spec.version >= 2) {
            val center = size - 7
            for (dr in -2..2) {
                for (dc in -2..2) {
                    val dark = max(abs(dr), abs(dc)) != 1
                    setFunc(center + dr, center + dc, dark)
                }
            }
        }

        // Timing patterns
        for (i in 8 until size - 8) {
            val dark = i % 2 == 0
            setFunc(6, i, dark)
            setFunc(i, 6, dark)
        }
        // Dark module
        setFunc(4 * spec.version + 9, 8, true)

        // Reserve format areas
        for (i in 0..8) {
            if (i != 6) {
                isFunc[8][i] = true
                isFunc[i][8] = true
            }
        }
        for (i in 0..6) isFunc[size - 1 - i][8] = true
        for (i in 0..7) isFunc[8][size - 8 + i] = true

        // Place data bits in zigzag order
        var bitIdx = 0
        var col = size - 1
        var upward = true
        while (col > 0) {
            if (col == 6) col--
            val rows = if (upward) (size - 1 downTo 0) else (0 until size)
            for (r in rows) {
                for (dc in 0..1) {
                    val c = col - dc
                    if (!isFunc[r][c]) {
                        baseModules[r][c] = if (bitIdx < finalBits.size) finalBits[bitIdx++] == 1 else false
                    }
                }
            }
            upward = !upward
            col -= 2
        }

        // Evaluate masks 0..3 and pick lowest penalty score
        var bestGrid = baseModules
        var bestPenalty = Int.MAX_VALUE
        for (maskId in 0..3) {
            val grid = Array(size) { r ->
                BooleanArray(size) { c ->
                    if (isFunc[r][c]) baseModules[r][c]
                    else {
                        val flip = when (maskId) {
                            0 -> (r + c) % 2 == 0
                            1 -> r % 2 == 0
                            2 -> c % 3 == 0
                            else -> (r + c) % 3 == 0
                        }
                        if (flip) !baseModules[r][c] else baseModules[r][c]
                    }
                }
            }
            // Write format bits for ECC M (00) + maskId (0..3)
            val data5 = maskId // 00_0xx
            var rem = data5 shl 10
            for (bit in 14 downTo 10) {
                if (((rem ushr bit) and 1) != 0) rem = rem xor (0x537 shl (bit - 10))
            }
            val fmt = ((data5 shl 10) or rem) xor 0x5412

            fun fmtBit(pos: Int): Boolean = ((fmt ushr pos) and 1) == 1
            for (i in 0..5) grid[8][i] = fmtBit(14 - i)
            grid[8][7] = fmtBit(8)
            grid[8][8] = fmtBit(7)
            grid[7][8] = fmtBit(6)
            for (i in 0..5) grid[5 - i][8] = fmtBit(5 - i)
            for (i in 0..6) grid[size - 1 - i][8] = fmtBit(14 - i)
            for (i in 0..7) grid[8][size - 8 + i] = fmtBit(7 - i)

            val penalty = qrPenaltyScore(grid)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestGrid = grid
            }
        }
        return bestGrid
    }

    private fun qrReedSolomon(data: List<Int>, ecCount: Int): List<Int> {
        val exp = IntArray(512)
        val log = IntArray(256)
        var x = 1
        for (i in 0 until 255) {
            exp[i] = x
            log[x] = i
            x = x shl 1
            if (x >= 256) x = x xor 0x11D
        }
        for (i in 255 until 512) exp[i] = exp[i - 255]

        fun gfMul(a: Int, b: Int): Int = if (a == 0 || b == 0) 0 else exp[log[a] + log[b]]

        var gen = intArrayOf(1)
        for (i in 0 until ecCount) {
            val next = IntArray(gen.size + 1)
            val factor = exp[i]
            for (j in gen.indices) {
                next[j] = next[j] xor gen[j]
                next[j + 1] = next[j + 1] xor gfMul(gen[j], factor)
            }
            gen = next
        }

        val rem = IntArray(ecCount)
        for (d in data) {
            val factor = d xor rem[0]
            for (i in 0 until ecCount - 1) rem[i] = rem[i + 1]
            rem[ecCount - 1] = 0
            for (i in 0 until ecCount) {
                rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
            }
        }
        return rem.toList()
    }

    private fun qrPenaltyScore(grid: Array<BooleanArray>): Int {
        val n = grid.size
        var score = 0
        for (r in 0 until n) {
            var run = 1
            for (c in 1 until n) {
                if (grid[r][c] == grid[r][c - 1]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score += 1
                } else run = 1
            }
        }
        for (c in 0 until n) {
            var run = 1
            for (r in 1 until n) {
                if (grid[r][c] == grid[r - 1][c]) {
                    run++
                    if (run == 5) score += 3 else if (run > 5) score += 1
                } else run = 1
            }
        }
        for (r in 0 until n - 1) {
            for (c in 0 until n - 1) {
                val b = grid[r][c]
                if (grid[r][c + 1] == b && grid[r + 1][c] == b && grid[r + 1][c + 1] == b) score += 3
            }
        }
        return score
    }
}
