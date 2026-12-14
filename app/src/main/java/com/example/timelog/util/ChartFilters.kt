package com.example.timelog.util

/** 概率筛选：图表主切换 */
enum class ProbabilityFilter(val label: String) {
    ALL("全部"),
    YES("是"),
    NO("否")
}

/** 天气筛选：全部 / 空 / 指定天气文本（仅作为过滤条件，不作为分组维度） */
sealed class WeatherFilter(val label: String) {
    object All : WeatherFilter("全部")
    object Empty : WeatherFilter("空")
    data class Value(val weather: String) : WeatherFilter(weather)
}

/** 概率取值常量，聚合与图表共用 */
const val PROBABILITY_YES = "是"
const val PROBABILITY_NO = "否"

/** 判断记录天气是否命中当前天气筛选 */
fun WeatherFilter.matches(weather: String?): Boolean = when (this) {
    WeatherFilter.All -> true
    WeatherFilter.Empty -> weather.isNullOrBlank()
    is WeatherFilter.Value -> weather?.trim() == this.weather
}

/**
 * 从温度原始文本中解析数值，仅用于温度区间筛选。
 * 数据库仍只存 temperature 原始文本，不新增数值字段。
 * 例："26.5" -> 26.5，"26℃" -> 26.0，解析失败返回 null。
 */
fun parseTemperatureValue(raw: String?): Double? {
    val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val match = Regex("""-?\d+(?:\.\d+)?""").find(text) ?: return null
    return match.value.toDoubleOrNull()
}
