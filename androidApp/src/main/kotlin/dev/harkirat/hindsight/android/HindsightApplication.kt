package dev.harkirat.hindsight.android

import android.app.Application
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Owns the app-lifetime [AppEnvironment], so it survives configuration changes. */
class HindsightApplication : Application() {
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val environment: AppEnvironment by lazy { AppEnvironment.production(this, scope) }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            try {
                environment.start()
            } catch (e: Exception) {
                Log.e("Hindsight", "Startup failed", e)
                throw e
            }
        }
    }
}
