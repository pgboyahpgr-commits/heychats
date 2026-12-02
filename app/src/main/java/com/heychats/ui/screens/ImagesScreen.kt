package com.heychats.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.heychats.data.DownloadProgress
import com.heychats.data.GeneratedImage
import com.heychats.data.ImageModelSpec
import com.heychats.data.ImageModels
import com.heychats.data.ImagePack
import com.heychats.ui.AppViewModel
import com.heychats.ui.EmptyState
import com.heychats.ui.ImageViewer
import com.heychats.ui.Pill
import com.heychats.ui.SectionTitle
import com.heychats.ui.formatBytes
import com.heychats.ui.formatEta
import com.heychats.ui.formatSpeed
import com.heychats.ui.saveImageToGallery
import com.heychats.ui.shareImage
import com.heychats.ui.theme.Emerald
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImagesScreen(vm: AppViewModel, onOpenModels: () -> Unit, onMenu: () -> Unit) {
    val packs by vm.packs.collectAsState()
    val gallery by vm.gallery.collectAsState()
    val downloads by vm.downloads.collectAsState()
    val settings by vm.settings.collectAsState()

    val selectedPack = packs.firstOrNull { it.id == settings.selectedImagePackId } ?: packs.firstOrNull()
    val spec = selectedPack?.let { ImageModels.forPack(it) }

    var prompt by rememberSaveable { mutableStateOf("") }
    var negative by rememberSaveable { mutableStateOf(settings.imageNegative) }
    var size by rememberSaveable { mutableStateOf(settings.imageSize) }
    var steps by rememberSaveable { mutableFloatStateOf(settings.imageSteps.toFloat()) }
    var guidance by rememberSaveable { mutableFloatStateOf(settings.imageGuidance) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var randomSeed by rememberSaveable { mutableStateOf(true) }
    var seedText by rememberSaveable { mutableStateOf("") }
    var catalog by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<GeneratedImage?>(null) }
    var resultOpen by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val job = vm.imageJob
    val running = job != null && job.resultPath == null && job.error == null && !job.cancelled
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Adopt each model's recommended sampling settings when it is selected.
    LaunchedEffect(selectedPack?.id) {
        val pack = selectedPack ?: return@LaunchedEffect
        size = pack.defaultSize
        steps = pack.steps.toFloat()
        guidance = pack.guidance
        if (pack.guidance < 3f) negative = ""
    }

    fun reusePrompt(text: String, seed: Long) {
        prompt = text
        randomSeed = false
        seedText = if (seed > 0) seed.toString() else ""
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onMenu) {
                        Icon(Icons.Filled.Menu, contentDescription = "Open menu")
                    }
                },
                title = {
                    Column {
                        Text("Images", style = MaterialTheme.typography.titleLarge)
                        Text(
                            selectedPack?.let { "${it.name} · ${formatBytes(it.sizeBytes)}" } ?: "Stable Diffusion · on device",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding).fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (packs.isEmpty()) {
                item {
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(18.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    Modifier.size(40.dp).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Emerald)
                                }
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text("Pick an image model", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Every model below runs offline on this phone. LCM builds are the practical choice: about 2 GB and only a handful of steps.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
                item { SectionTitle("Available models") }
                items(ImageModels.all, key = { it.id }) { entry ->
                    CatalogCard(
                        spec = entry,
                        progress = downloads["image::${entry.repoId}"],
                        installed = packs.any { it.id == entry.repoId },
                        onDownload = { vm.downloadImagePack(entry) },
                        onCancel = { vm.cancelDownload("image::${entry.repoId}") },
                    )
                }
                item {
                    TextButton(onClick = onOpenModels) { Text("Browse ONNX models on Hugging Face instead") }
                }
            } else {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(packs, key = { it.id }) { pack ->
                            val active = pack.id == selectedPack?.id
                            Surface(
                                color = if (active) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f) else MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.clickable {
                                    vm.selectPack(pack.id)
                                },
                            ) {
                                Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                    Text(
                                        pack.name,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        formatBytes(pack.sizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        item {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.clickable { catalog = true },
                            ) {
                                Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Add model", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                item {
                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(16.dp)) {
                            OutlinedTextField(
                                value = prompt,
                                onValueChange = { prompt = it },
                                placeholder = { Text("A neon jungle at night, cinematic lighting…") },
                                shape = RoundedCornerShape(16.dp),
                                minLines = 2,
                                maxLines = 5,
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                listOf(256, 384, 512).forEach { option ->
                                    Pill("${option}px", selected = size == option, onClick = { size = option })
                                }
                                Spacer(Modifier.weight(1f))
                                Text(
                                    if (advanced) "Hide options" else "Options",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { advanced = !advanced }.padding(vertical = 6.dp),
                                )
                            }
                            if (advanced) {
                                Spacer(Modifier.height(6.dp))
                                OutlinedTextField(
                                    value = negative,
                                    onValueChange = { negative = it },
                                    label = { Text("Negative prompt") },
                                    shape = RoundedCornerShape(14.dp),
                                    minLines = 1,
                                    maxLines = 3,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    "Steps: ${steps.roundToInt()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Slider(value = steps, onValueChange = { steps = it }, valueRange = 1f..30f, steps = 28)
                                Text(
                                    "Guidance: ${String.format("%.1f", guidance)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Slider(value = guidance, onValueChange = { guidance = it }, valueRange = 1f..12f)
                                Text(
                                    if (guidance < 3f) "LCM models need 4–8 steps and guidance 1–2." else "More steps = more detail, longer wait. Guidance 7 is a good default.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Random seed", style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "Turn off to reproduce or tweak an image",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(checked = randomSeed, onCheckedChange = { randomSeed = it })
                                }
                                if (!randomSeed) {
                                    OutlinedTextField(
                                        value = seedText,
                                        onValueChange = { seedText = it.filter { ch -> ch.isDigit() } },
                                        label = { Text("Seed") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (spec != null) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        "Recommended for ${spec.name}: ${spec.steps} steps · guide ${spec.guidance}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = {
                                    val seed = if (randomSeed) null else seedText.toLongOrNull()
                                    vm.generateImage(prompt.trim(), negative, steps.roundToInt(), guidance, size, seed)
                                },
                                enabled = prompt.isNotBlank() && !running,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = Emerald, contentColor = MaterialTheme.colorScheme.onPrimary),
                            ) {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(if (running) "Generating…" else "Generate", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                job?.let { current ->
                    item {
                        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp)) {
                                when {
                                    current.error != null -> {
                                        Text(
                                            if (current.cancelled) "Stopped" else "Generation failed",
                                            style = MaterialTheme.typography.titleMedium,
                                            color = if (current.cancelled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(current.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Row {
                                            if (!current.cancelled && prompt.isNotBlank()) {
                                                TextButton(onClick = {
                                                    vm.generateImage(prompt.trim(), negative, steps.roundToInt(), guidance, size, current.seed)
                                                }) { Text("Retry same seed") }
                                            }
                                            TextButton(onClick = { vm.dismissImageJob() }) { Text("Dismiss") }
                                        }
                                    }
                                    current.resultPath != null -> {
                                        val bmp = remember(current.resultPath) { BitmapFactory.decodeFile(current.resultPath) }
                                        if (bmp != null) {
                                            Image(
                                                bitmap = bmp.asImageBitmap(),
                                                contentDescription = "Generated image",
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(300.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .clickable { resultOpen = true },
                                            )
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Text(
                                            "seed ${current.seed} · ${current.total} steps",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Row {
                                            TextButton(onClick = { saveImageToGallery(context, current.resultPath) }) {
                                                Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Save")
                                            }
                                            TextButton(onClick = { shareImage(context, current.resultPath) }) {
                                                Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Share")
                                            }
                                            TextButton(onClick = {
                                                reusePrompt(prompt, current.seed)
                                            }) { Text("Reuse seed") }
                                            Spacer(Modifier.weight(1f))
                                            TextButton(onClick = { vm.dismissImageJob() }) { Text("Dismiss") }
                                        }
                                    }
                                    else -> {
                                        Text(current.status, style = MaterialTheme.typography.titleMedium)
                                        Spacer(Modifier.height(8.dp))
                                        LinearProgressIndicator(
                                            progress = { if (current.total > 0) current.step.toFloat() / current.total else 0f },
                                            modifier = Modifier.fillMaxWidth().height(6.dp),
                                            color = Emerald,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            "step ${current.step}/${current.total} · ${(System.currentTimeMillis() - current.startedAt) / 1000}s elapsed",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        TextButton(onClick = { vm.cancelImageGeneration() }) {
                                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Cancel")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item { SectionTitle("Gallery", trailing = { Text("${gallery.size} ${if (gallery.size == 1) "image" else "images"}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }) }

                if (gallery.isEmpty()) {
                    item {
                        EmptyState(
                            title = "Nothing generated yet",
                            body = "Describe an image above. Everything is rendered on this device — no cloud, no account.",
                        )
                    }
                } else {
                    items(gallery.chunked(2).size) { rowIndex ->
                        val row = gallery.chunked(2)[rowIndex]
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            row.forEach { image ->
                                GalleryTile(
                                    image = image,
                                    modifier = Modifier.weight(1f),
                                    onDelete = { vm.deleteGenerated(image.id) },
                                    onClick = { viewer = image },
                                )
                            }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (catalog) {
        ModalBottomSheet(onDismissRequest = { catalog = false }, sheetState = sheetState) {
            LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item { SectionTitle("All image models") }
                items(ImageModels.all, key = { it.id }) { entry ->
                    CatalogCard(
                        spec = entry,
                        progress = downloads["image::${entry.repoId}"],
                        installed = packs.any { it.id == entry.repoId },
                        onDownload = { vm.downloadImagePack(entry) },
                        onCancel = { vm.cancelDownload("image::${entry.repoId}") },
                    )
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    viewer?.let { image ->
        ImageViewer(
            path = image.path,
            prompt = image.prompt,
            seed = image.seed,
            onDismiss = { viewer = null },
            onReusePrompt = { text, seed -> reusePrompt(text, seed) },
            onDelete = { vm.deleteGenerated(image.id) },
        )
    }

    val resultPath = job?.resultPath
    if (resultOpen && resultPath != null) {
        ImageViewer(
            path = resultPath,
            prompt = prompt,
            seed = job?.seed,
            onDismiss = { resultOpen = false },
            onReusePrompt = { text, seed -> reusePrompt(text, seed) },
        )
    }
}

@Composable
private fun CatalogCard(
    spec: ImageModelSpec,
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
                        Pill("${spec.steps} steps")
                        if (spec.fp16) Pill("fp16")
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
                LinearProgressIndicator(
                    progress = { progress.fraction },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = Emerald,
                )
                Text(
                    "${(progress.fraction * 100).toInt()}% · ${formatBytes(progress.downloaded)} / ${formatBytes(progress.total)}" +
                        " · ${formatSpeed(progress.bytesPerSecond)} ${formatEta(progress.etaSeconds)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GalleryTile(
    image: GeneratedImage,
    modifier: Modifier,
    onDelete: () -> Unit,
    onClick: () -> Unit,
) {
    val bmp = remember(image.path) { BitmapFactory.decodeFile(image.path) }
    Column(modifier) {
        Box {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = image.prompt,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(150.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(onClick = onClick),
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.45f),
                modifier = Modifier.align(Alignment.TopEnd).padding(6.dp),
            ) {
                IconButton(onClick = onDelete, modifier = Modifier.size(28.dp)) {
                    Icon(
                        Icons.Filled.Delete,
                        contentDescription = "Delete image",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            image.prompt,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
