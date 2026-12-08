package app.cursorphone.data

import kotlinx.serialization.Serializable

@Serializable
data class MeResponse(
    val apiKeyName: String? = null,
    val userEmail: String? = null,
    val userFirstName: String? = null,
    val userLastName: String? = null,
)

@Serializable
data class AgentsPage(
    val items: List<AgentSummary> = emptyList(),
    val nextCursor: String? = null,
)

@Serializable
data class AgentSummary(
    val id: String,
    val name: String? = null,
    val status: String? = null,
    val url: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val latestRunId: String? = null,
)

@Serializable
data class AgentDetail(
    val id: String,
    val name: String? = null,
    val status: String? = null,
    val url: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val latestRunId: String? = null,
    val repos: List<RepoRef> = emptyList(),
    val autoCreatePR: Boolean? = null,
)

@Serializable
data class RepoRef(
    val url: String,
    val startingRef: String? = null,
)

@Serializable
data class RunsPage(
    val items: List<RunSummary> = emptyList(),
    val nextCursor: String? = null,
)

@Serializable
data class RunSummary(
    val id: String,
    val agentId: String? = null,
    val status: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val durationMs: Long? = null,
    val result: String? = null,
)

@Serializable
data class CreateAgentRequest(
    val prompt: PromptBody,
    val repos: List<RepoRef>? = null,
    val autoCreatePR: Boolean? = null,
)

@Serializable
data class PromptBody(
    val text: String,
    val images: List<PromptImage>? = null,
)

@Serializable
data class PromptImage(
    val data: String,
    val mimeType: String,
)

@Serializable
data class CreateAgentResponse(
    val agent: AgentDetail? = null,
    val run: RunSummary? = null,
)

@Serializable
data class FollowUpRequest(
    val prompt: PromptBody,
    val delivery: String? = null,
)

@Serializable
data class FollowUpResponse(
    val run: RunSummary? = null,
    val delivery: String? = null,
    val runId: String? = null,
)

@Serializable
data class ArtifactsPage(
    val items: List<ArtifactItem> = emptyList(),
)

@Serializable
data class ArtifactItem(
    val path: String,
    val sizeBytes: Long? = null,
    val updatedAt: String? = null,
)

@Serializable
data class ArtifactDownload(
    val url: String,
    val expiresAt: String? = null,
)

@Serializable
data class RepositoriesPage(
    val items: List<RepositoryItem> = emptyList(),
)

@Serializable
data class RepositoryItem(
    val url: String? = null,
    val name: String? = null,
)

/** Локальное вложение до отправки (uri + mime). */
data class PendingAttachment(
    val uri: String,
    val mimeType: String,
    val name: String,
)

@Serializable
data class ArtifactLink(
    val path: String,
    val label: String,
)
