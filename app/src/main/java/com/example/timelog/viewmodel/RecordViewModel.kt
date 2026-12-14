package com.example.timelog.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.room.withTransaction
import com.example.timelog.TimeLogApplication
import com.example.timelog.data.EventRecord
import com.example.timelog.util.ExcelImportService
import com.example.timelog.util.ImportParseResult
import com.example.timelog.util.TimeUtils
import com.example.timelog.util.parseTemperatureValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch

class RecordViewModel(application: Application) : AndroidViewModel(application) {

    private val database = (application as TimeLogApplication).database
    private val eventDao = database.eventDao()

    private val importResetVersion = MutableStateFlow(0)

    @OptIn(ExperimentalCoroutinesApi::class)
    val records: Flow<PagingData<EventRecord>> = importResetVersion.flatMapLatest {
        Pager(
            config = PagingConfig(
                pageSize = 30,
                initialLoadSize = 30,
                enablePlaceholders = false
            ),
            pagingSourceFactory = { eventDao.pagingSource() }
        ).flow
    }.cachedIn(viewModelScope)

    private val _showAddDialog = MutableStateFlow(false)
    val showAddDialog: StateFlow<Boolean> = _showAddDialog.asStateFlow()

    private val _newEventText = MutableStateFlow("")
    val newEventText: StateFlow<String> = _newEventText.asStateFlow()

    // 新增记录弹窗的附加字段
    private val _newWeather = MutableStateFlow("")
    val newWeather: StateFlow<String> = _newWeather.asStateFlow()

    private val _newTemperature = MutableStateFlow("")
    val newTemperature: StateFlow<String> = _newTemperature.asStateFlow()

    private val _newProbability = MutableStateFlow<String?>(null)
    val newProbability: StateFlow<String?> = _newProbability.asStateFlow()

    // 新增记录的时间：默认当前系统时间，可在弹窗中修改
    private val _newTimestamp = MutableStateFlow(TimeUtils.now())
    val newTimestamp: StateFlow<Long> = _newTimestamp.asStateFlow()

    private val _saveSuccess = MutableStateFlow(false)
    val saveSuccess: StateFlow<Boolean> = _saveSuccess.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    // 表头校验失败弹窗信息（含实际识别到的全部表头）
    private val _headerError = MutableStateFlow<HeaderErrorInfo?>(null)
    val headerError: StateFlow<HeaderErrorInfo?> = _headerError.asStateFlow()

    private val _editingRecord = MutableStateFlow<EventRecord?>(null)
    val editingRecord: StateFlow<EventRecord?> = _editingRecord.asStateFlow()

    private val _importProgress = MutableStateFlow<ImportProgress?>(null)
    val importProgress: StateFlow<ImportProgress?> = _importProgress.asStateFlow()

    private val _importSummary = MutableStateFlow<ImportSummary?>(null)
    val importSummary: StateFlow<ImportSummary?> = _importSummary.asStateFlow()

    fun openAddDialog() {
        _newTimestamp.value = TimeUtils.now()
        _newEventText.value = ""
        _newWeather.value = ""
        _newTemperature.value = ""
        _newProbability.value = null
        _showAddDialog.value = true
    }

    fun dismissAddDialog() {
        _showAddDialog.value = false
    }

    fun updateNewTimestamp(timestamp: Long) {
        _newTimestamp.value = timestamp
    }

    fun updateEventText(text: String) {
        _newEventText.value = text
    }

    fun updateNewWeather(text: String) {
        _newWeather.value = text
    }

    fun updateNewTemperature(text: String) {
        _newTemperature.value = text
    }

    /** null 表示“空” */
    fun updateNewProbability(probability: String?) {
        _newProbability.value = probability
    }

    fun saveRecord() {
        val text = _newEventText.value.trim()
        if (text.isEmpty()) {
            _errorMessage.value = "事件内容不能为空"
            return
        }

        val temperatureText = _newTemperature.value.trim().takeIf { it.isNotEmpty() }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                eventDao.insert(
                    EventRecord(
                        timestamp = _newTimestamp.value,
                        eventText = text,
                        weather = _newWeather.value.trim().takeIf { it.isNotEmpty() },
                        temperatureText = temperatureText,
                        temperatureValue = parseTemperatureValue(temperatureText),
                        probability = _newProbability.value?.trim()?.takeIf { it.isNotEmpty() }
                    )
                )
                _saveSuccess.value = true
                _showAddDialog.value = false
            } catch (e: Exception) {
                _errorMessage.value = "保存失败：${e.message}"
            }
        }
    }

    fun openEditDialog(record: EventRecord) {
        _editingRecord.value = record
    }

    fun dismissEditDialog() {
        _editingRecord.value = null
    }

    fun saveEditedRecord(
        id: Long,
        timestamp: Long,
        eventText: String,
        weather: String?,
        temperatureText: String?,
        probability: String?
    ) {
        val text = eventText.trim()
        if (text.isEmpty()) {
            _errorMessage.value = "事件内容不能为空"
            return
        }

        val normalizedTemperature = temperatureText?.trim()?.takeIf { it.isNotEmpty() }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                eventDao.updateRecord(
                    id = id,
                    timestamp = timestamp,
                    eventText = text,
                    weather = weather?.trim()?.takeIf { it.isNotEmpty() },
                    temperatureText = normalizedTemperature,
                    temperatureValue = parseTemperatureValue(normalizedTemperature),
                    probability = probability?.trim()?.takeIf { it.isNotEmpty() }
                )
                _editingRecord.value = null
                _saveSuccess.value = true
            } catch (e: Exception) {
                _errorMessage.value = "保存失败：${e.message}"
            }
        }
    }

    fun deleteRecord(record: EventRecord) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                eventDao.delete(record)
            } catch (e: Exception) {
                _errorMessage.value = "删除失败：${e.message}"
            }
        }
    }

    fun importExcel(uri: Uri) {
        if (_importProgress.value != null) return

        _importProgress.value = ImportProgress()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                when (val result = ExcelImportService.readRows(getApplication(), uri)) {
                    is ImportParseResult.HeaderMissing -> {
                        _headerError.value = HeaderErrorInfo(
                            message = result.message,
                            detectedHeaders = result.detectedHeaders
                        )
                    }

                    is ImportParseResult.Error -> {
                        _errorMessage.value = "导入失败：${result.message}"
                    }

                    is ImportParseResult.Success -> {
                        processImportRows(result)
                    }
                }
            } catch (e: Exception) {
                _errorMessage.value = "导入失败：${e.message ?: "文件读取异常"}"
            } finally {
                _importProgress.value = null
            }
        }
    }

    private suspend fun processImportRows(result: ImportParseResult.Success) {
        val rows = result.rows
        val totalRows = rows.size
        val seenInFile = HashSet<Long>()
        val batch = ArrayList<EventRecord>(500)

        var importedCount = 0
        var invalidCount = 0
        var duplicateCount = 0

        suspend fun flushBatch() {
            if (batch.isEmpty()) return
            val outcome = database.withTransaction {
                val existing = eventDao.getExistingTimestamps(
                    batch.map { it.timestamp }
                ).toHashSet()
                val toInsert = batch.filter { it.timestamp !in existing }
                if (toInsert.isNotEmpty()) {
                    eventDao.insertAll(toInsert)
                }
                ImportBatchOutcome(
                    inserted = toInsert.size,
                    duplicates = batch.size - toInsert.size
                )
            }
            importedCount += outcome.inserted
            duplicateCount += outcome.duplicates
            batch.clear()
        }

        rows.forEachIndexed { index, row ->
            if (index == 0 || (index + 1) % 20 == 0 || index == rows.lastIndex) {
                _importProgress.value = ImportProgress(index + 1, totalRows)
            }

            // 日期只支持 yyyy/M/d HH:mm，解析失败直接跳过该行
            val timestamp = runCatching {
                ExcelImportService.parseTimestamp(row.dateCell)
            }.getOrNull()
            if (timestamp == null) {
                invalidCount++
                return@forEachIndexed
            }

            // 事件允许为空，原样存空字符串
            val eventText = row.eventText?.trim().orEmpty()

            // 概率未填写无法做图表分析，跳过该行
            val probability = row.probability?.trim()?.takeIf { it.isNotEmpty() }
            if (probability == null) {
                invalidCount++
                return@forEachIndexed
            }

            // 温度原始文本照存；数值能解析就存，解析不到仅让数值为空，不算异常
            val temperatureText = row.temperatureText?.trim()
            val temperatureValue = parseTemperatureValue(temperatureText)

            if (!seenInFile.add(timestamp)) {
                duplicateCount++
                return@forEachIndexed
            }

            batch.add(
                EventRecord(
                    timestamp = timestamp,
                    eventText = eventText,
                    weather = row.weather,
                    temperatureText = temperatureText,
                    temperatureValue = temperatureValue,
                    probability = probability
                )
            )
            if (batch.size == 500) {
                flushBatch()
            }
        }

        flushBatch()
        importResetVersion.value++
        _importSummary.value = ImportSummary(
            importedCount = importedCount,
            invalidCount = invalidCount,
            duplicateCount = duplicateCount
        )
    }

    fun dismissImportSummary() {
        _importSummary.value = null
    }

    fun dismissHeaderError() {
        _headerError.value = null
    }

    fun clearSaveSuccess() {
        _saveSuccess.value = false
    }

    fun clearError() {
        _errorMessage.value = null
    }
}

data class ImportProgress(
    val currentRow: Int = 0,
    val totalRows: Int = 0
)

data class ImportSummary(
    val importedCount: Int,
    val invalidCount: Int,
    val duplicateCount: Int
)

/** 表头校验失败信息：打印实际识别到的全部表头便于排查 */
data class HeaderErrorInfo(
    val message: String,
    val detectedHeaders: List<String>
)

private data class ImportBatchOutcome(
    val inserted: Int,
    val duplicates: Int
)
