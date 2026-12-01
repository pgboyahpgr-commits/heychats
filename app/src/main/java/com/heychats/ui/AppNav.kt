package com.heychats.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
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
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.heychats.ui.screens.ChatScreen
import com.heychats.ui.screens.ChatsScreen
import com.heychats.ui.screens.ImagesScreen
import com.heychats.ui.screens.ModelsScreen
import com.heychats.ui.screens.SettingsScreen

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab("chats", "Chats", Icons.Filled.ChatBubble),
    Tab("images", "Images", Icons.Filled.Image),
    Tab("models", "Models", Icons.Filled.Memory),
    Tab("settings", "Settings", Icons.Filled.Settings),
)

@Composable
fun AppNav(vm: AppViewModel) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = tabs.any { it.route == route }

    Scaffold(
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = route == tab.route,
                            onClick = {
                                if (route != tab.route) {
                                    nav.navigate(tab.route) {
                                        popUpTo(nav.graph.startDestinationId) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            ),
                        )
                    }
                }
            }
        }
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = "chats",
            modifier = Modifier.padding(padding),
        ) {
            composable("chats") {
                ChatsScreen(
                    vm = vm,
                    onOpenChat = { id -> nav.navigate("chat/$id") },
                    onNewChat = {
                        val conv = vm.startNewConversation()
                        nav.navigate("chat/${conv.id}")
                    },
                    onOpenModels = { nav.navigate("models") },
                )
            }
            composable(
                "chat/{id}",
                arguments = listOf(navArgument("id") { type = NavType.LongType }),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                ChatScreen(
                    vm = vm,
                    chatId = id,
                    onBack = { nav.popBackStack() },
                    onOpenModels = { nav.navigate("models") },
                )
            }
            composable("images") {
                ImagesScreen(vm = vm, onOpenModels = { nav.navigate("models") })
            }
            composable("models") { ModelsScreen(vm = vm) }
            composable("settings") { SettingsScreen(vm = vm) }
        }
    }
}
