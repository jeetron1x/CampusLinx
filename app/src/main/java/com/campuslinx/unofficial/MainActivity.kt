package com.campuslinx.unofficial

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.campuslinx.unofficial.data.Prefs
import com.campuslinx.unofficial.portal.PortalStore
import com.campuslinx.unofficial.ui.CampusLinxRoot

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val prefs = Prefs(applicationContext)
        // Load the saved portal account + cached records before any screen reads them.
        PortalStore.init(applicationContext)
        setContent {
            CampusLinxRoot(prefs = prefs)
        }
    }
}
