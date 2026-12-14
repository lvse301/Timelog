package com.example.timelog.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.timelog.TimeLogApplication
import com.example.timelog.data.EventRecord
import com.example.timelog.util.AggregationUtils
import com.example.timelog.util.BinData
import com.example.timelog.util.BinGranularity
import com.example.timelog.util.ExcelExportService
import com.example.timelog.util.PROBABILITY_NO
import com.example.timelog.util.PROBABILITY_YES
import com.example.timelog.util.ProbabilityFilter
import com.example.timelog.util.SeasonGroup
import com.example.timelog.util.SolarTerm
import com.example.timelog.util.SolarTermUtils
import com.example.timelog.util.StatMode
import com.example.timelog.util.TimeRangeOption
import com.example.timelog.util.TimeUtils
import com.example.timelog.util.WeatherFilter
import com.example.timelog.util.matches
import com.example.timelog.util.parseTemperatureValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AnalysisViewModel(application: Application) : AndroidViewModel(application) {

    private val eventDao = (application as TimeLogApplication).database.eventDao()

    // ========== 筛选条件 ==========
    private val _timeRangeOption = MutableStateFlow(TimeRangeOption.MONTH)
    val timeRangeOption: StateFlow<TimeRangeOption> = _timeRangeOption.asStateFlow()

    private val _seasonGroup = MutableStateFlow(SeasonGroup.ALL)
    val seasonGroup: StateFlow<SeasonGroup> = _seasonGroup.asStateFlow()

    private val _statMode = MutableStateFlow(StatMode.COUNT)
    val statMode: StateFlow<StatMode> = _statMode.asStateFlow()

    private val _binGranularity = MutableStateFlow(BinGranularity.BIN_1MIN)
    val binGranularity: StateFlow<BinGranularity> = _binGranularity.asStateFlow()

    // 自定义时间范围
    private val _customStart = MutableStateFlow(0L)
    private val _customEnd = MutableStateFlow(0L)
    val customStart: StateFlow<Long> = _customStart.asStateFlow()
    val customEnd: StateFlow<Long> = _customEnd.asStateFlow()

    // ========== V1.2 图表增量筛选 ==========
    private val _probabilityFilter = MutableStateFlow(ProbabilityFilter.ALL)
    val probabilityFilter: StateFlow<ProbabilityFilter> = _probabilityFilter.asStateFlow()

    private val _weatherFilter = MutableStateFlow<WeatherFilter>(WeatherFilter.All)
    val weatherFilter: StateFlow<WeatherFilter> = _weatherFilter.asStateFlow()

    // 节气筛选：null = 全部
    private val _solarTermFilter = MutableStateFlow<SolarTerm?>(null)
    val solarTermFilter: StateFlow<SolarTerm?> = _solarTermFilter.asStateFlow()

    private val _weatherOptions = MutableStateFlow<List<String>>(emptyList())
    val weatherOptions: StateFlow<List<String>> = _weatherOptions.asStateFlow()

    private val _temperatureMin = MutableStateFlow<Double?>(null)
    private val _temperatureMax = MutableStateFlow<Double?>(null)
    val temperatureMin: StateFlow<Double?> = _temperatureMin.asStateFlow()
    val temperatureMax: StateFlow<Double?> = _temperatureMax.asStateFlow()

    // 图表命中集（时间 → 季节 → 概率 → 天气 → 温度 全部过滤后），供聚合与图表使用
    private var chartRecords: List<EventRecord> = emptyList()

    // ========== 计算后的时间范围 ==========
    private val _effectiveTimeRange = MutableStateFlow<Pair<Long, Long>>(0L to 0L)
    val effectiveTimeRange: StateFlow<Pair<Long, Long>> = _effectiveTimeRange.asStateFlow()

    // ========== 筛选后的原始记录（时间 + 季节，用于导出）==========
    private val _filteredRecords = MutableStateFlow<List<EventRecord>>(emptyList())
    val filteredRecords: StateFlow<List<EventRecord>> = _filteredRecords.asStateFlow()

    // ========== 聚合结果 ==========
    private val _binDataList = MutableStateFlow<List<BinData>>(emptyList())
    val binDataList: StateFlow<List<BinData>> = _binDataList.asStateFlow()

    // ========== 汇总信息 ==========
    private val _totalCount = MutableStateFlow(0)
    val totalCount: StateFlow<Int> = _totalCount.asStateFlow()

    // 概率系列命中数（是 / 否）
    private val _yesCount = MutableStateFlow(0)
    val yesCount: StateFlow<Int> = _yesCount.asStateFlow()

    private val _noCount = MutableStateFlow(0)
    val noCount: StateFlow<Int> = _noCount.asStateFlow()

    private val _coverageDays = MutableStateFlow(0)
    val coverageDays: StateFlow<Int> = _coverageDays.asStateFlow()

    // ========== 状态 ==========
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _exportResult = MutableStateFlow<ExportResult?>(null)
    val exportResult: StateFlow<ExportResult?> = _exportResult.asStateFlow()

    init {
        refreshData()
    }

    fun setTimeRangeOption(option: TimeRangeOption) {
        _timeRangeOption.value = option
        refreshData()
    }

    fun setSeasonGroup(group: SeasonGroup) {
        _seasonGroup.value = group
        refreshData()
    }

    fun setStatMode(mode: StatMode) {
        _statMode.value = mode
        refreshAggregation()
    }

    fun setBinGranularity(g: BinGranularity) {
        _binGranularity.value = g
        refreshAggregation()
    }

    fun setCustomRange(start: Long, end: Long) {
        _customStart.value = start
        _customEnd.value = end
        _timeRangeOption.value = TimeRangeOption.CUSTOM
        refreshData()
    }

    // ========== V1.2 图表增量筛选 setter（全部 AND 叠加）==========
    fun setProbabilityFilter(filter: ProbabilityFilter) {
        _probabilityFilter.value = filter
        refreshData()
    }

    fun setWeatherFilter(filter: WeatherFilter) {
        _weatherFilter.value = filter
        refreshData()
    }

    /** null 表示全部节气 */
    fun setSolarTermFilter(term: SolarTerm?) {
        _solarTermFilter.value = term
        refreshData()
    }

    /** 温度区间筛选；min/max 同时为 null 表示不启用 */
    fun setTemperatureRange(min: Double?, max: Double?) {
        _temperatureMin.value = min
        _temperatureMax.value = max
        refreshData()
    }

    fun clearExportResult() {
        _exportResult.value = null
    }

    /**
     * 刷新数据：重新查询数据库 + 聚合
     */
    private fun refreshData() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                // 1. 计算时间范围
                val range = AggregationUtils.calculateTimeRange(
                    _timeRangeOption.value,
                    _customStart.value,
                    _customEnd.value
                )
                _effectiveTimeRange.value = range

                // 2. 查询数据库 + 天气下拉选项
                val records = withContext(Dispatchers.IO) {
                    eventDao.getByTimeRangeAsc(range.first, range.second).first()
                }
                val weatherOptions = withContext(Dispatchers.IO) {
                    eventDao.getDistinctWeathers()
                }
                _weatherOptions.value = weatherOptions

                // 3. 季节过滤（在内存中过滤，简单高效）
                val filtered = records.filter { record ->
                    val month = TimeUtils.getMonth(record.timestamp)
                    _seasonGroup.value.containsMonth(month)
                }

                // 导出仍使用“时间 + 季节”结果，保持导出模块行为不变
                _filteredRecords.value = filtered

                // 4. 概率 → 天气 → 温度 → 节气 依次过滤，得到图表命中集
                val chartFiltered = filtered.filter { record ->
                    matchesProbability(record) &&
                        _weatherFilter.value.matches(record.weather) &&
                        matchesTemperature(record) &&
                        matchesSolarTerm(record)
                }
                chartRecords = chartFiltered

                _totalCount.value = chartFiltered.size
                _yesCount.value = chartFiltered.count {
                    it.probability?.trim() == PROBABILITY_YES
                }
                _noCount.value = chartFiltered.count {
                    it.probability?.trim() == PROBABILITY_NO
                }

                if (filtered.isNotEmpty()) {
                    _coverageDays.value = TimeUtils.daysBetween(
                        filtered.first().timestamp,
                        filtered.last().timestamp
                    )
                } else {
                    _coverageDays.value = 0
                }

                // 5. 聚合
                refreshAggregationInternal(chartFiltered)
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun matchesProbability(record: EventRecord): Boolean {
        val probability = record.probability?.trim()
        return when (_probabilityFilter.value) {
            ProbabilityFilter.ALL -> true
            ProbabilityFilter.YES -> probability == PROBABILITY_YES
            ProbabilityFilter.NO -> probability == PROBABILITY_NO
        }
    }

    private fun matchesTemperature(record: EventRecord): Boolean {
        val min = _temperatureMin.value
        val max = _temperatureMax.value
        if (min == null && max == null) return true
        // 温度为空或无法解析为数值时，开启温度筛选直接排除
        // 优先使用入库的数值，老数据回退为运行时解析原始文本
        val value = record.temperatureValue
            ?: parseTemperatureValue(record.temperatureText)
            ?: return false
        if (min != null && value < min) return false
        if (max != null && value > max) return false
        return true
    }

    private fun matchesSolarTerm(record: EventRecord): Boolean {
        val term = _solarTermFilter.value ?: return true
        return SolarTermUtils.solarTermOf(record.timestamp) == term
    }

    private fun refreshAggregation() {
        refreshAggregationInternal(chartRecords)
    }

    private fun refreshAggregationInternal(records: List<EventRecord>) {
        val bins = AggregationUtils.aggregate(
            records = records,
            granularity = _binGranularity.value,
            statMode = _statMode.value,
            totalCount = _totalCount.value
        )
        _binDataList.value = bins
    }

    /**
     * 导出Excel
     */
    fun exportExcel(mode: ExportMode, year: Int = 0, month: Int = 0) {
        viewModelScope.launch {
            _isLoading.value = true
            _exportResult.value = null
            try {
                val (records, fileName) = when (mode) {
                    ExportMode.SELECTED -> {
                        _filteredRecords.value to ExcelExportService.generateFileNameByRange(
                            _effectiveTimeRange.value.first,
                            _effectiveTimeRange.value.second
                        )
                    }
                    ExportMode.MONTH -> {
                        val start = TimeUtils.getMonthStart(
                            java.util.Calendar.getInstance().apply {
                                set(java.util.Calendar.YEAR, year)
                                set(java.util.Calendar.MONTH, month - 1)
                            }.timeInMillis
                        )
                        val end = TimeUtils.getMonthEnd(start)
                        val records = withContext(Dispatchers.IO) {
                            eventDao.getByTimeRangeAsc(start, end).first()
                        }
                        records to ExcelExportService.generateFileNameByYearMonth(year, month)
                    }
                    ExportMode.YEAR -> {
                        val start = TimeUtils.getYearStart(
                            java.util.Calendar.getInstance().apply {
                                set(java.util.Calendar.YEAR, year)
                            }.timeInMillis
                        )
                        val end = TimeUtils.getYearEnd(start)
                        val records = withContext(Dispatchers.IO) {
                            eventDao.getByTimeRangeAsc(start, end).first()
                        }
                        records to ExcelExportService.generateFileNameByYear(year)
                    }
                }

                if (records.isEmpty()) {
                    _exportResult.value = ExportResult.Failed("该范围内没有记录")
                    return@launch
                }

                val result = ExcelExportService.exportRecords(
                    getApplication(),
                    records,
                    fileName
                )

                result.onSuccess { path ->
                    _exportResult.value = ExportResult.Success(path)
                }.onFailure {
                    _exportResult.value = ExportResult.Failed("导出失败：${it.message}")
                }
            } catch (e: Exception) {
                _exportResult.value = ExportResult.Failed("导出异常：${e.message}")
            } finally {
                _isLoading.value = false
            }
        }
    }
}

sealed class ExportResult {
    data class Success(val path: String) : ExportResult()
    data class Failed(val message: String) : ExportResult()
}

enum class ExportMode {
    SELECTED, MONTH, YEAR
}
