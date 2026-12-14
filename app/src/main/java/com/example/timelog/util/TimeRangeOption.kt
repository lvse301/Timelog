package com.example.timelog.util

/**
 * 统计时间范围选项
 */
enum class TimeRangeOption(val label: String) {
    WEEK("近一周"),
    TWO_WEEKS("近两周"),
    THREE_WEEKS("近三周"),
    MONTH("近一月"),
    THREE_MONTHS("近三个月"),
    HALF_YEAR("近半年"),
    YEAR("近一年"),
    TWO_YEARS("近两年"),
    THREE_YEARS("近三年"),
    FOUR_YEARS("近四年"),
    FIVE_YEARS("近五年"),
    SIX_YEARS("近六年"),
    CUSTOM("自定义时间范围");

    companion object {
        fun fromLabel(label: String): TimeRangeOption = entries.first { it.label == label }
    }
}
