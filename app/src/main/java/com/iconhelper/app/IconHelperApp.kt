package com.iconhelper.app

import android.app.Application
import com.iconhelper.app.data.IconRepository

class IconHelperApp : Application() {
    lateinit var repository: IconRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = IconRepository(this)
    }
}
