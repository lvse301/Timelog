package com.example.timelog.util

import com.example.timelog.data.EventRecord

/**
 * 统计模式
 */
enum class StatMode {
    COUNT,      // 原始计数
    RATIO       // 相对占比
}

/**
 * 图表粒度
 */
enum class BinGranularity(val minutes: Int, val label: String) {
    AUTO(0, "自适应"),
    BIN_1MIN(1, "1分钟"),
    BIN_5MIN(5, "5分钟"),
    BIN_10MIN(10, "10分钟"),
    BIN_15MIN(15, "15分钟"),
    BIN_30MIN(30, "30分钟");

    companion object {
        fun fromMinutes(min: Int): BinGranularity = entries.firstOrNull { it.minutes == min } ?: AUTO
    }
}

/**
 * 分箱数据结果
 */
data class BinData(
    val startTimeMs: Long,   // bin起始时间戳（当天内的毫秒偏移）
    val endTimeMs: Long,     // bin结束时间戳
    val count: Int,          // 原始计数
    val ratio: Float,        // 占比 0-1
    // V1.2 概率系列计数：是 / 否
    val positiveCount: Int = 0,
    val negativeCount: Int = 0,
    val positiveRatio: Float = 0f,
    val negativeRatio: Float = 0f
)

/**
 * 数据聚合工具
 */
object AggregationUtils {

    private const val ONE_MINUTE_MS = 60_000L
    private const val ONE_HOUR_MS = 60 * ONE_MINUTE_MS
    private const val ONE_DAY_MS = 24 * ONE_HOUR_MS

    /**
     * 根据可视范围自动计算分箱粒度
     */
    fun autoBinGranularity(visibleRangeMs: Long): BinGranularity {
        return when {
            visibleRangeMs >= 12 * ONE_HOUR_MS -> BinGranularity.BIN_30MIN
            visibleRangeMs >= 2 * ONE_HOUR_MS -> BinGranularity.BIN_10MIN
            visibleRangeMs >= 30 * ONE_MINUTE_MS -> BinGranularity.BIN_5MIN
            else -> BinGranularity.BIN_1MIN
        }
    }

    /**
     * 聚合数据：按一天24小时内的时间段分箱
     * @param records 记录列表（已经筛选好的）
     * @param granularity 分箱粒度
     * @param statMode 统计模式
     * @param totalCount 总记录数（用于占比计算）
     */
    fun aggregate(
        records: List<EventRecord>,
        granularity: BinGranularity,
        statMode: StatMode,
        totalCount: Int
    ): List<BinData> {
        val binMinutes = if (granularity == BinGranularity.AUTO) {
            // 默认用10分钟
            10
        } else {
            granularity.minutes
        }
        val binMs = binMinutes * ONE_MINUTE_MS
        val binCount = (ONE_DAY_MS / binMs).toInt()

        // 初始化所有bin为0
        val counts = IntArray(binCount)
        // V1.2：按概率分成两个系列分别计数
        val positiveCounts = IntArray(binCount)
        val negativeCounts = IntArray(binCount)

        // 对每条记录，计算它属于哪个bin
        for (record in records) {
            val hour = TimeUtils.getHour(record.timestamp)
            val minutesOfDay = hour * 60
            // 这里简化处理：按小时分箱即可
            // 如果是5min/10min/15min/30min粒度，需要更精细
            val cal = java.util.Calendar.getInstance()
            cal.timeInMillis = record.timestamp
            val hourOfDay = cal.get(java.util.Calendar.HOUR_OF_DAY)
            val minuteOfHour = cal.get(java.util.Calendar.MINUTE)
            val totalMinutes = hourOfDay * 60 + minuteOfHour
            val binIndex = (totalMinutes / binMinutes).coerceIn(0, binCount - 1)
            counts[binIndex]++
            when (record.probability?.trim()) {
                PROBABILITY_YES -> positiveCounts[binIndex]++
                PROBABILITY_NO -> negativeCounts[binIndex]++
            }
        }

        val result = mutableListOf<BinData>()
        val safeTotal = totalCount.coerceAtLeast(1)

        for (i in 0 until binCount) {
            val startTimeMs = i * binMs
            val endTimeMs = startTimeMs + binMs
            val count = counts[i]
            val ratio = count.toFloat() / safeTotal
            result.add(
                BinData(
                    startTimeMs = startTimeMs,
                    endTimeMs = endTimeMs,
                    count = count,
                    ratio = ratio,
                    positiveCount = positiveCounts[i],
                    negativeCount = negativeCounts[i],
                    positiveRatio = positiveCounts[i].toFloat() / safeTotal,
                    negativeRatio = negativeCounts[i].toFloat() / safeTotal
                )
            )
        }

        return result
    }

    /**
     * 将一天内的毫秒偏移转换为 "HH:mm" 格式
     */
    fun formatTimeOfDay(offsetMs: Long): String {
        val totalMinutes = (offsetMs / ONE_MINUTE_MS).toInt()
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return "%02d:%02d".format(hours, minutes)
    }

    /**
     * 根据时间范围选项计算起止时间戳
     */
    fun calculateTimeRange(
        option: TimeRangeOption,
        customStart: Long = 0,
        customEnd: Long = 0
    ): Pair<Long, Long> {
        val now = TimeUtils.now()
        val endCal = java.util.Calendar.getInstance()
        endCal.timeInMillis = now
        endCal.set(java.util.Calendar.HOUR_OF_DAY, 23)
        endCal.set(java.util.Calendar.MINUTE, 59)
        endCal.set(java.util.Calendar.SECOND, 59)
        endCal.set(java.util.Calendar.MILLISECOND, 999)
        val endTime = endCal.timeInMillis

        val startCal = java.util.Calendar.getInstance()
        startCal.timeInMillis = now
        startCal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        startCal.set(java.util.Calendar.MINUTE, 0)
        startCal.set(java.util.Calendar.SECOND, 0)
        startCal.set(java.util.Calendar.MILLISECOND, 0)

        when (option) {
            TimeRangeOption.WEEK -> startCal.add(java.util.Calendar.DAY_OF_YEAR, -6)
            TimeRangeOption.TWO_WEEKS -> startCal.add(java.util.Calendar.DAY_OF_YEAR, -13)
            TimeRangeOption.THREE_WEEKS -> startCal.add(java.util.Calendar.DAY_OF_YEAR, -20)
            TimeRangeOption.MONTH -> startCal.add(java.util.Calendar.DAY_OF_YEAR, -29)
            TimeRangeOption.THREE_MONTHS -> startCal.add(java.util.Calendar.MONTH, -3)
            TimeRangeOption.HALF_YEAR -> startCal.add(java.util.Calendar.MONTH, -6)
            TimeRangeOption.YEAR -> startCal.add(java.util.Calendar.YEAR, -1)
            TimeRangeOption.TWO_YEARS -> startCal.add(java.util.Calendar.YEAR, -2)
            TimeRangeOption.THREE_YEARS -> startCal.add(java.util.Calendar.YEAR, -3)
            TimeRangeOption.FOUR_YEARS -> startCal.add(java.util.Calendar.YEAR, -4)
            TimeRangeOption.FIVE_YEARS -> startCal.add(java.util.Calendar.YEAR, -5)
            TimeRangeOption.SIX_YEARS -> startCal.add(java.util.Calendar.YEAR, -6)
            TimeRangeOption.CUSTOM -> {
                if (customStart > 0 && customEnd > 0) {
                    return customStart to customEnd
                }
                startCal.add(java.util.Calendar.DAY_OF_YEAR, -29)
            }
        }

        return startCal.timeInMillis to endTime
    }
}
