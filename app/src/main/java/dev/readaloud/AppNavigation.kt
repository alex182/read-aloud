package dev.readaloud

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import dev.readaloud.ui.find.FindScreen
import dev.readaloud.ui.home.HELP_TEXT
import dev.readaloud.ui.home.HomeScreen
import dev.readaloud.ui.magnifier.MagnifierScreen
import dev.readaloud.ui.photo.OtherAppSetupScreen
import dev.readaloud.ui.photo.PhotoScreen
import dev.readaloud.ui.reader.DocumentScreen
import dev.readaloud.ui.reader.OtherAppScreen
import dev.readaloud.ui.reader.ReaderScreen
import dev.readaloud.ui.settings.SettingsScreen
import dev.readaloud.ui.settings.SettingsSectionScreen
import kotlinx.coroutines.flow.StateFlow

object Routes {
    const val HOME = "home"
    const val READER = "reader"
    const val MAGNIFIER = "magnifier"
    const val FIND = "find"
    const val PHOTO = "photo"
    const val OTHER_APP = "other-app"
    const val OTHER_APP_SETUP = "other-app-setup"
    const val SETTINGS = "settings"
    const val SETTINGS_SECTION = "settings/{section}"
    const val DOCUMENT = "document?uri={uri}&intro={intro}"

    fun document(uri: Uri, intro: String?) =
        "document?uri=${Uri.encode(uri.toString())}&intro=${Uri.encode(intro ?: "")}"
}

/** [incoming] is handled as soon as it arrives: a file is read, or the camera opens. */
@Composable
fun AppNavigation(app: ReadAloudApp, incoming: StateFlow<Incoming?>, onIncomingHandled: () -> Unit) {
    val nav = rememberNavController()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) nav.navigate(Routes.document(uri, null)) { popUpTo(Routes.HOME) }
        }
    LaunchedEffect(incoming) {
        incoming.collect { request ->
            val route = when (request) {
                is Incoming.File -> Routes.document(request.uri, null)
                Incoming.Camera -> Routes.READER
                Incoming.Screen -> Routes.OTHER_APP
                null -> return@collect
            }
            nav.navigate(route) { popUpTo(Routes.HOME) }
            onIncomingHandled()
        }
    }
    // No transition animations (TICKETS.md 0.3).
    NavHost(
        navController = nav,
        startDestination = Routes.HOME,
        enterTransition = { EnterTransition.None },
        exitTransition = { ExitTransition.None }
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                onReadText = { nav.navigate(Routes.READER) { launchSingleTop = true } },
                onMagnifier = { nav.navigate(Routes.MAGNIFIER) { launchSingleTop = true } },
                onReadPhoto = { nav.navigate(Routes.PHOTO) { launchSingleTop = true } },
                onSettings = { nav.navigate(Routes.SETTINGS) { launchSingleTop = true } },
                onHelp = { app.helpVoice.speak(HELP_TEXT) }
            )
        }
        composable(Routes.READER) {
            ReaderScreen(
                ocr = app.ocr,
                lookup = app.products,
                onFind = { nav.navigate(Routes.FIND) { launchSingleTop = true } },
                onBack = { nav.popBackStack() },
                onSettings = app::updateSettings,
                imageOverride = app.imageOverride
            )
        }
        composable(Routes.FIND) { FindScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.MAGNIFIER) {
            MagnifierScreen(onBack = { nav.popBackStack() }, onSettings = app::updateSettings)
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(onSection = { nav.navigate("settings/$it") }, onBack = { nav.popBackStack() })
        }
        composable(
            Routes.SETTINGS_SECTION,
            arguments = listOf(
                navArgument("section") {
                    type = NavType.IntType
                }
            )
        ) { entry ->
            SettingsSectionScreen(
                index = entry.arguments?.getInt("section") ?: 0,
                onChange = app::updateSettings,
                onBack = { nav.popBackStack() }
            )
        }
        composable(Routes.PHOTO) {
            PhotoScreen(
                onOpen = { uri, intro -> nav.navigate(Routes.document(uri, intro)) },
                onOtherApps = { nav.navigate(Routes.OTHER_APP_SETUP) { launchSingleTop = true } },
                onBack = { nav.popBackStack() }
            )
        }
        composable(Routes.OTHER_APP_SETUP) { OtherAppSetupScreen(onBack = { nav.popBackStack() }) }
        composable(Routes.OTHER_APP) {
            val picture = remember { app.screenPicture }
            val activity = LocalActivity.current
            val back = {
                activity?.moveTaskToBack(true)
                nav.popBackStack(Routes.HOME, false)
                Unit
            }
            DisposableEffect(picture) {
                // Gone if Android closed the app in the meantime.
                if (picture == null) nav.popBackStack(Routes.HOME, false)
                onDispose { if (app.screenPicture === picture) app.screenPicture = null }
            }
            if (picture != null) {
                BackHandler(onBack = back)
                OtherAppScreen(picture, app.ocr, app::updateSettings, onBack = back)
            }
        }
        composable(
            Routes.DOCUMENT,
            arguments =
                listOf(
                    navArgument("uri") { type = NavType.StringType },
                    navArgument("intro") {
                        type = NavType.StringType
                        defaultValue = ""
                    }
                )
        ) { entry ->
            val uri = Uri.parse(entry.arguments?.getString("uri"))
            DocumentScreen(
                uri = uri,
                intro = entry.arguments?.getString("intro")?.takeIf { it.isNotEmpty() },
                ocr = app.ocr,
                onSettings = app::updateSettings,
                onChooseAnother = { picker.launch(arrayOf("image/*", "application/pdf")) },
                onBack = { nav.popBackStack() }
            )
        }
    }
}
