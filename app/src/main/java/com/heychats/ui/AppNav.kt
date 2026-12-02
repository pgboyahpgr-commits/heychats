package com.heychats.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.heychats.data.ModelKind
import com.heychats.ui.screens.ChatScreen
import com.heychats.ui.screens.ChatsScreen
import com.heychats.ui.screens.ImagesScreen
import com.heychats.ui.screens.ModelsScreen
import com.heychats.ui.screens.SettingsScreen
import kotlinx.coroutines.launch

private data class Destination(val route: String, val label: String, val icon: ImageVector)

private val destinations = listOf(
    Destination("chats", "Chats", Icons.AutoMirrored.Filled.Chat),
    Destination("images", "Image Studio", Icons.Filled.Image),
    Destination("models", "Models", Icons.Filled.Memory),
    Destination("settings", "Settings", Icons.Filled.Settings),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppNav(vm: AppViewModel) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val chats by vm.chats.collectAsState()
    val models by vm.models.collectAsState()
    val settings by vm.settings.collectAsState()
    val activeModel = models.firstOrNull { it.id == settings.defaultChatModelId && it.kind == ModelKind.CHAT }
        ?: models.firstOrNull { it.kind == ModelKind.CHAT }

    fun closeDrawer() {
        scope.launch { drawer.close() }
    }

    fun openChat(id: Long, prompt: String? = null) {
        closeDrawer()
        nav.navigate(if (prompt.isNullOrBlank()) "chat/$id" else "chat/$id?prompt=${Uri.encode(prompt)}")
    }

    fun newChat(prompt: String? = null) {
        openChat(vm.startNewConversation().id, prompt)
    }

    fun go(target: String) {
        closeDrawer()
        if (route != target) {
            nav.navigate(target) {
                popUpTo(nav.graph.startDestinationId) { saveState = true }
                launchSingleTop = true
                restoreState = true
            }
        }
    }

    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surface,
                drawerShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
                modifier = Modifier.width(304.dp),
            ) {
                Column(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding()) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BrandAvatar(30)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                "HeyChats",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                "On-device AI",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    NavigationDrawerItem(
                        label = { Text("New chat", style = MaterialTheme.typography.titleSmall) },
                        icon = { Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(19.dp)) },
                        selected = false,
                        onClick = { newChat() },
                        modifier = Modifier.padding(horizontal = 10.dp),
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurface,
                        ),
                    )
                    Spacer(Modifier.height(8.dp))

                    destinations.forEach { destination ->
                        val selected = when (destination.route) {
                            "chats" -> route == "chats" || route?.startsWith("chat/") == true
                            else -> route == destination.route
                        }
                        NavigationDrawerItem(
                            label = { Text(destination.label, style = MaterialTheme.typography.titleSmall) },
                            icon = { Icon(destination.icon, contentDescription = null, modifier = Modifier.size(19.dp)) },
                            selected = selected,
                            onClick = {
                                if (destination.route == "chats" && route == "chats") closeDrawer() else go(destination.route)
                            },
                            modifier = Modifier.padding(horizontal = 10.dp),
                            colors = NavigationDrawerItemDefaults.colors(
                                selectedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        )
                    }

                    NavigationDrawerItem(
                        label = { Text("Search chats", style = MaterialTheme.typography.titleSmall) },
                        icon = { Icon(Icons.Filled.Search, contentDescription = null, modifier = Modifier.size(19.dp)) },
                        selected = false,
                        onClick = { go("chats") },
                        modifier = Modifier.padding(horizontal = 10.dp),
                        colors = NavigationDrawerItemDefaults.colors(
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )

                    if (chats.isNotEmpty()) {
                        HorizontalDivider(
                            Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        Text(
                            "RECENT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 22.dp, bottom = 4.dp),
                        )
                        LazyColumn(modifier = Modifier.weight(1f)) {
                            items(chats.take(25), key = { it.id }) { conversation ->
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .clickable { openChat(conversation.id) }
                                        .padding(horizontal = 22.dp, vertical = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        conversation.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(6.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
                        )
                        Column(Modifier.weight(1f)) {
                            Text(
                                activeModel?.let { modelDisplayName(it.name) } ?: "No model installed",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Private · offline · free",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
    ) {
        NavHost(navController = nav, startDestination = "chats", modifier = Modifier.fillMaxSize()) {
            composable("chats") {
                ChatsScreen(
                    vm = vm,
                    onMenu = { scope.launch { drawer.open() } },
                    onOpenChat = { id -> openChat(id) },
                    onNewChat = { newChat() },
                    onSuggestion = { prompt -> newChat(prompt) },
                    onOpenModels = { go("models") },
                )
            }
            composable(
                "chat/{id}?prompt={prompt}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("prompt") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                val prompt = entry.arguments?.getString("prompt").orEmpty()
                ChatScreen(
                    vm = vm,
                    chatId = id,
                    initialPrompt = prompt,
                    onBack = { nav.popBackStack() },
                    onMenu = { scope.launch { drawer.open() } },
                    onNewChat = { newChat() },
                    onOpenModels = { go("models") },
                )
            }
            composable("images") {
                ImagesScreen(
                    vm = vm,
                    onOpenModels = { nav.navigate("models") },
                    onMenu = { scope.launch { drawer.open() } },
                )
            }
            composable("models") { ModelsScreen(vm = vm, onMenu = { scope.launch { drawer.open() } }) }
            composable("settings") { SettingsScreen(vm = vm, onMenu = { scope.launch { drawer.open() } }) }
        }
    }
}
