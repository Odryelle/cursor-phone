package app.cursorphone.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.cursorphone.AppForeground
import app.cursorphone.data.AgentSummary
import app.cursorphone.data.AgentsPage
import app.cursorphone.data.ApiException
import app.cursorphone.data.ArtifactLink
import app.cursorphone.data.AttachmentCodec
import app.cursorphone.data.ChatMessage
import app.cursorphone.data.ChatStore
import app.cursorphone.data.CursorApiClient
import app.cursorphone.data.MeResponse
import app.cursorphone.data.NetworkWaiter
import app.cursorphone.data.PendingAttachment
import app.cursorphone.data.PromptImage
import app.cursorphone.data.SecureStore
import app.cursorphone.work.AgentKeepAliveService
import app.cursorphone.work.ReplyNotifier
import java.io.IOException
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.collections.ArrayDeque
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class AuthUiState(
    val hasKey: Boolean = false,
    val checking: Boolean = false,
    val me: MeResponse? = null,
    val error: String? = null,
)

data class ChatsUiState(
    val loading: Boolean = false,
    val items: List<AgentSummary> = emptyList(),
    val error: String? = null,
    val busyChatIds: Set<String> = emptySet(),
    /** null — следующей страницы нет. */
    val nextCursor: String? = null,
    val loadingMore: Boolean = false,
    /** Ошибка «Загрузить ещё» / «Загрузить все»; показывается в подвале списка. */
    val loadMoreError: String? = null,
)

data class ChatUiState(
    val chatId: String? = null,
    val title: String = "Чат",
    val loading: Boolean = false,
    /** Кратко: идёт отправка запроса в API (не блокирует весь чат надолго). */
    val submitting: Boolean = false,
    val agentBusy: Boolean = false,
    val agentStatus: String? = null,
    val queueSize: Int = 0,
    val messages: List<ChatMessage> = emptyList(),
    val error: String? = null,
    /** Сообщение могло дойти до агента; не перетирается обычными ошибками. */
    val warning: String? = null,
)

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val store = SecureStore(application)
    private val chats = ChatStore(application)
    private val networkWaiter = NetworkWaiter(application)
    private val api = CursorApiClient(
        awaitNetwork = { networkWaiter.awaitOnline(it) },
        apiKeyProvider = { store.getApiKey() },
    )
    private val appContext = application.applicationContext
    private val replyNotifier = ReplyNotifier(application)

    private val chatLocks = ConcurrentHashMap<String, Mutex>()
    private val queues = ConcurrentHashMap<String, ArrayDeque<QueuedPrompt>>()
    private val busyChats = ConcurrentHashMap.newKeySet<String>()
    private val statusByChat = ConcurrentHashMap<String, String>()
    private val knownArtifacts = ConcurrentHashMap<String, MutableSet<String>>()
    /** Сообщения, повтор которых уже запущен: защита от двойного нажатия «Повторить». */
    private val retryingIds = ConcurrentHashMap.newKeySet<String>()
    /** Обновление и подгрузка списка чатов по очереди: иначе страницы перемешаются. */
    private val chatsListLock = Mutex()
    /** Не null — API отверг и свежий cursor: дальше страницы берём через limit с отсевом по id. */
    @Volatile
    private var cursorUnsupportedError: ApiException? = null
    /** Обновления и подгрузки списка; отменяются при выходе из учётки. */
    private val chatListJobs = ConcurrentHashMap.newKeySet<Job>()
    private var refreshJob: Job? = null
    /** Растёт при выходе: результаты прошлой сессии в список не попадают. */
    private var chatsSession = 0

    private val _auth = MutableStateFlow(AuthUiState(hasKey = !store.getApiKey().isNullOrBlank()))
    val auth: StateFlow<AuthUiState> = _auth.asStateFlow()

    private val _chats = MutableStateFlow(ChatsUiState())
    val chatsState: StateFlow<ChatsUiState> = _chats.asStateFlow()

    private val _chat = MutableStateFlow(ChatUiState())
    val chat: StateFlow<ChatUiState> = _chat.asStateFlow()

    private val _openUrl = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val openUrl: SharedFlow<String> = _openUrl.asSharedFlow()

    fun saveAndCheckKey(rawKey: String) {
        viewModelScope.launch {
            _auth.update { it.copy(checking = true, error = null) }
            try {
                store.setApiKey(rawKey)
                val me = api.me()
                _auth.update {
                    it.copy(hasKey = true, checking = false, me = me, error = null)
                }
            } catch (e: Exception) {
                store.clear()
                _auth.update {
                    it.copy(hasKey = false, checking = false, me = null, error = friendlyError(e))
                }
            }
        }
    }

    fun logout() {
        store.clear()
        chats.clearAll()
        queues.clear()
        busyChats.clear()
        statusByChat.clear()
        retryingIds.clear()
        chatsSession++
        chatListJobs.forEach { it.cancel() }
        refreshJob = null
        cursorUnsupportedError = null
        _auth.value = AuthUiState(hasKey = false)
        _chats.value = ChatsUiState()
        _chat.value = ChatUiState()
    }

    /** Кнопка «Обновить»: заново все показанные чаты (минимум три). */
    fun refreshChats() {
        if (refreshJob?.isActive == true) return
        refreshJob = launchChats { session -> runRefresh(session, RefreshMode.FULL) }
    }

    /** Возврат на экран: первая страница поверх показанного списка. */
    fun refreshChatsTop() {
        if (refreshJob?.isActive == true) return
        refreshJob = launchChats { session -> runRefresh(session, RefreshMode.TOP) }
    }

    /** После создания чата: обновление не пропускается, иначе новый чат не появится. */
    private fun refreshChatsAfterCreate() {
        refreshJob = launchChats { session -> runRefresh(session, RefreshMode.AFTER_CREATE) }
    }

    private fun launchChats(block: suspend (session: Int) -> Unit): Job {
        val session = chatsSession
        val job = viewModelScope.launch { block(session) }
        chatListJobs += job
        job.invokeOnCompletion { chatListJobs.remove(job) }
        return job
    }

    private inline fun updateChats(session: Int, block: (ChatsUiState) -> ChatsUiState) {
        if (session == chatsSession) _chats.update(block)
    }

    private suspend fun runRefresh(session: Int, mode: RefreshMode) {
        chatsListLock.withLock {
            if (session != chatsSession) return
            updateChats(session) { it.copy(loading = true, error = null) }
            try {
                val state = _chats.value
                if (mode == RefreshMode.TOP && state.items.isNotEmpty()) {
                    val limit = minOf(maxOf(CHATS_INITIAL, state.items.size), CHATS_PAGE_MAX)
                    val page = api.listAgents(limit)
                    val top = page.items.distinctBy { it.id }
                    val topIds = top.mapTo(HashSet()) { it.id }
                    updateChats(session) {
                        it.copy(
                            loading = false,
                            items = top + it.items.filterNot { item -> item.id in topIds },
                            nextCursor = if (it.items.size <= limit) page.nextCursor else it.nextCursor,
                            error = null,
                            loadMoreError = null,
                            busyChatIds = busyChats.toSet(),
                        )
                    }
                    return
                }
                val allShown = state.nextCursor == null && state.items.isNotEmpty()
                val count = when {
                    mode == RefreshMode.AFTER_CREATE && allShown -> Int.MAX_VALUE
                    mode == RefreshMode.AFTER_CREATE -> state.items.size + 1
                    else -> state.items.size
                }.coerceAtLeast(CHATS_INITIAL)
                val page = fetchFirstChats(count)
                updateChats(session) {
                    it.copy(
                        loading = false,
                        items = page.items,
                        nextCursor = page.nextCursor,
                        error = null,
                        loadMoreError = null,
                        busyChatIds = busyChats.toSet(),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateChats(session) { it.copy(loading = false, error = friendlyError(e)) }
            }
        }
    }

    /** Следующие [count] чатов после уже показанных. */
    fun loadMoreChats(count: Int) {
        if (count <= 0) return
        loadChatsAppend(count)
    }

    fun loadAllChats() {
        loadChatsAppend(Int.MAX_VALUE)
    }

    private fun loadChatsAppend(count: Int) {
        if (_chats.value.loadingMore || _chats.value.nextCursor == null) return
        _chats.update { it.copy(loadingMore = true, loadMoreError = null) }
        launchChats { session ->
            try {
                var added = 0
                while (added < count) {
                    // Замок на одну страницу: обновление после создания чата не ждёт конца «Загрузить все».
                    val hasNext = chatsListLock.withLock {
                        if (session != chatsSession) return@launchChats
                        val state = _chats.value
                        val cursor = state.nextCursor ?: return@withLock false
                        val limit = minOf(count - added, CHATS_PAGE_MAX)
                        val page = fetchChatsPage(limit, cursor, state.items)
                        val known = state.items.mapTo(HashSet()) { it.id }
                        val fresh = page.items.filter { known.add(it.id) }
                        val next = if (isStuckPage(cursor, page, fresh.size)) null else page.nextCursor
                        added += fresh.size
                        updateChats(session) { it.copy(items = it.items + fresh, nextCursor = next) }
                        next != null
                    }
                    if (!hasNext) break
                    if (added < count) delay(CHATS_PAGE_PAUSE_MS)
                }
                updateChats(session) { it.copy(loadingMore = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                updateChats(session) { it.copy(loadingMore = false, loadMoreError = friendlyError(e)) }
            }
        }
    }

    /** Курсор не сдвинулся или страница не дала новых чатов: дальше листать нечего. */
    private fun isStuckPage(cursor: String, page: AgentsPage, freshCount: Int): Boolean =
        freshCount == 0 || (cursor != OFFSET_CURSOR && page.nextCursor == cursor)

    /** Первые [count] чатов страницами; дубликаты по id отбрасываются. */
    private suspend fun fetchFirstChats(count: Int): AgentsPage {
        val items = LinkedHashMap<String, AgentSummary>()
        var cursor: String? = null
        do {
            val limit = minOf(count - items.size, CHATS_PAGE_MAX)
            val page = fetchChatsPage(limit, cursor, items.values.toList())
            val before = items.size
            page.items.forEach { items.putIfAbsent(it.id, it) }
            val stuck = cursor != null && isStuckPage(cursor, page, items.size - before)
            cursor = if (stuck) null else page.nextCursor
        } while (cursor != null && items.size < count)
        return AgentsPage(items = items.values.toList(), nextCursor = cursor)
    }

    /**
     * Страница списка после уже показанных [shown].
     * На 400 сначала пробуем свежий cursor; если и он отвергнут — limit с отсевом по id.
     */
    private suspend fun fetchChatsPage(
        limit: Int,
        cursor: String?,
        shown: List<AgentSummary>,
    ): AgentsPage {
        if (cursor == null || shown.isEmpty()) return api.listAgents(limit)
        if (cursorUnsupportedError == null) {
            try {
                return api.listAgents(limit, cursor)
            } catch (e: ApiException) {
                if (e.code != 400) throw e
            }
            try {
                val fresh = freshCursorAfter(shown.size) ?: return AgentsPage()
                return api.listAgents(limit, fresh)
            } catch (e: ApiException) {
                if (e.code != 400) throw e
                cursorUnsupportedError = e
            }
        }
        val badCursor = cursorUnsupportedError ?: ApiException(400, "")
        if (shown.size >= CHATS_OFFSET_MAX) throw badCursor
        val total = minOf(shown.size + limit, CHATS_OFFSET_MAX)
        val page = api.listAgents(total)
        val shownIds = shown.mapTo(HashSet()) { it.id }
        val hasMore = page.nextCursor != null || page.items.size >= total
        return AgentsPage(
            items = page.items.filterNot { it.id in shownIds },
            nextCursor = if (hasMore) OFFSET_CURSOR else null,
        )
    }

    /** Курсор после первых [count] чатов, заново с первой страницы. */
    private suspend fun freshCursorAfter(count: Int): String? {
        var cursor: String? = null
        var received = 0
        do {
            val page = api.listAgents(minOf(count - received, CHATS_PAGE_MAX), cursor)
            received += page.items.size
            cursor = page.nextCursor
        } while (cursor != null && received < count && page.items.isNotEmpty())
        return cursor
    }

    fun openNewChat() {
        _chat.value = ChatUiState(
            chatId = null,
            title = "Новый чат",
            messages = emptyList(),
        )
    }

    fun openChat(chatId: String) {
        viewModelScope.launch {
            val cached = chats.getMessages(chatId)
            _chat.update {
                it.copy(
                    chatId = chatId,
                    loading = true,
                    error = null,
                    warning = null,
                    messages = cached,
                    agentBusy = busyChats.contains(chatId),
                    agentStatus = statusByChat[chatId],
                    queueSize = queues[chatId]?.size ?: 0,
                    submitting = false,
                )
            }
            try {
                val agent = api.getAgent(chatId)
                val remote = api.loadRunHistory(chatId)
                val fromServer = remote.map { run ->
                    val text = when {
                        !run.result.isNullOrBlank() -> run.result
                        run.status == "FINISHED" -> "(пустой ответ)"
                        !run.status.isNullOrBlank() -> "Статус: ${run.status}"
                        else -> "(нет текста)"
                    }
                    ChatMessage(
                        id = "run_${run.id}",
                        role = "assistant",
                        text = text.orEmpty(),
                        runId = run.id,
                        createdAt = parseIsoMillis(run.createdAt),
                    )
                }
                val merged = mergeHistory(chats.getMessages(chatId), fromServer)
                if (merged.isNotEmpty()) {
                    chats.saveMessages(chatId, merged)
                }
                publishChat(
                    chatId = chatId,
                    messages = merged,
                    title = agent.name ?: "Чат",
                    error = if (merged.isEmpty()) {
                        "История пуста. В API нет сохранённых ответов для этого чата."
                    } else {
                        null
                    },
                    loading = false,
                )
            } catch (e: Exception) {
                publishChat(
                    chatId = chatId,
                    messages = cached,
                    error = friendlyError(e),
                    loading = false,
                )
            }
        }
    }

    private fun mergeHistory(
        local: List<ChatMessage>,
        remoteAssistant: List<ChatMessage>,
    ): List<ChatMessage> {
        val remoteUnique = remoteAssistant.distinctBy { it.id }
        if (local.isEmpty()) return dedupeMessages(remoteUnique)
        if (remoteUnique.isEmpty()) return dedupeMessages(local)

        val byRunId = remoteUnique
            .mapNotNull { msg -> msg.runId?.let { it to msg } }
            .toMap()

        val usedRunIds = mutableSetOf<String>()
        val merged = mutableListOf<ChatMessage>()
        for (msg in local) {
            val runId = msg.runId
            if (msg.role == "assistant" && !runId.isNullOrBlank() && byRunId.containsKey(runId)) {
                // Один run — одно сообщение; иначе LazyColumn падает на одинаковых key.
                if (runId in usedRunIds) continue
                usedRunIds += runId
                val remote = byRunId.getValue(runId)
                merged += if (msg.pending || isProgressText(msg.text) || msg.text.isBlank()) {
                    remote
                } else {
                    msg
                }
            } else {
                merged += msg
            }
        }

        remoteUnique
            .filter { it.runId == null || it.runId !in usedRunIds }
            .filter { remote ->
                local.none { localMsg ->
                    localMsg.role == "assistant" &&
                        localMsg.text == remote.text &&
                        localMsg.text.isNotBlank()
                }
            }
            .forEach { merged.add(it) }

        return dedupeMessages(merged)
    }

    /** Уникальные id (и runId у ответов) — защита от краша LazyColumn. */
    private fun dedupeMessages(messages: List<ChatMessage>): List<ChatMessage> {
        val byId = LinkedHashMap<String, ChatMessage>()
        for (msg in messages) {
            val prev = byId[msg.id]
            byId[msg.id] = pickBetterMessage(prev, msg)
        }
        val byRun = LinkedHashMap<String, ChatMessage>()
        val withoutRun = mutableListOf<ChatMessage>()
        for (msg in byId.values) {
            val runId = msg.runId
            if (msg.role == "assistant" && !runId.isNullOrBlank()) {
                byRun[runId] = pickBetterMessage(byRun[runId], msg)
            } else {
                withoutRun += msg
            }
        }
        val result = withoutRun + byRun.values
        return if (result.any { it.createdAt > 0L }) {
            result.sortedBy { it.createdAt }
        } else {
            result
        }
    }

    private fun pickBetterMessage(a: ChatMessage?, b: ChatMessage): ChatMessage {
        if (a == null) return b
        val aWeak = a.pending || isProgressText(a.text) || a.text.isBlank()
        val bWeak = b.pending || isProgressText(b.text) || b.text.isBlank()
        return when {
            aWeak && !bWeak -> b
            !aWeak && bWeak -> a
            b.createdAt >= a.createdAt -> b
            else -> a
        }
    }

    private fun isProgressText(text: String): Boolean =
        text == "Думаю…" ||
            text.startsWith("Агент:") ||
            text.startsWith("Статус:")

    private fun parseIsoMillis(iso: String?): Long {
        if (iso.isNullOrBlank()) return 0L
        return runCatching { Instant.parse(iso).toEpochMilli() }.getOrDefault(0L)
    }

    fun send(
        text: String,
        attachments: List<PendingAttachment> = emptyList(),
        onCreated: ((String) -> Unit)? = null,
    ) {
        val trimmed = text.trim()
        if (trimmed.isBlank() && attachments.isEmpty()) return
        val promptText = trimmed.ifBlank { "Смотри вложение." }
        val currentId = _chat.value.chatId

        if (!currentId.isNullOrBlank() && busyChats.contains(currentId)) {
            enqueue(currentId, promptText, attachments)
            return
        }

        viewModelScope.launch {
            if (currentId.isNullOrBlank()) {
                startNewChat(promptText, attachments, onCreated)
            } else {
                runChatTurn(currentId, promptText, attachments)
            }
        }
    }

    /** Повторная отправка неотправленного сообщения: тот же текст и те же вложения. */
    fun retry(messageId: String, onCreated: ((String) -> Unit)? = null) {
        val state = _chat.value
        val msg = state.messages.firstOrNull { it.id == messageId && it.failed } ?: return
        if (!retryingIds.add(messageId)) return
        val chatId = state.chatId
        viewModelScope.launch {
            try {
                val prepared = if (msg.imageUris.isEmpty()) emptyList() else rereadImages(msg.imageUris)
                if (prepared == null) {
                    touchUi { it.copy(error = ATTACHMENTS_GONE_TEXT) }
                    return@launch
                }
                val (attachments, images) = prepared.unzip()
                touchUi { it.copy(warning = null) }
                if (chatId.isNullOrBlank()) {
                    touchUi { s -> s.copy(messages = s.messages.filterNot { it.id == messageId }) }
                    startNewChat(msg.text, attachments, onCreated, images)
                    return@launch
                }
                chats.remove(chatId, messageId)
                publishChat(chatId = chatId, messages = chats.getMessages(chatId), clearError = true)
                if (busyChats.contains(chatId)) {
                    enqueue(chatId, msg.text, attachments)
                } else {
                    runChatTurn(chatId, msg.text, attachments, images)
                }
            } finally {
                retryingIds.remove(messageId)
            }
        }
    }

    /**
     * Картинки перечитываются по URI из сообщения: base64 в памяти не держим.
     * null — хотя бы одно вложение уже не читается (нет доступа или файл удалён).
     */
    private suspend fun rereadImages(uris: List<String>): List<Pair<PendingAttachment, PromptImage>>? {
        val attachments = withContext(Dispatchers.IO) {
            uris.map { uri ->
                val parsed = Uri.parse(uri)
                val raw = runCatching { appContext.contentResolver.getType(parsed) }.getOrNull()
                val mime = AttachmentCodec.detectImageMime(appContext, parsed, raw, null)
                PendingAttachment(uri = uri, mimeType = mime.orEmpty(), name = "")
            }
        }
        if (attachments.any { it.mimeType.isBlank() }) return null
        val images = runCatching {
            AttachmentCodec.toPromptImages(appContext, attachments)
        }.getOrNull()
        if (images == null || images.size != attachments.size) return null
        return attachments.zip(images)
    }

    fun downloadArtifact(path: String) {
        val chatId = _chat.value.chatId ?: return
        viewModelScope.launch {
            try {
                val link = api.downloadArtifact(chatId, path)
                _openUrl.emit(link.url)
            } catch (e: Exception) {
                touchUi { it.copy(error = friendlyError(e)) }
            }
        }
    }

    private fun enqueue(
        chatId: String,
        text: String,
        attachments: List<PendingAttachment> = emptyList(),
        images: List<PromptImage>? = null,
    ) {
        val item = QueuedPrompt(
            messageId = UUID.randomUUID().toString(),
            text = text,
            attachments = attachments,
            images = images,
        )
        queues.getOrPut(chatId) { ArrayDeque() }.addLast(item)
        val queuedMsg = ChatMessage(
            id = item.messageId,
            role = "user",
            text = text,
            queued = true,
            imageUris = attachments.map { it.uri },
        )
        chats.append(chatId, queuedMsg)
        publishChat(
            chatId = chatId,
            messages = chats.getMessages(chatId),
            queueSize = queues[chatId]?.size ?: 0,
            agentBusy = true,
            agentStatus = statusByChat[chatId] ?: "занят, сообщение в очереди",
        )
    }

    private suspend fun startNewChat(
        text: String,
        attachments: List<PendingAttachment>,
        onCreated: ((String) -> Unit)?,
        preparedImages: List<PromptImage>? = null,
    ) {
        touchUi { it.copy(submitting = true, error = null) }
        val images = preparedImages ?: runCatching {
            AttachmentCodec.toPromptImages(appContext, attachments)
        }.getOrDefault(emptyList())
        if (attachments.isNotEmpty() && images.isEmpty()) {
            touchUi {
                it.copy(
                    submitting = false,
                    error = "Вложение: только PNG/JPEG/GIF/WEBP до 15 МБ, макс. 5 шт.",
                )
            }
            return
        }
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = "user",
            text = text,
            imageUris = attachments.map { it.uri },
        )
        val pendingAssistant = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = "assistant",
            text = "Агент: создаю чат…",
            pending = true,
        )
        touchUi {
            it.copy(
                messages = listOf(userMsg, pendingAssistant),
                title = text.take(40),
                submitting = true,
                agentBusy = true,
                agentStatus = "создаю чат…",
            )
        }
        var sent = false
        var acquired = false
        try {
            acquired = AgentKeepAliveService.acquire(appContext, "Агент: создаю чат…")
            val created = api.createChat(text, images) {
                showNetworkRetry(null, pendingAssistant.id)
            }
            sent = true
            val chatId = created.agent?.id
                ?: throw ApiException(500, "Чат создан без id")
            val runId = created.run?.id
            chats.saveMessages(chatId, listOf(userMsg, pendingAssistant))
            busyChats.add(chatId)
            refreshBusyInList()
            publishChat(
                chatId = chatId,
                messages = chats.getMessages(chatId),
                title = created.agent?.name ?: text.take(40),
                submitting = false,
                agentBusy = true,
                agentStatus = "запуск…",
                clearError = true,
            )
            onCreated?.invoke(chatId)
            refreshChatsAfterCreate()
            awaitAssistant(
                chatId = chatId,
                runId = runId,
                pendingId = pendingAssistant.id,
                notifyTitle = created.agent?.name ?: text.take(40),
            )
            drainQueue(chatId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!sent) {
                val maybeDelivered = mayHaveReachedServer(e)
                touchUi {
                    if (it.chatId != null) {
                        it
                    } else {
                        it.copy(
                            messages = listOf(userMsg.copy(failed = true)),
                            submitting = false,
                            agentBusy = false,
                            agentStatus = null,
                            error = if (maybeDelivered) null else friendlyError(e),
                            warning = if (maybeDelivered) MAYBE_DELIVERED_TEXT else it.warning,
                        )
                    }
                }
            } else {
                touchUi {
                    it.copy(
                        submitting = false,
                        agentBusy = false,
                        agentStatus = null,
                        error = friendlyError(e),
                    )
                }
            }
        } finally {
            if (acquired) AgentKeepAliveService.release(appContext)
        }
    }

    private suspend fun runChatTurn(
        chatId: String,
        text: String,
        attachments: List<PendingAttachment>,
        preparedImages: List<PromptImage>? = null,
    ) {
        val mutex = chatLocks.getOrPut(chatId) { Mutex() }
        mutex.withLock {
            if (busyChats.contains(chatId)) {
                enqueue(chatId, text, attachments, preparedImages)
                return
            }
            busyChats.add(chatId)
            refreshBusyInList()
            touchUiSubmitting(chatId, true)
            val images = preparedImages ?: runCatching {
                AttachmentCodec.toPromptImages(appContext, attachments)
            }.getOrDefault(emptyList())
            if (attachments.isNotEmpty() && images.isEmpty()) {
                busyChats.remove(chatId)
                refreshBusyInList()
                touchUi {
                    it.copy(
                        submitting = false,
                        agentBusy = false,
                        error = "Вложение: только PNG/JPEG/GIF/WEBP до 15 МБ, макс. 5 шт.",
                    )
                }
                return
            }
            val userMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = "user",
                text = text,
                imageUris = attachments.map { it.uri },
            )
            val pendingAssistant = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = "assistant",
                text = "Агент: отправляю…",
                pending = true,
            )
            chats.append(chatId, userMsg)
            publishChat(
                chatId = chatId,
                messages = chats.getMessages(chatId),
                submitting = true,
                agentBusy = true,
                agentStatus = "отправляю…",
            )
            var sent = false
            var acquired = false
            try {
                acquired = AgentKeepAliveService.acquire(appContext, "Агент: отправляю…")
                chats.append(chatId, pendingAssistant)
                publishChat(chatId = chatId, messages = chats.getMessages(chatId))
                val response = api.sendMessage(chatId, text, images) {
                    showNetworkRetry(chatId, pendingAssistant.id)
                }
                sent = true
                val runId = response.run?.id ?: response.runId
                touchUiSubmitting(chatId, false)
                awaitAssistant(
                    chatId = chatId,
                    runId = runId,
                    pendingId = pendingAssistant.id,
                    notifyTitle = _chat.value.title,
                )
                drainQueue(chatId)
            } catch (e: CancellationException) {
                busyChats.remove(chatId)
                refreshBusyInList()
                throw e
            } catch (e: Exception) {
                if (!sent) {
                    markUnsent(chatId, userMsg.id, pendingAssistant.id, e)
                } else {
                    failQueue(chatId)
                    chats.replace(
                        chatId,
                        pendingAssistant.id,
                        pendingAssistant.copy(
                            text = "Ошибка: ${friendlyError(e)}",
                            pending = false,
                        ),
                    )
                    publishChat(
                        chatId = chatId,
                        messages = chats.getMessages(chatId),
                        submitting = false,
                        agentBusy = false,
                        agentStatus = null,
                        error = friendlyError(e),
                        clearError = true,
                    )
                }
                busyChats.remove(chatId)
                refreshBusyInList()
            } finally {
                if (acquired) AgentKeepAliveService.release(appContext)
            }
        }
    }

    private suspend fun drainQueue(chatId: String) {
        while (true) {
            val next = synchronized(queues.getOrPut(chatId) { ArrayDeque() }) {
                queues[chatId]?.removeFirstOrNull()
            } ?: break
            chats.replace(
                chatId,
                next.messageId,
                ChatMessage(
                    id = next.messageId,
                    role = "user",
                    text = next.text,
                    queued = false,
                    imageUris = next.attachments.map { it.uri },
                ),
            )
            publishChat(
                chatId = chatId,
                messages = chats.getMessages(chatId),
                queueSize = queues[chatId]?.size ?: 0,
                agentBusy = true,
                agentStatus = "беру из очереди…",
            )
            val pendingAssistant = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = "assistant",
                text = "Агент: отправляю…",
                pending = true,
            )
            chats.append(chatId, pendingAssistant)
            publishChat(
                chatId = chatId,
                messages = chats.getMessages(chatId),
                agentBusy = true,
                agentStatus = "отправляю…",
                queueSize = queues[chatId]?.size ?: 0,
            )
            var sent = false
            try {
                val prompt = next.images ?: AttachmentCodec.toPromptImages(appContext, next.attachments)
                if (next.attachments.isNotEmpty() && prompt.isEmpty()) {
                    markUnsent(chatId, next.messageId, pendingAssistant.id, null, ATTACHMENTS_GONE_TEXT)
                    busyChats.remove(chatId)
                    refreshBusyInList()
                    return
                }
                val response = api.sendMessage(chatId, next.text, prompt) {
                    showNetworkRetry(chatId, pendingAssistant.id)
                }
                sent = true
                val runId = response.run?.id ?: response.runId
                awaitAssistant(
                    chatId = chatId,
                    runId = runId,
                    pendingId = pendingAssistant.id,
                    notifyTitle = _chat.value.title,
                )
            } catch (e: CancellationException) {
                busyChats.remove(chatId)
                refreshBusyInList()
                throw e
            } catch (e: Exception) {
                if (!sent) {
                    markUnsent(chatId, next.messageId, pendingAssistant.id, e)
                } else {
                    failQueue(chatId)
                    chats.replace(
                        chatId,
                        pendingAssistant.id,
                        pendingAssistant.copy(
                            text = "Ошибка: ${friendlyError(e)}",
                            pending = false,
                        ),
                    )
                    publishChat(
                        chatId = chatId,
                        messages = chats.getMessages(chatId),
                        error = friendlyError(e),
                        clearError = true,
                        agentBusy = false,
                        agentStatus = null,
                        queueSize = queues[chatId]?.size ?: 0,
                    )
                }
                busyChats.remove(chatId)
                refreshBusyInList()
                return
            }
        }
        busyChats.remove(chatId)
        statusByChat.remove(chatId)
        refreshBusyInList()
        publishChat(
            chatId = chatId,
            messages = chats.getMessages(chatId),
            agentBusy = false,
            agentStatus = null,
            queueSize = 0,
            submitting = false,
        )
    }

    private suspend fun awaitAssistant(
        chatId: String,
        runId: String?,
        pendingId: String,
        notifyTitle: String,
    ) {
        if (runId.isNullOrBlank()) {
            val failed = ChatMessage(
                id = pendingId,
                role = "assistant",
                text = "Не получил run id. Обнови чат позже.",
            )
            chats.replace(chatId, pendingId, failed)
            publishChat(chatId = chatId, messages = chats.getMessages(chatId))
            return
        }
        var acquired = false
        try {
            acquired = AgentKeepAliveService.acquire(appContext, "Агент: создаётся…")
            seedKnownArtifacts(chatId)
            setAgentStatus(chatId, pendingId, "CREATING")
            val run = api.waitForRun(chatId, runId) { status ->
                setAgentStatus(chatId, pendingId, status)
            }
            val text = when {
                !run.result.isNullOrBlank() -> run.result
                run.status == "FINISHED" -> "(пустой ответ)"
                else -> "Статус: ${run.status}. Подожди и обнови чат."
            }
            val downloads = loadNewArtifacts(chatId)
            val assistant = ChatMessage(
                id = pendingId,
                role = "assistant",
                text = text.orEmpty(),
                runId = runId,
                pending = false,
                downloads = downloads,
            )
            chats.replace(chatId, pendingId, assistant)
            publishChat(
                chatId = chatId,
                messages = chats.getMessages(chatId),
                error = null,
                clearError = true,
            )
            if (!AppForeground.isForeground) {
                replyNotifier.notifyReply(
                    chatId = chatId,
                    title = notifyTitle.ifBlank { "Cursor Phone" },
                    preview = text.orEmpty(),
                )
            }
        } finally {
            if (acquired) AgentKeepAliveService.release(appContext)
        }
    }

    private suspend fun seedKnownArtifacts(chatId: String) {
        val known = knownArtifacts.getOrPut(chatId) { mutableSetOf() }
        val page = runCatching { api.listArtifacts(chatId) }.getOrNull() ?: return
        page.items.forEach { known.add(it.path) }
    }

    private suspend fun loadNewArtifacts(chatId: String): List<ArtifactLink> {
        val page = runCatching { api.listArtifacts(chatId) }.getOrNull() ?: return emptyList()
        val known = knownArtifacts.getOrPut(chatId) { mutableSetOf() }
        val fresh = page.items.filter { known.add(it.path) }
        return fresh.map { item ->
            val name = item.path.substringAfterLast('/')
            ArtifactLink(path = item.path, label = "Скачать $name")
        }
    }

    private fun setAgentStatus(chatId: String, pendingId: String, status: String) {
        val label = humanStatus(status)
        statusByChat[chatId] = label
        AgentKeepAliveService.update(appContext, "Агент: $label")
        val progress = ChatMessage(
            id = pendingId,
            role = "assistant",
            text = "Агент: $label",
            pending = true,
            runId = null,
        )
        val current = chats.getMessages(chatId)
        val hasPending = current.any { it.id == pendingId }
        if (hasPending) {
            chats.replace(chatId, pendingId, progress)
        } else {
            chats.saveMessages(chatId, current + progress)
        }
        publishChat(
            chatId = chatId,
            messages = chats.getMessages(chatId),
            agentBusy = true,
            agentStatus = label,
            queueSize = queues[chatId]?.size ?: 0,
        )
    }

    /** chatId == null — чат ещё создаётся, сообщения живут только в экране. */
    private fun showNetworkRetry(chatId: String?, pendingId: String) {
        val label = "нет сети, повторяю…"
        AgentKeepAliveService.update(appContext, "Агент: $label")
        val progress = ChatMessage(
            id = pendingId,
            role = "assistant",
            text = "Агент: $label",
            pending = true,
        )
        if (chatId == null) {
            touchUi { state ->
                if (state.chatId != null) {
                    state
                } else {
                    state.copy(
                        messages = state.messages.map { if (it.id == pendingId) progress else it },
                        agentStatus = label,
                    )
                }
            }
            return
        }
        statusByChat[chatId] = label
        chats.replace(chatId, pendingId, progress)
        publishChat(
            chatId = chatId,
            messages = chats.getMessages(chatId),
            agentBusy = true,
            agentStatus = label,
        )
    }

    /** Сообщение не дошло до API: убираем «отправляю…», у сообщения — «Повторить». */
    private fun markUnsent(
        chatId: String,
        userMsgId: String,
        pendingId: String,
        e: Exception?,
        errorText: String? = null,
    ) {
        chats.remove(chatId, pendingId)
        chats.getMessages(chatId).firstOrNull { it.id == userMsgId }?.let { msg ->
            chats.replace(chatId, userMsgId, msg.copy(failed = true, queued = false))
        }
        failQueue(chatId)
        statusByChat.remove(chatId)
        val maybeDelivered = e != null && mayHaveReachedServer(e)
        publishChat(
            chatId = chatId,
            messages = chats.getMessages(chatId),
            submitting = false,
            agentBusy = false,
            error = when {
                maybeDelivered -> null
                e != null -> friendlyError(e)
                else -> errorText
            },
            clearError = true,
            queueSize = 0,
        )
        if (maybeDelivered) {
            _chat.update { state ->
                if (state.chatId != chatId) state else state.copy(warning = MAYBE_DELIVERED_TEXT)
            }
        }
    }

    /** Отправка сорвалась: оставшиеся в очереди сообщения тоже не уйдут, помечаем их для «Повторить». */
    private fun failQueue(chatId: String) {
        val queue = queues[chatId] ?: return
        val left = synchronized(queue) {
            val items = queue.toList()
            queue.clear()
            items
        }
        if (left.isEmpty()) return
        val ids = left.map { it.messageId }.toSet()
        chats.saveMessages(
            chatId,
            chats.getMessages(chatId).map { msg ->
                if (msg.id in ids) msg.copy(failed = true, queued = false) else msg
            },
        )
    }

    private fun humanStatus(raw: String): String = when (raw.uppercase()) {
        "CREATING" -> "создаётся…"
        "RUNNING" -> "думает / работает…"
        "WAITING_FOR_BACKGROUND_WORK" -> "фоновые задачи…"
        "FINISHED" -> "готово"
        "ERROR" -> "ошибка"
        "CANCELLED" -> "отменён"
        "EXPIRED" -> "истёк"
        else -> raw.lowercase()
    }

    private fun publishChat(
        chatId: String,
        messages: List<ChatMessage>? = null,
        title: String? = null,
        error: String? = null,
        clearError: Boolean = false,
        loading: Boolean? = null,
        submitting: Boolean? = null,
        agentBusy: Boolean? = null,
        agentStatus: String? = null,
        queueSize: Int? = null,
    ) {
        _chat.update { state ->
            if (state.chatId != null && state.chatId != chatId) {
                state
            } else {
                state.copy(
                    chatId = chatId,
                    messages = messages ?: state.messages,
                    title = title ?: state.title,
                    error = when {
                        clearError -> error
                        error != null -> error
                        else -> state.error
                    },
                    loading = loading ?: state.loading,
                    submitting = submitting ?: state.submitting,
                    agentBusy = agentBusy ?: busyChats.contains(chatId),
                    agentStatus = agentStatus ?: statusByChat[chatId],
                    queueSize = queueSize ?: (queues[chatId]?.size ?: 0),
                )
            }
        }
    }

    private fun touchUi(block: (ChatUiState) -> ChatUiState) {
        _chat.update(block)
    }

    private fun touchUiSubmitting(chatId: String, submitting: Boolean) {
        _chat.update { state ->
            if (state.chatId != null && state.chatId != chatId) state
            else state.copy(submitting = submitting)
        }
    }

    private fun refreshBusyInList() {
        _chats.update { it.copy(busyChatIds = busyChats.toSet()) }
    }

    private fun friendlyError(e: Exception): String = when (e) {
        is ApiException -> when (e.code) {
            401, 403 -> "Нет доступа. Проверь API-ключ и план (Cloud Agents)."
            404 -> "Чат не найден."
            409 -> "Агент ещё занят — сообщение поставлено в очередь."
            else -> "Ошибка ${e.code}: ${e.message}"
        }
        else -> if (CursorApiClient.isConnectFailure(e)) {
            NO_CONNECTION_TEXT
        } else {
            e.message ?: e.javaClass.simpleName
        }
    }

    /** Обрыв или таймаут после начала отправки: агент мог уже получить сообщение. */
    private fun mayHaveReachedServer(e: Exception): Boolean =
        e is IOException && !CursorApiClient.isConnectFailure(e)

    private enum class RefreshMode { FULL, TOP, AFTER_CREATE }

    private data class QueuedPrompt(
        val messageId: String,
        val text: String,
        val attachments: List<PendingAttachment> = emptyList(),
        val images: List<PromptImage>? = null,
    )

    private companion object {
        const val CHATS_INITIAL = 3
        const val CHATS_PAGE_MAX = 50
        const val CHATS_PAGE_PAUSE_MS = 300L
        /** Потолок limit в режиме без cursor. */
        const val CHATS_OFFSET_MAX = 200
        /** Признак «есть ещё» в режиме без cursor; в API не отправляется. */
        const val OFFSET_CURSOR = "offset"
        const val NO_CONNECTION_TEXT =
            "Нет связи с сервером Cursor. Проверьте интернет и нажмите «Повторить»."
        const val MAYBE_DELIVERED_TEXT =
            "Связь с сервером Cursor прервалась. Сообщение могло дойти до агента: " +
                "обновите чат и, если ответа нет, нажмите «Повторить»."
        const val ATTACHMENTS_GONE_TEXT =
            "Вложения больше недоступны. Прикрепите их заново и отправьте сообщение ещё раз."
    }
}
