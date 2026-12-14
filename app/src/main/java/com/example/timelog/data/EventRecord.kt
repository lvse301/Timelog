package com.example.timelog.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "event_record",
    indices = [Index(value = ["timestamp"])]
)
data class EventRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // 毫秒时间戳，唯一数据源
    val timestamp: Long,
    val eventText: String,
    // V1.2 新增：天气，可为空
    val weather: String? = null,
    // V1.2 新增：温度原始文本，可为空
    val temperatureText: String? = null,
    // V1.2 新增：温度数值（由 temperatureText 解析），可为空
    val temperatureValue: Double? = null,
    // V1.2 新增：概率原始文本，可为空
    val probability: String? = null
)
