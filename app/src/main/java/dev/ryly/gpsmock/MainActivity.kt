package dev.ryly.gpsmock

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.ryly.gpsmock.ui.MainScreen
import dev.ryly.gpsmock.ui.theme.MockGpsTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MockGpsTheme { MainScreen() }
        }
    }
}
