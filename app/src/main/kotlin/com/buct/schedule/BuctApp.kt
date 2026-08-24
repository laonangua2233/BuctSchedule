package com.buct.schedule

import android.app.Application
import com.buct.schedule.widget.WidgetRefreshWorker

class BuctApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        WidgetRefreshWorker.ensure(this)
    }
}
