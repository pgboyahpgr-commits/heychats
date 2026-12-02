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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import com.heychats.ui.modelDisplayName
import com.heychats.ui.shareText
import com.heychats.ui.theme.Emerald
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    vm: AppViewModel,
    chatId: Long,
    initialPrompt: String = "",
    onBack: () -> Unit,
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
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
    var addSheet by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ChatMessage?>(null) }
    var editingText by remember { mutableStateOf("") }
    var renaming by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf(conversation?.title ?: "") }
    var promptSent by rememberSaveable { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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

    // A suggestion tapped on the home screen arrives as a route argument and is sent once.
    LaunchedEffect(initialPrompt, conversation?.id) {
        if (!promptSent && initialPrompt.isNotBlank() && conversation != null && conversation.messages.isEmpty()) {
            promptSent = true
            vm.send(chatId, initialPrompt.trim(), null)
        }
    }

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
            .background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
            title = {
                Box {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { modelMenu = true }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.widthIn(max = 210.dp)) {
                            Text(
                                conversation?.title ?: "Chat",
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                buildString {
                                    append(activeModel?.let { modelDisplayName(it.name) } ?: "No model")
                                    if (vm.modelLoading) append(" · loading")
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    DropdownMenu(expanded = modelMenu, onDismissRequest = { modelMenu = false }) {
                        if (chatModels.isEmpty()) {
                            DropdownMenuItem(
                                text = { Text("No models installed") },
                                onClick = { modelMenu = false; onOpenModels() },
                            )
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
                                        Box(
                                            Modifier.size(7.dp).clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                },
                                onClick = { modelMenu = false; vm.selectChatModel(model.id) },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Manage models…") },
                            onClick = { modelMenu = false; onOpenModels() },
                        )
                    }
                }
            },
            actions = {
                IconButton(onClick = onNewChat) {
                    Icon(Icons.Filled.Edit, contentDescription = "New chat")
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
                shape = RoundedCornerShape(14.dp),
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
                    title = "How can I help?",
                    body = if (activeModel == null)
                        "Install a model from the Models page, then chat entirely offline."
                    else "Chatting with ${activeModel.name}. Everything stays on this phone — attach a photo for vision models.",
                    fillHeight = true,
                    action = {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Pill("Explain quantum computing", onClick = { input = "Explain quantum computing in simple words." })
                            Pill("Write a poem about the ocean", onClick = { input = "Write a short poem about the ocean." })
                            Pill("Summarise a long article", onClick = { input = "Summarise the key points of this article:\n\n" })
                        }
                    },
                )
            } else {
                LazyColumn(
                    state = listState,
                    reverseLayout = true,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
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
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
            ) {
                Row(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Install a model to chat", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Start with a 340 MB model — it downloads in seconds.",
                            style = MaterialTheme.typography.bodySmall,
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
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(10.dp)),
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.scrim.copy(alpha = 0.55f),
                            modifier = Modifier.align(Alignment.TopEnd).padding(2.dp).clickable { attachment = null },
                        ) {
                            Icon(
                                Icons.Filled.Close,
                                contentDescription = "Remove",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp).padding(2.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    if (activeModel?.vision == true) "The vision model will look at this image"
                    else "This model is text-only — the image will be ignored",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Column(Modifier.fillMaxWidth().padding(top = 2.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (settings.webSearch) SmallChip(Icons.Filled.Public, "Web")
                if (settings.deepThink) SmallChip(Icons.Filled.Psychology, "Reasoning")
                if (settings.selfReview) SmallChip(Icons.Filled.Refresh, "Sources")
                if (!settings.webSearch && !settings.deepThink && !settings.selfReview) {
                    Text(
                        "Local answers only",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(26.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            ) {
                Row(
                    Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    IconButton(onClick = { addSheet = true }) {
                        Icon(Icons.Filled.Add, contentDescription = "Add to message", modifier = Modifier.size(22.dp))
                    }
                    TextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f).heightIn(min = 44.dp, max = 160.dp),
                        placeholder = { Text("Ask anything", style = MaterialTheme.typography.bodyLarge) },
                        textStyle = MaterialTheme.typography.bodyLarge,
                        maxLines = 6,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            disabledContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                    )
                    IconButton(onClick = { startVoiceInput() }, enabled = !streamingHere) {
                        Icon(Icons.Filled.Mic, contentDescription = "Voice input", modifier = Modifier.size(21.dp))
                    }
                    FilledIconButton(
                        onClick = { if (streamingHere) vm.cancelGeneration() else submit() },
                        modifier = Modifier.size(38.dp).padding(bottom = 1.dp),
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (streamingHere) MaterialTheme.colorScheme.surfaceContainerHighest else MaterialTheme.colorScheme.onSurface,
                            contentColor = if (streamingHere) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.surface,
                        ),
                    ) {
                        Icon(
                            if (streamingHere) Icons.Filled.Stop else Icons.AutoMirrored.Filled.Send,
                            contentDescription = if (streamingHere) "Stop" else "Send",
                            modifier = Modifier.size(19.dp),
                        )
                    }
                }
            }

            Text(
                "HeyChats runs entirely on this device and can make mistakes.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 7.dp, bottom = 8.dp),
            )
        }
    }

    if (addSheet) {
        ModalBottomSheet(onDismissRequest = { addSheet = false }, sheetState = sheetState) {
            Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 24.dp)) {
                Text(
                    "Add to this chat",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, bottom = 4.dp),
                )
                SheetAction(Icons.Filled.AddPhotoAlternate, "Attach photo", "For vision models") {
                    addSheet = false
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
                SheetAction(Icons.Filled.Description, "Attach document", "PDF, Office, text") {
                    addSheet = false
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
                }
                HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                SwitchRow(
                    title = "Web search",
                    body = "Free, no key. The model decides when to look things up.",
                    checked = settings.webSearch,
                ) { vm.updateSettings { s -> s.copy(webSearch = it) } }
                SwitchRow(
                    title = "Reasoning",
                    body = "Think before answering, with the reasoning kept collapsed.",
                    checked = settings.deepThink,
                ) { vm.updateSettings { s -> s.copy(deepThink = it) } }
                SwitchRow(
                    title = "Source check",
                    body = "Re-read the answer against its sources before replying.",
                    checked = settings.selfReview,
                ) { vm.updateSettings { s -> s.copy(selfReview = it) } }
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
                TextButton(onClick = {
                    val target = editing
                    editing = null
                    if (target != null && editingText.isNotBlank()) vm.editAndResend(chatId, target.id, editingText)
                }) { Text("Send again") }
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
private fun SmallChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(4.dp))
    }
}

@Composable
private fun SheetAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    body: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(21.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SwitchRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
private fun UserBubble(message: ChatMessage, onEdit: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Column(horizontalAlignment = Alignment.End) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.widthIn(max = 320.dp),
            ) {
                Column(Modifier.padding(horizontal = 15.dp, vertical = 11.dp)) {
                    message.imagePath?.let { path ->
                        val bmp = remember(path) { BitmapFactory.decodeFile(path) }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Attached image",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(12.dp)),
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    Text(message.text, style = MaterialTheme.typography.bodyLarge)
                }
            }
            IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Edit message",
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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
    Column(Modifier.fillMaxWidth()) {
        message.thinking?.let { ReasoningBlock(it) }
        if (message.thinking != null) Spacer(Modifier.height(8.dp))
        if (message.steps.isNotEmpty()) {
            ToolSteps(message.steps)
            Spacer(Modifier.height(8.dp))
        }
        MarkdownText(message.text)
        if (message.sources.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SourceRow(message.sources) { url -> runCatching { uriHandler.openUri(url) } }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            MiniAction(Icons.Filled.ContentCopy, "Copy", onCopy)
            MiniAction(Icons.AutoMirrored.Filled.VolumeUp, "Read aloud", onSpeak)
            MiniAction(Icons.Filled.Refresh, "Regenerate", onRegenerate)
            MiniAction(Icons.Filled.Share, "Share", onShare)
            MiniAction(Icons.Filled.Delete, "Delete", onDelete)
            Spacer(Modifier.weight(1f))
            val meta = buildString {
                message.tokensPerSecond?.let { append("${String.format("%.1f", it)} tok/s") }
                message.modelName?.let {
                    if (isNotEmpty()) append(" · ")
                    append(modelDisplayName(it))
                }
            }
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
    Column(Modifier.fillMaxWidth()) {
        thinking?.takeIf { it.isNotBlank() }?.let {
            ReasoningBlock(it, live = true)
            Spacer(Modifier.height(8.dp))
        }
        if (steps.isNotEmpty()) {
            ToolSteps(steps)
            Spacer(Modifier.height(8.dp))
        }
        if (text.isNotBlank()) {
            MarkdownText(text)
        } else if (thinking.isNullOrBlank() && steps.isEmpty()) {
            TypingDots()
        }
        if (sources.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            SourceRow(sources) { url -> runCatching { uriHandler.openUri(url) } }
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (tps > 0) {
                Text(
                    "${String.format("%.1f", tps)} tok/s",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.width(10.dp))
            }
            Text(
                status ?: "Generating…",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onStop) { Text("Stop") }
        }
    }
}

/** Collapsible reasoning the model produced before its answer. */
@Composable
private fun ReasoningBlock(text: String, live: Boolean = false) {
    var expanded by remember(text) { mutableStateOf(false) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth().clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Filled.Psychology,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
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
private fun ToolSteps(steps: List<ChatStep>) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        steps.forEach { step ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    if (step.label.startsWith("Read", true)) Icons.Filled.Description else Icons.Filled.Public,
                    contentDescription = null,
                    modifier = Modifier.size(12.dp),
                    tint = MaterialTheme.colorScheme.primary,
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
        Spacer(Modifier.height(5.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            sources.take(8).forEachIndexed { index, source ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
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
    IconButton(onClick = onClick, modifier = Modifier.size(28.dp)) {
        Icon(
            icon,
            contentDescription = label,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
        )
    }
}
