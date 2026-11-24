package io.github.gthclde.veneer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.gthclde.veneer.ui.SetupScreen
import io.github.gthclde.veneer.ui.VeneerTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            VeneerTheme {
                SetupScreen(versionName = appVersionName())
            }
        }
    }

    private fun appVersionName(): String =
        packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
}
