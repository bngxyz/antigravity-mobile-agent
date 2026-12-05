package com.antigravity.mobileagent

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.antigravity.mobileagent.auth.GoogleOAuthManager
import com.antigravity.mobileagent.data.SettingsStore
import com.antigravity.mobileagent.model.AgentSettings
import com.antigravity.mobileagent.model.ThemeMode
import com.antigravity.mobileagent.ui.AgentTheme
import com.antigravity.mobileagent.ui.ChatScreen
import com.antigravity.mobileagent.ui.OnboardingScreen
import com.antigravity.mobileagent.ui.SettingsScreen

private enum class Screen { Onboarding, Chat, Settings }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        GoogleOAuthManager.init(applicationContext)
        setContent { AppRoot() }
    }
}

@Composable
private fun AppRoot() {
    val context = LocalContext.current
    val activity = context as ComponentActivity

    var settings by remember { mutableStateOf(SettingsStore.load(context)) }
    var screen by remember {
        mutableStateOf(if (settings.onboardingDone) Screen.Chat else Screen.Onboarding)
    }

    fun update(next: AgentSettings) {
        settings = next
        SettingsStore.save(context, next)
    }

    // Status/navigation bar icons follow the chosen theme.
    LaunchedEffect(settings.themeMode) {
        val bar = if (settings.themeMode == ThemeMode.LIGHT) {
            SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        } else {
            SystemBarStyle.dark(AndroidColor.TRANSPARENT)
        }
        activity.enableEdgeToEdge(statusBarStyle = bar, navigationBarStyle = bar)
    }

    BackHandler(enabled = screen == Screen.Settings) { screen = Screen.Chat }
    BackHandler(enabled = screen == Screen.Onboarding && settings.onboardingDone) { screen = Screen.Settings }

    AgentTheme(settings) {
        when (screen) {
            Screen.Onboarding -> OnboardingScreen(
                onFinished = {
                    update(settings.copy(onboardingDone = true))
                    screen = Screen.Chat
                }
            )

            Screen.Chat -> ChatScreen(
                settings = settings,
                onOpenSettings = { screen = Screen.Settings },
            )

            Screen.Settings -> SettingsScreen(
                settings = settings,
                onChange = ::update,
                onBack = { screen = Screen.Chat },
                onRedoPermissions = { screen = Screen.Onboarding },
            )
        }
    }
}
