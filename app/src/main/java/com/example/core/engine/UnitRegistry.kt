package com.example.core.engine

import java.math.BigDecimal
import java.math.MathContext

enum class UnitNamespace(val label: String) {
    PHYSICAL_SI("物理 / SI"),
    BINARY_PREFIX("二进制前缀"),
    CHINESE_LARGE("中国传统大数 (至极)"),
    CHINESE_SMALL("中国传统小数 (至漠)"),
    CHINESE_TRADITIONAL_MEASURE("传统度量衡"),
    GAME_SUFFIX("游戏大数预设"),
    ASTRONOMY("天文与物理"),
    FINANCIAL("金融货币"),
    LIFE("生活与工程"),
    CUSTOM("自定义单位"),
}

data class UnitDef(
    val id: String,
    val symbol: String,
    val nameZh: String,
    val aliases: List<String>,
    val dimension: Dimension,
    val factorToBase: BigDecimal,
    val offsetToBase: BigDecimal = BigDecimal.ZERO,
    val namespace: UnitNamespace,
    val isAmbiguous: Boolean = false,
    val isGameScale: Boolean = false,
    val isApproximate: Boolean = false,
    val sourceNote: String = "SI / 国际标准",
) {
    fun toBase(value: BigDecimal, mc: MathContext): BigDecimal =
        value.multiply(factorToBase, mc).add(offsetToBase, mc)

    fun fromBase(baseValue: BigDecimal, mc: MathContext): BigDecimal =
        baseValue.subtract(offsetToBase, mc).divide(factorToBase, mc)
}

data class NumeralUnit(
    val symbol: String,
    val exponent: Int,
    val description: String,
)

object UnitRegistry {

    /**
     * Traditional Chinese large numerals strictly capped at 极 (10^48).
     * NO Buddhist large numerals are built in.
     */
    fun traditionalLargeNumerals(zhao: ZhaoDefinition): List<NumeralUnit> = listOf(
        NumeralUnit("万", 4, "10⁴"),
        NumeralUnit("亿", 8, "10⁸"),
        NumeralUnit("兆", zhao.exponent, if (zhao == ZhaoDefinition.WANJIN_1E12) "10¹² (传统万进)" else "10⁶ (现代)"),
        NumeralUnit("京", 16, "10¹⁶"),
        NumeralUnit("垓", 20, "10²⁰"),
        NumeralUnit("秭", 24, "10²⁴"),
        NumeralUnit("穰", 28, "10²⁸"),
        NumeralUnit("沟", 32, "10³²"),
        NumeralUnit("涧", 36, "10³⁶"),
        NumeralUnit("正", 40, "10⁴⁰"),
        NumeralUnit("载", 44, "10⁴⁴"),
        NumeralUnit("极", 48, "10⁴⁸ (传统上限)"),
    )

    /**
     * Traditional Chinese small numerals strictly capped at 漠 (10^-12).
     * Late extensions (模糊/逡巡/须臾) are excluded unless explicitly enabled.
     */
    fun traditionalSmallNumerals(includeLateExtensions: Boolean = false): List<NumeralUnit> {
        val core = listOf(
            NumeralUnit("分", -1, "10⁻¹"),
            NumeralUnit("厘", -2, "10⁻²"),
            NumeralUnit("毫", -3, "10⁻³"),
            NumeralUnit("丝", -4, "10⁻⁴"),
            NumeralUnit("忽", -5, "10⁻⁵"),
            NumeralUnit("微", -6, "10⁻⁶"),
            NumeralUnit("纤", -7, "10⁻⁷"),
            NumeralUnit("沙", -8, "10⁻⁸"),
            NumeralUnit("尘", -9, "10⁻⁹"),
            NumeralUnit("埃", -10, "10⁻¹⁰"),
            NumeralUnit("渺", -11, "10⁻¹¹"),
            NumeralUnit("漠", -12, "10⁻¹² (传统下限)"),
        )
        return if (!includeLateExtensions) {
            core
        } else {
            core + listOf(
                NumeralUnit("模糊", -13, "10⁻¹³ (后期扩展)"),
                NumeralUnit("逡巡", -14, "10⁻¹⁴ (后期扩展)"),
                NumeralUnit("须臾", -15, "10⁻¹⁵ (后期扩展)"),
            )
        }
    }

    private fun pow10(exp: Int): BigDecimal =
        if (exp >= 0) BigDecimal.TEN.pow(exp) else BigDecimal.ONE.divide(BigDecimal.TEN.pow(-exp))

    private val baseUnits: List<UnitDef> = listOf(
        // Length (Base: m)
        UnitDef("m", "m", "米", listOf("米", "公尺", "meter", "meters"), Dimension.LENGTH, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("km", "km", "千米", listOf("千米", "公里", "kilometer", "kilometers"), Dimension.LENGTH, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("dm", "dm", "分米", listOf("分米"), Dimension.LENGTH, BigDecimal("0.1"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("cm", "cm", "厘米", listOf("厘米", "公分"), Dimension.LENGTH, BigDecimal("0.01"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mm", "mm", "毫米", listOf("毫米"), Dimension.LENGTH, BigDecimal("0.001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("um", "μm", "微米", listOf("微米", "um"), Dimension.LENGTH, BigDecimal("0.000001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("nm", "nm", "纳米", listOf("纳米"), Dimension.LENGTH, BigDecimal("0.000000001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mi", "mi", "英里", listOf("英里", "mile", "miles"), Dimension.LENGTH, BigDecimal("1609.344"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("yd", "yd", "码", listOf("码", "yard"), Dimension.LENGTH, BigDecimal("0.9144"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("ft", "ft", "英尺", listOf("英尺", "foot", "feet"), Dimension.LENGTH, BigDecimal("0.3048"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("in", "in", "英寸", listOf("英寸", "inch", "inches"), Dimension.LENGTH, BigDecimal("0.0254"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("chi", "尺", "市尺", listOf("尺", "市尺"), Dimension.LENGTH, BigDecimal("0.333333333333333333333333"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "市制 1尺 = 1/3 m"),
        UnitDef("zhang", "丈", "市丈", listOf("丈", "市丈"), Dimension.LENGTH, BigDecimal("3.333333333333333333333333"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "市制 1丈 = 10尺"),
        UnitDef("au", "AU", "天文单位", listOf("au", "天文单位"), Dimension.LENGTH, BigDecimal("149597870700"), namespace = UnitNamespace.ASTRONOMY, sourceNote = "IAU 2012 精确定义"),
        UnitDef("ly", "ly", "光年", listOf("光年", "lightyear"), Dimension.LENGTH, BigDecimal("9460730472580800"), namespace = UnitNamespace.ASTRONOMY, sourceNote = "IAU 儒略年光程"),
        UnitDef("pc", "pc", "秒差距", listOf("秒差距", "parsec"), Dimension.LENGTH, BigDecimal("30856775814913673"), namespace = UnitNamespace.ASTRONOMY, sourceNote = "IAU 2015"),

        // Area (Base: m²)
        UnitDef("m2", "m²", "平方米", listOf("平方米", "平米", "m^2"), Dimension.AREA, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("km2", "km²", "平方公里", listOf("平方公里", "平方千米", "km^2"), Dimension.AREA, BigDecimal("1000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("cm2", "cm²", "平方厘米", listOf("平方厘米", "cm^2"), Dimension.AREA, BigDecimal("0.0001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("ha", "ha", "公顷", listOf("公顷", "hectare"), Dimension.AREA, BigDecimal("10000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mu", "亩", "市亩", listOf("亩", "市亩"), Dimension.AREA, BigDecimal("666.6666666666666666666667"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "1亩 = 2000/3 m²"),

        // Volume (Base: m³)
        UnitDef("m3", "m³", "立方米", listOf("立方米", "方", "m^3"), Dimension.VOLUME, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("L", "L", "升", listOf("升", "liter", "liters", "l"), Dimension.VOLUME, BigDecimal("0.001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mL", "mL", "毫升", listOf("毫升", "ml"), Dimension.VOLUME, BigDecimal("0.000001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("gal", "gal", "美制加仑", listOf("加仑", "gallon"), Dimension.VOLUME, BigDecimal("0.003785411784"), namespace = UnitNamespace.LIFE),
        UnitDef("cup", "cup", "量杯(240mL)", listOf("量杯", "美制杯"), Dimension.VOLUME, BigDecimal("0.00024"), namespace = UnitNamespace.LIFE),

        // Mass (Base: kg)
        UnitDef("kg", "kg", "千克", listOf("千克", "公斤", "kilogram", "kilograms"), Dimension.MASS, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("g", "g", "克", listOf("克", "gram", "grams"), Dimension.MASS, BigDecimal("0.001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mg", "mg", "毫克", listOf("毫克"), Dimension.MASS, BigDecimal("0.000001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("ug", "μg", "微克", listOf("微克", "ug"), Dimension.MASS, BigDecimal("0.000000001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("t", "t", "吨", listOf("吨", "公吨", "ton", "tonne"), Dimension.MASS, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("lb", "lb", "磅", listOf("磅", "lbs", "pound", "pounds"), Dimension.MASS, BigDecimal("0.45359237"), namespace = UnitNamespace.PHYSICAL_SI, sourceNote = "国际常衡磅精确值"),
        UnitDef("oz", "oz", "盎司", listOf("盎司", "ounce"), Dimension.MASS, BigDecimal("0.028349523125"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("jin", "斤", "市斤", listOf("斤", "市斤"), Dimension.MASS, BigDecimal("0.5"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "现代市制 1斤 = 500g"),
        UnitDef("liang", "两", "市两", listOf("两", "市两"), Dimension.MASS, BigDecimal("0.05"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "十两制 1两 = 50g"),
        UnitDef("qian", "钱", "钱", listOf("钱"), Dimension.MASS, BigDecimal("0.005"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "1钱 = 5g"),

        // Time (Base: s)
        UnitDef("s", "s", "秒", listOf("秒", "sec", "second", "seconds"), Dimension.TIME, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("ms", "ms", "毫秒", listOf("毫秒"), Dimension.TIME, BigDecimal("0.001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("us", "μs", "微秒", listOf("微秒", "us"), Dimension.TIME, BigDecimal("0.000001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("min", "min", "分钟", listOf("分钟", "minute", "minutes"), Dimension.TIME, BigDecimal("60"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("h", "h", "小时", listOf("小时", "时", "hr", "hour", "hours"), Dimension.TIME, BigDecimal("3600"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("d", "d", "天", listOf("天", "日", "day", "days"), Dimension.TIME, BigDecimal("86400"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("wk", "wk", "周", listOf("周", "星期", "week"), Dimension.TIME, BigDecimal("604800"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("shichen", "时辰", "时辰", listOf("时辰"), Dimension.TIME, BigDecimal("7200"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "1时辰 = 2小时"),
        UnitDef("ke", "刻", "刻", listOf("刻"), Dimension.TIME, BigDecimal("900"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, sourceNote = "现代1刻 = 15分钟"),

        // Temperature (Base: K) — affine offset!
        UnitDef("K", "K", "开尔文", listOf("开尔文", "kelvin"), Dimension.TEMPERATURE, BigDecimal.ONE, BigDecimal.ZERO, UnitNamespace.PHYSICAL_SI),
        UnitDef("C", "°C", "摄氏度", listOf("°C", "C", "摄氏度", "度"), Dimension.TEMPERATURE, BigDecimal.ONE, BigDecimal("273.15"), UnitNamespace.PHYSICAL_SI),
        UnitDef("F", "°F", "华氏度", listOf("°F", "F", "华氏度"), Dimension.TEMPERATURE, BigDecimal("0.555555555555555555555556"), BigDecimal("255.3722222222222222222222"), UnitNamespace.PHYSICAL_SI),

        // Velocity (Base: m/s)
        UnitDef("mps", "m/s", "米每秒", listOf("米每秒"), Dimension.VELOCITY, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kmh", "km/h", "千米每小时", listOf("kmh", "kph", "公里每小时", "迈"), Dimension.VELOCITY, BigDecimal("0.277777777777777777777778"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mph", "mph", "英里每小时", listOf("英里每小时"), Dimension.VELOCITY, BigDecimal("0.44704"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kn", "kn", "节", listOf("节", "knot"), Dimension.VELOCITY, BigDecimal("0.514444444444444444444444"), namespace = UnitNamespace.PHYSICAL_SI),

        // Force & Pressure (Base: Pa / N)
        UnitDef("N", "N", "牛顿", listOf("牛", "牛顿"), Dimension.FORCE, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kN", "kN", "千牛", listOf("千牛"), Dimension.FORCE, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("Pa", "Pa", "帕斯卡", listOf("帕", "帕斯卡"), Dimension.PRESSURE, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kPa", "kPa", "千帕", listOf("千帕"), Dimension.PRESSURE, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("MPa", "MPa", "兆帕", listOf("兆帕"), Dimension.PRESSURE, BigDecimal("1000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("bar", "bar", "巴", listOf("巴"), Dimension.PRESSURE, BigDecimal("100000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("atm", "atm", "标准大气压", listOf("大气压", "标准大气压"), Dimension.PRESSURE, BigDecimal("101325"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("psi", "psi", "磅每平方英寸", listOf("psi"), Dimension.PRESSURE, BigDecimal("6894.757293168361"), namespace = UnitNamespace.PHYSICAL_SI),

        // Energy & Power
        UnitDef("J", "J", "焦耳", listOf("焦", "焦耳"), Dimension.ENERGY, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kJ", "kJ", "千焦", listOf("千焦"), Dimension.ENERGY, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("cal", "cal", "卡路里", listOf("卡", "卡路里"), Dimension.ENERGY, BigDecimal("4.184"), namespace = UnitNamespace.LIFE),
        UnitDef("kcal", "kcal", "千卡/大卡", listOf("千卡", "大卡"), Dimension.ENERGY, BigDecimal("4184"), namespace = UnitNamespace.LIFE),
        UnitDef("kWh", "kWh", "千瓦时(度)", listOf("度电", "千瓦时", "kwh"), Dimension.ENERGY, BigDecimal("3600000"), namespace = UnitNamespace.LIFE),
        UnitDef("eV", "eV", "电子伏特", listOf("ev", "电子伏"), Dimension.ENERGY, BigDecimal("1.602176634E-19"), namespace = UnitNamespace.ASTRONOMY, sourceNote = "SI 2019 精确常数"),
        UnitDef("W", "W", "瓦特", listOf("瓦", "瓦特"), Dimension.POWER, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kW", "kW", "千瓦", listOf("千瓦"), Dimension.POWER, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("MW", "MW", "兆瓦", listOf("兆瓦"), Dimension.POWER, BigDecimal("1000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("hp", "hp", "机械马力", listOf("马力"), Dimension.POWER, BigDecimal("745.6998715822702"), namespace = UnitNamespace.LIFE),

        // Electrical & Frequency
        UnitDef("A", "A", "安培", listOf("安", "安培"), Dimension.CURRENT, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("mA", "mA", "毫安", listOf("毫安"), Dimension.CURRENT, BigDecimal("0.001"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("V", "V", "伏特", listOf("伏", "伏特"), Dimension.VOLTAGE, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kV", "kV", "千伏", listOf("千伏"), Dimension.VOLTAGE, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("ohm", "Ω", "欧姆", listOf("Ω", "欧", "欧姆"), Dimension.RESISTANCE, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kohm", "kΩ", "千欧", listOf("kΩ", "千欧"), Dimension.RESISTANCE, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("Hz", "Hz", "赫兹", listOf("赫兹"), Dimension.FREQUENCY, BigDecimal.ONE, namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("kHz", "kHz", "千赫", listOf("千赫"), Dimension.FREQUENCY, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("MHz", "MHz", "兆赫", listOf("兆赫"), Dimension.FREQUENCY, BigDecimal("1000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("GHz", "GHz", "吉赫", listOf("吉赫"), Dimension.FREQUENCY, BigDecimal("1000000000"), namespace = UnitNamespace.PHYSICAL_SI),

        // Data Storage (Base: bit) & Data Rate (Base: bps)
        UnitDef("bit", "bit", "比特", listOf("比特", "b"), Dimension.INFO, BigDecimal.ONE, namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("B", "B", "字节", listOf("字节", "byte", "bytes"), Dimension.INFO, BigDecimal("8"), namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("KB", "KB", "千字节(10³)", listOf("kb"), Dimension.INFO, BigDecimal("8000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("MB", "MB", "兆字节(10⁶)", listOf("mb"), Dimension.INFO, BigDecimal("8000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("GB", "GB", "吉字节(10⁹)", listOf("gb"), Dimension.INFO, BigDecimal("8000000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("TB", "TB", "太字节(10¹²)", listOf("tb"), Dimension.INFO, BigDecimal("8000000000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("KiB", "KiB", "二进制千字节(2¹⁰)", listOf("kib"), Dimension.INFO, BigDecimal(8L * 1024L), namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("MiB", "MiB", "二进制兆字节(2²⁰)", listOf("mib"), Dimension.INFO, BigDecimal(8L * 1024L * 1024L), namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("GiB", "GiB", "二进制吉字节(2³⁰)", listOf("gib"), Dimension.INFO, BigDecimal(8L * 1024L * 1024L * 1024L), namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("TiB", "TiB", "二进制太字节(2⁴⁰)", listOf("tib"), Dimension.INFO, BigDecimal(8L * 1024L * 1024L * 1024L * 1024L), namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("bps", "bps", "比特每秒", listOf("bps"), Dimension.DATA_RATE, BigDecimal.ONE, namespace = UnitNamespace.BINARY_PREFIX),
        UnitDef("kbps", "kbps", "千比特每秒", listOf("kbps"), Dimension.DATA_RATE, BigDecimal("1000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("Mbps", "Mbps", "兆比特每秒", listOf("mbps"), Dimension.DATA_RATE, BigDecimal("1000000"), namespace = UnitNamespace.PHYSICAL_SI),
        UnitDef("Gbps", "Gbps", "吉比特每秒", listOf("gbps"), Dimension.DATA_RATE, BigDecimal("1000000000"), namespace = UnitNamespace.PHYSICAL_SI),

        // Currency (Base: CNY — reference offline rates; marked approximate)
        UnitDef("CNY", "CNY", "人民币元", listOf("元", "人民币", "块", "cny", "rmb"), Dimension.CURRENCY, BigDecimal.ONE, namespace = UnitNamespace.FINANCIAL, isApproximate = true, sourceNote = "离线基准汇率 (仅估算)"),
        UnitDef("jiao", "角", "人民币角", listOf("角", "毛"), Dimension.CURRENCY, BigDecimal("0.1"), namespace = UnitNamespace.FINANCIAL, isApproximate = true),
        UnitDef("USD", "USD", "美元", listOf("美元", "美金", "usd", "$"), Dimension.CURRENCY, BigDecimal("7.25"), namespace = UnitNamespace.FINANCIAL, isApproximate = true, sourceNote = "离线基准 1 USD ≈ 7.25 CNY"),
        UnitDef("EUR", "EUR", "欧元", listOf("欧元", "eur", "€"), Dimension.CURRENCY, BigDecimal("7.85"), namespace = UnitNamespace.FINANCIAL, isApproximate = true, sourceNote = "离线基准 1 EUR ≈ 7.85 CNY"),
        UnitDef("JPY", "JPY", "日元", listOf("日元", "jpy", "¥"), Dimension.CURRENCY, BigDecimal("0.0475"), namespace = UnitNamespace.FINANCIAL, isApproximate = true, sourceNote = "离线基准 100 JPY ≈ 4.75 CNY"),
        UnitDef("GBP", "GBP", "英镑", listOf("英镑", "gbp", "£"), Dimension.CURRENCY, BigDecimal("9.18"), namespace = UnitNamespace.FINANCIAL, isApproximate = true, sourceNote = "离线基准 1 GBP ≈ 9.18 CNY"),
        UnitDef("HKD", "HKD", "港币", listOf("港币", "港元", "hkd"), Dimension.CURRENCY, BigDecimal("0.93"), namespace = UnitNamespace.FINANCIAL, isApproximate = true, sourceNote = "离线基准 1 HKD ≈ 0.93 CNY"),
    )

    private data class UnitCacheKey(
        val zhao: ZhaoDefinition,
        val billion: BillionScale,
        val gamePreset: GameSuffixPreset,
        val customGame: Map<String, Int>,
        val lateExt: Boolean,
        val fen: FenInterpretation?,
        val wei: WeiInterpretation?,
        val customUnits: List<UnitDef>,
    )

    private class UnitIndex(
        val all: List<UnitDef>,
        val exactSymbol: Map<String, UnitDef>,
        val exactAlias: Map<String, UnitDef>,
        val lowerMap: Map<String, UnitDef>,
    )

    @Volatile
    private var cachedKey: UnitCacheKey? = null
    @Volatile
    private var cachedIndex: UnitIndex? = null

    private fun getOrBuildIndex(preset: CalcPresetConfig, customUnits: List<UnitDef>): UnitIndex {
        val key = UnitCacheKey(
            preset.zhaoDefinition,
            preset.billionScale,
            preset.gamePreset,
            preset.customGameSuffixes,
            preset.enableLateSmallExtensions,
            preset.fenOverride,
            preset.weiOverride,
            customUnits,
        )
        cachedIndex?.let { idx -> if (cachedKey == key) return idx }

        val dynamicNumerals = mutableListOf<UnitDef>()

        // Traditional large numerals (万..极)
        traditionalLargeNumerals(preset.zhaoDefinition).forEach { num ->
            dynamicNumerals += UnitDef(
                id = "zh_large_${num.symbol}",
                symbol = num.symbol,
                nameZh = "传统大数·${num.symbol}",
                aliases = listOf(num.symbol),
                dimension = Dimension.DIMENSIONLESS,
                factorToBase = pow10(num.exponent),
                namespace = UnitNamespace.CHINESE_LARGE,
                isAmbiguous = num.symbol == "兆",
                sourceNote = num.description,
            )
        }

        // Traditional small numerals (分..漠)
        traditionalSmallNumerals(preset.enableLateSmallExtensions).forEach { num ->
            if (num.symbol == "分") {
                val fenDef = when (preset.fenOverride) {
                    FenInterpretation.LENGTH_DM -> UnitDef("fen_dm", "分(长度)", "分米", listOf("分"), Dimension.LENGTH, BigDecimal("0.1"), namespace = UnitNamespace.PHYSICAL_SI, isAmbiguous = true, sourceNote = "用户确认: 长度分米")
                    FenInterpretation.CURRENCY_CENT -> UnitDef("fen_cur", "分(货币)", "人民币分", listOf("分"), Dimension.CURRENCY, BigDecimal("0.01"), namespace = UnitNamespace.FINANCIAL, isAmbiguous = true, isApproximate = true, sourceNote = "用户确认: 货币分")
                    FenInterpretation.TIME_MINUTE -> UnitDef("fen_min", "分(时间)", "分钟", listOf("分"), Dimension.TIME, BigDecimal("60"), namespace = UnitNamespace.PHYSICAL_SI, isAmbiguous = true, sourceNote = "用户确认: 时间分钟")
                    FenInterpretation.AREA_FEN -> UnitDef("fen_area", "分(面积)", "市分(1/10亩)", listOf("分"), Dimension.AREA, BigDecimal("66.6666666666666666666667"), namespace = UnitNamespace.CHINESE_TRADITIONAL_MEASURE, isAmbiguous = true, sourceNote = "用户确认: 地积分")
                    else -> UnitDef("zh_small_分", "分", "传统小数·分", listOf("分"), Dimension.DIMENSIONLESS, pow10(-1), namespace = UnitNamespace.CHINESE_SMALL, isAmbiguous = true, sourceNote = "10⁻¹ (传统小数)")
                }
                dynamicNumerals += fenDef
            } else {
                dynamicNumerals += UnitDef(
                    id = "zh_small_${num.symbol}",
                    symbol = num.symbol,
                    nameZh = "传统小数·${num.symbol}",
                    aliases = listOf(num.symbol),
                    dimension = Dimension.DIMENSIONLESS,
                    factorToBase = pow10(num.exponent),
                    namespace = UnitNamespace.CHINESE_SMALL,
                    isAmbiguous = num.symbol == "微",
                    sourceNote = num.description,
                )
            }
        }

        // Indian & Western scale numerals
        dynamicNumerals += UnitDef("indian_lakh", "lakh", "印度拉克(10⁵)", listOf("lakh", "lakhs"), Dimension.DIMENSIONLESS, pow10(5), namespace = UnitNamespace.LIFE, sourceNote = "10⁵")
        dynamicNumerals += UnitDef("indian_crore", "crore", "印度克罗尔(10⁷)", listOf("crore", "crores"), Dimension.DIMENSIONLESS, pow10(7), namespace = UnitNamespace.LIFE, sourceNote = "10⁷")
        dynamicNumerals += UnitDef("scale_million", "million", "百万(10⁶)", listOf("million"), Dimension.DIMENSIONLESS, pow10(6), namespace = UnitNamespace.LIFE, sourceNote = "10⁶")
        dynamicNumerals += UnitDef("scale_billion", "billion", "十亿/万亿(歧义)", listOf("billion"), Dimension.DIMENSIONLESS, pow10(preset.billionScale.exponent), namespace = UnitNamespace.LIFE, isAmbiguous = true, sourceNote = preset.billionScale.label)
        dynamicNumerals += UnitDef("scale_trillion", "trillion", "万亿(10¹²)", listOf("trillion"), Dimension.DIMENSIONLESS, pow10(if (preset.billionScale == BillionScale.LONG_1E12) 18 else 12), namespace = UnitNamespace.LIFE, sourceNote = preset.billionScale.label)

        // Game large number suffixes (strictly separated scaling layer)
        preset.effectiveGameMapping().forEach { (sym, exp) ->
            dynamicNumerals += UnitDef(
                id = "game_$sym",
                symbol = sym,
                nameZh = "游戏大数·$sym",
                aliases = listOf(sym),
                dimension = Dimension.DIMENSIONLESS,
                factorToBase = pow10(exp),
                namespace = UnitNamespace.GAME_SUFFIX,
                isGameScale = true,
                sourceNote = "${preset.gamePreset.label} ($sym = 10^$exp)",
            )
        }

        val combined = customUnits + baseUnits + dynamicNumerals
        val symMap = HashMap<String, UnitDef>(combined.size * 2)
        val aliasMap = HashMap<String, UnitDef>(combined.size * 2)
        val lowMap = HashMap<String, UnitDef>(combined.size * 3)
        for (u in combined) {
            symMap.putIfAbsent(u.symbol, u)
            symMap.putIfAbsent(u.id, u)
            lowMap.putIfAbsent(u.symbol.lowercase(), u)
            for (a in u.aliases) {
                aliasMap.putIfAbsent(a, u)
                lowMap.putIfAbsent(a.lowercase(), u)
            }
        }
        val built = UnitIndex(combined, symMap, aliasMap, lowMap)
        cachedKey = key
        cachedIndex = built
        return built
    }

    fun allUnits(
        preset: CalcPresetConfig,
        customUnits: List<UnitDef> = emptyList(),
    ): List<UnitDef> = getOrBuildIndex(preset, customUnits).all

    fun findUnit(
        token: String,
        preset: CalcPresetConfig,
        customUnits: List<UnitDef> = emptyList(),
    ): UnitDef? {
        val clean = token.trim()
        if (clean.isEmpty()) return null
        val index = getOrBuildIndex(preset, customUnits)
        return index.exactSymbol[clean]
            ?: index.exactAlias[clean]
            ?: index.lowerMap[clean.lowercase()]
    }
}
