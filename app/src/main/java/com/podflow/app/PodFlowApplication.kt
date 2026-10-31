package com.podflow.app

import android.app.Application
import com.podflow.app.di.AppContainer

class PodFlowApplication : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        container.start()
    }
}
