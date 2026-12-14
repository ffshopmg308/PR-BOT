package com.example

import android.app.Application
import com.example.service.BotCoordinator

class PrBotApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        BotCoordinator.getInstance(this)
    }
}
