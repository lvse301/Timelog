package com.example.timelog.ui.screen

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.timelog.data.EventRecord
import com.example.timelog.util.TimeUtils
import com.example.timelog.viewmodel.RecordViewModel
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordScreen(
    paddingValues: PaddingValues,
    viewModel: RecordViewModel = viewModel()
) {
    val context = LocalContext.current
    val records = viewModel.records.collectAsLazyPagingItems()

    val showDialog by viewModel.showAddDialog.collectAsState()
    val newEventText by viewModel.newEventText.collectAsState()
    val newWeather by viewModel.newWeather.collectAsState()
    val newTemperature by viewModel.newTemperature.collectAsState()
    val newProbability by viewModel.newProbability.collectAsState()
    val newTimestamp by viewModel.newTimestamp.collectAsState()
    val saveSuccess by viewModel.saveSuccess.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val editingRecord by viewModel.editingRecord.collectAsState()
    val importProgress by viewModel.importProgress.collectAsState()
    val importSummary by viewModel.importSummary.collectAsState()
    val headerError by viewModel.headerError.collectAsState()

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let(viewModel::importExcel)
    }

    LaunchedEffect(errorMessage) {
        errorMessage?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    LaunchedEffect(saveSuccess) {
        if (saveSuccess) {
            Toast.makeText(context, "保存成功", Toast.LENGTH_SHORT).show()
            viewModel.clearSaveSuccess()
        }
    }

    val actions: @Composable () -> Unit = {
        RecordActions(
            onAdd = viewModel::openAddDialog,
            onImport = {
                filePicker.launch(
                    arrayOf("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                )
            }
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = { TopAppBar(title = { Text("时段记录") }) }
    ) { innerPadding ->
        val ld = androidx.compose.ui.unit.LayoutDirection.Ltr
        val combinedPadding = PaddingValues(
            top = innerPadding.calculateTopPadding(),
            bottom = innerPadding.calculateBottomPadding() + paddingValues.calculateBottomPadding(),
            start = paddingValues.calculateLeftPadding(ld),
            end = paddingValues.calculateRightPadding(ld)
        )

        when (val refresh = records.loadState.refresh) {
            is LoadState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize().padding(combinedPadding),
                    contentAlignment = Alignment.Center
                ) { CircularProgressIndicator() }
            }

            is LoadState.Error -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(combinedPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    actions()
                    Spacer(Modifier.height(16.dp))
                    Text("记录加载失败：${refresh.error.message}", color = Color.Gray)
                    TextButton(onClick = records::retry) { Text("重试") }
                }
            }

            is LoadState.NotLoading -> {
                if (records.itemCount == 0) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(combinedPadding),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            actions()
                            Text("暂无记录，可新增或导入 Excel", color = Color.Gray, fontSize = 14.sp)
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(combinedPadding)
                    ) {
                        Box(
                            modifier = Modifier.fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) { actions() }

                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().weight(1f),
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item {
                                Text(
                                    text = "单击编辑 · 长按删除",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.Gray,
                                    modifier = Modifier.padding(bottom = 8.dp)
                                )
                            }

                            items(
                                count = records.itemCount,
                                key = { index -> records[index]?.id ?: index }
                            ) { index ->
                                records[index]?.let { record ->
                                    RecordItem(
                                        record = record,
                                        onClick = { viewModel.openEditDialog(record) },
                                        onLongPress = {
                                            viewModel.deleteRecord(record)
                                            Toast.makeText(context, "已删除", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                            }

                            when (val append = records.loadState.append) {
                                is LoadState.Loading -> item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                                        horizontalArrangement = Arrangement.Center
                                    ) { CircularProgressIndicator() }
                                }

                                is LoadState.Error -> item {
                                    TextButton(
                                        onClick = records::retry,
                                        modifier = Modifier.fillMaxWidth()
                                    ) { Text("加载失败，点击重试：${append.error.message}") }
                                }

                                is LoadState.NotLoading -> {
                                    if (append.endOfPaginationReached) {
                                        item {
                                            Text(
                                                text = "没有更多记录",
                                                color = Color.Gray,
                                                style = MaterialTheme.typography.bodySmall,
                                                modifier = Modifier.fillMaxWidth().padding(12.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showDialog) {
        AddRecordDialog(
            timestamp = newTimestamp,
            eventText = newEventText,
            weather = newWeather,
            temperature = newTemperature,
            probability = newProbability,
            onTimestampChange = viewModel::updateNewTimestamp,
            onTextChange = viewModel::updateEventText,
            onWeatherChange = viewModel::updateNewWeather,
            onTemperatureChange = viewModel::updateNewTemperature,
            onProbabilityChange = viewModel::updateNewProbability,
            onSave = viewModel::saveRecord,
            onDismiss = viewModel::dismissAddDialog
        )
    }

    editingRecord?.let { record ->
        EditRecordDialog(
            record = record,
            onDismiss = viewModel::dismissEditDialog,
            onSave = viewModel::saveEditedRecord
        )
    }

    importProgress?.let { progress ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("正在导入 Excel") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        if (progress.totalRows > 0) {
                            "当前行 ${progress.currentRow} / 总行数 ${progress.totalRows}"
                        } else {
                            "正在读取文件..."
                        }
                    )
                }
            },
            confirmButton = {}
        )
    }

    importSummary?.let { summary ->
        AlertDialog(
            onDismissRequest = viewModel::dismissImportSummary,
            title = { Text("导入完成") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("✅ 成功导入：${summary.importedCount} 条")
                    Text("⚠️ 日期解析失败 / 必要数据异常：${summary.invalidCount} 条")
                    Text("⚠️ 时间重复（数据库已有）：${summary.duplicateCount} 条")
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissImportSummary) { Text("确定") }
            }
        )
    }

    // 表头校验失败：弹窗展示实际识别到的全部表头，便于排查
    headerError?.let { error ->
        AlertDialog(
            onDismissRequest = viewModel::dismissHeaderError,
            title = { Text("表头不匹配") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(error.message)
                    Text(
                        text = "需要表头：日期、天气、温度、事件、概率",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.Gray
                    )
                    Text(
                        text = if (error.detectedHeaders.isEmpty()) {
                            "当前识别到的表头：无"
                        } else {
                            "当前识别到的表头：" + error.detectedHeaders.joinToString("、")
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissHeaderError) { Text("确定") }
            }
        )
    }
}

@Composable
private fun RecordActions(onAdd: () -> Unit, onImport: () -> Unit) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Button(onClick = onAdd, modifier = Modifier.height(48.dp)) {
            Icon(Icons.Default.Add, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("新增记录", fontSize = 16.sp)
        }
        OutlinedButton(onClick = onImport, modifier = Modifier.height(48.dp)) {
            Text("导入 Excel", fontSize = 16.sp)
        }
    }
}

@Composable
fun RecordItem(
    record: EventRecord,
    onClick: () -> Unit,
    onLongPress: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().pointerInput(record.id) {
            detectTapGestures(
                onTap = { onClick() },
                onLongPress = { onLongPress() }
            )
        },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = TimeUtils.formatDateTime(record.timestamp),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = record.eventText,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 4.dp)
            )
            // V1.2：天气 / 温度 / 概率（有值才展示）
            val extraInfo = listOfNotNull(
                record.weather?.takeIf { it.isNotBlank() }?.let { "天气：$it" },
                record.temperatureText?.takeIf { it.isNotBlank() }?.let { "温度：$it" },
                record.probability?.takeIf { it.isNotBlank() }?.let { "概率：$it" }
            ).joinToString("　")
            if (extraInfo.isNotEmpty()) {
                Text(
                    text = extraInfo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.Gray,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
    }
}

@Composable
fun AddRecordDialog(
    timestamp: Long,
    eventText: String,
    weather: String,
    temperature: String,
    probability: String?,
    onTimestampChange: (Long) -> Unit,
    onTextChange: (String) -> Unit,
    onWeatherChange: (String) -> Unit,
    onTemperatureChange: (String) -> Unit,
    onProbabilityChange: (String?) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增记录") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 时间可点击修改，默认当前系统时间
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("日期：${TimeUtils.formatDate(timestamp)}") }

                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val c = Calendar.getInstance().apply { timeInMillis = timestamp }
                    Text(
                        "时间：%02d:%02d:%02d".format(
                            c.get(Calendar.HOUR_OF_DAY),
                            c.get(Calendar.MINUTE),
                            c.get(Calendar.SECOND)
                        )
                    )
                }
                OutlinedTextField(
                    value = eventText,
                    onValueChange = onTextChange,
                    label = { Text("事件内容") },
                    placeholder = { Text("记录发生了什么...") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3
                )
                OutlinedTextField(
                    value = weather,
                    onValueChange = onWeatherChange,
                    label = { Text("天气") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                OutlinedTextField(
                    value = temperature,
                    onValueChange = onTemperatureChange,
                    label = { Text("温度") },
                    placeholder = { Text("如 26.5") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                ProbabilitySelector(
                    probability = probability,
                    onProbabilityChange = onProbabilityChange
                )
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text("保存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )

    if (showDatePicker) {
        val current = Calendar.getInstance().apply { timeInMillis = timestamp }
        AppDatePickerDialog(
            initialYear = current.get(Calendar.YEAR),
            initialMonth = current.get(Calendar.MONTH) + 1,
            initialDay = current.get(Calendar.DAY_OF_MONTH),
            onDismiss = { showDatePicker = false },
            onConfirm = { year, month, day ->
                val calendar = Calendar.getInstance().apply { timeInMillis = timestamp }
                calendar.set(year, month - 1, day)
                onTimestampChange(calendar.timeInMillis)
                showDatePicker = false
            }
        )
    }

    if (showTimePicker) {
        val current = Calendar.getInstance().apply { timeInMillis = timestamp }
        AppTimePickerDialog(
            initialHour = current.get(Calendar.HOUR_OF_DAY),
            initialMinute = current.get(Calendar.MINUTE),
            initialSecond = current.get(Calendar.SECOND),
            onDismiss = { showTimePicker = false },
            onConfirm = { hour, minute, second ->
                val calendar = Calendar.getInstance().apply { timeInMillis = timestamp }
                calendar.set(Calendar.HOUR_OF_DAY, hour)
                calendar.set(Calendar.MINUTE, minute)
                calendar.set(Calendar.SECOND, second)
                calendar.set(Calendar.MILLISECOND, 0)
                onTimestampChange(calendar.timeInMillis)
                showTimePicker = false
            }
        )
    }
}

/** 概率选择：是 / 否 / 空（null 表示空） */
@Composable
private fun ProbabilitySelector(
    probability: String?,
    onProbabilityChange: (String?) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val display = probability?.takeIf { it.isNotBlank() } ?: "空"

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("概率：", style = MaterialTheme.typography.bodyMedium, color = Color.Gray)
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(display)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false }
            ) {
                listOf("是", "否", "空").forEach { option ->
                    DropdownMenuItem(
                        text = { Text(option) },
                        onClick = {
                            expanded = false
                            onProbabilityChange(if (option == "空") null else option)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun EditRecordDialog(
    record: EventRecord,
    onDismiss: () -> Unit,
    onSave: (
        id: Long,
        timestamp: Long,
        eventText: String,
        weather: String?,
        temperatureText: String?,
        probability: String?
    ) -> Unit
) {
    val calendar = remember(record.id) {
        Calendar.getInstance().apply { timeInMillis = record.timestamp }
    }
    var eventText by remember(record.id) { mutableStateOf(record.eventText) }
    var weather by remember(record.id) { mutableStateOf(record.weather.orEmpty()) }
    var temperature by remember(record.id) { mutableStateOf(record.temperatureText.orEmpty()) }
    var probability by remember(record.id) { mutableStateOf(record.probability) }
    var displayTimestamp by remember(record.id) { mutableStateOf(record.timestamp) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("编辑记录") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { showDatePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("日期：${TimeUtils.formatDate(displayTimestamp)}") }

                OutlinedButton(
                    onClick = { showTimePicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val c = Calendar.getInstance().apply { timeInMillis = displayTimestamp }
                    Text(
                        "时间：%02d:%02d:%02d".format(
                            c.get(Calendar.HOUR_OF_DAY),
                            c.get(Calendar.MINUTE),
                            c.get(Calendar.SECOND)
                        )
                    )
                }

                OutlinedTextField(
                    value = eventText,
                    onValueChange = { eventText = it },
                    label = { Text("事件内容") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = false,
                    maxLines = 3
                )

                // V1.2 新增三项编辑控件
                OutlinedTextField(
                    value = weather,
                    onValueChange = { weather = it },
                    label = { Text("天气") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                OutlinedTextField(
                    value = temperature,
                    onValueChange = { temperature = it },
                    label = { Text("温度") },
                    placeholder = { Text("如 26.5") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                // 概率下拉（是 / 否 / 空），回显已有值
                ProbabilitySelector(
                    probability = probability,
                    onProbabilityChange = { probability = it }
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(record.id, displayTimestamp, eventText, weather, temperature, probability)
                }
            ) {
                Text("保存")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
    )

    if (showDatePicker) {
        val current = Calendar.getInstance().apply { timeInMillis = displayTimestamp }
        AppDatePickerDialog(
            initialYear = current.get(Calendar.YEAR),
            initialMonth = current.get(Calendar.MONTH) + 1,
            initialDay = current.get(Calendar.DAY_OF_MONTH),
            onDismiss = { showDatePicker = false },
            onConfirm = { year, month, day ->
                calendar.set(year, month - 1, day)
                displayTimestamp = calendar.timeInMillis
                showDatePicker = false
            }
        )
    }

    if (showTimePicker) {
        val current = Calendar.getInstance().apply { timeInMillis = displayTimestamp }
        AppTimePickerDialog(
            initialHour = current.get(Calendar.HOUR_OF_DAY),
            initialMinute = current.get(Calendar.MINUTE),
            initialSecond = current.get(Calendar.SECOND),
            onDismiss = { showTimePicker = false },
            onConfirm = { hour, minute, second ->
                calendar.set(Calendar.HOUR_OF_DAY, hour)
                calendar.set(Calendar.MINUTE, minute)
                calendar.set(Calendar.SECOND, second)
                calendar.set(Calendar.MILLISECOND, 0)
                displayTimestamp = calendar.timeInMillis
                showTimePicker = false
            }
        )
    }
}
