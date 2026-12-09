package dev.harkirat.hindsight.android

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Owns the app-lifetime [AppEnvironment], so it survives configuration changes. */
class HindsightApplication : Application() {
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Volatile
    private var configured: AppEnvironment? = null

    fun environmentOrNull(): AppEnvironment? = configured

    fun ensureEnvironment(factory: () -> AppEnvironment): AppEnvironment {
        configured?.let { return it }
        synchronized(this) {
            configured?.let { return it }
            return factory().also { configured = it }
        }
    }

    fun ensureProductionEnvironment(): AppEnvironment =
        ensureEnvironment { AppEnvironment.production(this, scope) }
}
