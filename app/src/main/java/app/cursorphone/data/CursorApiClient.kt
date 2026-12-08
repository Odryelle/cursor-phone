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
import java.util.concurrent.TimeUnit

class CursorApiClient(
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

    suspend fun listAgents(limit: Int = 50): AgentsPage =
        get("/v1/agents?limit=$limit&includeArchived=false")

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
    ): CreateAgentResponse {
        val body = CreateAgentRequest(
            prompt = PromptBody(
                text = text.trim(),
                images = images.takeIf { it.isNotEmpty() },
            ),
            autoCreatePR = false,
        )
        return post("/v1/agents", json.encodeToString(CreateAgentRequest.serializer(), body))
    }

    suspend fun sendMessage(
        agentId: String,
        text: String,
        images: List<PromptImage> = emptyList(),
    ): FollowUpResponse {
        return try {
            followUp(agentId, text, images, steer = false)
        } catch (e: ApiException) {
            if (e.code == 409) {
                followUp(agentId, text, images, steer = true)
            } else {
                throw e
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
            val run = getRun(agentId, runId)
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
    }
}

class ApiException(val code: Int, override val message: String) : Exception(message)
