package com.claudephone.tool.search

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GrepEngineTest {
    private val engine = GrepEngine()

    @Test
    fun `search filters by glob and returns matching files`() {
        val response = engine.search(
            files = listOf(
                GrepFileContent("src/Main.kt", "fun hello() = Unit"),
                GrepFileContent("README.md", "hello from docs")
            ),
            request = GrepRequest(
                pattern = "hello",
                glob = "**/*.kt"
            )
        )

        assertTrue(response.content.contains("src/Main.kt"))
        assertFalse(response.content.contains("README.md"))
    }

    @Test
    fun `search content mode returns matching lines`() {
        val response = engine.search(
            files = listOf(
                GrepFileContent("src/App.kt", "line 1\nval answer = 42\nline 3")
            ),
            request = GrepRequest(
                pattern = "answer",
                outputMode = "content"
            )
        )

        assertTrue(response.content.contains("src/App.kt:2:val answer = 42"))
    }

    @Test
    fun `search returns no matches message`() {
        val response = engine.search(
            files = listOf(GrepFileContent("src/App.kt", "nothing here")),
            request = GrepRequest(pattern = "hello")
        )

        assertTrue(response.content.contains("No matches found"))
    }
}
