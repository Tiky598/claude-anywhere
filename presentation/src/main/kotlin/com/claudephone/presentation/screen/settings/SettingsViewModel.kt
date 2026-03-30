package com.claudephone.presentation.screen.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.claudephone.core.model.ApiConfig
import com.claudephone.core.model.EndpointToolSupport
import com.claudephone.core.model.ResearchToolMode
import com.claudephone.data.remote.api.EndpointCapabilityStore
import com.claudephone.domain.repository.ApiConfigRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val apiConfigRepo: ApiConfigRepository,
    private val endpointCapabilityStore: EndpointCapabilityStore
) : ViewModel() {

    val apiConfig: StateFlow<ApiConfig> = apiConfigRepo.getApiConfig()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ApiConfig()
        )

    val researchStatus: StateFlow<ResearchStatusUi> = combine(
        apiConfig,
        endpointCapabilityStore.supportByBaseUrl
    ) { config, supportByBaseUrl ->
        val support = supportByBaseUrl[normalize(config.baseUrl)] ?: defaultSupport(config.model)
        when {
            !support.clientToolsEnabled -> ResearchStatusUi(
                label = "Disabled by endpoint",
                detail = support.reason ?: "The current endpoint rejected tool definitions."
            )

            support.researchMode == ResearchToolMode.LOCAL_FALLBACK -> ResearchStatusUi(
                label = "Local fallback",
                detail = support.reason
                    ?.takeUnless {
                        it.contains("NetworkOnMainThreadException", ignoreCase = true) ||
                            it.contains("Streaming failed and fallback also failed", ignoreCase = true)
                    }
                    ?: "Using app-side web_search/web_fetch tools."
            )

            else -> ResearchStatusUi(
                label = "Official server tools",
                detail = support.reason ?: "Using Anthropic web_search/web_fetch server tools."
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ResearchStatusUi(
            label = "Official server tools",
            detail = "Using Anthropic web_search/web_fetch server tools."
        )
    )

    fun saveApiConfig(config: ApiConfig) {
        viewModelScope.launch {
            apiConfigRepo.updateApiConfig(config)
            endpointCapabilityStore.reset(config.baseUrl)
        }
    }

    private fun normalize(baseUrl: String): String = baseUrl.trim().trimEnd('/')

    private fun defaultSupport(model: String): EndpointToolSupport {
        val normalized = model.lowercase()
        return if ("claude-3-opus" in normalized) {
            EndpointToolSupport(
                researchMode = ResearchToolMode.LOCAL_FALLBACK,
                reason = "Selected model does not support official research tools."
            )
        } else {
            EndpointToolSupport()
        }
    }
}

data class ResearchStatusUi(
    val label: String,
    val detail: String
)
