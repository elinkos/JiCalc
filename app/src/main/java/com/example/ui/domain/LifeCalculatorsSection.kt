package com.example.ui.domain

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JetBrainsMonoFamily
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import kotlin.math.hypot

@Composable
fun LifeCalculatorsSection() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FuelCostCard()
        ElectricityTierCard()
        ScreenPpiAndPaperCard()
        CookingAndSalaryCard()
    }
}

@Composable
private fun FuelCostCard() {
    var distKmStr by remember { mutableStateOf("380") }
    var fuelLitersStr by remember { mutableStateOf("28") }
    var pricePerLStr by remember { mutableStateOf("7.85") }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("油耗与每公里出行成本", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = distKmStr, onValueChange = { distKmStr = it }, label = { Text("里程 (km)") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = fuelLitersStr, onValueChange = { fuelLitersStr = it }, label = { Text("耗油 (L)") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = pricePerLStr, onValueChange = { pricePerLStr = it }, label = { Text("油价 (元/L)") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            val dist = distKmStr.toDoubleOrNull()?.takeIf { it > 0 }
            val liters = fuelLitersStr.toDoubleOrNull()?.takeIf { it >= 0 }
            val price = pricePerLStr.toDoubleOrNull()?.takeIf { it >= 0 }
            if (dist != null && liters != null && price != null) {
                val lPer100 = liters / dist * 100.0
                val kmPerL = if (liters > 0) dist / liters else 0.0
                val mpgUs = if (lPer100 > 0) 235.214583 / lPer100 else 0.0
                val totalCost = liters * price
                val costPerKm = totalCost / dist
                Text(
                    "百公里油耗: ${String.format("%.2f", lPer100)} L/100km  |  ${String.format("%.2f", kmPerL)} km/L  |  ${String.format("%.1f", mpgUs)} MPG(US)",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    "总油费: ¥${String.format("%.2f", totalCost)}  |  每公里成本: ¥${String.format("%.3f", costPerKm)}/km",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily)
                )
            }
        }
    }
}

@Composable
private fun ElectricityTierCard() {
    var wattsStr by remember { mutableStateOf("1500") }
    var hoursPerDayStr by remember { mutableStateOf("4") }
    var daysStr by remember { mutableStateOf("30") }
    var rateStr by remember { mutableStateOf("0.56") }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("电器功耗与电费估算 (精确 BigDecimal)", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = wattsStr, onValueChange = { wattsStr = it }, label = { Text("功率 W") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = hoursPerDayStr, onValueChange = { hoursPerDayStr = it }, label = { Text("日均 h") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = daysStr, onValueChange = { daysStr = it }, label = { Text("天数") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = rateStr, onValueChange = { rateStr = it }, label = { Text("元/度") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            val w = wattsStr.trim().toBigDecimalOrNull()
            val h = hoursPerDayStr.trim().toBigDecimalOrNull()
            val d = daysStr.trim().toBigDecimalOrNull()
            val r = rateStr.trim().toBigDecimalOrNull()
            if (w != null && h != null && d != null && r != null) {
                val mc = MathContext(16, RoundingMode.HALF_EVEN)
                val kwh = w.multiply(h, mc).multiply(d, mc).divide(BigDecimal(1000), mc)
                val fee = kwh.multiply(r, mc).setScale(2, RoundingMode.HALF_UP)
                Text(
                    "总耗电量: ${kwh.stripTrailingZeros().toPlainString()} kWh (度)  |  电费: ¥${fee.toPlainString()}",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun ScreenPpiAndPaperCard() {
    var widthPxStr by remember { mutableStateOf("2560") }
    var heightPxStr by remember { mutableStateOf("1600") }
    var diagInchStr by remember { mutableStateOf("14.0") }

    val paperSizes = listOf(
        "A0: 841×1189 mm", "A1: 594×841 mm", "A2: 420×594 mm",
        "A3: 297×420 mm", "A4: 210×297 mm", "A5: 148×210 mm", "B5: 176×250 mm"
    )

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("屏幕像素密度 (PPI) 与纸张标准尺寸", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = widthPxStr, onValueChange = { widthPxStr = it }, label = { Text("宽 px") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = heightPxStr, onValueChange = { heightPxStr = it }, label = { Text("高 px") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = diagInchStr, onValueChange = { diagInchStr = it }, label = { Text("尺寸 英寸") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            val wp = widthPxStr.toDoubleOrNull()?.takeIf { it > 0 }
            val hp = heightPxStr.toDoubleOrNull()?.takeIf { it > 0 }
            val diag = diagInchStr.toDoubleOrNull()?.takeIf { it > 0 }
            if (wp != null && hp != null && diag != null) {
                val diagPx = hypot(wp, hp)
                val ppi = diagPx / diag
                val pitchMm = 25.4 / ppi
                Text(
                    "PPI = ${String.format("%.1f", ppi)} px/in  |  点距 = ${String.format("%.4f", pitchMm)} mm  |  总像素 = ${String.format("%.2f", wp * hp / 1_000_000)} MP",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                paperSizes.forEach { p ->
                    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.small) {
                        Text(p, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily), modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CookingAndSalaryCard() {
    var cupsStr by remember { mutableStateOf("1.5") }
    var monthlySalaryStr by remember { mutableStateOf("18000") }
    var workDaysStr by remember { mutableStateOf("21.75") }
    var hoursPerDayStr by remember { mutableStateOf("8") }

    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), border = CardDefaults.outlinedCardBorder()) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("烹饪体积换算 & 工资时薪折算", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(value = cupsStr, onValueChange = { cupsStr = it }, label = { Text("美制量杯 (Cup, 1 cup = 236.588 mL)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val cups = cupsStr.toDoubleOrNull()
            if (cups != null) {
                val ml = cups * 236.5882365
                val tbsp = ml / 14.7867648
                val tsp = ml / 4.9289216
                Text(
                    "$cups cup = ${String.format("%.1f", ml)} mL ≈ ${String.format("%.1f", tbsp)} 汤匙 (tbsp) ≈ ${String.format("%.1f", tsp)} 茶匙 (tsp)",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.primary
                )
            }
            HorizontalDivider()
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(value = monthlySalaryStr, onValueChange = { monthlySalaryStr = it }, label = { Text("月薪") }, singleLine = true, modifier = Modifier.weight(1.2f))
                OutlinedTextField(value = workDaysStr, onValueChange = { workDaysStr = it }, label = { Text("月计薪天") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = hoursPerDayStr, onValueChange = { hoursPerDayStr = it }, label = { Text("日工时") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            val sal = monthlySalaryStr.toDoubleOrNull()
            val wd = workDaysStr.toDoubleOrNull()?.takeIf { it > 0 }
            val hd = hoursPerDayStr.toDoubleOrNull()?.takeIf { it > 0 }
            if (sal != null && wd != null && hd != null) {
                val daily = sal / wd
                val hourly = daily / hd
                Text(
                    "折合日薪: ¥${String.format("%.2f", daily)}/天  |  时薪: ¥${String.format("%.2f", hourly)}/h",
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMonoFamily),
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}
