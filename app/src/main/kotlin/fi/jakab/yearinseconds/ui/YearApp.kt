package fi.jakab.yearinseconds.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
    data object Export : Screen
    data class Settings(val back: Screen) : Screen
}

@Composable
fun YearApp(
    openDate: LocalDate? = null,
    onOpenDateHandled: () -> Unit = {},
    vm: AppViewModel = viewModel(),
) {
    MaterialTheme(colorScheme = darkColorScheme()) {
        var screen by remember { mutableStateOf<Screen>(Screen.Home) }
        // Kept here so the calendar stays where it was when coming back from a day.
        val calendarState = rememberLazyGridState()
        val goHome = { screen = Screen.Home }

        // Tapped the reminder: go to that day (in its year's project).
        LaunchedEffect(openDate, vm.loaded) {
            val date = openDate ?: return@LaunchedEffect
            if (!vm.loaded) return@LaunchedEffect
            vm.showYear(date.year)
            screen = Screen.Day(date)
            onOpenDateHandled()
        }

        val current = screen
        BackHandler(enabled = current != Screen.Home) {
            screen = if (current is Screen.Settings) current.back else Screen.Home
        }

        when (current) {
            Screen.Home -> HomeScreen(
                vm = vm,
                calendarState = calendarState,
                onOpenDay = { screen = Screen.Day(it) },
                onPreview = { screen = Screen.Preview },
                onExport = { vm.resetExport(); screen = Screen.Export },
                onSettings = { screen = Screen.Settings(back = Screen.Home) },
            )
            is Screen.Day -> DayScreen(
                vm = vm,
                date = current.date,
                onBack = goHome,
                onNavigate = { screen = Screen.Day(it) },
            )
            Screen.Preview -> PreviewScreen(vm = vm, onBack = goHome)
            Screen.Export -> ExportScreen(
                vm = vm,
                onBack = goHome,
                onSettings = { screen = Screen.Settings(back = Screen.Export) },
            )
            is Screen.Settings -> SettingsScreen(vm = vm, onBack = { screen = current.back })
        }
    }
}
