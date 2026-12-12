package com.pgrecap.app.ui.navigation

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.pgrecap.app.ui.autosubs.AutoSubtitlesScreen
import com.pgrecap.app.ui.editor.VideoEditorScreen
import com.pgrecap.app.ui.home.HomeScreen
import com.pgrecap.app.ui.project.ProjectScreen
import com.pgrecap.app.ui.settings.SettingsScreen
import com.pgrecap.app.ui.style.StyleEditorScreen
import com.pgrecap.app.ui.subtitles.SubtitleEditorScreen
import com.pgrecap.app.ui.theme.PgMuted
import com.pgrecap.app.ui.theme.PgPurple
import com.pgrecap.app.ui.theme.PgPurpleBright
import com.pgrecap.app.ui.theme.PgSurface
import com.pgrecap.app.ui.tools.AiToolsScreen
import com.pgrecap.app.ui.translate.TranslateScreen
import com.pgrecap.app.ui.voice.VoiceScreen

object Routes {
    const val HOME = "home"
    const val AUTO_SUBS = "autosubs"
    const val TRANSLATE = "translate"
    const val VOICE = "voice"
    const val EDITOR = "editor"
    const val PROJECTS = "projects"
    const val SETTINGS = "settings"
    const val TOOLS = "tools"
    const val PROJECT = "project/{projectId}"
    const val SUBTITLES = "subtitles/{projectId}"
    const val STYLE = "style/{projectId}"

    fun project(id: String) = "project/$id"
    fun subtitles(id: String) = "subtitles/$id"
    fun style(id: String) = "style/$id"
}

private data class TopLevel(val route: String, val label: String, val icon: ImageVector)

// The seven sections the specification asks for.
private val topLevel = listOf(
    TopLevel(Routes.HOME, "Home", Icons.Filled.Home),
    TopLevel(Routes.AUTO_SUBS, "Subtitles", Icons.Filled.ClosedCaption),
    TopLevel(Routes.TRANSLATE, "Translate", Icons.Filled.Translate),
    TopLevel(Routes.VOICE, "Voice", Icons.Filled.RecordVoiceOver),
    TopLevel(Routes.EDITOR, "Editor", Icons.Filled.Movie),
    TopLevel(Routes.PROJECTS, "Projects", Icons.Filled.VideoLibrary),
    TopLevel(Routes.SETTINGS, "Settings", Icons.Filled.Settings)
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showBottomBar = topLevel.any { it.route == currentRoute }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(containerColor = PgSurface) {
                    topLevel.forEach { item ->
                        NavigationBarItem(
                            selected = currentRoute == item.route,
                            onClick = {
                                navController.navigate(item.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(item.icon, contentDescription = item.label) },
                            label = { Text(item.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = PgPurpleBright,
                                selectedTextColor = PgPurpleBright,
                                indicatorColor = PgPurple.copy(alpha = 0.2f),
                                unselectedIconColor = PgMuted,
                                unselectedTextColor = PgMuted
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier
                .padding(innerPadding)
                .consumeWindowInsets(innerPadding)
        ) {
            composable(Routes.HOME) {
                HomeScreen(onOpenProject = { navController.navigate(Routes.project(it)) })
            }
            composable(Routes.TOOLS) {
                AiToolsScreen(
                    onOpenTranslate = { navController.navigate(Routes.TRANSLATE) },
                    onOpenVoice = { navController.navigate(Routes.VOICE) },
                    onOpenProjects = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(navController.graph.findStartDestination().id)
                            launchSingleTop = true
                        }
                    },
                    onOpenSettings = { navController.navigate(Routes.SETTINGS) }
                )
            }
            composable(Routes.SETTINGS) { SettingsScreen() }
            composable(
                Routes.PROJECT,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) { entry ->
                val id = entry.arguments?.getString("projectId").orEmpty()
                ProjectScreen(
                    projectId = id,
                    onBack = { navController.popBackStack() },
                    onOpenSubtitles = { navController.navigate(Routes.subtitles(id)) },
                    onOpenStyle = { navController.navigate(Routes.style(id)) },
                    onOpenTranslate = { navController.navigate(Routes.TRANSLATE) },
                    onOpenVoice = { navController.navigate(Routes.VOICE) }
                )
            }
            composable(
                Routes.STYLE,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) { entry ->
                StyleEditorScreen(
                    projectId = entry.arguments?.getString("projectId").orEmpty(),
                    onBack = { navController.popBackStack() }
                )
            }
            composable(
                Routes.SUBTITLES,
                arguments = listOf(navArgument("projectId") { type = NavType.StringType })
            ) { entry ->
                SubtitleEditorScreen(
                    projectId = entry.arguments?.getString("projectId").orEmpty(),
                    onBack = { navController.popBackStack() }
                )
            }
            composable(Routes.AUTO_SUBS) {
                AutoSubtitlesScreen(onOpenProject = { navController.navigate(Routes.project(it)) })
            }
            composable(Routes.PROJECTS) {
                HomeScreen(onOpenProject = { navController.navigate(Routes.project(it)) })
            }
            composable(Routes.EDITOR) {
                VideoEditorScreen(onOpenProject = { navController.navigate(Routes.project(it)) })
            }
            // Reached as a tab, so no back arrow; the project screen passes one.
            composable(Routes.TRANSLATE) { TranslateScreen(onBack = null) }
            composable(Routes.VOICE) { VoiceScreen(onBack = null) }
        }
    }
}
