package com.claudephone.domain.tool

import com.claudephone.core.model.ResearchToolMode

sealed interface ModelTool {
    val displayName: String
}

data class ClientModelTool(
    val name: String,
    val description: String,
    val inputSchema: Map<String, Any>
) : ModelTool {
    override val displayName: String = name
}

data class ServerModelTool(
    val type: String,
    val name: String,
    val maxUses: Int? = null
) : ModelTool {
    override val displayName: String = name
}

data class ToolAvailability(
    val researchToolMode: ResearchToolMode = ResearchToolMode.OFFICIAL_SERVER,
    val exposeFileTools: Boolean = true
)

data class ToolCatalog(
    val modelTools: List<ModelTool>,
    val executableTools: Map<String, Tool>
) {
    fun getExecutableTool(name: String): Tool? = executableTools[name]
}
