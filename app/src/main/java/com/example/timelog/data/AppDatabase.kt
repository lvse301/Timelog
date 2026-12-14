package com.example.timelog.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [EventRecord::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao

    companion object {
        // V1.2：新增天气/温度/概率三列，保证老数据不丢失
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE event_record ADD COLUMN weather TEXT")
                db.execSQL("ALTER TABLE event_record ADD COLUMN temperature TEXT")
                db.execSQL("ALTER TABLE event_record ADD COLUMN probability TEXT")
            }
        }

        // V1.2.1：温度拆分为原始文本 temperatureText + 数值 temperatureValue
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `event_record_new` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`timestamp` INTEGER NOT NULL, " +
                        "`eventText` TEXT NOT NULL, " +
                        "`weather` TEXT, " +
                        "`temperatureText` TEXT, " +
                        "`temperatureValue` REAL, " +
                        "`probability` TEXT)"
                )
                db.execSQL(
                    "INSERT INTO `event_record_new` " +
                        "(id, timestamp, eventText, weather, temperatureText, probability) " +
                        "SELECT id, timestamp, eventText, weather, temperature, probability " +
                        "FROM event_record"
                )
                db.execSQL("DROP TABLE event_record")
                db.execSQL("ALTER TABLE `event_record_new` RENAME TO event_record")
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_event_record_timestamp` " +
                        "ON `event_record` (`timestamp`)"
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "timelog_db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
