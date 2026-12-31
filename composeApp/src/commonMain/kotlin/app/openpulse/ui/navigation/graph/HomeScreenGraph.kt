package app.openpulse.ui.navigation.graph

import androidx.compose.foundation.layout.PaddingValues
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.toRoute
import app.openpulse.ui.navigation.destination.home.AppLogDestination
import app.openpulse.ui.navigation.destination.home.CreditDestination
import app.openpulse.ui.navigation.destination.home.FavoriteArtistsDestination
import app.openpulse.ui.navigation.destination.home.DeviceSyncDestination
import app.openpulse.ui.navigation.destination.home.LearnedTasteDestination
import app.openpulse.ui.screen.other.DeviceSyncScreen
import app.openpulse.ui.navigation.destination.home.ListenTogetherDestination
import app.openpulse.ui.navigation.destination.home.ListenTogetherSettingsDestination
import app.openpulse.ui.navigation.destination.home.MoodDestination
import app.openpulse.ui.navigation.destination.home.NotificationDestination
import app.openpulse.ui.navigation.destination.home.RadioBuilderDestination
import app.openpulse.ui.navigation.destination.home.SettingsDestination
import app.openpulse.ui.screen.home.ListenTogetherScreen
import app.openpulse.ui.screen.home.ListenTogetherSettingsScreen
import app.openpulse.ui.screen.home.MoodScreen
import app.openpulse.ui.screen.home.NotificationScreen
import app.openpulse.ui.screen.home.SettingScreen
import app.openpulse.ui.screen.other.AppLogScreen
import app.openpulse.ui.screen.other.CreditScreen
import app.openpulse.ui.screen.other.FavoriteArtistsScreen
import app.openpulse.ui.screen.other.LearnedTasteScreen
import app.openpulse.ui.screen.other.RadioBuilderScreen

fun NavGraphBuilder.homeScreenGraph(
    innerPadding: PaddingValues,
    navController: NavController,
) {
    screen<CreditDestination> {
        CreditScreen(
            paddingValues = innerPadding,
            navController = navController,
        )
    }
    screen<AppLogDestination> {
        AppLogScreen(
            paddingValues = innerPadding,
            navController = navController,
        )
    }
    screen<MoodDestination> { entry ->
        val params = entry.toRoute<MoodDestination>().params
        MoodScreen(
            navController = navController,
            params = params,
        )
    }
    screen<ListenTogetherDestination> {
        ListenTogetherScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
    screen<RadioBuilderDestination> {
        RadioBuilderScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
    screen<FavoriteArtistsDestination> {
        FavoriteArtistsScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
    screen<DeviceSyncDestination> {
        DeviceSyncScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
    screen<LearnedTasteDestination> {
        LearnedTasteScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
    screen<ListenTogetherSettingsDestination> {
        ListenTogetherSettingsScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
    screen<NotificationDestination> {
        NotificationScreen(
            navController = navController,
        )
    }
    screen<SettingsDestination> {
        SettingScreen(
            navController = navController,
            innerPadding = innerPadding,
        )
    }
}
