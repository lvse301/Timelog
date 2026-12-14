package com.example.timelog.util

/**
 * 季节分组
 */
enum class SeasonGroup(val label: String, val months: List<Int>) {
    ALL("全部", (1..12).toList()),
    SPRING("春季", listOf(3, 4, 5)),
    SUMMER("夏季", listOf(6, 7, 8)),
    AUTUMN("秋季", listOf(9, 10, 11)),
    WINTER("冬季", listOf(12, 1, 2)),
    FIRST_HALF("上半年", listOf(1, 2, 3, 4, 5, 6)),
    SECOND_HALF("下半年", listOf(7, 8, 9, 10, 11, 12));

    fun containsMonth(month: Int): Boolean = months.contains(month)

    companion object {
        fun fromLabel(label: String): SeasonGroup = entries.first { it.label == label }
    }
}
