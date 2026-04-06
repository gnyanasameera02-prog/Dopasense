package com.example.dopasense

import android.app.Application
import com.example.dopasense.data.AppDatabase
import com.example.dopasense.repository.AppRepository

class DopaSenseApplication : Application() {
    // Creating the database and repository ONLY ONCE when app starts
    val database by lazy { AppDatabase.getDatabase(this) }
    val repository by lazy { AppRepository(database.appDao(), this) }
}