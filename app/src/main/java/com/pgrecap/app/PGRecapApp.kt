package com.pgrecap.app

import android.app.Application
import com.pgrecap.app.di.AppContainer

class PGRecapApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
