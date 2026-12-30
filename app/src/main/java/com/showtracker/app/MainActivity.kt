package com.showtracker.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.showtracker.app.ui.ShowTrackerNavHost
import com.showtracker.app.ui.theme.ShowTrackerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        // Always light icons: the app is dark whatever the phone's theme, and the default
        // follows the phone, which drew dark icons on a dark bar in light mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            // Auto, but always answering dark: only this style keeps the system's scrim
            // behind the navigation buttons, which otherwise sit on top of the page's text.
            navigationBarStyle =
                SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { true },
        )
        super.onCreate(savedInstanceState)

        val container = (application as ShowTrackerApplication).container

        setContent {
            ShowTrackerTheme {
                ShowTrackerNavHost(container)
            }
        }
    }
}
