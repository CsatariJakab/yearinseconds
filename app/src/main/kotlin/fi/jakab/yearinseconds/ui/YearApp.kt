package fi.jakab.yearinseconds.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import java.time.LocalDate

sealed interface Screen {
    data object Home : Screen
    data class Day(val date: LocalDate) : Screen
    data object Preview : Screen
    data object Settings : Screen
}

@Composable
fun YearApp(vm: AppViewModel = viewModel()) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        var screen by remember { mutableStateOf<Screen>(Screen.Home) }
        val goHome = { screen = Screen.Home }
        if (screen != Screen.Home) BackHandler(onBack = goHome)

        when (val s = screen) {
            Screen.Home -> HomeScreen(
                vm = vm,
                onOpenDay = { screen = Screen.Day(it) },
                onPreview = { screen = Screen.Preview },
                onExport = {},
                onSettings = { screen = Screen.Settings },
            )
            is Screen.Day -> DayScreen(
                vm = vm,
                date = s.date,
                onBack = goHome,
                onNavigate = { screen = Screen.Day(it) },
            )
            Screen.Preview -> PreviewScreen(vm = vm, onBack = goHome)
            Screen.Settings -> SettingsScreen(vm = vm, onBack = goHome)
        }
    }
}
