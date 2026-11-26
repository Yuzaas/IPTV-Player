package com.yuzaas.iptvplayer

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, ex ->
            AppLog.crash(ex)
            previous?.uncaughtException(thread, ex)
        }
    }
}
