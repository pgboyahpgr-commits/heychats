package com.heychats.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.heychats.data.ChatModelSpec
import com.heychats.data.ChatModels
import com.heychats.data.DownloadProgress
import com.heychats.data.HfFile
import com.heychats.data.HfModel
import com.heychats.data.HuggingFace
import com.heychats.data.ImageModelSpec
import com.heychats.data.ImageModels
import com.heychats.data.ModelKind
import com.heychats.ui.AppViewModel
import com.heychats.ui.EmptyState
import com.heychats.ui.Pill
import com.heychats.ui.SectionTitle
import com.heychats.ui.formatBytes
import com.heychats.ui.formatCount
import com.heychats.ui.formatEta
import com.heychats.ui.formatSpeed
import com.heychats.ui.theme.Emerald
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(vm: AppViewModel, onMenu: () -> Unit) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableStateOf(ModelKind.CHAT) }
    var query by rememberSaveable { mutableStateOf("") }
    var results by remember { mutableStateOf<List<HfModel>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    var expanded by remember { mutableStateOf<String?>(null) }
    var filesByRepo by remember { mutableStateOf<Map<String, List<HfFile>>>(emptyMap()) }

    val downloads by vm.downloads.collectAsState()
    val models by vm.models.collectAsState()
    val packs by vm.packs.collectAsState()
    val settings by vm.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun runSearch() {
        scope.launch {
            loading = true
            searchError = null
            val found = HuggingFace.search(query, kind, settings.hfToken)
            results = found
            loading = false
            if (found.isEmpty()) searchError = "No repositories found. Check your connection or try another query."
        }
    }

    LaunchedEffect(kind) {
        if (kind == ModelKind.CHAT) runSearch()
    }

    fun toggleRepo(repo: HfModel) {
        if (expanded == repo.id) {
            expanded = null
            return
        }
        expanded = repo.id
        if (filesByRepo.containsKey(repo.id)) return
        scope.launch {
            val files = HuggingFace.listFiles(repo.id, settings.hfToken)
            filesByRepo = filesByRepo + (repo.id to files)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onMenu) {
                        Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                    }
                },
                title = { Text("Models", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    val total = models.sumOf { it.sizeBytes } + packs.sumOf { it.sizeBytes }
                    if (total > 0) {
                        Row(Modifier.padding(end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Storage, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(5.dp))
                            Text(formatBytes(total), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Curated", selected = tab == 0, onClick = { tab = 0 })
                Pill("Hugging Face", selected = tab == 1, onClick = { tab = 1 })
                Pill("Installed", selected = tab == 2, onClick = { tab = 2 })
            }
            Spacer(Modifier.height(10.dp))

            when (tab) {
                0 -> CuratedTab(vm = vm, downloads = downloads, models = models, packs = packs)
                1 -> SearchTab(
                    vm = vm,
                    kind = kind,
                    onKind = { kind = it },
                    query = query,
                    onQuery = { query = it },
                    onSearch = { runSearch() },
                    loading = loading,
                    searchError = searchError,
                    results = results,
                    expanded = expanded,
                    onToggle = { toggleRepo(it) },
                    filesByRepo = filesByRepo,
                    downloads = downloads,
                )
                else -> InstalledTab(
                    vm = vm,
                    models = models,
                    packs = packs,
                    settings = settings,
                    onCleanPartials = {
                        val freed = vm.cleanPartialDownloads()
                        Toast.makeText(
                            context,
                            if (freed > 0) "Freed ${formatBytes(freed.toLong())} of partial downloads" else "No partial downloads to remove",
                            Toast.LENGTH_SHORT,
                        ).show()
                    },
                )
            }
        }
    }
}

@Composable
private fun CuratedTab(
    vm: AppViewModel,
    downloads: Map<String, DownloadProgress>,
    models: List<com.heychats.data.InstalledModel>,
    packs: List<com.heychats.data.ImagePack>,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SectionTitle("Chat models · one tap") }
        item {
            Text(
                "Verified LiteRT builds, smallest first. Sizes are the real download sizes.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(ChatModels.all, key = { it.id }) { spec ->
            ChatCatalogCard(
                spec = spec,
                progress = downloads["chat::${spec.repoId}::${spec.filePath}"],
                // Downloads are stored with '/' replaced by '_', so compare the stored name.
                installed = models.any { it.repoId == spec.repoId && it.fileName == spec.filePath.replace('/', '_') },
                onDownload = { vm.downloadChatModel(spec.repoId, HfFile(spec.filePath, spec.approxBytes), spec.id) },
                onCancel = { vm.cancelDownload("chat::${spec.repoId}::${spec.filePath}") },
            )
        }

        item { SectionTitle("Image models") }
        item {
            Text(
                "Stable Diffusion 1.5 family. LCM builds need only a handful of steps, so they are usable on a phone.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(ImageModels.all, key = { it.id }) { spec ->
            ImageCatalogCard(
                spec = spec,
                progress = downloads["image::${spec.repoId}"],
                installed = packs.any { it.id == spec.repoId },
                onDownload = { vm.downloadImagePack(spec) },
                onCancel = { vm.cancelDownload("image::${spec.repoId}") },
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun ChatCatalogCard(
    spec: ChatModelSpec,
    progress: DownloadProgress?,
    installed: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(spec.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        spec.blurb,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Pill(spec.badge)
                        if (spec.vision) Pill("vision", selected = true)
                        if (spec.needsToken) Pill("token")
                        Pill("${spec.minRamGb} GB RAM")
                    }
                }
                when {
                    installed -> Icon(Icons.Filled.CheckCircle, contentDescription = "Installed", tint = Emerald, modifier = Modifier.size(20.dp))
                    progress != null && progress.error != null -> TextButton(onClick = onDownload) { Text("Retry") }
                    progress != null -> TextButton(onClick = onCancel) { Text("Cancel") }
                    else -> TextButton(onClick = onDownload) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Get")
                    }
                }
            }
            if (progress != null && progress.error != null) {
                Text(progress.error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            if (progress != null && !progress.done && progress.error == null) {
                Spacer(Modifier.height(6.dp))
                DownloadBar(progress)
            }
        }
    }
}

@Composable
private fun ImageCatalogCard(
    spec: ImageModelSpec,
    progress: DownloadProgress?,
    installed: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(34.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Emerald, modifier = Modifier.size(17.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(spec.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        spec.blurb,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                when {
                    installed -> Icon(Icons.Filled.CheckCircle, contentDescription = "Installed", tint = Emerald, modifier = Modifier.size(20.dp))
                    progress != null && progress.error != null -> TextButton(onClick = onDownload) { Text("Retry") }
                    progress != null -> TextButton(onClick = onCancel) { Text("Cancel") }
                    else -> TextButton(onClick = onDownload) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Get")
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Pill(spec.badge)
                Pill("${spec.steps} steps")
                if (spec.fp16) Pill("fp16")
            }
            if (progress != null && progress.error != null) {
                Spacer(Modifier.height(4.dp))
                Text(progress.error, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
            if (progress != null && !progress.done && progress.error == null) {
                Spacer(Modifier.height(6.dp))
                DownloadBar(progress)
            }
        }
    }
}

@Composable
private fun SearchTab(
    vm: AppViewModel,
    kind: ModelKind,
    onKind: (ModelKind) -> Unit,
    query: String,
    onQuery: (String) -> Unit,
    onSearch: () -> Unit,
    loading: Boolean,
    searchError: String?,
    results: List<HfModel>,
    expanded: String?,
    onToggle: (HfModel) -> Unit,
    filesByRepo: Map<String, List<HfFile>>,
    downloads: Map<String, DownloadProgress>,
) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Chat (.task)", selected = kind == ModelKind.CHAT, onClick = { onKind(ModelKind.CHAT) })
            Pill("Image (ONNX)", selected = kind == ModelKind.IMAGE, onClick = { onKind(ModelKind.IMAGE) })
        }
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text(if (kind == ModelKind.CHAT) "Search LiteRT / MediaPipe models" else "Search ONNX diffusion models") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = { TextButton(onClick = onSearch) { Text("Search") } },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (loading) {
                item {
                    Row(Modifier.fillMaxWidth().padding(24.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                    }
                }
            }
            searchError?.let { msg ->
                item { Text(msg, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(results, key = { it.id }) { repo ->
                RepoCard(
                    repo = repo,
                    expanded = expanded == repo.id,
                    files = filesByRepo[repo.id],
                    kind = kind,
                    downloads = downloads,
                    isInstalled = { path -> vm.isInstalled(repo.id, path) },
                    onToggle = { onToggle(repo) },
                    onDownload = { file -> vm.downloadChatModel(repo.id, file) },
                    onCancel = { key -> vm.cancelDownload(key) },
                )
            }
        }
    }
}

@Composable
private fun InstalledTab(
    vm: AppViewModel,
    models: List<com.heychats.data.InstalledModel>,
    packs: List<com.heychats.data.ImagePack>,
    settings: com.heychats.data.AppSettings,
    onCleanPartials: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { SectionTitle("Chat models") }
        if (models.none { it.kind == ModelKind.CHAT }) {
            item { EmptyState(title = "No chat models", body = "Open the Curated tab and tap Get on a model.") }
        }
        items(models.filter { it.kind == ModelKind.CHAT }, key = { it.id }) { model ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(model.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${formatBytes(model.sizeBytes)} · ${model.repoId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (model.vision) Pill("vision", selected = true)
                            if (settings.defaultChatModelId == model.id) Pill("active", selected = true)
                        }
                    }
                    TextButton(onClick = { vm.selectChatModel(model.id) }) { Text("Use") }
                    IconButton(onClick = { vm.deleteModel(model.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item { SectionTitle("Image packs") }
        if (packs.isEmpty()) {
            item {
                Text(
                    "No image pack installed. Get one from the Curated tab — DreamShaper LCM is about 2 GB.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(packs, key = { it.id }) { pack ->
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(pack.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${formatBytes(pack.sizeBytes)} · ${pack.steps} steps · ${pack.repoId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (settings.selectedImagePackId == pack.id) Pill("selected", selected = true)
                            TextButton(onClick = { vm.selectPack(pack.id) }) { Text("Use") }
                        }
                    }
                    IconButton(onClick = { vm.deletePack(pack.id) }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        item {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text("Storage", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Chat models: ${formatBytes(models.sumOf { it.sizeBytes })}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "Image packs: ${formatBytes(packs.sumOf { it.sizeBytes })}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    TextButton(onClick = onCleanPartials) { Text("Remove unfinished downloads") }
                }
            }
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun DownloadBar(progress: DownloadProgress) {
    Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
        LinearProgressIndicator(
            progress = { progress.fraction },
            modifier = Modifier.fillMaxWidth().height(5.dp),
            color = Emerald,
            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            buildString {
                append("${(progress.fraction * 100).toInt()}% · ${formatBytes(progress.downloaded)} / ${formatBytes(progress.total)}")
                val speed = formatSpeed(progress.bytesPerSecond)
                if (speed.isNotEmpty()) append(" · $speed")
                val eta = formatEta(progress.etaSeconds)
                if (eta.isNotEmpty()) append(" · $eta")
                if (progress.status == "Waiting for Wi-Fi…") append(" · waiting for Wi-Fi")
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RepoCard(
    repo: HfModel,
    expanded: Boolean,
    files: List<HfFile>?,
    kind: ModelKind,
    downloads: Map<String, DownloadProgress>,
    isInstalled: (String) -> Boolean,
    onToggle: () -> Unit,
    onDownload: (HfFile) -> Unit,
    onCancel: (String) -> Unit,
) {
    val relevant = remember(files, kind) {
        files?.filter {
            when (kind) {
                ModelKind.CHAT -> it.path.endsWith(".task") || it.path.endsWith(".litertlm")
                ModelKind.IMAGE -> it.path.endsWith(".onnx") || it.path.endsWith(".json") || it.path.endsWith(".txt") || it.path.endsWith(".pb") || it.path.endsWith(".onnx_data")
            }
        }?.sortedBy { it.size } ?: emptyList()
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth().clickable { onToggle() },
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(repo.id, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Pill("↓ ${formatCount(repo.downloads)}")
                        Pill("♥ ${formatCount(repo.likes)}")
                        if (repo.gated) Pill("gated")
                        repo.pipelineTag?.let { Pill(it) }
                    }
                }
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            if (expanded) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Spacer(Modifier.height(8.dp))
                when {
                    files == null -> Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                    relevant.isEmpty() -> Text(
                        if (kind == ModelKind.IMAGE) "No compatible ONNX files in this repository." else "No .task or .litertlm files in this repository.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Image packs need a specific folder layout and all of their files at once;
                    // downloading a single .onnx here used to register it as a chat model.
                    kind == ModelKind.IMAGE -> Text(
                        "Image models are installed from the Curated tab, which fetches the full pack layout the engine expects.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    else -> relevant.forEach { file ->
                        val key = "chat::${repo.id}::${file.path}"
                        val progress = downloads[key]
                        val installed = isInstalled(file.path)
                        Column(Modifier.padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(file.path, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        formatBytes(file.size),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (installed) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Emerald, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("installed", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else if (progress != null && !progress.done) {
                                    TextButton(onClick = { onCancel(key) }) { Text("Cancel") }
                                } else {
                                    TextButton(onClick = { onDownload(file) }) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Download")
                                    }
                                }
                            }
                            if (progress != null && !progress.done && progress.error == null) {
                                DownloadBar(progress)
                            }
                        }
                    }
                }
            }
        }
    }
}
