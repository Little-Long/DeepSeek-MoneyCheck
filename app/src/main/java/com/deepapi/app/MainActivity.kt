package com.deepapi.app

import android.os.Bundle
import android.content.Intent
import com.deepapi.app.widget.BalanceWidgetReceiver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.*
import java.util.concurrent.TimeUnit

// ==================== 常量 ====================
private val DarkBg = Color(0xFF0F0F23)
private val SurfaceBg = Color(0xFF1A1A2E)
private val AccentCyan = Color(0xFF4FC3F7)
private val AccentGreen = Color(0xFF4CAF50)
private val AccentOrange = Color(0xFFFF9800)
private val AccentPurple = Color(0xFFAB47BC)
private val TextGray = Color(0xFF888888)
private val TextWhite = Color.White
private val WarningBg = Color(0x33FFC107)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = AccentCyan,
                    background = DarkBg,
                    surface = SurfaceBg,
                    onBackground = TextWhite,
                    onSurface = TextWhite
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = DarkBg
                ) {
                    DashboardScreen()
                }
            }
        }
    }
}

// ==================== 主面板 ====================

@Composable
fun DashboardScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { PreferencesManager(context) }

    var apiKey by remember { mutableStateOf("") }
    var balance by remember { mutableStateOf<BalanceInfo?>(null) }
    var monthlyCost by remember { mutableStateOf(0.0) }
    var dailyCosts by remember { mutableStateOf<List<DailyCostItem>>(emptyList()) }
    var usageAmount by remember { mutableStateOf<UsageAmountResponse?>(null) }
    var modelStatsList by remember { mutableStateOf<List<ModelStats>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var showApiDialog by remember { mutableStateOf(false) }
    var warnThreshold by remember { mutableStateOf(5f) }

    // 日期
    val now = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    val currentYear = now.get(Calendar.YEAR)
    val currentMonth = now.get(Calendar.MONTH) + 1
    var selectedYear by remember { mutableIntStateOf(currentYear) }
    var selectedMonth by remember { mutableIntStateOf(currentMonth) }
    val selectedMonthName = "${selectedMonth}月"

    // 年月下拉选项（过去 12 个月）
    val monthOptions = remember {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        cal.set(currentYear, currentMonth - 1, 1)
        val list = mutableListOf<Pair<Int, Int>>()
        for (i in 0 until 12) {
            list.add(cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH) + 1)
            cal.add(Calendar.MONTH, -1)
        }
        list
    }
    var dropdownExpanded by remember { mutableStateOf(false) }

    // 加载数据
    LaunchedEffect(Unit) {
        val key = prefs.apiKey.first()
        warnThreshold = prefs.balanceWarnThreshold.first()
        if (key.isNotBlank()) {
            apiKey = key
        } else {
            showApiDialog = true
        }
    }

    fun loadData(yr: Int = selectedYear, mo: Int = selectedMonth) {
        if (apiKey.isBlank()) {
            showApiDialog = true
            return
        }
        scope.launch {
            isLoading = true
            errorMsg = null
            try {
                val client = OkHttpClient.Builder()
                    .connectTimeout(15, TimeUnit.SECONDS)
                    .readTimeout(15, TimeUnit.SECONDS)
                    .addInterceptor { chain ->
                        chain.proceed(
                            chain.request().newBuilder()
                                .addHeader("Authorization", "Bearer $apiKey")
                                .build()
                        )
                    }.build()
                val retrofit = Retrofit.Builder()
                    .baseUrl("https://api.deepseek.com/")
                    .client(client)
                    .addConverterFactory(GsonConverterFactory.create())
                    .build()
                val api = retrofit.create(DeepSeekApi::class.java)

                // 查余额（唯一可用 API）
                val balResp = api.getBalance()

                if (balResp.isSuccessful && balResp.body()?.isAvailable == true) {
                    balance = balResp.body()!!.balanceInfos?.firstOrNull()
                }
                // 月度消费/Token用量暂无公开API，保持空
                monthlyCost = 0.0
                dailyCosts = emptyList()
                usageAmount = null
                modelStatsList = emptyList()
            } catch (e: Exception) {
                errorMsg = "网络错误: ${e.message}"
                usageAmount = null
                modelStatsList = emptyList()
            }
            isLoading = false
        }
    }

    // 首次加载 & 年月切换时重新加载
    LaunchedEffect(apiKey, selectedYear, selectedMonth) {
        if (apiKey.isNotBlank()) loadData(selectedYear, selectedMonth)
    }

    // ---- UI ----
    if (showApiDialog) {
        ApiKeyDialog(
            currentKey = apiKey,
            onSave = { key ->
                apiKey = key
                showApiDialog = false
                scope.launch { prefs.saveApiKey(key) }
                loadData()
            },
            onDismiss = { /* 必须输入 key */ }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        item { TimeZoneHint() }
        item { Spacer(modifier = Modifier.height(8.dp)) }

        // 一、账户财务信息区
        item { AccountBalanceSection(balance, monthlyCost, selectedMonthName, warnThreshold, onThresholdChange = { t ->
            warnThreshold = t
            scope.launch { prefs.saveBalanceWarnThreshold(t) }
        }, onRefresh = {
            loadData(selectedYear, selectedMonth)
            // 同步刷新桌面小组件（显式 Intent，确保送达）
            val widgetIntent = Intent(context, BalanceWidgetReceiver::class.java).apply {
                action = "com.deepapi.app.ACTION_REFRESH_BALANCE"
            }
            context.sendBroadcast(widgetIntent)
        }, isLoading) }
        item { Spacer(modifier = Modifier.height(16.dp)) }

        // 二、月度总消费图表
        item {
            MonthlyChartSection(
                monthlyCost, dailyCosts, selectedYear, selectedMonth,
                monthName = selectedMonthName,
                monthOptions = monthOptions,
                expanded = dropdownExpanded,
                onExpandedChange = { dropdownExpanded = it },
                onMonthSelected = { yr, mo ->
                    selectedYear = yr
                    selectedMonth = mo
                },
                onOpenWebView = {
                    context.startActivity(Intent(context, WebViewActivity::class.java))
                }
            )
        }
        item { Spacer(modifier = Modifier.height(16.dp)) }

        // 三、查看详细使用统计（通过 WebView 打开控制台）
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = SurfaceBg)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "月度消费、Token 用量、分模型统计等数据请通过 DeepSeek 控制台查看",
                        color = TextGray,
                        fontSize = 13.sp
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = {
                            context.startActivity(Intent(context, WebViewActivity::class.java))
                        },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                        border = ButtonDefaults.outlinedButtonBorder.copy(
                            brush = androidx.compose.ui.graphics.SolidColor(AccentCyan)
                        )
                    ) {
                        Text("打开 DeepSeek 使用统计", fontSize = 13.sp)
                    }
                }
            }
        }

        // 底部间距
        item { Spacer(modifier = Modifier.height(32.dp)) }
    }
}

// ==================== API Key 输入弹窗 ====================

@Composable
fun ApiKeyDialog(currentKey: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var key by remember { mutableStateOf(currentKey) }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("输入 DeepSeek API Key", color = TextWhite) },
        text = {
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                placeholder = { Text("sk-xxxxxxxxxxxxxxxx") },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextWhite,
                    unfocusedTextColor = TextWhite,
                    focusedBorderColor = AccentCyan
                )
            )
        },
        confirmButton = {
            Button(
                onClick = { onSave(key) },
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
            ) { Text("保存") }
        },
        containerColor = SurfaceBg
    )
}

// ==================== 时区提示 ====================

@Composable
fun TimeZoneHint() {
    Text(
        text = "所有日期按 UTC+0 时间显示，数据可能有 5 分钟延迟",
        color = TextGray,
        fontSize = 11.sp,
        modifier = Modifier.padding(top = 8.dp)
    )
}

// ==================== 一、账户余额区 ====================

@Composable
fun AccountBalanceSection(
    balance: BalanceInfo?,
    monthlyCost: Double,
    monthName: String,
    warnThreshold: Float,
    onThresholdChange: (Float) -> Unit,
    onRefresh: () -> Unit,
    isLoading: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 左：充值余额
        BalanceCard(
            modifier = Modifier.weight(1f),
            balance = balance,
            warnThreshold = warnThreshold,
            onThresholdChange = onThresholdChange,
            onRefresh = onRefresh,
            isLoading = isLoading
        )

        // 右：当月消费
        MonthlyCostCard(
            modifier = Modifier.weight(1f),
            cost = monthlyCost,
            monthName = monthName
        )
    }
}

@Composable
fun BalanceCard(
    modifier: Modifier,
    balance: BalanceInfo?,
    warnThreshold: Float,
    onThresholdChange: (Float) -> Unit,
    onRefresh: () -> Unit,
    isLoading: Boolean
) {
    var showThresholdDialog by remember { mutableStateOf(false) }

    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceBg)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // 标题行
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("充值余额", color = TextGray, fontSize = 12.sp)
                Spacer(Modifier.width(4.dp))
                Text("\u24D8", color = TextGray, fontSize = 11.sp)
            }
            Spacer(Modifier.height(4.dp))

            // 金额
            val amount = balance?.totalBalance ?: "--"
            Text(
                text = "\u00A5$amount",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = if (balance != null) AccentCyan else TextGray
            )
            Text(
                text = balance?.currency ?: "CNY",
                fontSize = 10.sp,
                color = TextGray
            )
            Spacer(Modifier.height(6.dp))

            // 刷新按钮
            OutlinedButton(
                onClick = onRefresh,
                enabled = !isLoading,
                modifier = Modifier.fillMaxWidth().height(34.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                border = ButtonDefaults.outlinedButtonBorder.copy(
                    brush = androidx.compose.ui.graphics.SolidColor(AccentCyan)
                )
            ) {
                Text(if (isLoading) "查询中..." else "\uD83D\uDD04 刷新", fontSize = 11.sp)
            }

            Spacer(Modifier.height(6.dp))

            // 余额预警提示——可点击设置
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(6.dp))
                    .background(WarningBg)
                    .clickable { showThresholdDialog = true }
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("\u26A0", fontSize = 12.sp)
                Spacer(Modifier.width(6.dp))
                Text(
                    "余额预警: \u00A5${warnThreshold.toInt()} (点击设置)",
                    fontSize = 10.sp,
                    color = Color(0xFFFFC107)
                )
            }
        }
    }

    // 阈值设置弹窗
    if (showThresholdDialog) {
        var tempVal by remember { mutableStateOf(warnThreshold.toInt().toString()) }
        AlertDialog(
            onDismissRequest = { showThresholdDialog = false },
            title = { Text("余额预警阈值", color = TextWhite) },
            text = {
                Column {
                    Text("当余额低于此金额时发送通知提醒", color = TextGray, fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tempVal,
                        onValueChange = { v -> if (v.all { it.isDigit() } && v.length <= 5) tempVal = v },
                        label = { Text("\u00A5 金额") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = TextWhite,
                            unfocusedTextColor = TextWhite,
                            focusedBorderColor = AccentCyan
                        )
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val newVal = tempVal.toFloatOrNull() ?: 5f
                    onThresholdChange(newVal.coerceAtLeast(1f))
                    showThresholdDialog = false
                }, colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)) {
                    Text("保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { showThresholdDialog = false }) {
                    Text("取消", color = TextGray)
                }
            },
            containerColor = SurfaceBg
        )
    }
}

@Composable
fun MonthlyCostCard(modifier: Modifier, cost: Double, monthName: String) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceBg)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "${monthName}消费",
                color = TextGray,
                fontSize = 12.sp
            )
            Spacer(Modifier.height(6.dp))

            val costStr = String.format("%.2f", cost)
            Text(
                text = "\u00A5$costStr",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = AccentOrange
            )
            Text(
                "按 UTC+0 时间",
                fontSize = 11.sp,
                color = TextGray
            )
            Spacer(Modifier.height(40.dp)) // 对齐高度
        }
    }
}

// ==================== 二、月度消费图表 ====================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MonthlyChartSection(
    totalCost: Double,
    dailyCosts: List<DailyCostItem>,
    year: Int,
    month: Int,
    monthName: String,
    monthOptions: List<Pair<Int, Int>>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onMonthSelected: (Int, Int) -> Unit,
    onOpenWebView: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceBg)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // 标题栏
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("每月用量", fontWeight = FontWeight.Bold, color = TextWhite, fontSize = 15.sp)
                // 年月下拉框
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = onExpandedChange
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF666688)),
                        color = Color.Transparent,
                        modifier = Modifier
                            .menuAnchor()
                            .width(140.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 10.dp, top = 4.dp, bottom = 4.dp)
                        ) {
                            Text(
                                text = "${year}-${month}月",
                                color = TextWhite,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Icon(
                                imageVector = Icons.Filled.KeyboardArrowDown,
                                contentDescription = null,
                                tint = TextWhite,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { onExpandedChange(false) },
                        modifier = Modifier.background(SurfaceBg)
                    ) {
                        monthOptions.forEach { (yr, mo) ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        "${yr}年${mo}月",
                                        color = if (yr == year && mo == month) AccentCyan else TextWhite,
                                        fontWeight = if (yr == year && mo == month) FontWeight.Bold else FontWeight.Normal,
                                        fontSize = 12.sp
                                    )
                                },
                                onClick = {
                                    onMonthSelected(yr, mo)
                                    onExpandedChange(false)
                                },
                                modifier = Modifier.heightIn(min = 36.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text("消费金额 \u00A5${String.format("%.2f", totalCost)}", color = TextGray, fontSize = 11.sp)
            Spacer(Modifier.height(12.dp))

            // 图表或空状态
            if (dailyCosts.isNotEmpty()) {
                DailyBarChart(dailyCosts)
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "暂无使用数据（DeepSeek 未提供公开统计 API）",
                        color = TextGray,
                        fontSize = 12.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = onOpenWebView,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = AccentCyan),
                        border = ButtonDefaults.outlinedButtonBorder.copy(
                            brush = androidx.compose.ui.graphics.SolidColor(AccentCyan)
                        )
                    ) {
                        Text("在控制台查看", fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
fun DailyBarChart(dailyCosts: List<DailyCostItem>) {
    if (dailyCosts.isEmpty()) {
        Text("暂无数据", color = TextGray, fontSize = 13.sp, modifier = Modifier.padding(vertical = 20.dp))
        return
    }

    val maxAmount = (dailyCosts.maxOfOrNull { it.amount ?: 0.0 } ?: 1.0).coerceAtLeast(3.0)
    val scrollState = rememberScrollState()

    Column {
        // Y 轴标注
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(verticalArrangement = Arrangement.SpaceBetween) {
                Text("\u00A5${maxAmount.toInt()}", color = TextGray, fontSize = 9.sp)
                Text("\u00A5${maxAmount.toInt() / 2}", color = TextGray, fontSize = 9.sp)
                Text("\u00A50", color = TextGray, fontSize = 9.sp)
            }

            Row(modifier = Modifier.horizontalScroll(scrollState)) {
                dailyCosts.forEachIndexed { index, item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(16.dp)
                    ) {
                        val h = ((item.amount ?: 0.0) / maxAmount * 120).toFloat().coerceAtLeast(2f)
                        val isHighlight = index == 0 // 标记今日
                        val barColor = if (isHighlight) AccentCyan else Color(0xFF3A6BFF)
                        Canvas(modifier = Modifier.size(10.dp, 120.dp)) {
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(0f, size.height - h),
                                size = Size(size.width, h),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(2f, 2f)
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        val day = item.date ?: ""
                        val dayNum = if (day.length >= 2) day.takeLast(2) else day
                        Text(dayNum, color = TextGray, fontSize = 8.sp, textAlign = TextAlign.Center)
                    }
                }
            }
        }
    }
}

// ==================== 三、分模型用量 ====================

data class ModelStats(
    val modelName: String,
    val totalRequests: Int,
    val totalTokens: Long,
    val dailyRequests: List<Long>,
    val dailyTokens: List<Long>
)

@Composable
fun ModelUsageSection(model: ModelStats) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = SurfaceBg)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // 显示模型全称
            val displayName = when {
                model.modelName.contains("pro", ignoreCase = true) -> "DeepSeek-V4-Pro"
                model.modelName.contains("flash", ignoreCase = true) -> "DeepSeek-V4-Flash"
                else -> model.modelName
            }
            Text(
                displayName,
                fontWeight = FontWeight.Bold,
                color = TextWhite,
                fontSize = 15.sp
            )
            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricChartCard(
                    modifier = Modifier.weight(1f),
                    title = "API 请求次数",
                    totalValue = formatNumber(model.totalRequests.toLong()),
                    dailyData = model.dailyRequests,
                    chartColor = AccentCyan,
                    isLine = true,
                    yMax = (model.dailyRequests.maxOrNull()?.times(1.3f) ?: 400f).coerceAtLeast(100f)
                )
                MetricChartCard(
                    modifier = Modifier.weight(1f),
                    title = "Tokens",
                    totalValue = formatNumber(model.totalTokens),
                    dailyData = model.dailyTokens,
                    chartColor = AccentPurple,
                    isLine = false,
                    yMax = (model.dailyTokens.maxOrNull()?.times(1.2f) ?: 1000000f).coerceAtLeast(1000f)
                )
            }
        }
    }
}

@Composable
fun MetricChartCard(
    modifier: Modifier,
    title: String,
    totalValue: String,
    dailyData: List<Long>,
    chartColor: Color,
    isLine: Boolean,
    yMax: Float
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = DarkBg)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(title, color = TextGray, fontSize = 10.sp)
            Spacer(Modifier.height(2.dp))
            Text(totalValue, color = TextWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            MiniChart(dailyData, isLine, chartColor, yMax)
        }
    }
}

@Composable
fun MiniChart(data: List<Long>, isLine: Boolean, color: Color, yMax: Float) {
    if (data.isEmpty()) return

    Canvas(modifier = Modifier.fillMaxWidth().height(60.dp)) {
        val w = size.width
        val h = size.height
        val padding = 4f
        val barW = (w - padding * 2) / data.size.coerceAtLeast(1) * 0.7f
        val gap = (w - padding * 2) / data.size.coerceAtLeast(1) * 0.3f

        if (isLine) {
            // 折线图
            val path = Path()
            data.forEachIndexed { i, value ->
                val x = padding + i * (w - padding * 2) / (data.size - 1).coerceAtLeast(1)
                val y = h - padding - (value / yMax * (h - padding * 2)).coerceIn(0f, h - padding * 2)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, color, style = Stroke(width = 2f, cap = StrokeCap.Round))
            // 底部填充
            val fillPath = Path()
            fillPath.addPath(path)
            val lastX = padding + (data.size - 1) * (w - padding * 2) / (data.size - 1).coerceAtLeast(1)
            fillPath.lineTo(lastX, h - padding)
            fillPath.lineTo(padding, h - padding)
            fillPath.close()
            drawPath(fillPath, color.copy(alpha = 0.15f))
        } else {
            // 柱状图
            data.forEachIndexed { i, value ->
                val x = padding + i * (barW + gap)
                val barH = (value / yMax * (h - padding * 2)).coerceAtLeast(2f)
                drawRoundRect(
                    color = color.copy(alpha = 0.85f),
                    topLeft = Offset(x, h - padding - barH),
                    size = Size(barW, barH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(1.5f, 1.5f)
                )
            }
        }
    }
}

// ==================== 工具函数 ====================

private fun formatNumber(num: Long): String {
    return when {
        num >= 1_000_000 -> "${num / 1_000_000},${(num % 1_000_000) / 100_000}M"
        num >= 1_000 -> NumberFormat.getNumberInstance(Locale.US).format(num)
        else -> num.toString()
    }
}

// Mock 数据已移除，仅展示真实 API 数据
