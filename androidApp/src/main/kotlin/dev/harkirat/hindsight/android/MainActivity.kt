package dev.harkirat.hindsight.android

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.harkirat.hindsight.android.ui.HindsightApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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
}
