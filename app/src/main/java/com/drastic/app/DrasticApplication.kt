package com.drastic.app

import android.app.Application
import com.drastic.app.data.AppDatabase
import com.drastic.app.data.ProjectRepository

class DrasticApplication : Application() {
    val database by lazy { AppDatabase.get(this) }
    val repository by lazy { ProjectRepository(database.projectDao(), this) }
}
