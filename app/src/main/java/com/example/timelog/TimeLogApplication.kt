package com.example.timelog

import android.app.Application
import com.example.timelog.data.AppDatabase

class TimeLogApplication : Application() {
    val database by lazy { AppDatabase.getInstance(this) }
}
