package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

public sealed interface ContentBlock

public data class TextBlock(val text: String) : ContentBlock

public data class ThinkingBlock(val thinking: String, val signature: String?) : ContentBlock

public data class ToolUseBlock(val id: String, val name: String, val input: JsonObject) : ContentBlock

public data class ToolResultBlock(val toolUseId: String, val content: JsonElement?, val isError: Boolean?) : ContentBlock

public data class ServerToolUseBlock(val id: String, val name: String, val input: JsonObject) : ContentBlock

public data class UnknownBlock(val type: String, val raw: JsonObject) : ContentBlock

public sealed interface Message {
    public val raw: JsonObject
}

public data class UserMessage(
    val content: List<ContentBlock>,
    val uuid: String?,
    val parentToolUseId: String?,
    val toolUseResult: JsonElement?,
    override val raw: JsonObject,
) : Message

public data class AssistantMessage(
    val content: List<ContentBlock>,
    val model: String,
    val parentToolUseId: String?,
    val error: String?,
    val usage: JsonObject?,
    val messageId: String?,
    val stopReason: String?,
    val sessionId: String?,
    val uuid: String?,
    override val raw: JsonObject,
) : Message {
    val text: String get() = content.filterIsInstance<TextBlock>().joinToString("") { it.text }
}

public data class SystemMessage(
    val subtype: String,
    val data: JsonObject,
    override val raw: JsonObject,
) : Message {
    val sessionId: String? get() = data.string("session_id")
}

public data class ResultMessage(
    val subtype: String,
    val durationMs: Long,
    val durationApiMs: Long,
    val isError: Boolean,
    val numTurns: Int,
    val sessionId: String,
    val stopReason: String?,
    val totalCostUsd: Double?,
    val usage: JsonObject?,
    val result: String?,
    val structuredOutput: JsonElement?,
    val modelUsage: JsonObject?,
    val permissionDenials: JsonArray?,
    val errors: List<String>?,
    val uuid: String?,
    override val raw: JsonObject,
) : Message

public data class StreamEvent(
    val uuid: String,
    val sessionId: String,
    val event: JsonObject,
    val parentToolUseId: String?,
    override val raw: JsonObject,
) : Message

public data class RateLimitEvent(
    val status: String,
    val resetsAt: Long?,
    val rateLimitType: String?,
    val utilization: Double?,
    val info: JsonObject,
    val uuid: String?,
    val sessionId: String?,
    override val raw: JsonObject,
) : Message

public data class UnknownMessage(val type: String, override val raw: JsonObject) : Message

internal fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull

internal fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

internal fun JsonObject.long(key: String): Long? = (this[key] as? JsonPrimitive)?.longOrNull

internal fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

internal fun JsonObject.bool(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

internal fun JsonElement?.nonNull(): JsonElement? = if (this == null || this is JsonNull) null else this

internal object MessageParser {
    fun parse(data: JsonObject): Message {
        val type = data.string("type") ?: throw MessageParseException("Message has no type", data)
        return when (type) {
            "user" -> parseUser(data)
            "assistant" -> parseAssistant(data)
            "system" -> SystemMessage(
                subtype = data.string("subtype") ?: throw MessageParseException("System message has no subtype", data),
                data = data,
                raw = data,
            )
            "result" -> parseResult(data)
            "stream_event" -> StreamEvent(
                uuid = data.string("uuid") ?: "",
                sessionId = data.string("session_id") ?: "",
                event = data.obj("event") ?: JsonObject(emptyMap()),
                parentToolUseId = data.string("parent_tool_use_id"),
                raw = data,
            )
            "rate_limit_event" -> {
                val info = data.obj("rate_limit_info") ?: JsonObject(emptyMap())
                RateLimitEvent(
                    status = info.string("status") ?: "",
                    resetsAt = info.long("resetsAt"),
                    rateLimitType = info.string("rateLimitType"),
                    utilization = info.double("utilization")
                        ?: info.string("rateLimitType")?.let { info.obj("unifiedWindows")?.obj(it)?.double("utilization") },
                    info = info,
                    uuid = data.string("uuid"),
                    sessionId = data.string("session_id"),
                    raw = data,
                )
            }
            else -> UnknownMessage(type, data)
        }
    }

    private fun parseUser(data: JsonObject): UserMessage {
        val message = data.obj("message") ?: throw MessageParseException("User message has no message", data)
        val content = message["content"]
        val blocks = when (content) {
            is JsonArray -> content.map { parseBlock(it) }
            is JsonPrimitive -> listOf(TextBlock(content.content))
            else -> emptyList()
        }
        return UserMessage(
            content = blocks,
            uuid = data.string("uuid"),
            parentToolUseId = data.string("parent_tool_use_id"),
            toolUseResult = data["tool_use_result"].nonNull(),
            raw = data,
        )
    }

    private fun parseAssistant(data: JsonObject): AssistantMessage {
        val message = data.obj("message") ?: throw MessageParseException("Assistant message has no message", data)
        val content = message["content"] as? JsonArray
            ?: throw MessageParseException("Assistant content is not a list", data)
        return AssistantMessage(
            content = content.map { parseBlock(it) },
            model = message.string("model") ?: "",
            parentToolUseId = data.string("parent_tool_use_id"),
            error = data.string("error"),
            usage = message.obj("usage"),
            messageId = message.string("id"),
            stopReason = message.string("stop_reason"),
            sessionId = data.string("session_id"),
            uuid = data.string("uuid"),
            raw = data,
        )
    }

    private fun parseResult(data: JsonObject): ResultMessage {
        fun req(key: String): Nothing = throw MessageParseException("Result message is missing $key", data)
        return ResultMessage(
            subtype = data.string("subtype") ?: req("subtype"),
            durationMs = data.long("duration_ms") ?: 0,
            durationApiMs = data.long("duration_api_ms") ?: 0,
            isError = data.bool("is_error") ?: false,
            numTurns = data.int("num_turns") ?: 0,
            sessionId = data.string("session_id") ?: req("session_id"),
            stopReason = data.string("stop_reason"),
            totalCostUsd = data.double("total_cost_usd"),
            usage = data.obj("usage"),
            result = data.string("result"),
            structuredOutput = data["structured_output"].nonNull(),
            modelUsage = data.obj("modelUsage"),
            permissionDenials = data["permission_denials"] as? JsonArray,
            errors = (data["errors"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull },
            uuid = data.string("uuid"),
            raw = data,
        )
    }

    private fun parseBlock(element: JsonElement): ContentBlock {
        val block = element as? JsonObject ?: throw MessageParseException("Content block is not an object")
        return when (val type = block.string("type") ?: "") {
            "text" -> TextBlock(block.string("text") ?: "")
            "thinking" -> ThinkingBlock(block.string("thinking") ?: "", block.string("signature"))
            "tool_use" -> ToolUseBlock(block.string("id") ?: "", block.string("name") ?: "", block.obj("input") ?: JsonObject(emptyMap()))
            "tool_result" -> ToolResultBlock(block.string("tool_use_id") ?: "", block["content"].nonNull(), block.bool("is_error"))
            "server_tool_use" -> ServerToolUseBlock(block.string("id") ?: "", block.string("name") ?: "", block.obj("input") ?: JsonObject(emptyMap()))
            else -> UnknownBlock(type, block)
        }
    }
}
