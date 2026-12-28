package com.pishkener.app

import android.app.Application
import com.pishkener.app.core.preferences.AppPreferences
import com.pishkener.app.data.PishkenerRepository
import com.pishkener.app.translation.TranslationManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PishkenerApplication : Application() {

    lateinit var repository: PishkenerRepository
        private set

    override fun onCreate() {
        super.onCreate()
        // Load persisted language synchronously before repository/UI initialization
        val prefs = AppPreferences(this)
        TranslationManager.init(this, prefs)

        repository = PishkenerRepository(this)

        // Only auto-connect if user enabled auto-connect in preferences
        if (repository.preferences.autoConnect.value) {
            CoroutineScope(Dispatchers.IO).launch {
                repository.connect()
            }
        }
    }
}
