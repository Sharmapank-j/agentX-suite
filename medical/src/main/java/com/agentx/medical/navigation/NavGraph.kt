package com.agentx.medical.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.agentx.medical.feature.agents.AgentBuilderScreen
import com.agentx.medical.feature.agents.AgentsScreen
import com.agentx.medical.feature.agents.AgentsViewModel
import com.agentx.medical.feature.chat.ChatScreen
import com.agentx.medical.feature.chat.ChatViewModel
import com.agentx.medical.feature.models.ModelConfigScreen
import com.agentx.medical.feature.models.ModelsScreen
import com.agentx.medical.feature.models.ModelsViewModel
import com.agentx.medical.feature.profile.ProfileScreen
import com.agentx.medical.feature.settings.ExecutionMonitorScreen
import com.agentx.medical.feature.settings.SettingsScreen
import com.agentx.medical.feature.settings.SettingsViewModel
import com.agentx.medical.feature.settings.ToolPermissionsScreen
import com.agentx.medical.feature.teams.TeamBuilderScreen
import com.agentx.medical.feature.teams.TeamsScreen
import com.agentx.medical.feature.teams.TeamsViewModel

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AgentXMedicalNavGraph(
    chatViewModel: ChatViewModel,
    agentsViewModel: AgentsViewModel,
    teamsViewModel: TeamsViewModel,
    modelsViewModel: ModelsViewModel,
    settingsViewModel: SettingsViewModel,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController()
) {
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val density = LocalDensity.current
    val isImeVisible = WindowInsets.isImeVisible || WindowInsets.ime.getBottom(density) > 0
    val isBottomBarVisible = Screen.bottomNavItems.any { it.route == currentRoute } && !isImeVisible

    androidx.compose.runtime.DisposableEffect(navController) {
        com.agentx.core.agent.actions.AgentRuntimeHost.screenNavigator = { target ->
            val route = when (target.lowercase().trim()) {
                "settings", "rag" -> Screen.Settings.route
                "models" -> Screen.Models.route
                "agents" -> Screen.Agents.route
                "teams" -> Screen.TeamBuilder.createRoute(null)
                "profile" -> Screen.Profile.route
                "permissions" -> Screen.ToolPermissions.route
                "monitor" -> Screen.ExecutionMonitor.route
                else -> null
            }
            if (route != null) {
                navController.navigate(route) { launchSingleTop = true }
                true
            } else false
        }
        onDispose {
            com.agentx.core.agent.actions.AgentRuntimeHost.screenNavigator = null
        }
    }

    Scaffold(
        modifier = modifier
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = Screen.Chat.route,
            modifier = Modifier.padding(paddingValues),
            enterTransition = {
                fadeIn(tween(180)) + slideInVertically(tween(180)) { height -> height / 40 }
            },
            exitTransition = { fadeOut(tween(100)) },
            popEnterTransition = { fadeIn(tween(150)) },
            popExitTransition = { fadeOut(tween(100)) }
        ) {
            // 1. Chat
            composable(Screen.Chat.route) {
                ChatScreen(
                    viewModel = chatViewModel,
                    onNavigateToMonitor = { navController.navigate(Screen.ExecutionMonitor.route) },
                    onNavigateToAgents = { navController.navigate(Screen.Agents.route) },
                    onNavigateToProfile = { navController.navigate(Screen.Profile.route) },
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) }
                )
            }

            // 2. Agents
            composable(Screen.Agents.route) {
                AgentsScreen(
                    viewModel = agentsViewModel,
                    onNavigateToAgentBuilder = { agentId ->
                        navController.navigate(Screen.AgentBuilder.createRoute(agentId))
                    },
                    onNavigateToTeamBuilder = {
                        navController.navigate(Screen.TeamBuilder.createRoute(null))
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 3. Profile
            composable(Screen.Profile.route) {
                ProfileScreen(
                    viewModel = settingsViewModel,
                    onNavigateToSettings = { navController.navigate(Screen.Settings.route) },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 4. Models (opened from Settings)
            composable(Screen.Models.route) {
                ModelsScreen(
                    viewModel = modelsViewModel,
                    onNavigateToModelConfig = { modelId ->
                        navController.navigate(Screen.ModelConfiguration.createRoute(modelId))
                    },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // 5. Settings (opened from Sidebar or Profile)
            composable(Screen.Settings.route) {
                SettingsScreen(
                    viewModel = settingsViewModel,
                    onNavigateToPermissions = { navController.navigate(Screen.ToolPermissions.route) },
                    onNavigateToMonitor = { navController.navigate(Screen.ExecutionMonitor.route) },
                    onNavigateToModels = { navController.navigate(Screen.Models.route) },
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            // Detail / Builder Screens
            composable(
                route = Screen.AgentBuilder.route,
                arguments = listOf(navArgument("agentId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                })
            ) { backStackEntry ->
                val agentId = backStackEntry.arguments?.getString("agentId")
                AgentBuilderScreen(
                    agentId = agentId,
                    viewModel = agentsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Screen.TeamBuilder.route,
                arguments = listOf(navArgument("teamId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                })
            ) { backStackEntry ->
                val teamId = backStackEntry.arguments?.getString("teamId")
                TeamBuilderScreen(
                    teamId = teamId,
                    viewModel = teamsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Screen.ToolPermissions.route) {
                ToolPermissionsScreen(
                    viewModel = settingsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(Screen.ExecutionMonitor.route) {
                ExecutionMonitorScreen(
                    viewModel = settingsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }

            composable(
                route = Screen.ModelConfiguration.route,
                arguments = listOf(navArgument("modelId") { type = NavType.StringType })
            ) { backStackEntry ->
                val modelId = backStackEntry.arguments?.getString("modelId") ?: ""
                ModelConfigScreen(
                    modelId = modelId,
                    viewModel = modelsViewModel,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
