package com.uiforge.service.tool.ai.exclusive

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import com.uiforge.service.tool.ToolAnnotations
import com.uiforge.service.tool.ToolDefinition
import com.uiforge.service.tool.ToolResult
import com.uiforge.utils.GlobalAppEnv
import com.uiforge.utils.LocalFileStorage

/**
 * 工作区与项目文档只读阅读器
 */
class ReadProjectFileTool(
    private val fileStorage: LocalFileStorage = LocalFileStorage()
) : ToolDefinition {

    override val name: String = "read_project_file"

    override val description: String =
        "Read a text file, Markdown spec, or JSON config under the app storage root (~/.uiforge/, including custom-registered project directories mapped under 'templates/<projectName>/'), or list files and subdirectories when relativePath is empty, '.', or points to a directory."

    override val annotations: ToolAnnotations = ToolAnnotations(
        readOnlyHint = true,
        idempotentHint = true
    )

    override val inputSchema: JsonObject = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject {
            put("relativePath", buildJsonObject {
                put("type", "string")
                put("description", "Relative path under app storage root (e.g. 'templates/MyProject/template.json', 'templates', or '.' to list root).")
            })
        })
        put("required", buildJsonArray { add(JsonPrimitive("relativePath")) })
    }

    override suspend fun execute(
        arguments: JsonObject,
        onProgress: ((progress: Float, message: String?) -> Unit)?
    ): ToolResult {
        val rawPath = arguments["relativePath"]?.jsonPrimitive?.contentOrNull?.trim() ?: "."

        // Security traversal guard
        if (rawPath.contains("..") || rawPath.startsWith("/") || rawPath.startsWith("\\")) {
            return ToolResult.error("Invalid relativePath: absolute paths or parent directory traversal ('..') are not allowed.")
        }

        val normalizedPath = rawPath.trim('/').trim('\\')
        val isRootListing = normalizedPath.isEmpty() || normalizedPath == "."

        if (!isRootListing) {
            onProgress?.invoke(0.3f, "Reading: $normalizedPath...")
            // Treat read failures (e.g. directory paths) as empty content so the directory listing fallback below handles them
            val content = try {
                fileStorage.readFromFile(normalizedPath)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (content != null) {
                onProgress?.invoke(1.0f, "Read completed")
                return ToolResult.success(content)
            }
        }

        // Fallback to directory listing when path is root or points to a directory
        val parentDirArg = if (isRootListing) null else normalizedPath
        val files = if (parentDirArg == null) fileStorage.listFiles() else fileStorage.listFiles(parentDirArg)
        val dirs = fileStorage.listDirectories(parentDirArg)
        val mergedDirs = if (normalizedPath.equals("templates", ignoreCase = true)) {
            (dirs + GlobalAppEnv.getCustomProjectDirs().keys).distinct().sorted()
        } else {
            dirs
        }

        if (!isRootListing && files.isEmpty() && mergedDirs.isEmpty()) {
            return ToolResult.error("File or directory not found (or empty): $normalizedPath")
        }

        val listingJson = buildJsonObject {
            put("directory", if (isRootListing) "." else normalizedPath)
            put("directories", buildJsonArray { mergedDirs.forEach { add(JsonPrimitive(it)) } })
            put("files", buildJsonArray { files.forEach { add(JsonPrimitive(it)) } })
        }
        onProgress?.invoke(1.0f, "Directory listed")
        return ToolResult.success(listingJson.toString())
    }
}
