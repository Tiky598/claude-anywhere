package com.claudephone.core.constants

object ApiConstants {
    const val ANTHROPIC_BASE_URL = "https://api.anthropic.com"
    const val MESSAGES_ENDPOINT = "/v1/messages"
    const val COUNT_TOKENS_ENDPOINT = "/v1/messages/count_tokens"
    const val API_VERSION = "2023-06-01"
    const val HEADER_API_KEY = "x-api-key"
    const val HEADER_VERSION = "anthropic-version"
    const val HEADER_BETA = "anthropic-beta"
    const val DEFAULT_MAX_TOKENS = 8192
    const val MAX_CONTEXT_WINDOW = 200_000
    const val CONTEXT_TRIM_THRESHOLD = 0.80  // trim at 80% full
    const val SSE_READ_TIMEOUT_MS = 0L  // no timeout for SSE
    const val HTTP_TIMEOUT_MS = 30_000L
    const val MAX_TOOL_OUTPUT_BYTES = 100_000
    const val MAX_FILE_READ_LINES = 2000
    const val MAX_GREP_RESULTS = 250
}
