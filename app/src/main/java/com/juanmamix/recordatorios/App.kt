package com.juanmamix.recordatorios

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCompatDelegate.setDefaultNightMode(Prefs.theme(this))
        Notifier.createChannel(this)
        WaitingNotifier.createChannel(this)
        Workers.ensure(this)
    }
}
