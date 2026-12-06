package com.unidown.app

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import com.unidown.app.download.Engine

class UniDownApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO)
        Engine.warmUp(this)
    }
}
