package com.pishkener.app

import android.app.Application
import com.pishkener.app.data.PishkenerRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class PishkenerApplication : Application() {

    lateinit var repository: PishkenerRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = PishkenerRepository(this)

        // Only auto-connect if user enabled auto-connect in preferences
        if (repository.preferences.autoConnect.value) {
            CoroutineScope(Dispatchers.IO).launch {
                repository.connect()
            }
        }
    }
}
