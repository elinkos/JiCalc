package com.example.ui.hub

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.AxiomViewModel
import com.example.ui.WorkspaceDestination

private data class WorkspaceCardMeta(
    val dest: WorkspaceDestination,
    val icon: ImageVector,
    val badge: String,
    val details: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkspaceHubScreen(
    viewModel: AxiomViewModel,
    modifier: Modifier = Modifier,
) {
    BackHandler { viewModel.navigateTo(WorkspaceDestination.CALCULATOR) }

    val cards = listOf(
        WorkspaceCardMeta(
            WorkspaceDestination.GRAPH,
            Icons.Default.ShowChart,
            "P1 核心",
            "二维函数绘图 y=f(x)、多函数叠加、手势缩放平移、点选追踪、导数切线、积分阴影、间断点严格断开不硬连。"
        ),
        WorkspaceCardMeta(
            WorkspaceDestination.TABLE,
            Icons.Default.TableChart,
            "P1 数据",
            "多列数值表、列公式 (B = A*2)、map/filter/reduce 映射、序列生成、单位列量纲校验、CSV 导入导出。"
        ),
        WorkspaceCardMeta(
            WorkspaceDestination.FITTING,
            Icons.Default.Timeline,
            "P1 拟合与插值",
            "拟合与插值严格分离：线性/中心化多项式/指数/对数/幂/稳健 Huber 拟合 + R²/RMSE/残差 + 外推预警；三次样条插值。"
        ),
        WorkspaceCardMeta(
            WorkspaceDestination.MATH_TOOLS,
            Icons.Default.Functions,
            "P1/P2 科学求解",
            "方程数值/符号求解、数值微积分、矩阵运算 (行列式/逆/秩/线性方程组)、概率分布与可复现蒙特卡洛模拟、进制与素数。"
        ),
        WorkspaceCardMeta(
            WorkspaceDestination.DOMAIN_TOOLS,
            Icons.Default.Explore,
            "单位·工程·金融·生活",
            "单位注册表与自定义单位、物理常数与电路误差传播、离线汇率与贷款 IRR、农历生肖与 Cron、亲戚称呼关系图推理。"
        ),
        WorkspaceCardMeta(
            WorkspaceDestination.TECH_SCRIPT,
            Icons.Default.Terminal,
            "技术·网络·沙箱脚本",
            "中文读法与金融大写壹贰叁、Hash/UUID/正则/JSON/二维码、IPv4 子网 CIDR 与 GPS 距离、纯数学沙箱批处理脚本。"
        ),
        WorkspaceCardMeta(
            WorkspaceDestination.AI_ASSISTANT,
            Icons.Default.AutoAwesome,
            "可选 AI 插件",
            "默认关闭不绑定谷歌；支持预设 DeepSeek/通义/硅基/本地 Ollama，AI 仅拆解公式或识图，最终由本地高精度内核验算。"
        ),
    )

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("高级工作区模块") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.navigateTo(WorkspaceDestination.CALCULATOR) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回主计算器")
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val isWide = maxWidth >= 680.dp

            @Composable
            fun WorkspaceHubCard(card: WorkspaceCardMeta, cardModifier: Modifier = Modifier) {
                Card(
                    onClick = { viewModel.navigateTo(card.dest) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = CardDefaults.outlinedCardBorder(),
                    modifier = cardModifier.testTag("hub_card_${card.dest.name}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    card.icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(card.dest.title, style = MaterialTheme.typography.titleMedium)
                                Surface(
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    shape = RoundedCornerShape(6.dp)
                                ) {
                                    Text(
                                        card.badge,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                card.details,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                item {
                    val previewPainter = if (LocalInspectionMode.current) {
                        painterResource(R.drawable.img_workbench_hero_1798428801508)
                    } else null
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .aspectRatio(16f / 7.5f)
                            .clip(RoundedCornerShape(18.dp))
                    ) {
                        AsyncImage(
                            model = R.drawable.img_workbench_hero_1798428801508,
                            contentDescription = "科学工作区视觉横幅",
                            placeholder = previewPainter,
                            error = previewPainter,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(12.dp)
                        ) {
                            Text(
                                "共享任意精度内核 · 统一量纲检查 · 按需启用模块",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                if (isWide) {
                    val rows = cards.chunked(2)
                    items(rows) { pair ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            WorkspaceHubCard(pair[0], Modifier.weight(1f))
                            if (pair.size > 1) {
                                WorkspaceHubCard(pair[1], Modifier.weight(1f))
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                    items(cards, key = { it.dest.name }) { card ->
                        WorkspaceHubCard(card, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}
