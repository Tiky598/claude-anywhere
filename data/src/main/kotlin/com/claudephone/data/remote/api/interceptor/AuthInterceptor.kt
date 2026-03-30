package com.claudephone.data.remote.api.interceptor

import com.claudephone.core.constants.ApiConstants
import okhttp3.Interceptor
import okhttp3.Response
import java.util.UUID

class AuthInterceptor(
    private val apiKeyProvider: () -> String,
    private val apiVersionProvider: () -> String = { ApiConstants.API_VERSION },
    private val betaFlagsProvider: () -> List<String> = { emptyList() }
) : Interceptor {

    companion object {
        private val sessionId: String = UUID.randomUUID().toString()
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header(ApiConstants.HEADER_API_KEY, apiKeyProvider())
            .header(ApiConstants.HEADER_VERSION, apiVersionProvider())
            .header("Content-Type", "application/json")
            .header("Accept", "application/json, text/event-stream")
            .header("User-Agent", "ClaudePhone/0.1")
            .header("x-client-request-id", UUID.randomUUID().toString())
            .header("X-Claude-Code-Session-Id", sessionId)
            .apply {
                val betaFlags = betaFlagsProvider()
                if (betaFlags.isNotEmpty()) {
                    header(ApiConstants.HEADER_BETA, betaFlags.joinToString(","))
                }
            }
            .build()
        return chain.proceed(request)
    }
}
