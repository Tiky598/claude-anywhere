package com.claudephone.domain.tool

interface ToolRegistry {
    fun getCatalog(availability: ToolAvailability): ToolCatalog
    fun getTool(name: String): Tool?
}
