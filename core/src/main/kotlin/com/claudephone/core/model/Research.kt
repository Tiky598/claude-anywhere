package com.claudephone.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Citation(
    val type: String,
    val url: String? = null,
    val title: String? = null,
    @SerialName("encrypted_index") val encryptedIndex: String? = null,
    @SerialName("cited_text") val citedText: String? = null,
    @SerialName("document_index") val documentIndex: Int? = null,
    @SerialName("document_title") val documentTitle: String? = null,
    @SerialName("start_char_index") val startCharIndex: Int? = null,
    @SerialName("end_char_index") val endCharIndex: Int? = null
)

@Serializable
data class WebSearchResultItem(
    val type: String = "web_search_result",
    val url: String,
    val title: String,
    @SerialName("encrypted_content") val encryptedContent: String? = null,
    @SerialName("page_age") val pageAge: String? = null
)

@Serializable
data class ToolResultSource(
    val type: String,
    @SerialName("media_type") val mediaType: String,
    val data: String
)

@Serializable
data class ToolResultCitations(
    val enabled: Boolean = true
)

@Serializable
data class ToolResultDocument(
    val type: String = "document",
    val source: ToolResultSource,
    val title: String? = null,
    val citations: ToolResultCitations? = null
)

@Serializable
data class WebFetchResultContent(
    val url: String,
    val content: ToolResultDocument,
    @SerialName("retrieved_at") val retrievedAt: String? = null
)

@Serializable
data class SourceReference(
    val title: String,
    val url: String,
    val label: String? = null
)

enum class ResearchToolMode {
    OFFICIAL_SERVER,
    LOCAL_FALLBACK,
    DISABLED
}

data class EndpointToolSupport(
    val researchMode: ResearchToolMode = ResearchToolMode.OFFICIAL_SERVER,
    val clientToolsEnabled: Boolean = true,
    val reason: String? = null
)
