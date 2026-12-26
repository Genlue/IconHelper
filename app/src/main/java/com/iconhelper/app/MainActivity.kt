package com.iconhelper.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import com.iconhelper.app.data.ThemeModeOption
import com.iconhelper.app.ui.IconHelperViewModel
import com.iconhelper.app.ui.MainScreen
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        setContent {
            val vm: IconHelperViewModel = viewModel()
            val uiState by vm.uiState.collectAsState()

            val mode = when (uiState.config.themeMode) {
                ThemeModeOption.SYSTEM -> ColorSchemeMode.System
                ThemeModeOption.LIGHT -> ColorSchemeMode.Light
                ThemeModeOption.DARK -> ColorSchemeMode.Dark
                ThemeModeOption.MONET_SYSTEM -> ColorSchemeMode.MonetSystem
            }

            val controller = remember(mode) {
                ThemeController(
                    colorSchemeMode = mode,
                    keyColor = Color(0xFF3478F6),
                )
            }

            MiuixTheme(controller = controller) {
                MainScreen(viewModel = vm)
            }
        }
    }
}
