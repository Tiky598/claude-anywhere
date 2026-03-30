package com.claudephone.domain.tool

import com.claudephone.core.model.ResearchToolMode
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PromptComposerTest {

    @Test
    fun `compose only mentions available tools`() {
        val prompt = PromptComposer.compose(
            tools = listOf(
                ClientModelTool(
                    name = "Read",
                    description = "Read files",
                    inputSchema = emptyMap()
                ),
                ClientModelTool(
                    name = "Grep",
                    description = "Search files",
                    inputSchema = emptyMap()
                ),
                ServerModelTool(
                    type = "web_search_20250305",
                    name = "web_search"
                )
            ),
            researchMode = ResearchToolMode.OFFICIAL_SERVER
        )

        assertTrue(prompt.contains("Read"))
        assertTrue(prompt.contains("Grep"))
        assertTrue(prompt.contains("web_search"))
        assertFalse(prompt.contains("Bash"))
    }

    @Test
    fun `compose includes android notes and research mode`() {
        val prompt = PromptComposer.compose(
            tools = emptyList(),
            researchMode = ResearchToolMode.LOCAL_FALLBACK
        )

        assertTrue(prompt.contains("Android"))
        assertTrue(prompt.contains("local fallback tools"))
    }
}
