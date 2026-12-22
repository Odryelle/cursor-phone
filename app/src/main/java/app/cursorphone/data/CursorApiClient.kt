package app.cursorphone.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

class CursorApiClient(
    private val awaitNetwork: suspend (timeoutMs: Long) -> Unit = {},
    private val apiKeyProvider: () -> String?,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val mediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun me(): MeResponse = get("/v1/me")

    suspend fun listAgents(limit: Int = 50, cursor: String? = null): AgentsPage {
        val cursorParam = cursor?.let {
            "&cursor=" + java.net.URLEncoder.encode(it, Charsets.UTF_8.name())
        }.orEmpty()
        return get("/v1/agents?limit=$limit&includeArchived=false$cursorParam")
    }

    suspend fun getAgent(id: String): AgentDetail = get("/v1/agents/$id")

    suspend fun listRuns(agentId: String, limit: Int = 50): RunsPage =
        get("/v1/agents/$agentId/runs?limit=$limit")

    suspend fun getRun(agentId: String, runId: String): RunSummary =
        get("/v1/agents/$agentId/runs/$runId")

    /** List runs is без result — полный текст только в Get A Run. */
    suspend fun loadRunHistory(agentId: String, limit: Int = 50): List<RunSummary> {
        val page = listRuns(agentId, limit)
        val detailed = page.items.map { summary ->
            if (!summary.result.isNullOrBlank()) {
                summary
            } else {
                runCatching { getRun(agentId, summary.id) }.getOrDefault(summary)
            }
        }
        // API: newest first → для чата oldest first
        return detailed.asReversed()
    }

    suspend fun createChat(
        text: String,
        images: List<PromptImage> = emptyList(),
        onNetworkRetry: ((attempt: Int) -> Unit)? = null,
    ): CreateAgentResponse {
        val body = CreateAgentRequest(
            prompt = PromptBody(
                text = text.trim(),
                images = images.takeIf { it.isNotEmpty() },
            ),
            autoCreatePR = false,
        )
        val bodyJson = json.encodeToString(CreateAgentRequest.serializer(), body)
        return withNetworkRetry(onNetworkRetry) {
            post("/v1/agents", bodyJson)
        }
    }

    suspend fun sendMessage(
        agentId: String,
        text: String,
        images: List<PromptImage> = emptyList(),
        onNetworkRetry: ((attempt: Int) -> Unit)? = null,
    ): FollowUpResponse = withNetworkRetry(onNetworkRetry) {
        try {
            followUp(agentId, text, images, steer = false)
        } catch (e: ApiException) {
            if (e.code == 409) {
                followUp(agentId, text, images, steer = true)
            } else {
                throw e
            }
        }
    }

    /**
     * Повтор только если запрос гарантированно не ушёл на сервер (DNS, соединение).
     * Таймаут ответа и обрыв посреди запроса не повторяем: агент мог уже получить сообщение.
     */
    private suspend fun <T> withNetworkRetry(
        onNetworkRetry: ((attempt: Int) -> Unit)?,
        block: suspend () -> T,
    ): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                if (!isConnectFailure(e) || attempt >= RETRY_DELAYS_MS.size) throw e
                onNetworkRetry?.invoke(attempt + 1)
                delay(RETRY_DELAYS_MS[attempt])
                awaitNetwork(NETWORK_WAIT_MS)
                attempt++
            }
        }
    }

    suspend fun listArtifacts(agentId: String): ArtifactsPage =
        get("/v1/agents/$agentId/artifacts")

    suspend fun downloadArtifact(agentId: String, path: String): ArtifactDownload {
        val encoded = java.net.URLEncoder.encode(path, Charsets.UTF_8.name())
        return get("/v1/agents/$agentId/artifacts/download?path=$encoded")
    }

    suspend fun waitForRun(
        agentId: String,
        runId: String,
        timeoutMs: Long = 180_000L,
        onStatus: ((String) -> Unit)? = null,
    ): RunSummary {
        val started = System.currentTimeMillis()
        while (true) {
            // GET безопасно повторять: сообщение уже у агента, ждём сеть до общего таймаута.
            val run = try {
                getRun(agentId, runId)
            } catch (e: IOException) {
                if (System.currentTimeMillis() - started > timeoutMs) throw e
                delay(5_000)
                awaitNetwork(NETWORK_WAIT_MS)
                continue
            }
            val status = run.status?.ifBlank { null } ?: "…"
            onStatus?.invoke(status)
            when (run.status) {
                "FINISHED", "ERROR", "CANCELLED", "EXPIRED" -> return run
                else -> {
                    if (System.currentTimeMillis() - started > timeoutMs) return run
                    delay(2_000)
                }
            }
        }
    }

    private suspend fun followUp(
        agentId: String,
        text: String,
        images: List<PromptImage>,
        steer: Boolean,
    ): FollowUpResponse {
        val body = FollowUpRequest(
            prompt = PromptBody(
                text = text.trim(),
                images = images.takeIf { it.isNotEmpty() },
            ),
            delivery = if (steer) "steer" else null,
        )
        return post(
            "/v1/agents/$agentId/runs",
            json.encodeToString(FollowUpRequest.serializer(), body),
            acceptStatuses = if (steer) setOf(200, 202) else setOf(200, 201, 202),
        )
    }

    private suspend inline fun <reified T> get(path: String): T = withContext(Dispatchers.IO) {
        val request = authorizedRequest(path).get().build()
        execute(request)
    }

    private suspend inline fun <reified T> post(
        path: String,
        bodyJson: String,
        acceptStatuses: Set<Int> = setOf(200, 201, 202),
    ): T = withContext(Dispatchers.IO) {
        val request = authorizedRequest(path)
            .post(bodyJson.toRequestBody(mediaType))
            .build()
        execute(request, acceptStatuses)
    }

    private fun authorizedRequest(path: String): Request.Builder {
        val key = apiKeyProvider()?.trim().orEmpty()
        require(key.isNotBlank()) { "API-ключ не задан" }
        return Request.Builder()
            .url(BASE + path)
            .header("Authorization", Credentials.basic(key, ""))
            .header("Accept", "application/json")
    }

    private inline fun <reified T> execute(
        request: Request,
        acceptStatuses: Set<Int> = setOf(200, 201, 202),
    ): T {
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (response.code !in acceptStatuses) {
                throw ApiException(response.code, extractError(raw))
            }
            if (raw.isBlank()) {
                throw ApiException(response.code, "Пустой ответ сервера")
            }
            return json.decodeFromString(raw)
        }
    }

    private fun extractError(raw: String): String {
        if (raw.isBlank()) return "Пустой ответ сервера"
        return try {
            json.parseToJsonElement(raw).toString()
        } catch (_: Exception) {
            raw.take(500)
        }
    }

    companion object {
        private const val BASE = "https://api.cursor.com"
        private val RETRY_DELAYS_MS = longArrayOf(2_000, 5_000, 10_000, 20_000)
        private const val NETWORK_WAIT_MS = 30_000L

        /** Ошибка до отправки тела запроса: сервер его не получал. */
        fun isConnectFailure(e: Throwable): Boolean = when (e) {
            is UnknownHostException, is ConnectException, is NoRouteToHostException -> true
            // OkHttp отдаёт таймаут соединения как SocketTimeoutException("failed to connect …").
            is SocketTimeoutException -> e.message.orEmpty().contains("failed to connect", ignoreCase = true)
            else -> false
        }
    }
}

class ApiException(val code: Int, override val message: String) : Exception(message)
