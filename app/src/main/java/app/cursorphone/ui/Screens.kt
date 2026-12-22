package app.cursorphone.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.cursorphone.data.AgentSummary
import app.cursorphone.data.AttachmentCodec
import app.cursorphone.data.ChatMessage
import app.cursorphone.data.PendingAttachment
import app.cursorphone.voice.ReplySpeaker
import app.cursorphone.voice.SpeechDictation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SoftCard = RoundedCornerShape(22.dp)
private val SoftField = RoundedCornerShape(20.dp)
private val SoftBubbleMineShape = RoundedCornerShape(22.dp, 22.dp, 8.dp, 22.dp)
private val SoftBubbleOtherShape = RoundedCornerShape(22.dp, 22.dp, 22.dp, 8.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthScreen(
    state: AuthUiState,
    onSave: (String) -> Unit,
) {
    var key by remember { mutableStateOf("") }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Cursor Phone", fontWeight = FontWeight.SemiBold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .imePadding()
                .navigationBarsPadding()
                .padding(20.dp)
                .fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                "Введите API-ключ. Далее откроется список чатов.\n" +
                    "Где получить: cursor.com → Dashboard → API Keys — создать ключ и скопировать его.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = key,
                onValueChange = { key = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("API key") },
                singleLine = true,
                shape = SoftField,
                visualTransformation = PasswordVisualTransformation(),
                colors = softFieldColors(),
            )
            if (state.error != null) {
                Text(state.error, color = MaterialTheme.colorScheme.error)
            }
            Button(
                onClick = { onSave(key) },
                enabled = key.isNotBlank() && !state.checking,
                shape = SoftField,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
            ) {
                Text(if (state.checking) "Проверяю…" else "Войти")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatListScreen(
    auth: AuthUiState,
    state: ChatsUiState,
    onRefresh: () -> Unit,
    onLoadMore: (Int) -> Unit,
    onLoadAll: () -> Unit,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onAbout: () -> Unit,
    onLogout: () -> Unit,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Чаты", fontWeight = FontWeight.SemiBold)
                        val subtitle = auth.me?.userEmail ?: auth.me?.apiKeyName
                        if (!subtitle.isNullOrBlank()) {
                            Text(
                                subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onAbout) {
                        Icon(Icons.Default.Info, contentDescription = "О программе")
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Default.Refresh, contentDescription = "Обновить")
                    }
                    IconButton(onClick = onLogout) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Выйти")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNew,
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = "Новый чат")
            }
        },
    ) { padding ->
        when {
            state.loading && state.items.isEmpty() -> CenterBox(padding) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
            state.error != null && state.items.isEmpty() -> CenterBox(padding) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(state.error, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = onRefresh) { Text("Повторить") }
                }
            }
            state.items.isEmpty() -> CenterBox(padding) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Пока пусто")
                    TextButton(onClick = onNew) { Text("Начать чат") }
                }
            }
            else -> LazyColumn(
                modifier = Modifier
                    .padding(padding)
                    .consumeWindowInsets(padding)
                    .imePadding()
                    .fillMaxSize(),
                // Снизу место под кнопку «+», чтобы она не закрывала подвал списка.
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (state.error != null) {
                    item {
                        Text(state.error, color = MaterialTheme.colorScheme.error)
                    }
                }
                items(state.items, key = { it.id }) { item ->
                    ChatRow(
                        item = item,
                        busy = state.busyChatIds.contains(item.id),
                        onClick = { onOpen(item.id) },
                    )
                }
                item(key = "chats_footer") {
                    ChatListFooter(
                        state = state,
                        onLoadMore = onLoadMore,
                        onLoadAll = onLoadAll,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChatListFooter(
    state: ChatsUiState,
    onLoadMore: (Int) -> Unit,
    onLoadAll: () -> Unit,
) {
    var countText by rememberSaveable { mutableStateOf(DEFAULT_LOAD_MORE.toString()) }
    var confirmAll by rememberSaveable { mutableStateOf(false) }
    val count = countText.toIntOrNull()?.takeIf { it > 0 }
    val busy = state.loading || state.loadingMore
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.nextCursor == null) {
            Text(
                "Все чаты загружены.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            return@Column
        }
        Text(
            if (state.items.size == INITIAL_CHATS) {
                "Показаны последние 3 чата."
            } else {
                "Показано чатов: ${state.items.size}."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = countText,
            onValueChange = { countText = it.filter(Char::isDigit).take(MAX_LOAD_DIGITS) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Сколько загрузить") },
            singleLine = true,
            enabled = !busy,
            shape = SoftField,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors = softFieldColors(),
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(
                onClick = { if (count != null) onLoadMore(count) },
                enabled = !busy && count != null,
                shape = SoftField,
            ) {
                Text("Загрузить ещё")
            }
            OutlinedButton(
                onClick = { confirmAll = true },
                enabled = !busy,
                shape = SoftField,
            ) {
                Text("Загрузить все")
            }
            if (state.loadingMore) {
                CircularProgressIndicator(
                    modifier = Modifier
                        .align(Alignment.CenterVertically)
                        .size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
        if (state.loadMoreError != null) {
            Text(state.loadMoreError, color = MaterialTheme.colorScheme.error)
        }
    }
    if (confirmAll) {
        AlertDialog(
            onDismissRequest = { confirmAll = false },
            text = { Text("Загрузить все чаты? Если чатов много, загрузка может занять время.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmAll = false
                        onLoadAll()
                    },
                ) { Text("Загрузить") }
            },
            dismissButton = {
                TextButton(onClick = { confirmAll = false }) { Text("Отмена") }
            },
        )
    }
}

private const val INITIAL_CHATS = 3
private const val DEFAULT_LOAD_MORE = 5
private const val MAX_LOAD_DIGITS = 3

@Composable
private fun ChatRow(
    item: AgentSummary,
    busy: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(SoftCard)
            .clickable(onClick = onClick),
        shape = SoftCard,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        shadowElevation = 0.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(item.name ?: "Чат", fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (busy) "работает в фоне…" else (item.status ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (busy) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
            if (busy) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    state: ChatUiState,
    onBack: () -> Unit,
    onSend: (String, List<PendingAttachment>) -> Unit,
    onDownload: (String) -> Unit,
    onRetry: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var draft by remember { mutableStateOf("") }
    var pendingAttachments by remember { mutableStateOf<List<PendingAttachment>>(emptyList()) }
    var pendingTexts by remember { mutableStateOf<List<PendingTextFile>>(emptyList()) }
    var attachMenuOpen by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    // Микрофон и озвучка независимы: можно сказать голосом и читать ответ глазами.
    var autoSpeak by remember { mutableStateOf(false) }
    var voiceSend by remember { mutableStateOf(true) }
    var voiceError by remember { mutableStateOf<String?>(null) }
    var lastSpokenId by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    val speaker = remember { ReplySpeaker(context) }
    DisposableEffect(Unit) {
        onDispose { speaker.shutdown() }
    }

    val voiceSendLatest by rememberUpdatedState(voiceSend)
    val onSendLatest by rememberUpdatedState(onSend)
    val dictation = remember {
        SpeechDictation(
            context = context,
            onPartial = { text -> draft = text },
            onFinal = { text ->
                if (voiceSendLatest) {
                    draft = ""
                    onSendLatest(text, emptyList())
                } else {
                    draft = text
                }
            },
            onError = { message -> voiceError = message },
            onListeningChanged = { active -> listening = active },
        )
    }
    DisposableEffect(Unit) {
        onDispose { dictation.destroy() }
    }

    val pickImages = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val room = (5 - pendingAttachments.size).coerceAtLeast(0)
        if (room == 0) {
            Toast.makeText(context, "Максимум 5 картинок", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val added = withContext(Dispatchers.IO) {
                uris.take(room).mapNotNull { uri ->
                    val name = queryDisplayName(context, uri)
                    val mime = AttachmentCodec.detectImageMime(
                        context,
                        uri,
                        context.contentResolver.getType(uri),
                        name,
                    ) ?: return@mapNotNull null
                    PendingAttachment(
                        uri = uri.toString(),
                        mimeType = mime,
                        name = name ?: "image",
                    )
                }
            }
            if (added.isEmpty()) {
                Toast.makeText(
                    context,
                    "Только PNG/JPEG/GIF/WEBP до 15 МБ",
                    Toast.LENGTH_SHORT,
                ).show()
            } else {
                pendingAttachments = pendingAttachments + added
            }
        }
    }

    val pickFiles = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val images = mutableListOf<PendingAttachment>()
            val texts = mutableListOf<PendingTextFile>()
            var skipped = 0
            var textBytes = pendingTexts.sumOf { it.size }
            withContext(Dispatchers.IO) {
                for (uri in uris) {
                    val name = queryDisplayName(context, uri) ?: "file"
                    val mime = context.contentResolver.getType(uri)
                    val imageMime = AttachmentCodec.detectImageMime(context, uri, mime, name)
                    when {
                        imageMime != null -> {
                            // Без постоянного доступа «Повторить» после перезапуска не прочитает картинку.
                            runCatching {
                                context.contentResolver.takePersistableUriPermission(
                                    uri,
                                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                                )
                            }
                            images += PendingAttachment(
                                uri = uri.toString(),
                                mimeType = imageMime,
                                name = name,
                            )
                        }
                        isTextFile(name, mime) -> {
                            val file = readTextFile(context, uri, name)
                            if (file == null || textBytes + file.size > MAX_TEXT_TOTAL_BYTES) {
                                skipped++
                            } else {
                                textBytes += file.size
                                texts += file
                            }
                        }
                        else -> skipped++
                    }
                }
            }
            val imageRoom = (5 - pendingAttachments.size).coerceAtLeast(0)
            if (images.size > imageRoom) skipped += images.size - imageRoom
            pendingAttachments = pendingAttachments + images.take(imageRoom)
            pendingTexts = pendingTexts + texts
            if (skipped > 0) {
                Toast.makeText(
                    context,
                    "Не добавлено: $skipped. Поддерживаются картинки (до 5) и текстовые файлы до 200 КБ",
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    val micPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            voiceError = null
            dictation.start()
        } else {
            voiceError = "Нужен доступ к микрофону"
        }
    }

    fun toggleMic() {
        if (listening) {
            dictation.stop()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            voiceError = null
            dictation.start()
        } else {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun pasteFromClipboard() {
        val clip = clipboard.getText()?.text
        if (clip.isNullOrBlank()) {
            Toast.makeText(context, "Буфер пуст", Toast.LENGTH_SHORT).show()
            return
        }
        draft = if (draft.isBlank()) clip else draft + clip
    }

    fun submitDraft() {
        val text = withTextFiles(draft, pendingTexts)
        val files = pendingAttachments
        if (text.isBlank() && files.isEmpty()) return
        draft = ""
        pendingAttachments = emptyList()
        pendingTexts = emptyList()
        onSend(text, files)
    }

    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    LaunchedEffect(state.messages, autoSpeak, state.agentBusy) {
        if (!autoSpeak || state.agentBusy) return@LaunchedEffect
        val last = state.messages.lastOrNull() ?: return@LaunchedEffect
        if (last.role != "assistant" || last.pending || last.id == lastSpokenId) return@LaunchedEffect
        lastSpokenId = last.id
        speaker.speak(last.text)
    }

    val imeBottom = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
    LaunchedEffect(imeBottom, state.messages.size) {
        if (imeBottom > 0.dp && state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text(state.title, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Назад")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                tonalElevation = 2.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding(),
                ) {
                    val warning = state.warning
                    if (warning != null) {
                        Text(
                            text = warning,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    val banner = state.error ?: voiceError
                    if (banner != null && banner != warning) {
                        Text(
                            text = banner,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        )
                    }
                    if (state.agentBusy || state.queueSize > 0) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = buildString {
                                    append(state.agentStatus ?: "агент занят")
                                    if (state.queueSize > 0) {
                                        append(" · в очереди: ")
                                        append(state.queueSize)
                                    }
                                    append(" · можно отправлять дальше")
                                },
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = autoSpeak,
                            onClick = {
                                autoSpeak = !autoSpeak
                                if (!autoSpeak) speaker.stop()
                            },
                            label = { Text("Озвучка") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (autoSpeak) {
                                        Icons.AutoMirrored.Filled.VolumeUp
                                    } else {
                                        Icons.AutoMirrored.Filled.VolumeOff
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                        FilterChip(
                            selected = voiceSend,
                            onClick = { voiceSend = !voiceSend },
                            label = {
                                Text(if (voiceSend) "Отправлять сразу" else "В поле")
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Mic,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                    if (listening) {
                        Text(
                            text = if (voiceSend) {
                                "Распознавание… сообщение будет отправлено"
                            } else {
                                "Распознавание… текст будет вставлен в поле"
                            },
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                    if (pendingAttachments.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pendingAttachments.forEach { item ->
                                Box {
                                    AttachmentThumb(
                                        uri = item.uri,
                                        modifier = Modifier
                                            .size(64.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                    )
                                    IconButton(
                                        onClick = {
                                            pendingAttachments =
                                                pendingAttachments.filterNot { it.uri == item.uri }
                                        },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(24.dp)
                                            .background(
                                                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                                CircleShape,
                                            ),
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Убрать",
                                            modifier = Modifier.size(14.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (pendingTexts.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            pendingTexts.forEach { file ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(start = 10.dp),
                                    ) {
                                        Text(
                                            file.name,
                                            style = MaterialTheme.typography.labelMedium,
                                            maxLines = 1,
                                        )
                                        IconButton(
                                            onClick = { pendingTexts = pendingTexts - file },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Убрать",
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(
                            onClick = { toggleMic() },
                            enabled = !listening,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (listening) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primaryContainer
                                    },
                                ),
                        ) {
                            Icon(
                                imageVector = if (listening) Icons.Default.MicOff else Icons.Default.Mic,
                                contentDescription = if (listening) "Стоп" else "Микрофон",
                                tint = if (listening) {
                                    MaterialTheme.colorScheme.onError
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { attachMenuOpen = true },
                                enabled = !listening,
                            ) {
                                Icon(
                                    Icons.Default.AttachFile,
                                    contentDescription = "Вложение",
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                            DropdownMenu(
                                expanded = attachMenuOpen,
                                onDismissRequest = { attachMenuOpen = false },
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Фото") },
                                    enabled = pendingAttachments.size < 5,
                                    onClick = {
                                        attachMenuOpen = false
                                        pickImages.launch("image/*")
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("Файл") },
                                    onClick = {
                                        attachMenuOpen = false
                                        pickFiles.launch(arrayOf("*/*"))
                                    },
                                )
                            }
                        }
                        IconButton(
                            onClick = { pasteFromClipboard() },
                            enabled = !listening,
                        ) {
                            Icon(
                                Icons.Default.ContentPaste,
                                contentDescription = "Вставить",
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(
                                    if (state.agentBusy) {
                                        "Ещё сообщение (в очередь)"
                                    } else {
                                        "Текст или голос"
                                    },
                                )
                            },
                            minLines = 1,
                            maxLines = 5,
                            enabled = !listening,
                            shape = SoftField,
                            colors = softFieldColors(),
                        )
                        IconButton(
                            onClick = { submitDraft() },
                            enabled = (
                                draft.isNotBlank() ||
                                    pendingAttachments.isNotEmpty() ||
                                    pendingTexts.isNotEmpty()
                                ) && !listening,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        ) {
                            if (state.submitting) {
                                CircularProgressIndicator(
                                    modifier = Modifier.height(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = if (state.agentBusy) {
                                        "В очередь"
                                    } else {
                                        "Отправить"
                                    },
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) { padding ->
        if (state.loading && state.messages.isEmpty()) {
            Box(
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .padding(padding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                itemsIndexed(
                    items = state.messages,
                    key = { index, message -> "${message.id}_$index" },
                ) { _, message ->
                    MessageBubble(
                        message = message,
                        onSpeak = {
                            lastSpokenId = message.id
                            speaker.speak(message.text)
                        },
                        onDownload = onDownload,
                        onRetry = { onRetry(message.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onSpeak: (() -> Unit)? = null,
    onDownload: (String) -> Unit = {},
    onRetry: () -> Unit = {},
) {
    val mine = message.role == "user"
    val bubbles = chatBubbleColors()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val canAct = !message.pending && message.text.isNotBlank()
    val linkColor = if (mine) {
        bubbles.onMine.copy(alpha = 0.95f)
    } else {
        MaterialTheme.colorScheme.primary
    }
    val bodyColor = if (mine) bubbles.onMine else bubbles.onOther
    val linkedText = remember(message.text, bodyColor, linkColor) {
        linkifyUrls(message.text, bodyColor, linkColor)
    }

    fun copyText() {
        clipboard.setText(AnnotatedString(message.text))
        Toast.makeText(context, "Скопировано", Toast.LENGTH_SHORT).show()
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom,
    ) {
        if (!mine && canAct) {
            Column {
                if (onSpeak != null) {
                    IconButton(
                        onClick = onSpeak,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Озвучить",
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                IconButton(
                    onClick = { copyText() },
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        Icons.Default.ContentCopy,
                        contentDescription = "Копировать",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
        Column(
            modifier = Modifier.widthIn(max = 320.dp),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start,
        ) {
            if (message.imageUris.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .padding(bottom = 6.dp)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    message.imageUris.forEach { uri ->
                        AttachmentThumb(
                            uri = uri,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                    }
                }
            }
            Box(
                modifier = Modifier
                    .clip(if (mine) SoftBubbleMineShape else SoftBubbleOtherShape)
                    .background(if (mine) bubbles.mine else bubbles.other)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (message.pending) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = if (mine) bubbles.onMine else MaterialTheme.colorScheme.primary,
                        )
                    }
                    SelectionContainer {
                        Text(text = linkedText)
                    }
                }
            }
            if (message.downloads.isNotEmpty()) {
                Column(
                    modifier = Modifier.padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    message.downloads.forEach { item ->
                        TextButton(
                            onClick = { onDownload(item.path) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        ) {
                            Icon(
                                Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = item.label,
                                modifier = Modifier.padding(start = 4.dp),
                            )
                        }
                    }
                }
            }
            if (message.queued) {
                Text(
                    text = "в очереди",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 4.dp),
                )
            }
            if (message.failed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = "Не отправлено",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "Повторить",
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
        if (mine && canAct) {
            IconButton(
                onClick = { copyText() },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    Icons.Default.ContentCopy,
                    contentDescription = "Копировать",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
private fun AttachmentThumb(
    uri: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bitmap = remember(uri) {
        runCatching {
            context.contentResolver.openInputStream(Uri.parse(uri))?.use { stream ->
                BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = modifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(
            modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.AttachFile, contentDescription = null)
        }
    }
}

private fun linkifyUrls(
    text: String,
    bodyColor: androidx.compose.ui.graphics.Color,
    linkColor: androidx.compose.ui.graphics.Color,
): AnnotatedString {
    val regex = Regex("""https?://[^\s<>"'\]]+""")
    return buildAnnotatedString {
        var last = 0
        for (match in regex.findAll(text)) {
            if (match.range.first > last) {
                withStyle(SpanStyle(color = bodyColor)) {
                    append(text.substring(last, match.range.first))
                }
            }
            var url = match.value
            while (url.isNotEmpty() && url.last() in ".,);:!?\"'") {
                url = url.dropLast(1)
            }
            if (url.isNotEmpty()) {
                withLink(LinkAnnotation.Url(url)) {
                    withStyle(
                        SpanStyle(
                            color = linkColor,
                            textDecoration = TextDecoration.Underline,
                        ),
                    ) {
                        append(url)
                    }
                }
                val trail = match.value.removePrefix(url)
                if (trail.isNotEmpty()) {
                    withStyle(SpanStyle(color = bodyColor)) {
                        append(trail)
                    }
                }
            } else {
                withStyle(SpanStyle(color = bodyColor)) {
                    append(match.value)
                }
            }
            last = match.range.last + 1
        }
        if (last < text.length) {
            withStyle(SpanStyle(color = bodyColor)) {
                append(text.substring(last))
            }
        }
    }
}

/** size — байты исходного файла, для общего лимита на сообщение. */
private data class PendingTextFile(val name: String, val content: String, val size: Int)

private const val MAX_TEXT_FILE_BYTES = 200 * 1024
private const val MAX_TEXT_TOTAL_BYTES = 400 * 1024

private val TEXT_FILE_EXTENSIONS = setOf(
    "txt", "md", "markdown", "json", "csv", "tsv", "log", "xml", "yaml", "yml",
    "ini", "conf", "properties", "kt", "kts", "java", "py", "js", "ts", "sql", "bsl", "html", "css",
)

private fun isTextFile(name: String, mime: String?): Boolean {
    val type = mime?.lowercase().orEmpty()
    if (type.startsWith("text/")) return true
    if (type in setOf("application/json", "application/xml", "application/x-yaml")) return true
    return name.substringAfterLast('.', "").lowercase() in TEXT_FILE_EXTENSIONS
}

private fun readTextFile(
    context: android.content.Context,
    uri: Uri,
    name: String,
): PendingTextFile? = runCatching {
    context.contentResolver.openInputStream(uri)?.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = stream.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > MAX_TEXT_FILE_BYTES) return@use null
        }
        val bytes = out.toByteArray()
        decodeText(bytes)?.let { PendingTextFile(name, it, bytes.size) }
    }
}.getOrNull()

/** BOM → его кодировка; без BOM — строгий UTF-8, иначе windows-1251. Нулевые байты без BOM — бинарный файл. */
private fun decodeText(bytes: ByteArray): String? {
    fun at(i: Int) = if (i < bytes.size) bytes[i].toInt() and 0xFF else -1
    return when {
        at(0) == 0xEF && at(1) == 0xBB && at(2) == 0xBF ->
            String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        at(0) == 0xFF && at(1) == 0xFE ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        at(0) == 0xFE && at(1) == 0xFF ->
            String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        bytes.any { it == 0.toByte() } -> null
        else -> try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        } catch (e: java.nio.charset.CharacterCodingException) {
            String(bytes, charset("windows-1251"))
        }
    }
}

private fun withTextFiles(text: String, files: List<PendingTextFile>): String {
    if (files.isEmpty()) return text
    val blocks = files.joinToString("\n\n") { file ->
        val longestTicks = Regex("`+").findAll(file.content).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(maxOf(3, longestTicks + 1))
        "Файл: ${file.name}\n$fence\n${file.content.trimEnd()}\n$fence"
    }
    return if (text.isBlank()) blocks else "$text\n\n$blocks"
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    val cursor = context.contentResolver.query(uri, null, null, null, null) ?: return null
    return cursor.use {
        val index = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index < 0 || !it.moveToFirst()) null else it.getString(index)
    }
}

@Composable
private fun softFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = MaterialTheme.colorScheme.primary,
    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
    focusedContainerColor = MaterialTheme.colorScheme.surface,
    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
)

@Composable
private fun CenterBox(padding: PaddingValues, content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .padding(padding)
            .fillMaxSize(),
        contentAlignment = Alignment.Center,
        content = { content() },
    )
}
