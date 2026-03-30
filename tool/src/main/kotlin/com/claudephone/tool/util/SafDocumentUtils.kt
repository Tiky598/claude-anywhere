package com.claudephone.tool.util

import androidx.documentfile.provider.DocumentFile

fun DocumentFile.findRelative(path: String): DocumentFile? {
    val parts = path.trimStart('/').split("/").filter { it.isNotBlank() }
    var current: DocumentFile = this
    for (part in parts) {
        current = current.findFile(part) ?: return null
    }
    return current
}

fun walkFiles(root: DocumentFile, currentPath: String = "", visit: (DocumentFile, String) -> Unit) {
    for (child in root.listFiles()) {
        val name = child.name ?: continue
        val childPath = if (currentPath.isEmpty()) name else "$currentPath/$name"
        if (child.isDirectory) {
            walkFiles(child, childPath, visit)
        } else {
            visit(child, childPath)
        }
    }
}
