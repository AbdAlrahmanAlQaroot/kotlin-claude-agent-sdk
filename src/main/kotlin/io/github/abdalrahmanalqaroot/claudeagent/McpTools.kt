package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

public data class ToolResult(
    val content: List<JsonObject>,
    val isError: Boolean = false,
) {
    public companion object {
        public fun text(text: String): ToolResult = ToolResult(listOf(textContent(text)))

        public fun error(text: String): ToolResult = ToolResult(listOf(textContent(text)), isError = true)

        private fun textContent(text: String): JsonObject = buildJsonObject {
            put("type", "text")
            put("text", text)
        }
    }
}

public typealias ToolHandler = suspend (arguments: JsonObject) -> ToolResult

public class SdkTool(
    public val name: String,
    public val description: String,
    public val inputSchema: JsonObject,
    public val handler: ToolHandler,
)

public class SdkMcpServer(
    public val name: String,
    public val version: String = "1.0.0",
    public val tools: List<SdkTool>,
) {
    internal suspend fun handle(message: JsonObject): JsonObject? {
        val id = message["id"] ?: JsonNull
        val method = message.string("method")
        val params = message.obj("params") ?: JsonObject(emptyMap())
        fun result(body: JsonObject) = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("result", body)
        }
        fun error(code: Int, text: String) = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            putJsonObject("error") {
                put("code", code)
                put("message", text)
            }
        }
        return when (method) {
            "initialize" -> result(
                buildJsonObject {
                    put("protocolVersion", params.string("protocolVersion") ?: "2024-11-05")
                    putJsonObject("capabilities") { putJsonObject("tools") {} }
                    putJsonObject("serverInfo") {
                        put("name", name)
                        put("version", version)
                    }
                },
            )
            "tools/list" -> result(
                buildJsonObject {
                    put(
                        "tools",
                        buildJsonArray {
                            tools.forEach { tool ->
                                add(
                                    buildJsonObject {
                                        put("name", tool.name)
                                        put("description", tool.description)
                                        put("inputSchema", tool.inputSchema)
                                    },
                                )
                            }
                        },
                    )
                },
            )
            "tools/call" -> {
                val toolName = params.string("name")
                val tool = tools.firstOrNull { it.name == toolName }
                    ?: return error(-32602, "Tool '$toolName' not found")
                val outcome = try {
                    tool.handler(params.obj("arguments") ?: JsonObject(emptyMap()))
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    ToolResult.error(e.message ?: e::class.simpleName ?: "error")
                }
                result(
                    buildJsonObject {
                        put("content", JsonArray(outcome.content))
                        if (outcome.isError) put("isError", true)
                    },
                )
            }
            "ping" -> result(JsonObject(emptyMap()))
            null -> error(-32600, "Invalid request")
            else -> if (id is JsonNull) null else error(-32601, "Method '$method' not found")
        }
    }
}

public class SdkMcpServerBuilder internal constructor(private val name: String, private val version: String) {
    private val tools = mutableListOf<SdkTool>()

    public fun tool(name: String, description: String, inputSchema: JsonObject, handler: ToolHandler) {
        tools += SdkTool(name, description, inputSchema, handler)
    }

    public fun tool(name: String, description: String, vararg parameters: Pair<String, String>, handler: ToolHandler) {
        tool(name, description, objectSchema(*parameters), handler)
    }

    internal fun build(): SdkMcpServer = SdkMcpServer(name, version, tools.toList())
}

public fun sdkMcpServer(name: String, version: String = "1.0.0", block: SdkMcpServerBuilder.() -> Unit): SdkMcpServer =
    SdkMcpServerBuilder(name, version).apply(block).build()

public fun objectSchema(vararg properties: Pair<String, String>, required: List<String> = properties.map { it.first }): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            properties.forEach { (key, type) -> putJsonObject(key) { put("type", type) } }
        }
        put("required", JsonArray(required.map { JsonPrimitive(it) }))
    }

