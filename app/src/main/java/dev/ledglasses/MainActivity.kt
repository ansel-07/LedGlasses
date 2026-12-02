package dev.ledglasses

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import dev.ledglasses.ui.AppRoot
import dev.ledglasses.ui.PermissionGate
import dev.ledglasses.ui.theme.LedGlassesTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val graph = graph
        setContent {
            LedGlassesTheme {
                PermissionGate(onGranted = graph::resume) { AppRoot(graph) }
            }
        }
    }
}
