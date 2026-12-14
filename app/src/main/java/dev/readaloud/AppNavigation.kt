package dev.readaloud

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import dev.readaloud.ui.home.HELP_TEXT
import dev.readaloud.ui.home.HomeScreen
import dev.readaloud.ui.home.rememberComingSoon
import dev.readaloud.ui.reader.ReaderScreen

object Routes {
    const val HOME = "home"
    const val READER = "reader"
}

@Composable
fun AppNavigation(app: ReadAloudApp) {
    val nav = rememberNavController()
    val comingSoon = rememberComingSoon()
    // No transition animations (TICKETS.md 0.3).
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { androidx.compose.animation.EnterTransition.None },
        exitTransition = { androidx.compose.animation.ExitTransition.None }
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onReadText = { nav.navigate(Routes.READER) { launchSingleTop = true } },
                onReadPhoto = { comingSoon("Read a photo") },
                onSettings = { comingSoon("Settings") },
                onHelp = { app.speaker.speak(HELP_TEXT) }
            )
        }
        composable(Routes.READER) {
            ReaderScreen(ocr = app.ocr, onBack = { nav.popBackStack() }, imageOverride = app.imageOverride)
        }
    }
}
