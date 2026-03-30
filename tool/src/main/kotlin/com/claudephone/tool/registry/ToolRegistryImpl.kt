package com.claudephone.tool.registry

import com.claudephone.core.model.ResearchToolMode
import com.claudephone.domain.tool.ClientModelTool
import com.claudephone.domain.tool.ServerModelTool
import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolAvailability
import com.claudephone.domain.tool.ToolCatalog
import com.claudephone.domain.tool.ToolRegistry
import com.claudephone.tool.impl.EditFileTool
import com.claudephone.tool.impl.GlobTool
import com.claudephone.tool.impl.GrepTool
import com.claudephone.tool.impl.LocalWebFetchTool
import com.claudephone.tool.impl.LocalWebSearchTool
import com.claudephone.tool.impl.ReadFileTool
import com.claudephone.tool.impl.WriteFileTool
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ToolRegistryImpl @Inject constructor(
    readFileTool: ReadFileTool,
    writeFileTool: WriteFileTool,
    editFileTool: EditFileTool,
    globTool: GlobTool,
    grepTool: GrepTool,
    localWebSearchTool: LocalWebSearchTool,
    localWebFetchTool: LocalWebFetchTool,
) : ToolRegistry {

    private val localFileTools: List<Tool> = listOf(
        readFileTool,
        writeFileTool,
        editFileTool,
        globTool,
        grepTool,
    )

    private val localResearchTools: List<Tool> = listOf(
        localWebSearchTool,
        localWebFetchTool,
    )

    private val tools: Map<String, Tool> = (localFileTools + localResearchTools)
        .associateBy { it.name }

    override fun getCatalog(availability: ToolAvailability): ToolCatalog {
        val modelTools = mutableListOf<com.claudephone.domain.tool.ModelTool>()
        val executable = linkedMapOf<String, Tool>()

        if (availability.exposeFileTools) {
            localFileTools.forEach { tool ->
                executable[tool.name] = tool
                modelTools += ClientModelTool(
                    name = tool.name,
                    description = tool.description,
                    inputSchema = tool.inputSchema
                )
            }
        }

        when (availability.researchToolMode) {
            ResearchToolMode.OFFICIAL_SERVER -> {
                modelTools += ServerModelTool(
                    type = "web_search_20250305",
                    name = "web_search"
                )
                modelTools += ServerModelTool(
                    type = "web_fetch_20250910",
                    name = "web_fetch"
                )
            }

            ResearchToolMode.LOCAL_FALLBACK -> {
                localResearchTools.forEach { tool ->
                    executable[tool.name] = tool
                    modelTools += ClientModelTool(
                        name = tool.name,
                        description = tool.description,
                        inputSchema = tool.inputSchema
                    )
                }
            }

            ResearchToolMode.DISABLED -> Unit
        }

        return ToolCatalog(
            modelTools = modelTools,
            executableTools = executable
        )
    }

    override fun getTool(name: String): Tool? = tools[name]
}
