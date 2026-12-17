package com.juanmamix.recordatorios

import android.app.Application

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifier.createChannel(this)
        Workers.ensure(this)
    }
}
