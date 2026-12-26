package com.example.dragodino

import android.app.Application
import android.content.Context
import com.example.dragodino.automation.FeedbackPlayer
import com.example.dragodino.capture.SessionBridge
import com.example.dragodino.history.HistoryRepository
import com.example.dragodino.settings.SettingsRepository
import com.example.dragodino.storage.DragoDatabase

/**
 * Manual dependency container keeping architecture clean and free of unnecessary DI bloat.
 */
class AppContainer(context: Context) {
    val database: DragoDatabase by lazy { DragoDatabase.getInstance(context) }
    val historyRepository: HistoryRepository by lazy { HistoryRepository(database.sessionDao()) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context) }
    val sessionBridge: SessionBridge by lazy { SessionBridge() }
    val feedbackPlayer: FeedbackPlayer by lazy { FeedbackPlayer(context) }
}

class DragoApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
