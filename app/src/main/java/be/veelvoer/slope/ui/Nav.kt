package be.veelvoer.slope.ui

import androidx.compose.runtime.*
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.compose.*
import androidx.navigation.NavType
import androidx.navigation.navArgument
import be.veelvoer.slope.ui.screens.*

@Composable
fun SlopeNav(vm: AppViewModel) {
    val nav = rememberNavController()
    val settings by vm.settings.collectAsState()
    val live by vm.live.collectAsState()
    NavHost(nav, startDestination = "home") {
        composable("home") {
            HomeScreen(vm, onOpenDay = { nav.navigate("day/$it") }, onRecord = { nav.navigate("record") },
                onProfile = { nav.navigate("profile") }, onSettings = { nav.navigate("settings") }, onPermissions = { nav.navigate("permissions") })
        }
        composable("permissions") { PermissionsScreen(onDone = { vm.update { it.copy(onboarded = true) }; nav.popBackStack() }, onBack = { nav.popBackStack() }) }
        composable("record") {
            RecordScreen(vm, onStopped = { id -> nav.navigate("day/$id") { popUpTo("home") } }, onBack = { nav.popBackStack() })
        }
        composable("day/{id}", listOf(navArgument("id") { type = NavType.LongType })) {
            DayScreen(hiltViewModel(), settings, onBack = { nav.popBackStack() }, onDeleted = { nav.popBackStack("home", false) })
        }
        composable("profile") { ProfileScreen(vm, onBack = { nav.popBackStack() }) }
        composable("settings") { SettingsScreen(vm, onBack = { nav.popBackStack() }) }
    }
}
