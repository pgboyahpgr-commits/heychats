package com.heychats.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.heychats.chat.ChatAgent
import com.heychats.data.ChatMessage
import com.heychats.data.ChatSource
import com.heychats.data.ChatStep
import com.heychats.data.ModelKind
import com.heychats.ui.AppViewModel
import com.heychats.ui.BrandAvatar
import com.heychats.ui.EmptyState
import com.heychats.ui.MarkdownText
import com.heychats.ui.Pill
import com.heychats.ui.Speech
import com.heychats.ui.TypingDots
import com.heychats.ui.formatBytes
import com.heychats.ui.shareText
import com.heychats.ui.theme.Emerald
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: AppViewModel,
    chatId: Long,
    onBack: () -> Unit,
    onOpenModels: () -> Unit,
) {
    val chats by vm.chats.collectAsState()
    val models by vm.models.collectAsState()
    val settings by vm.settings.collectAsState()
    val conversation = chats.firstOrNull { it.id == chatId }

    val chatModels = models.filter { it.kind == ModelKind.CHAT }
    val activeModel = chatModels.firstOrNull { it.id == settings.defaultChatModelId } ?: chatModels.firstOrNull()

    var input by rememberSaveable { mutableStateOf("") }
    var attachment by remember { mutableStateOf<String?>(null) }
    var modelMenu by remember { mutableStateOf(false) }
    var overflowMenu by remember { mutableStateOf(false) }
    var toolsMenu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ChatMessage?>(null) }
    var editingText by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(conversation?.title ?: "") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch { attachment = vm.importAttachment(uri) }
        }
    }

    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = vm.importDocument(chatId, uri)
                if (!ok) Toast.makeText(context, "Could not read that document", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val speech = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!spoken.isNullOrBlank()) {
            input = if (input.isBlank()) spoken else input.trimEnd() + " " + spoken
        }
    }

    fun startVoiceInput() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak your message")
        }
        runCatching { speech.launch(intent) }
            .onFailure { Toast.makeText(context, "No speech recogniser on this device", Toast.LENGTH_SHORT).show() }
    }

    val streamingHere = vm.streamingChatId == chatId
    val messageCount = conversation?.messages?.size ?: 0

    // Animate only when the number of messages changes. Re-running an animated scroll for every
    // streamed token (about 30 times a second) queued animations and made long replies stutter.
    LaunchedEffect(messageCount) {
        if (listState.layoutInfo.totalItemsCount > 0) {
            listState.animateScrollToItem(0)
        }
    }

    LaunchedEffect(vm.streamingText.length, streamingHere) {
        if (streamingHere && listState.firstVisibleItemIndex > 0) {
            listState.scrollToItem(0)
        }
    }

    fun submit() {
        val text = input.trim()
        if (text.isEmpty() && attachment == null) return
        if (streamingHere) return
        vm.send(chatId, text, attachment)
        input = ""
        attachment = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .background(MaterialTheme.colorScheme.background),
    ) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            title = {
                Column {
                    Text(
                        conversation?.title ?: "Chat",
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        buildString {
                            append(activeModel?.name?.take(30) ?: "No model loaded")
                            if (vm.modelLoading) append(" · loading…")
                            if (settings.webSearch) append(" · web")
                            if (settings.deepThink) append(" · reasoning")
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
            actions = {
                Box {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.padding(end = 4.dp).clickable { modelMenu = true },
                    ) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(Emerald))
                            Spacer(Modifier.width(6.dp))
                            Text("Model", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        if (chatModels.isEmpty()) {
                            DropdownMenuItem(text = { Text("No models installed") }, onClick = { modelMenu = false; onOpenModels() })
                        }
                        chatModels.forEach { model ->
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(model.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${formatBytes(model.sizeBytes)}${if (model.vision) " · vision" else ""}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                trailingIcon = {
                                    if (model.id == activeModel?.id) {
                                        Box(Modifier.size(7.dp).clip(CircleShape).background(Emerald))
                                    }
                                },
                                onClick = {
                                    modelMenu = false
                                    vm.selectChatModel(model.id)
                                },
                            )
                        }
                        DropdownMenuItem(text = { Text("Manage models…") }, onClick = { modelMenu = false; onOpenModels() })
                    }
                }
                Box {
                    IconButton(onClick = { overflowMenu = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More")
                    }
                    DropdownMenu(expanded = overflowMenu, onDismissRequest = { overflowMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Regenerate reply") },
                            leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                            onClick = { overflowMenu = false; vm.regenerate(chatId) },
                        )
                        DropdownMenuItem(
                            text = { Text("Rename chat") },
                            leadingIcon = { Icon(Icons.Filled.Edit, contentDescription = null) },
                            onClick = {
                                overflowMenu = false
                                renameText = conversation?.title ?: ""
                                renaming = true
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Share transcript") },
                            leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                            onClick = {
                                overflowMenu = false
                                val text = vm.exportChat(chatId)
                                if (text.isNotBlank()) shareText(context, text)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Clear messages") },
                            leadingIcon = { Icon(Icons.Filled.Close, contentDescription = null) },
                            onClick = { overflowMenu = false; vm.clearConversation(chatId) },
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )

        if (vm.modelError != null) {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text("The model could not load", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(vm.modelError ?: "", style = MaterialTheme.typography.bodyMedium)
                    Row {
                        if (activeModel != null) {
                            TextButton(onClick = { vm.selectChatModel(activeModel.id) }) { Text("Try again") }
                        }
                        TextButton(onClick = onOpenModels) { Text("Pick another model") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = { vm.dismissModelError() }) { Text("Dismiss") }
                    }
                }
            }
        }

        if (vm.modelNote != null) {
            Text(
                vm.modelNote ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
            )
        }

        Box(Modifier.weight(1f)) {
            val messages = conversation?.messages ?: emptyList()
            if (messages.isEmpty() && !streamingHere) {
                EmptyState(
                    title = "Ask anything",
                    body = if (activeModel == null)
                        "Install a model from the Models tab, then chat entirely offline."
                    else "Chatting with ${activeModel.name}. Everything stays on this phone — attach a photo for vision models.",
                    action = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Pill("Explain quantum computing", selected = true, onClick = { input = "Explain quantum computing in simple words." })
                            Pill("Write a poem about the ocean", selected = true, onClick = { input = "Write a short poem about the ocean." })
                            Pill("Summarise a long article", selected = true, onClick = { input = "Summarise the key points of this article:\n\n" })
                        }
                    },
                )
            } else {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (streamingHere) {
                        item(key = "streaming") {
                            StreamingBubble(
                                // Raw model output can carry tool syntax while it streams; never
                                // show that mid-answer.
                                text = if (vm.streamingText.contains("<observation") ||
                                    vm.streamingText.contains("SEARCH:") ||
                                    vm.streamingText.contains("OPEN:")
                                ) ChatAgent.cleanAnswer(vm.streamingText) else vm.streamingText,
                                thinking = vm.streamingThinking,
                                steps = vm.streamingSteps,
                                sources = vm.streamingSources,
                                status = vm.streamingStatus,
                                tps = vm.liveTps,
                                onStop = { vm.cancelGeneration() },
                            )
                        }
                    }
                    items(messages.asReversed(), key = { it.id }) { message ->
                        if (message.role == "user") {
                            UserBubble(
                                message = message,
                                onEdit = {
                                    editing = message
                                    editingText = message.text
                                },
                            )
                        } else {
                            AssistantBubble(
                                message = message,
                                onCopy = { clipboard.setText(AnnotatedString(message.text)) },
                                onRegenerate = { vm.regenerateFrom(chatId, message.id) },
                                onDelete = { vm.deleteMessage(chatId, message.id) },
                                onShare = { shareText(context, message.text) },
                                onSpeak = { Speech.speak(context, message.text) },
                            )
                        }
                    }
                }
            }
        }

        if (activeModel == null) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Install a model to chat", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Start with a 340 MB model — it downloads in seconds.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = onOpenModels) { Text("Browse") }
                }
            }
        }

        if (vm.modelLoading) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(
                    vm.modelLoadStatus ?: "Loading model into memory…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        val documents = conversation?.documents ?: emptyList()
        if (documents.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                documents.forEach { doc ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(50),
                    ) {
                        Row(
                            Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Filled.Description,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(doc.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            IconButton(
                                onClick = { vm.removeDocument(chatId, doc.id) },
                                modifier = Modifier.size(24.dp),
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove document", modifier = Modifier.size(13.dp))
                            }
                        }
                    }
                }
            }
        }

        if (attachment != null) {
            val bmp = remember(attachment) { BitmapFactory.decodeFile(attachment) }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                if (bmp != null) {
                    Box {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Attachment",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.5f),
                            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).clickable { attachment = null },
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Remove",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp).padding(2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    if (activeModel?.vision == true) "Vision model will look at this image"
                    else "This model is text-only — it will ignore the image",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Surface(color = MaterialTheme.colorScheme.background) {
            Column {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                        .padding(start = 16.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (settings.webSearch) Pill("Web search", selected = true)
                    if (settings.deepThink) Pill("Reasoning", selected = true)
                    if (settings.selfReview) Pill("Source check", selected = true)
                    if (!settings.webSearch && !settings.deepThink) {
                        Text(
                            "Local answers only",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Box {
                        IconButton(onClick = { toolsMenu = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Add to message")
                        }
                        DropdownMenu(expanded = toolsMenu, onDismissRequest = { toolsMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Attach photo") },
                                leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null) },
                                onClick = {
                                    toolsMenu = false
                                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("Attach document (PDF, Office, text)") },
                                leadingIcon = { Icon(Icons.Filled.Description, contentDescription = null) },
                                onClick = {
                                    toolsMenu = false
                                    runCatching {
                                        docPicker.launch(
                                            arrayOf(
                                                "application/pdf",
                                                "text/plain",
                                                "text/markdown",
                                                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            )
                                        )
                                    }.onFailure {
                                        Toast.makeText(context, "No file picker available", Toast.LENGTH_SHORT).show()
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (settings.webSearch) "Web search is on" else "Web search is off")
                                        Text(
                                            "Free and unlimited, no API key",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Filled.Public, contentDescription = null) },
                                trailingIcon = {
                                    if (settings.webSearch) Icon(Icons.Filled.Check, contentDescription = null)
                                },
                                onClick = { vm.updateSettings { it.copy(webSearch = !it.webSearch) } },
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (settings.deepThink) "Reasoning is on" else "Reasoning is off")
                                        Text(
                                            "Model thinks before answering",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Filled.Psychology, contentDescription = null) },
                                trailingIcon = {
                                    if (settings.deepThink) Icon(Icons.Filled.Check, contentDescription = null)
                                },
                                onClick = { vm.updateSettings { it.copy(deepThink = !it.deepThink) } },
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text(if (settings.selfReview) "Source check is on" else "Source check is off")
                                        Text(
                                            "Re-reads the answer against sources",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                                trailingIcon = {
                                    if (settings.selfReview) Icon(Icons.Filled.Check, contentDescription = null)
                                },
                                onClick = { vm.updateSettings { it.copy(selfReview = !it.selfReview) } },
                            )
                        }
                    }
                    IconButton(onClick = { startVoiceInput() }, enabled = !streamingHere) {
                        Icon(Icons.Filled.Mic, contentDescription = "Voice input")
                    }
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp, max = 168.dp),
                    placeholder = { Text("Message HeyChats…") },
                    shape = RoundedCornerShape(24.dp),
                    maxLines = 6,
                )
                Spacer(Modifier.width(8.dp))
                FilledIconButton(
                    onClick = { if (streamingHere) vm.cancelGeneration() else submit() },
                    modifier = Modifier.size(52.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = if (streamingHere) MaterialTheme.colorScheme.surfaceContainerHigh else Emerald,
                        contentColor = if (streamingHere) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Icon(
                        if (streamingHere) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                        contentDescription = if (streamingHere) "Stop" else "Send",
                    )
                }
                }
            }
        }
    }

    if (editing != null) {
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Edit message") },
            text = {
                OutlinedTextField(
                    value = editingText,
                    onValueChange = { editingText = it },
                    minLines = 3,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val target = editing
                        editing = null
                        if (target != null && editingText.isNotBlank()) vm.editAndResend(chatId, target.id, editingText)
                    },
                ) { Text("Send again") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Cancel") } },
        )
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename chat") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renaming = false
                    if (renameText.isNotBlank()) vm.renameConversation(chatId, renameText)
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = false }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun UserBubble(message: ChatMessage, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(horizontalAlignment = Alignment.End) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
                modifier = Modifier.fillMaxWidth(0.9f),
            ) {
                Column(Modifier.padding(14.dp)) {
                    message.imagePath?.let { path ->
                        val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Attached image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp)),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    Text(message.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(28.dp)) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Edit message",
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun AssistantBubble(
    message: ChatMessage,
    onCopy: () -> Unit,
    onRegenerate: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onSpeak: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Row(Modifier.fillMaxWidth()) {
        BrandAvatar(28)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            message.thinking?.let { ReasoningBlock(it) }
            if (message.steps.isNotEmpty()) ToolSteps(message.steps, live = false)
            MarkdownText(message.text)
            if (message.sources.isNotEmpty()) {
                SourceRow(message.sources) { url -> runCatching { uriHandler.openUri(url) } }
            }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                MiniAction(Icons.Filled.ContentCopy, "Copy", onCopy)
                MiniAction(Icons.AutoMirrored.Filled.VolumeUp, "Read aloud", onSpeak)
                MiniAction(Icons.Filled.Refresh, "Regenerate", onRegenerate)
                MiniAction(Icons.Filled.Share, "Share", onShare)
                MiniAction(Icons.Filled.Delete, "Delete", onDelete)
                if (message.tokensPerSecond != null) {
                    Text(
                        "${String.format("%.1f", message.tokensPerSecond)} tok/s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                if (message.modelName != null) {
                    Text(
                        message.modelName.take(18),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingBubble(
    text: String,
    thinking: String?,
    steps: List<ChatStep>,
    sources: List<ChatSource>,
    status: String?,
    tps: Double,
    onStop: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    Row(Modifier.fillMaxWidth()) {
        BrandAvatar(28)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            thinking?.takeIf { it.isNotBlank() }?.let { ReasoningBlock(it, live = true) }
            if (steps.isNotEmpty()) ToolSteps(steps, live = true)
            if (text.isNotBlank()) {
                MarkdownText(text)
            } else if (thinking.isNullOrBlank() && steps.isEmpty()) {
                TypingDots()
            }
            if (sources.isNotEmpty()) {
                SourceRow(sources) { url -> runCatching { uriHandler.openUri(url) } }
            }
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                if (tps > 0) {
                    Text(
                        "${String.format("%.1f", tps)} tok/s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    status ?: "generating…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onStop) { Text("Stop") }
            }
        }
    }
}

/** Collapsible reasoning the model produced before its answer. */
@Composable
private fun ReasoningBlock(text: String, live: Boolean = false) {
    var expanded by remember(text) { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Psychology,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (live) "Thinking…" else "Reasoning",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Hide reasoning" else "Show reasoning",
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "Searched the web · query" lines: proof of what the assistant actually did. */
@Composable
private fun ToolSteps(steps: List<ChatStep>, live: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        steps.forEach { step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (step.label.startsWith("Read", true)) Icons.Filled.Description else Icons.Filled.Public,
                    contentDescription = null,
                    modifier = Modifier.size(13.dp),
                    tint = Emerald,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    step.label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                )
                if (step.detail.isNotBlank()) {
                    Text(
                        " · ${step.detail}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun SourceRow(sources: List<ChatSource>, onOpen: (String) -> Unit) {
    Column {
        Text(
            "Sources",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            sources.take(8).forEachIndexed { index, source ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(50),
                    modifier = Modifier.clickable { onOpen(source.url) },
                ) {
                    Row(
                        Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            hostOf(source.url),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
        }
    }
}

private fun hostOf(url: String): String =
    runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull()?.takeIf { it.isNotBlank() } ?: url

@Composable
private fun MiniAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick, modifier = Modifier.size(30.dp)) {
        Icon(
            icon,
            contentDescription = label,
            modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
