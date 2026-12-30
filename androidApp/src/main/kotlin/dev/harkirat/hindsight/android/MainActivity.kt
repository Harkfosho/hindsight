package dev.harkirat.hindsight.android

import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import dev.harkirat.hindsight.android.ui.HindsightApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        drawEdgeToEdge()
        val app = application as HindsightApplication
        val launch = LaunchConfiguration.from(intent)
        val environment = if (launch.inMemory) {
            app.ensureEnvironment { AppEnvironment.inMemory(launch.answerModel()) }
        } else {
            app.ensureProductionEnvironment()
        }

        setContent {
            var ready by remember { mutableStateOf(false) }
            LaunchedEffect(environment, launch) {
                withContext(Dispatchers.Default) {
                    try {
                        environment.start()
                        if (launch.seedSampleNotes && environment.core.notesList.state.value.totalCount == 0) {
                            environment.core.addSampleNotes()
                        }
                    } catch (e: Exception) {
                        Log.e("Hindsight", "Startup failed", e)
                    }
                }
                ready = true
            }
            if (ready) {
                HindsightApp(environment)
            }
        }
    }

    /**
     * Stands in for AndroidX's enableEdgeToEdge(), which sets the bar colors with calls that Android 15
     * deprecated and Google Play warns about. The theme makes both bars transparent instead.
     */
    private fun drawEdgeToEdge() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        // Switching between light and dark recreates the activity, so this stays correct.
        val night = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).run {
            isAppearanceLightStatusBars = !night
            isAppearanceLightNavigationBars = !night
        }
    }
}
