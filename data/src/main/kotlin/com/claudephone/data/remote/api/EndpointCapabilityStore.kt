package com.claudephone.data.remote.api

import com.claudephone.core.model.EndpointToolSupport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class EndpointCapabilityStore @Inject constructor() {
    private val _supportByBaseUrl = MutableStateFlow<Map<String, EndpointToolSupport>>(emptyMap())
    val supportByBaseUrl: StateFlow<Map<String, EndpointToolSupport>> = _supportByBaseUrl.asStateFlow()

    fun getSupport(baseUrl: String): EndpointToolSupport =
        _supportByBaseUrl.value[normalize(baseUrl)] ?: EndpointToolSupport()

    fun updateSupport(baseUrl: String, support: EndpointToolSupport) {
        val key = normalize(baseUrl)
        _supportByBaseUrl.update { current ->
            current + (key to support)
        }
    }

    fun reset(baseUrl: String) {
        val key = normalize(baseUrl)
        _supportByBaseUrl.update { current ->
            current - key
        }
    }

    private fun normalize(baseUrl: String): String = baseUrl.trim().trimEnd('/')
}
