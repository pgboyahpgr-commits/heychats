package com.heychats.ui.screens

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.heychats.data.Backend
import com.heychats.data.ThemeMode
import com.heychats.ui.AppViewModel
import com.heychats.ui.Pill
import com.heychats.ui.formatBytes
import com.heychats.ui.theme.Emerald
import kotlin.math.roundToInt

private enum class SettingsPage(val title: String) {
    HUB("Settings"),
    GENERAL("General"),
    ASSISTANT("Assistant"),
    MEMORY("Memory"),
    DATA("Data & storage"),
    HUGGING_FACE("Hugging Face"),
    ABOUT("About"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onMenu: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(SettingsPage.HUB) }

    BackHandler(page != SettingsPage.HUB) { page = SettingsPage.HUB }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { if (page == SettingsPage.HUB) onMenu() else page = SettingsPage.HUB }) {
                        Icon(
                            if (page == SettingsPage.HUB) Icons.Filled.Menu else Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = if (page == SettingsPage.HUB) "Open menu" else "Back",
                        )
                    }
                },
                title = { Text(page.title, style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
    ) { padding ->
        PageScroller(Modifier.padding(padding)) {
            when (page) {
                SettingsPage.HUB -> SettingsHub(vm = vm, onOpen = { page = it })
                SettingsPage.GENERAL -> GeneralPage(vm)
                SettingsPage.ASSISTANT -> AssistantPage(vm)
                SettingsPage.MEMORY -> MemoryPage(vm)
                SettingsPage.DATA -> DataPage(vm)
                SettingsPage.HUGGING_FACE -> HuggingFacePage(vm)
                SettingsPage.ABOUT -> AboutPage(vm)
            }
        }
    }
}

/** LazyColumn wrapper so every page scrolls the same way. */
@Composable
private fun PageScroller(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { content() }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsHub(vm: AppViewModel, onOpen: (SettingsPage) -> Unit) {
    val models by vm.models.collectAsState()
    val packs by vm.packs.collectAsState()
    val chats by vm.chats.collectAsState()
    val memories by vm.memories.collectAsState()
    val settings by vm.settings.collectAsState()

    Column {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    settings.defaultChatModelId?.let { id -> models.firstOrNull { it.id == id }?.name }
                        ?.let { com.heychats.ui.modelDisplayName(it) }
                        ?: "No model installed",
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    "${chats.size} chats · ${memories.size} memories · ${formatBytes(models.sumOf { it.sizeBytes } + packs.sumOf { it.sizeBytes })}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        HubGroup {
            HubRow(Icons.Filled.Tune, "General", "Theme, backend, sampling") { onOpen(SettingsPage.GENERAL) }
            HubRow(Icons.Filled.Psychology, "Assistant", "Web search, reasoning, system prompt") { onOpen(SettingsPage.ASSISTANT) }
            HubRow(Icons.Filled.Memory, "Memory", "About you and remembered facts") { onOpen(SettingsPage.MEMORY) }
        }
        HubGroup {
            HubRow(Icons.Filled.Storage, "Data & storage", "Downloads, disk space, privacy") { onOpen(SettingsPage.DATA) }
            HubRow(Icons.Filled.VpnKey, "Hugging Face", "Token for gated models") { onOpen(SettingsPage.HUGGING_FACE) }
            HubRow(Icons.Filled.Info, "About", "Version and technology") { onOpen(SettingsPage.ABOUT) }
        }
    }
}

@Composable
private fun HubGroup(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column { content() }
    }
}

@Composable
private fun HubRow(icon: ImageVector, title: String, body: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            modifier = Modifier.size(19.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun GeneralPage(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    Column {
        Group("Appearance") {
            Text("Theme", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { mode ->
                    Pill(
                        text = mode.name.lowercase().replaceFirstChar { it.uppercase() },
                        selected = settings.theme == mode,
                        onClick = { vm.updateSettings { it.copy(theme = mode) } },
                    )
                }
            }
        }

        Group("Performance") {
            Text("Backend", style = MaterialTheme.typography.titleMedium)
            Text(
                "GPU is faster on supported phones. If it cannot be created, HeyChats falls back to CPU.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("GPU", selected = settings.backend == Backend.GPU, onClick = {
                    vm.updateSettings { it.copy(backend = Backend.GPU) }
                    vm.unloadModel()
                })
                Pill("CPU", selected = settings.backend == Backend.CPU, onClick = {
                    vm.updateSettings { it.copy(backend = Backend.CPU) }
                    vm.unloadModel()
                })
            }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { vm.unloadModel() }) { Text("Free model memory") }
        }

        Group("Generation") {
            Text("Max output tokens: ${settings.maxTokens}", style = MaterialTheme.typography.titleMedium)
            AppSlider(
                value = settings.maxTokens.toFloat(),
                onValueChange = { value -> vm.updateSettings { it.copy(maxTokens = (value / 64).roundToInt() * 64) } },
                valueRange = 128f..4096f,
            )
            Text("Context budget: ${settings.contextBudget} tokens", style = MaterialTheme.typography.titleMedium)
            Text(
                "Older turns are dropped once a chat outgrows this. Most phone models use 2048.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            AppSlider(
                value = settings.contextBudget.toFloat(),
                onValueChange = { value -> vm.updateSettings { it.copy(contextBudget = (value / 256).roundToInt() * 256) } },
                valueRange = 512f..8192f,
            )
            Text("Temperature: ${String.format("%.2f", settings.temperature)}", style = MaterialTheme.typography.titleMedium)
            AppSlider(
                value = settings.temperature,
                onValueChange = { value -> vm.updateSettings { it.copy(temperature = (value * 100).roundToInt() / 100f) } },
                valueRange = 0f..1.5f,
            )
            Text("Top-K: ${settings.topK}", style = MaterialTheme.typography.titleMedium)
            AppSlider(
                value = settings.topK.toFloat(),
                onValueChange = { value -> vm.updateSettings { it.copy(topK = value.roundToInt()) } },
                valueRange = 1f..80f,
            )
            Text("Top-P: ${String.format("%.2f", settings.topP)}", style = MaterialTheme.typography.titleMedium)
            AppSlider(
                value = settings.topP,
                onValueChange = { value -> vm.updateSettings { it.copy(topP = (value * 100).roundToInt() / 100f) } },
                valueRange = 0.1f..1f,
            )
            Divider()
            SwitchRow(
                title = "Apply chat template",
                body = "Formats prompts for Gemma / Llama / ChatML. Leave on for .task models; .litertlm carries its own.",
                checked = settings.applyChatTemplate,
            ) { value -> vm.updateSettings { it.copy(applyChatTemplate = value) } }
        }
    }
}

@Composable
private fun AssistantPage(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    var query by remember { mutableStateOf("") }
    var systemPrompt by remember { mutableStateOf(settings.systemPrompt) }

    Column {
        Group("Tools") {
            SwitchRow(
                title = "Web search",
                body = "Free and unlimited — Bing, DuckDuckGo, Google and Wikipedia, no API key. The model calls it when a question needs current facts.",
                checked = settings.webSearch,
            ) { value -> vm.updateSettings { it.copy(webSearch = value) } }
            SwitchRow(
                title = "Reasoning",
                body = "The model thinks before answering; the reasoning is kept collapsed under the reply.",
                checked = settings.deepThink,
            ) { value -> vm.updateSettings { it.copy(deepThink = value) } }
            SwitchRow(
                title = "Source check",
                body = "After using tools the model re-reads its answer against the results and fixes mistakes.",
                checked = settings.selfReview,
            ) { value -> vm.updateSettings { it.copy(selfReview = value) } }
        }

        Group("Test web search") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Try: android 16 release") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { vm.testWebSearch(query) },
                    enabled = !vm.webChecking,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                ) { Text(if (vm.webChecking) "…" else "Test") }
            }
            vm.webCheck?.let { check ->
                Spacer(Modifier.height(10.dp))
                if (check.error != null) {
                    Text(check.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                } else {
                    Text(
                        "${check.results.size} results in ${check.millis} ms",
                        style = MaterialTheme.typography.labelSmall,
                        color = Emerald,
                    )
                    check.results.take(4).forEach { result ->
                        Spacer(Modifier.height(6.dp))
                        Text(result.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2)
                        Text(
                            result.url,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
                TextButton(onClick = { vm.dismissWebCheck() }) { Text("Clear") }
            }
        }

        Group("System prompt") {
            OutlinedTextField(
                value = systemPrompt,
                onValueChange = { systemPrompt = it },
                minLines = 4,
                maxLines = 8,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.updateSettings { it.copy(systemPrompt = systemPrompt) } },
                colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) { Text("Save prompt") }
        }

        Group("Downloads") {
            Text(
                "Model downloads keep running in the background with a notification, so a 2 GB file does not stop when you switch apps.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MemoryPage(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    val memories by vm.memories.collectAsState()
    var profile by remember { mutableStateOf(settings.userProfile) }
    var newMemory by remember { mutableStateOf("") }

    Column {
        Group("Long-term memory") {
            SwitchRow(
                title = "Remember facts",
                body = "Facts you ask HeyChats to remember are added to every new chat. Saved in this app's private storage.",
                checked = settings.memoryEnabled,
            ) { value -> vm.updateSettings { it.copy(memoryEnabled = value) } }
        }

        Group("About you") {
            Text(
                "Included in every conversation so answers fit you.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = profile,
                onValueChange = { profile = it },
                placeholder = { Text("e.g. I am a student in Kerala; explain things simply.") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { vm.updateSettings { it.copy(userProfile = profile.trim()) } },
                colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) { Text("Save profile") }
        }

        Group("Remembered (${memories.size})") {
            if (memories.isEmpty()) {
                Text(
                    "Nothing yet. Say “remember that …” in a chat, or add a fact below.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                memories.takeLast(20).reversed().forEach { fact ->
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(fact.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { vm.deleteMemory(fact.id) }, modifier = Modifier.size(30.dp)) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Forget this",
                                modifier = Modifier.size(14.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                if (memories.size > 1) {
                    TextButton(onClick = { vm.clearMemories() }) {
                        Text("Forget everything", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newMemory,
                    onValueChange = { newMemory = it },
                    placeholder = { Text("Add a fact to remember") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Button(
                    onClick = { if (vm.addMemory(newMemory)) newMemory = "" },
                    enabled = newMemory.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                ) { Text("Add") }
            }
        }
    }
}

@Composable
private fun DataPage(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    val models by vm.models.collectAsState()
    val packs by vm.packs.collectAsState()
    val gallery by vm.gallery.collectAsState()
    val chats by vm.chats.collectAsState()
    val context = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }

    val modelsBytes = models.sumOf { it.sizeBytes }
    val packsBytes = packs.sumOf { it.sizeBytes }
    val imagesBytes = gallery.sumOf { java.io.File(it.path).length() }

    Column {
        Group("Storage") {
            Row {
                Text("Models and images", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text(
                    formatBytes(modelsBytes + packsBytes + imagesBytes),
                    style = MaterialTheme.typography.titleMedium,
                    color = Emerald,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "Chat models ${formatBytes(modelsBytes)} · image packs ${formatBytes(packsBytes)} · generated images ${formatBytes(imagesBytes)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Divider()
            SwitchRow(
                title = "Wi-Fi only downloads",
                body = "Downloads pause and wait for Wi-Fi instead of using mobile data.",
                checked = settings.wifiOnlyDownloads,
            ) { value -> vm.updateSettings { it.copy(wifiOnlyDownloads = value) } }
            TextButton(onClick = { vm.unloadModel() }) { Text("Free model memory") }
            TextButton(onClick = {
                val freed = vm.cleanPartialDownloads()
                Toast.makeText(
                    context,
                    if (freed > 0) "Removed ${formatBytes(freed.toLong())} of unfinished downloads" else "Nothing to remove",
                    Toast.LENGTH_SHORT,
                ).show()
            }) { Text("Clean partial downloads") }
        }

        Group("Privacy") {
            Text("100% on device", style = MaterialTheme.typography.titleMedium)
            Text(
                "Chats, generated images and model files never leave this phone. The only network traffic is searching Hugging Face and downloading the models you pick, plus any web search you enable.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Divider()
            TextButton(onClick = { confirmDelete = true }) {
                Icon(Icons.Filled.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Delete all ${chats.size} chats", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete all chats?") },
            text = { Text("Every conversation on this device will be removed. Models and images stay.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    chats.forEach { vm.deleteConversation(it.id) }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun HuggingFacePage(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    var token by remember { mutableStateOf(settings.hfToken) }

    Column {
        Group("Access token") {
            Text(
                "Only needed for gated repositories such as Google Gemma. Create one at huggingface.co/settings/tokens, accept the model licence, then paste it here. It is stored on this device and sent only to huggingface.co.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                placeholder = { Text("hf_…") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(8.dp))
            Row {
                Button(
                    onClick = { vm.updateSettings { it.copy(hfToken = token.trim()) } },
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                ) { Text("Save token") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    token = ""
                    vm.updateSettings { it.copy(hfToken = "") }
                }) { Text("Clear") }
            }
        }
    }
}

@Composable
private fun AboutPage(vm: AppViewModel) {
    Column {
        Group("HeyChats 1.3") {
            Text(
                "Local chat and image generation for Android.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Divider()
            Text(
                "MediaPipe LLM Inference · LiteRT-LM · ONNX Runtime · Jetpack Compose",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "No account. No API keys. No cloud.",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )
        }
        TextButton(onClick = { vm.unloadModel() }) { Text("Restart model") }
    }
}

@Composable
private fun Group(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.padding(top = 6.dp)) {
        Text(
            title.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
        )
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(16.dp)) { content() }
        }
    }
}

/** A thin, neutral slider: the default Material track was visually heavy in this palette. */
@Composable
private fun AppSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        colors = SliderDefaults.colors(
            thumbColor = MaterialTheme.colorScheme.onSurface,
            activeTrackColor = MaterialTheme.colorScheme.onSurface,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
    )
}

@Composable
private fun Divider() {
    HorizontalDivider(
        Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SwitchRow(
    title: String,
    body: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
