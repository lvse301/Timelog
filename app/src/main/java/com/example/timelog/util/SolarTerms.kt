package com.example.timelog.util

import kotlin.math.floor
import kotlin.math.sin

/** 二十四节气（按公历年内常见顺序，用于筛选下拉展示） */
enum class SolarTerm(val label: String) {
    LICHUN("立春"),
    YUSHUI("雨水"),
    JINGZHE("惊蛰"),
    CHUNFEN("春分"),
    QINGMING("清明"),
    GUYU("谷雨"),
    LIXIA("立夏"),
    XIAOMAN("小满"),
    MANGZHONG("芒种"),
    XIAZHI("夏至"),
    XIAOSHU("小暑"),
    DASHU("大暑"),
    LIQIU("立秋"),
    CHUSHU("处暑"),
    BAILU("白露"),
    QIUFEN("秋分"),
    HANLU("寒露"),
    SHUANGJIANG("霜降"),
    LIDONG("立冬"),
    XIAOXUE("小雪"),
    DAXUE("大雪"),
    DONGZHI("冬至"),
    XIAOHAN("小寒"),
    DAHAN("大寒")
}

/**
 * 节气计算：按太阳视黄经每 15° 划分，不依赖逐年节气日期表。
 * 记录时间落在某节气起始到下一节气之间，即归为该节气。
 */
object SolarTermUtils {

    // 黄经 [0,15) = 春分，依此类推
    private val BY_LONGITUDE_SECTOR = listOf(
        SolarTerm.CHUNFEN, SolarTerm.QINGMING, SolarTerm.GUYU, SolarTerm.LIXIA,
        SolarTerm.XIAOMAN, SolarTerm.MANGZHONG, SolarTerm.XIAZHI, SolarTerm.XIAOSHU,
        SolarTerm.DASHU, SolarTerm.LIQIU, SolarTerm.CHUSHU, SolarTerm.BAILU,
        SolarTerm.QIUFEN, SolarTerm.HANLU, SolarTerm.SHUANGJIANG, SolarTerm.LIDONG,
        SolarTerm.XIAOXUE, SolarTerm.DAXUE, SolarTerm.DONGZHI, SolarTerm.XIAOHAN,
        SolarTerm.DAHAN, SolarTerm.LICHUN, SolarTerm.YUSHUI, SolarTerm.JINGZHE
    )

    fun solarTermOf(timestampMillis: Long): SolarTerm {
        val longitude = apparentSolarLongitude(timestampMillis)
        val sector = floor(longitude / 15.0).toInt().coerceIn(0, 23)
        return BY_LONGITUDE_SECTOR[sector]
    }

    /** 低精度太阳视黄经（误差约 0.01°，约几分钟），足够节气归属判断 */
    private fun apparentSolarLongitude(timestampMillis: Long): Double {
        val julianDay = timestampMillis / 86_400_000.0 + 2_440_587.5
        val days = julianDay - 2_451_545.0
        val meanLongitude = 280.460 + 0.9856474 * days
        val meanAnomaly = Math.toRadians((357.528 + 0.9856003 * days) % 360.0)
        var longitude = meanLongitude +
            1.915 * sin(meanAnomaly) +
            0.020 * sin(2 * meanAnomaly)
        longitude %= 360.0
        if (longitude < 0) longitude += 360.0
        return longitude
    }
}
