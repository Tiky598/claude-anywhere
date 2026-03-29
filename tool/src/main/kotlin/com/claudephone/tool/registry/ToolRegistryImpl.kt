package com.claudephone.tool.registry

import com.claudephone.domain.tool.Tool
import com.claudephone.domain.tool.ToolRegistry
import com.claudephone.tool.impl.EditFileTool
import com.claudephone.tool.impl.GlobTool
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
) : ToolRegistry {

    private val tools: Map<String, Tool> = listOf(
        readFileTool,
        writeFileTool,
        editFileTool,
        globTool,
    ).associateBy { it.name }

    override fun getAllTools(): List<Tool> = tools.values.toList()

    override fun getTool(name: String): Tool? = tools[name]
}
