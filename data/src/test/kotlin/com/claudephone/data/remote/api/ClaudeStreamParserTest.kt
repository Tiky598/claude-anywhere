package com.claudephone.data.remote.api

import com.claudephone.core.model.ToolResultDocument
import com.claudephone.data.remote.api.dto.MessageDto
import com.claudephone.data.remote.api.dto.MessagesRequest
import com.claudephone.data.remote.api.dto.StreamEvent
import com.claudephone.data.remote.api.dto.ToolDefinitionDto
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ClaudeStreamParserTest {
    private val parser = ClaudeStreamParser()
    private val json = Json { encodeDefaults = false }

    @Test
    fun `parses server tool use start and result`() {
        val start = parser.parse(
            "content_block_start",
            """
            {
              "index": 0,
              "content_block": {
                "type": "server_tool_use",
                "id": "toolu_1",
                "name": "web_search",
                "input": {"query": "Claude Code"}
              }
            }
            """.trimIndent()
        )
        val stop = parser.parse(
            "content_block_stop",
            """{"index":0}"""
        )

        assertIs<StreamEvent.ContentBlockStart>(start)
        assertIs<StreamEvent.ContentBlockStop>(stop)
        assertEquals("toolu_1", parser.getToolMetadata(0)?.first)
        assertTrue(parser.getAccumulatedToolInput(0)?.contains("Claude Code") == true)
    }

    @Test
    fun `parses web fetch result payload`() {
        parser.parse(
            "content_block_start",
            """
            {
              "index": 1,
              "content_block": {
                "type": "web_fetch_tool_result",
                "tool_use_id": "toolu_2",
                "url": "https://example.com",
                "content": {
                  "type": "document",
                  "source": {"type": "text", "media_type": "text/plain", "data": "hello"},
                  "title": "Example"
                }
              }
            }
            """.trimIndent()
        )

        val result = parser.getWebFetchResult(1)
        assertEquals("toolu_2", result?.toolUseId)
        assertEquals("https://example.com", result?.url)
        assertIs<ToolResultDocument>(result?.content)
    }

    @Test
    fun `serializes mixed client and server tools`() {
        val request = MessagesRequest(
            model = "claude-sonnet-4-5-20250514",
            maxTokens = 1024,
            messages = listOf(
                MessageDto(role = "user", content = emptyList())
            ),
            tools = listOf(
                ToolDefinitionDto(
                    name = "Read",
                    description = "Read files",
                    inputSchema = mapOf(
                        "type" to buildJsonObject { put("type", "object") }
                    )
                ),
                ToolDefinitionDto(type = "web_search_20250305")
            )
        )

        val encoded = json.encodeToString(request)
        assertTrue(encoded.contains("Read"))
        assertTrue(encoded.contains("web_search_20250305"))
    }

    @Test
    fun `parses pause turn stop reason`() {
        val event = parser.parse(
            "message_delta",
            """{"delta":{"stop_reason":"pause_turn"},"usage":{"output_tokens":12}}"""
        )

        val delta = assertIs<StreamEvent.MessageDelta>(event)
        assertEquals("pause_turn", delta.stopReason)
    }
}
