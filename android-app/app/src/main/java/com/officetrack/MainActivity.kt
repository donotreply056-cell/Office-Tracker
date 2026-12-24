package com.officetrack

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.officetrack.data.AppDependencies
import com.officetrack.data.tracking.TrackingRecovery
import com.officetrack.navigation.OfficeTrackApp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        lifecycleScope.launch {
            TrackingRecovery.recover(applicationContext)
        }
        setContent {
            OfficeTrackApp(
                dependencies = AppDependencies.production(applicationContext),
            )
        }
    }

}

