package com.heychats.ui.screens

import android.widget.Toast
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.heychats.data.Backend
import com.heychats.data.ThemeMode
import com.heychats.ui.AppViewModel
import com.heychats.ui.Pill
import com.heychats.ui.SectionTitle
import com.heychats.ui.formatBytes
import com.heychats.ui.theme.Emerald
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel) {
    val settings by vm.settings.collectAsState()
    val models by vm.models.collectAsState()
    val packs by vm.packs.collectAsState()
    val gallery by vm.gallery.collectAsState()
    val chats by vm.chats.collectAsState()
    val memories by vm.memories.collectAsState()

    var token by remember { mutableStateOf(settings.hfToken) }
    var systemPrompt by remember { mutableStateOf(settings.systemPrompt) }
    val context = LocalContext.current

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.titleLarge) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { SectionTitle("Appearance") }
            item {
                SettingsCard {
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
            }

            item { SectionTitle("Inference") }
            item {
                SettingsCard {
                    Text("Backend", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "GPU is faster on supported phones. If the GPU cannot be created, HeyChats retries on CPU automatically.",
                        style = MaterialTheme.typography.bodyMedium,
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
                }
            }
            item {
                SettingsCard {
                    Text("Max output tokens: ${settings.maxTokens}", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = settings.maxTokens.toFloat(),
                        onValueChange = { value ->
                            vm.updateSettings { it.copy(maxTokens = (value / 64).roundToInt() * 64) }
                        },
                        valueRange = 128f..4096f,
                    )
                    Text("Context budget: ${settings.contextBudget} tokens", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Older turns are dropped once a chat outgrows this. Every model has a fixed context size, usually 2048.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Slider(
                        value = settings.contextBudget.toFloat(),
                        onValueChange = { value ->
                            vm.updateSettings { it.copy(contextBudget = (value / 256).roundToInt() * 256) }
                        },
                        valueRange = 512f..8192f,
                    )
                    Text("Temperature: ${String.format("%.2f", settings.temperature)}", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = settings.temperature,
                        onValueChange = { value -> vm.updateSettings { it.copy(temperature = (value * 100).roundToInt() / 100f) } },
                        valueRange = 0f..1.5f,
                    )
                    Text("Top-K: ${settings.topK}", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = settings.topK.toFloat(),
                        onValueChange = { value -> vm.updateSettings { it.copy(topK = value.roundToInt()) } },
                        valueRange = 1f..80f,
                    )
                    Text("Top-P: ${String.format("%.2f", settings.topP)}", style = MaterialTheme.typography.titleMedium)
                    Slider(
                        value = settings.topP,
                        onValueChange = { value -> vm.updateSettings { it.copy(topP = (value * 100).roundToInt() / 100f) } },
                        valueRange = 0.1f..1f,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Apply chat template", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Formats prompts for Gemma / Llama / ChatML. Leave on for .task models; .litertlm files carry their own template.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.applyChatTemplate,
                            onCheckedChange = { value -> vm.updateSettings { it.copy(applyChatTemplate = value) } },
                        )
                    }
                }
            }

            item { SectionTitle("Tools & reasoning") }
            item {
                SettingsCard {
                    var query by remember { mutableStateOf("") }
                    ToggleRow(
                        title = "Web search",
                        body = "Free and unlimited — Bing, DuckDuckGo, Google and Wikipedia, no API key. The model calls it on its own when a question needs current facts.",
                        checked = settings.webSearch,
                    ) { value -> vm.updateSettings { it.copy(webSearch = value) } }
                    ToggleRow(
                        title = "Reasoning",
                        body = "The model thinks before answering and the reasoning is kept, collapsed, under the reply.",
                        checked = settings.deepThink,
                    ) { value -> vm.updateSettings { it.copy(deepThink = value) } }
                    ToggleRow(
                        title = "Source check",
                        body = "After using tools the model re-reads its answer against the results and fixes mistakes.",
                        checked = settings.selfReview,
                    ) { value -> vm.updateSettings { it.copy(selfReview = value) } }

                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Try: android 16 release") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = { vm.testWebSearch(query) },
                            enabled = !vm.webChecking,
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                        ) { Text(if (vm.webChecking) "Searching…" else "Test") }
                    }

                    vm.webCheck?.let { check ->
                        Spacer(Modifier.height(10.dp))
                        if (check.error != null) {
                            Text(
                                check.error,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            Text(
                                "${check.results.size} results in ${check.millis} ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = Emerald,
                            )
                            check.results.take(4).forEach { result ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    result.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 2,
                                )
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
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Downloads also keep running in the background with a notification, so a 2 GB model does not stop when you switch apps.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item { SectionTitle("Memory & personalisation") }
            item {
                SettingsCard {
                    var profile by remember { mutableStateOf(settings.userProfile) }
                    var newMemory by remember { mutableStateOf("") }
                    ToggleRow(
                        title = "Long-term memory",
                        body = "HeyChats keeps facts you ask it to remember and adds them to every new chat. Saved in this app's private storage, never uploaded.",
                        checked = settings.memoryEnabled,
                    ) { value -> vm.updateSettings { it.copy(memoryEnabled = value) } }

                    Spacer(Modifier.height(10.dp))
                    Text("About you", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = profile,
                        onValueChange = { profile = it },
                        placeholder = { Text("e.g. I am a student in Kerala; explain things simply.") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.updateSettings { it.copy(userProfile = profile.trim()) } },
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                    ) { Text("Save profile") }

                    Spacer(Modifier.height(14.dp))
                    Text("Remembered (${memories.size})", style = MaterialTheme.typography.titleMedium)
                    if (memories.isEmpty()) {
                        Text(
                            "Nothing yet. Say “remember that …” in a chat, or add a fact below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        memories.takeLast(20).reversed().forEach { fact ->
                            Row(
                                Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    fact.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { vm.deleteMemory(fact.id) }, modifier = Modifier.size(28.dp)) {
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
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = newMemory,
                            onValueChange = { newMemory = it },
                            placeholder = { Text("Add a fact to remember") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                if (vm.addMemory(newMemory)) newMemory = ""
                            },
                            enabled = newMemory.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                        ) { Text("Add") }
                    }
                }
            }

            item { SectionTitle("System prompt") }
            item {
                SettingsCard {
                    OutlinedTextField(
                        value = systemPrompt,
                        onValueChange = { systemPrompt = it },
                        minLines = 3,
                        maxLines = 6,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { vm.updateSettings { it.copy(systemPrompt = systemPrompt) } },
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                    ) { Text("Save prompt") }
                }
            }

            item { SectionTitle("Hugging Face") }
            item {
                SettingsCard {
                    Text("Access token", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Only needed for gated repositories (e.g. Google Gemma). Create one at huggingface.co/settings/tokens, accept the model licence, then paste it here. It is stored on this device and sent only to huggingface.co.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        placeholder = { Text("hf_…") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row {
                        Button(
                            onClick = { vm.updateSettings { it.copy(hfToken = token.trim()) } },
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                        ) { Text("Save token") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = { token = ""; vm.updateSettings { it.copy(hfToken = "") } }) { Text("Clear") }
                    }
                }
            }

            item { SectionTitle("Storage") }
            item {
                SettingsCard {
                    val modelsBytes = models.sumOf { it.sizeBytes }
                    val packsBytes = packs.sumOf { it.sizeBytes }
                    val imagesBytes = gallery.sumOf { java.io.File(it.path).length() }
                    Row {
                        Text("Used by models", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        Text(formatBytes(modelsBytes + packsBytes), style = MaterialTheme.typography.titleMedium, color = Emerald, fontWeight = FontWeight.SemiBold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Chat models ${formatBytes(modelsBytes)} · image packs ${formatBytes(packsBytes)} · generated images ${formatBytes(imagesBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Wi-Fi only downloads", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Downloads pause and wait for Wi-Fi instead of using mobile data.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.wifiOnlyDownloads,
                            onCheckedChange = { value -> vm.updateSettings { it.copy(wifiOnlyDownloads = value) } },
                        )
                    }
                    Row {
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
                }
            }

            item { SectionTitle("Privacy") }
            item {
                SettingsCard {
                    Text("100% on device", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Chats, generated images and model files never leave this phone. The only network traffic is searching Hugging Face and downloading the models you pick.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { chats.forEach { vm.deleteConversation(it.id) } }) {
                        Text("Delete all chats", color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            item { SectionTitle("About") }
            item {
                SettingsCard {
                    Text("HeyChats 1.3", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Local LLM chat and image generation for Android.\nMediaPipe LLM Inference · ONNX Runtime · Jetpack Compose",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }
    }
}

@Composable
private fun ToggleRow(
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
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp)) { content() }
    }
}
