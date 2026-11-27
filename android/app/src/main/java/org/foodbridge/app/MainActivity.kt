package org.foodbridge.app

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import org.foodbridge.app.core.network.RetrofitClient
import org.foodbridge.app.core.session.SessionManager
import org.foodbridge.app.core.theme.FoodBridgeMotion
import org.foodbridge.app.core.theme.FoodBridgeTheme
import org.foodbridge.app.core.theme.ProvideMotionPreference
import org.foodbridge.app.ui.navigation.AppNavigation

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(
                lightScrim = Color.TRANSPARENT,
                darkScrim = Color.TRANSPARENT
            ),
            navigationBarStyle = SystemBarStyle.auto(
                lightScrim = Color.argb(0xE6, 0xF6, 0xF5, 0xF1),
                darkScrim = Color.argb(0xD9, 0x11, 0x11, 0x10)
            )
        )
        val systemReducedMotion = FoodBridgeMotion.isSystemReducedMotion(this)
        setContent {
            val themeMode by RetrofitClient.sessionManager.themeMode.collectAsState()
            val userReducedMotion by RetrofitClient.sessionManager.reducedMotionEnabled.collectAsState()
            val useDarkTheme = when (themeMode) {
                SessionManager.THEME_DARK -> true
                SessionManager.THEME_LIGHT -> false
                else -> isSystemInDarkTheme()
            }
            ProvideMotionPreference(reducedMotion = systemReducedMotion || userReducedMotion) {
                FoodBridgeTheme(darkTheme = useDarkTheme) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        AppNavigation()
                    }
                }
            }
        }
    }
}
