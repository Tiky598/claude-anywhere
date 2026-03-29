package com.claudephone.domain.tool

interface ToolRegistry {
    fun getAllTools(): List<Tool>
    fun getTool(name: String): Tool?
}
