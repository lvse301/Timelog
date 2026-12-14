package com.example.timelog.ui.screen

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.timelog.util.BinGranularity
import com.example.timelog.util.ExcelExportService
import com.example.timelog.util.ProbabilityFilter
import com.example.timelog.util.SeasonGroup
import com.example.timelog.util.SolarTerm
import com.example.timelog.util.StatMode
import com.example.timelog.util.TimeRangeOption
import com.example.timelog.util.WeatherFilter
import com.example.timelog.viewmodel.AnalysisViewModel
import com.example.timelog.viewmodel.ExportMode
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisScreen(
    paddingValues: PaddingValues,
    viewModel: AnalysisViewModel = viewModel()
) {
    val context = LocalContext.current

    val timeRangeOption by viewModel.timeRangeOption.collectAsState()
    val seasonGroup by viewModel.seasonGroup.collectAsState()
    val statMode by viewModel.statMode.collectAsState()
    val binGranularity by viewModel.binGranularity.collectAsState()
    val binDataList by viewModel.binDataList.collectAsState()
    val totalCount by viewModel.totalCount.collectAsState()
    val yesCount by viewModel.yesCount.collectAsState()
    val noCount by viewModel.noCount.collectAsState()
    val coverageDays by viewModel.coverageDays.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val exportResult by viewModel.exportResult.collectAsState()
    val customStart by viewModel.customStart.collectAsState()
    val customEnd by viewModel.customEnd.collectAsState()
    val probabilityFilter by viewModel.probabilityFilter.collectAsState()
    val weatherFilter by viewModel.weatherFilter.collectAsState()
    val weatherOptions by viewModel.weatherOptions.collectAsState()
    val solarTermFilter by viewModel.solarTermFilter.collectAsState()
    val temperatureMin by viewModel.temperatureMin.collectAsState()
    val temperatureMax by viewModel.temperatureMax.collectAsState()

    var showTimeRangeMenu by remember { mutableStateOf(false) }
    var showSeasonMenu by remember { mutableStateOf(false) }
    var showGranularityMenu by remember { mutableStateOf(false) }
    var showProbabilityMenu by remember { mutableStateOf(false) }
    var showWeatherMenu by remember { mutableStateOf(false) }
    var showSolarTermMenu by remember { mutableStateOf(false) }
    var filtersExpanded by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showCustomRangeDialog by remember { mutableStateOf(false) }
    var editingCustomStart by remember { mutableStateOf(0L) }
    var editingCustomEnd by remember { mutableStateOf(0L) }
    var temperatureMinInput by remember { mutableStateOf("") }
    var temperatureMaxInput by remember { mutableStateOf("") }

    // 收起状态下的一行筛选摘要
    val temperatureSummary = if (temperatureMin != null || temperatureMax != null) {
        "温度 ${temperatureMin?.let(::formatTemperature) ?: "不限"}~" +
            (temperatureMax?.let(::formatTemperature) ?: "不限")
    } else {
        "温度不限"
    }
    val filterSummary = "${timeRangeOption.label} · ${seasonGroup.label} · " +
        "节气${solarTermFilter?.label ?: "全部"} · 概率${probabilityFilter.label} · " +
        "天气${weatherFilter.label} · $temperatureSummary"

    // 导出结果提示
    LaunchedEffect(exportResult) {
        exportResult?.let { result ->
            when (result) {
                is com.example.timelog.viewmodel.ExportResult.Success ->
                    Toast.makeText(context, "导出成功：${result.path}", Toast.LENGTH_LONG).show()

                is com.example.timelog.viewmodel.ExportResult.Failed ->
                    Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
            }
            viewModel.clearExportResult()
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("数据分析") },
                actions = {
                    OutlinedButton(onClick = { showExportDialog = true }) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.width(18.dp).height(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("导出")
                    }
                }
            )
        }
    ) { innerPadding ->
        val ld = androidx.compose.ui.unit.LayoutDirection.Ltr
        val combinedPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            bottom = innerPadding.calculateBottomPadding() + paddingValues.calculateBottomPadding(),
            start = paddingValues.calculateLeftPadding(ld),
            end = paddingValues.calculateRightPadding(ld)
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(combinedPadding)
        ) {
            // ---------- 筛选区域：默认收起，只展示一行摘要 ----------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (filtersExpanded) "筛选条件" else filterSummary,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = { filtersExpanded = !filtersExpanded }) {
                    Text(if (filtersExpanded) "收起" else "展开")
                    Icon(
                        imageVector = if (filtersExpanded) {
                            Icons.Default.KeyboardArrowUp
                        } else {
                            Icons.Default.ArrowDropDown
                        },
                        contentDescription = null
                    )
                }
            }

            if (filtersExpanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                FilterRow(label = "统计范围") {
                    Box {
                        AssistChip(
                            onClick = { showTimeRangeMenu = true },
                            label = { Text(timeRangeOption.label) },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showTimeRangeMenu,
                            onDismissRequest = { showTimeRangeMenu = false }
                        ) {
                            TimeRangeOption.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        showTimeRangeMenu = false
                                        if (option == TimeRangeOption.CUSTOM) {
                                            val now = System.currentTimeMillis()
                                            editingCustomStart = if (customStart > 0) {
                                                customStart
                                            } else {
                                                now - 29L * 24 * 60 * 60 * 1000
                                            }
                                            editingCustomEnd = if (customEnd > 0) customEnd else now
                                            showCustomRangeDialog = true
                                        } else {
                                            viewModel.setTimeRangeOption(option)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                FilterRow(label = "季节分组") {
                    Box {
                        AssistChip(
                            onClick = { showSeasonMenu = true },
                            label = { Text(seasonGroup.label) },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showSeasonMenu,
                            onDismissRequest = { showSeasonMenu = false }
                        ) {
                            SeasonGroup.entries.forEach { group ->
                                DropdownMenuItem(
                                    text = { Text(group.label) },
                                    onClick = {
                                        viewModel.setSeasonGroup(group)
                                        showSeasonMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                // ---------- 节气筛选（按时间实时计算所属节气）----------
                FilterRow(label = "节气筛选") {
                    Box {
                        AssistChip(
                            onClick = { showSolarTermMenu = true },
                            label = { Text(solarTermFilter?.label ?: "全部") },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showSolarTermMenu,
                            onDismissRequest = { showSolarTermMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("全部") },
                                onClick = {
                                    showSolarTermMenu = false
                                    viewModel.setSolarTermFilter(null)
                                }
                            )
                            SolarTerm.entries.forEach { term ->
                                DropdownMenuItem(
                                    text = { Text(term.label) },
                                    onClick = {
                                        showSolarTermMenu = false
                                        viewModel.setSolarTermFilter(term)
                                    }
                                )
                            }
                        }
                    }
                }

                // ---------- V1.2 概率筛选（图表主切换）----------
                FilterRow(label = "概率筛选") {
                    Box {
                        AssistChip(
                            onClick = { showProbabilityMenu = true },
                            label = { Text(probabilityFilter.label) },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showProbabilityMenu,
                            onDismissRequest = { showProbabilityMenu = false }
                        ) {
                            ProbabilityFilter.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    onClick = {
                                        showProbabilityMenu = false
                                        viewModel.setProbabilityFilter(option)
                                    }
                                )
                            }
                        }
                    }
                }

                // ---------- V1.2 天气筛选（仅过滤，不分组）----------
                FilterRow(label = "天气筛选") {
                    Box {
                        AssistChip(
                            onClick = { showWeatherMenu = true },
                            label = { Text(weatherFilter.label) },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showWeatherMenu,
                            onDismissRequest = { showWeatherMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(WeatherFilter.All.label) },
                                onClick = {
                                    showWeatherMenu = false
                                    viewModel.setWeatherFilter(WeatherFilter.All)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(WeatherFilter.Empty.label) },
                                onClick = {
                                    showWeatherMenu = false
                                    viewModel.setWeatherFilter(WeatherFilter.Empty)
                                }
                            )
                            weatherOptions.forEach { weather ->
                                DropdownMenuItem(
                                    text = { Text(weather) },
                                    onClick = {
                                        showWeatherMenu = false
                                        viewModel.setWeatherFilter(WeatherFilter.Value(weather))
                                    }
                                )
                            }
                        }
                    }
                }

                // ---------- V1.2 温度区间筛选 ----------
                FilterRow(label = "温度区间") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = temperatureMinInput,
                            onValueChange = { temperatureMinInput = it },
                            label = { Text("最低") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = temperatureMaxInput,
                            onValueChange = { temperatureMaxInput = it },
                            label = { Text("最高") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                val minText = temperatureMinInput.trim()
                                val maxText = temperatureMaxInput.trim()
                                val min = minText.toDoubleOrNull()
                                val max = maxText.toDoubleOrNull()
                                when {
                                    minText.isNotEmpty() && min == null ->
                                        Toast.makeText(context, "最低温度需为数字", Toast.LENGTH_SHORT).show()

                                    maxText.isNotEmpty() && max == null ->
                                        Toast.makeText(context, "最高温度需为数字", Toast.LENGTH_SHORT).show()

                                    min != null && max != null && min > max ->
                                        Toast.makeText(context, "最低温度不能高于最高温度", Toast.LENGTH_SHORT).show()

                                    else -> viewModel.setTemperatureRange(min, max)
                                }
                            }
                        ) { Text("应用") }
                    }
                }

                FilterRow(label = "统计模式") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = statMode == StatMode.COUNT,
                            onClick = { viewModel.setStatMode(StatMode.COUNT) },
                            label = { Text("原始计数") }
                        )
                        FilterChip(
                            selected = statMode == StatMode.RATIO,
                            onClick = { viewModel.setStatMode(StatMode.RATIO) },
                            label = { Text("相对占比") }
                        )
                    }
                }

                FilterRow(label = "图表粒度") {
                    Box {
                        AssistChip(
                            onClick = { showGranularityMenu = true },
                            label = { Text(binGranularity.label) },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showGranularityMenu,
                            onDismissRequest = { showGranularityMenu = false }
                        ) {
                            listOf(
                                BinGranularity.BIN_1MIN,
                                BinGranularity.BIN_5MIN,
                                BinGranularity.BIN_10MIN,
                                BinGranularity.BIN_15MIN,
                                BinGranularity.BIN_30MIN
                            ).forEach { gran ->
                                DropdownMenuItem(
                                    text = { Text(gran.label) },
                                    onClick = {
                                        viewModel.setBinGranularity(gran)
                                        showGranularityMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
                }
            }

            HorizontalDivider()

            // ---------- 汇总信息 ----------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Column {
                    Text("总记录", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    Text(
                        text = totalCount.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column {
                    Text("覆盖天数", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    Text(
                        text = coverageDays.toString(),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Column {
                    Text("当前粒度", style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                    Text(
                        text = binGranularity.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // ---------- V1.2 图表顶部统计提示 ----------
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp)
            ) {
                Text(
                    text = buildString {
                        append("命中 $totalCount 条 · 是 $yesCount 条 · 否 $noCount 条")
                        if (totalCount < 10) append(" · 样本过少，仅作参考")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (totalCount < 10) Color(0xFFF57C00) else Color.Gray
                )
            }

            // ---------- 图表（占满剩余空间，内部可滚动/缩放）----------
            if (isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            } else if (totalCount == 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentAlignment = Alignment.Center
                ) {
                    Text("暂无匹配记录", color = Color.Gray, fontSize = 16.sp)
                }
            } else {
                Column(modifier = Modifier.weight(1f)) {
                    VerticalBarChart(
                        binDataList = binDataList,
                        statMode = statMode,
                        probabilityFilter = probabilityFilter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                    Text(
                        text = "提示：上下拖动滚动 0~24 点，双指缩放查看更细时段",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                }
            }
        }
    }

    if (showCustomRangeDialog) {
        CustomRangeDialog(
            initialStart = editingCustomStart,
            initialEnd = editingCustomEnd,
            onDismiss = { showCustomRangeDialog = false },
            onConfirm = { startDate, endDate ->
                if (startDate > endDate) {
                    Toast.makeText(context, "起始日期不能晚于结束日期", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.setCustomRange(startOfDay(startDate), endOfDay(endDate))
                    showCustomRangeDialog = false
                }
            }
        )
    }

    if (showExportDialog) {
        ExportDialog(
            onDismiss = { showExportDialog = false },
            onExportSelected = {
                viewModel.exportExcel(ExportMode.SELECTED)
                showExportDialog = false
            },
            onExportMonth = { year, month ->
                viewModel.exportExcel(ExportMode.MONTH, year, month)
                showExportDialog = false
            },
            onExportYear = { year ->
                viewModel.exportExcel(ExportMode.YEAR, year = year)
                showExportDialog = false
            }
        )
    }
}

@Composable
private fun CustomRangeDialog(
    initialStart: Long,
    initialEnd: Long,
    onDismiss: () -> Unit,
    onConfirm: (startDate: Long, endDate: Long) -> Unit
) {
    var startDate by remember { mutableStateOf(initialStart) }
    var endDate by remember { mutableStateOf(initialEnd) }
    var pickingStart by remember { mutableStateOf(false) }
    var pickingEnd by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("自定义时间范围") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { pickingStart = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("起始日期：${com.example.timelog.util.TimeUtils.formatDate(startDate)}")
                }
                OutlinedButton(
                    onClick = { pickingEnd = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("结束日期：${com.example.timelog.util.TimeUtils.formatDate(endDate)}")
                }
                Text(
                    text = "起始日 00:00:00 至结束日 23:59:59，支持跨多年",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(startDate, endDate) }) { Text("确定") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )

    if (pickingStart) {
        val calendar = Calendar.getInstance().apply { timeInMillis = startDate }
        AppDatePickerDialog(
            initialYear = calendar.get(Calendar.YEAR),
            initialMonth = calendar.get(Calendar.MONTH) + 1,
            initialDay = calendar.get(Calendar.DAY_OF_MONTH),
            onDismiss = { pickingStart = false },
            onConfirm = { year, month, day ->
                startDate = localDateMillis(year, month, day)
                pickingStart = false
            }
        )
    }

    if (pickingEnd) {
        val calendar = Calendar.getInstance().apply { timeInMillis = endDate }
        AppDatePickerDialog(
            initialYear = calendar.get(Calendar.YEAR),
            initialMonth = calendar.get(Calendar.MONTH) + 1,
            initialDay = calendar.get(Calendar.DAY_OF_MONTH),
            onDismiss = { pickingEnd = false },
            onConfirm = { year, month, day ->
                endDate = localDateMillis(year, month, day)
                pickingEnd = false
            }
        )
    }
}

private fun formatTemperature(value: Double): String =
    if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()

private fun localDateMillis(year: Int, month: Int, day: Int): Long {
    return Calendar.getInstance().apply {
        clear()
        set(year, month - 1, day)
    }.timeInMillis
}

private fun startOfDay(timestamp: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

private fun endOfDay(timestamp: Long): Long {
    return Calendar.getInstance().apply {
        timeInMillis = timestamp
        set(Calendar.HOUR_OF_DAY, 23)
        set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59)
        set(Calendar.MILLISECOND, 999)
    }.timeInMillis
}

@Composable
fun FilterRow(
    label: String,
    content: @Composable () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = Color.Gray,
            modifier = Modifier.width(76.dp)
        )
        content()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportDialog(
    onDismiss: () -> Unit,
    onExportSelected: () -> Unit,
    onExportMonth: (Int, Int) -> Unit,
    onExportYear: (Int) -> Unit
) {
    val currentYear = Calendar.getInstance().get(Calendar.YEAR)
    val currentMonth = Calendar.getInstance().get(Calendar.MONTH) + 1

    var selectedYear by remember { mutableStateOf(currentYear) }
    var selectedMonth by remember { mutableStateOf(currentMonth) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出Excel") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(
                    text = "保存位置：${ExcelExportService.RELATIVE_DIR}（自动保存，无需选择目录）",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.Gray
                )

                HorizontalDivider()

                Button(onClick = onExportSelected, modifier = Modifier.fillMaxWidth()) {
                    Text("导出当前筛选范围")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("年月：")
                    var showYearMenu by remember { mutableStateOf(false) }
                    Box {
                        AssistChip(
                            onClick = { showYearMenu = true },
                            label = { Text("${selectedYear}年") },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showYearMenu,
                            onDismissRequest = { showYearMenu = false }
                        ) {
                            (currentYear - 5..currentYear).reversed().forEach { year ->
                                DropdownMenuItem(
                                    text = { Text("${year}年") },
                                    onClick = {
                                        selectedYear = year
                                        showYearMenu = false
                                    }
                                )
                            }
                        }
                    }
                    var showMonthMenu by remember { mutableStateOf(false) }
                    Box {
                        AssistChip(
                            onClick = { showMonthMenu = true },
                            label = { Text("${selectedMonth}月") },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showMonthMenu,
                            onDismissRequest = { showMonthMenu = false }
                        ) {
                            (1..12).forEach { month ->
                                DropdownMenuItem(
                                    text = { Text("${month}月") },
                                    onClick = {
                                        selectedMonth = month
                                        showMonthMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
                Button(onClick = { onExportMonth(selectedYear, selectedMonth) }, modifier = Modifier.fillMaxWidth()) {
                    Text("导出指定月份")
                }

                var showYearExportMenu by remember { mutableStateOf(false) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("年份：")
                    Box {
                        AssistChip(
                            onClick = { showYearExportMenu = true },
                            label = { Text("${selectedYear}年") },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) }
                        )
                        DropdownMenu(
                            expanded = showYearExportMenu,
                            onDismissRequest = { showYearExportMenu = false }
                        ) {
                            (currentYear - 5..currentYear).reversed().forEach { year ->
                                DropdownMenuItem(
                                    text = { Text("${year}年") },
                                    onClick = {
                                        selectedYear = year
                                        showYearExportMenu = false
                                    }
                                )
                            }
                        }
                    }
                }
                Button(onClick = { onExportYear(selectedYear) }, modifier = Modifier.fillMaxWidth()) {
                    Text("导出指定年份")
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
