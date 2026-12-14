package com.example.timelog.data

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface EventDao {

    // 根据时间范围查询，按时间升序
    @Query("SELECT * FROM event_record WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp ASC")
    fun getByTimeRangeAsc(startTime: Long, endTime: Long): Flow<List<EventRecord>>

    // 根据时间范围查询，按时间降序
    @Query("SELECT * FROM event_record WHERE timestamp BETWEEN :startTime AND :endTime ORDER BY timestamp DESC")
    fun getByTimeRangeDesc(startTime: Long, endTime: Long): Flow<List<EventRecord>>

    // 获取所有记录，按时间降序
    @Query("SELECT * FROM event_record ORDER BY timestamp DESC")
    fun getAllDesc(): Flow<List<EventRecord>>

    // 记录列表分页，固定按时间倒序
    @Query("SELECT * FROM event_record ORDER BY timestamp DESC")
    fun pagingSource(): PagingSource<Int, EventRecord>

    // 按 id 更新时间、事件内容以及天气/温度/概率
    @Query(
        "UPDATE event_record SET timestamp = :timestamp, eventText = :eventText, " +
            "weather = :weather, temperatureText = :temperatureText, " +
            "temperatureValue = :temperatureValue, probability = :probability WHERE id = :id"
    )
    suspend fun updateRecord(
        id: Long,
        timestamp: Long,
        eventText: String,
        weather: String?,
        temperatureText: String?,
        temperatureValue: Double?,
        probability: String?
    )

    // 批量插入（每 500 条由调用方放入一个事务）
    @Insert
    suspend fun insertAll(records: List<EventRecord>)

    // 批量查询已存在的时间戳，用于导入去重
    @Query("SELECT timestamp FROM event_record WHERE timestamp IN (:timestamps)")
    suspend fun getExistingTimestamps(timestamps: List<Long>): List<Long>

    // V1.2 图表：天气筛选下拉选项（数据库去重后的非空天气文本）
    @Query(
        "SELECT DISTINCT weather FROM event_record " +
            "WHERE weather IS NOT NULL AND TRIM(weather) != '' ORDER BY weather ASC"
    )
    suspend fun getDistinctWeathers(): List<String>

    // 获取时间范围内的总条数
    @Query("SELECT COUNT(*) FROM event_record WHERE timestamp BETWEEN :startTime AND :endTime")
    suspend fun getCountInRange(startTime: Long, endTime: Long): Int

    // 根据ID获取单条记录
    @Query("SELECT * FROM event_record WHERE id = :id")
    suspend fun getById(id: Long): EventRecord?

    // 插入
    @Insert
    suspend fun insert(record: EventRecord): Long

    // 删除单条
    @Delete
    suspend fun delete(record: EventRecord)

    // 根据ID删除
    @Query("DELETE FROM event_record WHERE id = :id")
    suspend fun deleteById(id: Long)
}
