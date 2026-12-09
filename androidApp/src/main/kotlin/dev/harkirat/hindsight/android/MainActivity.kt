package dev.harkirat.hindsight.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.harkirat.hindsight.android.ui.HindsightApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val environment = (application as HindsightApplication).environment
        setContent { HindsightApp(environment) }
    }
}
