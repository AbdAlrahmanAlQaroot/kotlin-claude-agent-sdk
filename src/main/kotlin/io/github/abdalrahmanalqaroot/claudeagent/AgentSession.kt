package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration

internal class AgentSession(private val options: ClaudeAgentOptions) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val transport = SubprocessTransport(options, scope)
    private val inbox = Channel<Message>(Channel.UNLIMITED)
    private val pending = ConcurrentHashMap<String, CompletableDeferred<JsonObject>>()
    private val handlers = ConcurrentHashMap<String, Job>()
    private val hookCallbacks = HashMap<String, HookCallback>()
    private val sdkServers = options.mcpServers.mapNotNull { (name, config) ->
        (config as? McpServerConfig.Sdk)?.let { name to it.server }
    }.toMap()
    private val requestCounter = AtomicInteger()
    private val random = SecureRandom()

    @Volatile
    var initializeResponse: JsonObject = JsonObject(emptyMap())
        private set

    val messages: ReceiveChannel<Message> get() = inbox

    suspend fun start() {
        transport.connect()
        scope.launch { readLoop() }
        try {
            initializeResponse = sendControl(buildJsonObject {
                put("subtype", "initialize")
                val hooks = hooksConfig()
                if (hooks != null) put("hooks", hooks) else put("hooks", JsonNull)
                options.agents?.let { put("agents", it) }
            }, options.initializeTimeout)
        } catch (e: Throwable) {
            close(graceMillis = 0)
            throw e
        }
    }

    private fun hooksConfig(): JsonObject? {
        if (options.hooks.isEmpty()) return null
        var next = 0
        return buildJsonObject {
            options.hooks.forEach { (event, matchers) ->
                putJsonArray(event.wire) {
                    matchers.forEach { matcher ->
                        val ids = matcher.hooks.map { callback ->
                            val id = "hook_${next++}"
                            hookCallbacks[id] = callback
                            id
                        }
                        add(
                            buildJsonObject {
                                if (matcher.matcher != null) put("matcher", matcher.matcher) else put("matcher", JsonNull)
                                put("hookCallbackIds", JsonArray(ids.map { JsonPrimitive(it) }))
                                matcher.timeout?.let { put("timeout", it.inWholeMilliseconds / 1000.0) }
                            },
                        )
                    }
                }
            }
        }
    }

    private suspend fun readLoop() {
        try {
            for (json in transport.incoming) {
                when (json.string("type")) {
                    "control_response" -> completeResponse(json.obj("response") ?: JsonObject(emptyMap()))
                    "control_request" -> {
                        val requestId = json.string("request_id")
                        if (requestId != null) {
                            handlers[requestId] = scope.launch { handleControlRequest(requestId, json.obj("request") ?: JsonObject(emptyMap())) }
                        }
                    }
                    "control_cancel_request" -> json.string("request_id")?.let { handlers.remove(it)?.cancel() }
                    else -> {
                        val parsed = try {
                            MessageParser.parse(json)
                        } catch (e: MessageParseException) {
                            inbox.close(e)
                            failPending(e)
                            return
                        }
                        inbox.send(parsed)
                    }
                }
            }
            val ended = ClaudeAgentException("CLI closed before responding")
            failPending(ended)
            inbox.close()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            failPending(e)
            inbox.close(e)
        }
    }

    private fun completeResponse(response: JsonObject) {
        val id = response.string("request_id") ?: return
        val waiter = pending.remove(id) ?: return
        if (response.string("subtype") == "error") {
            waiter.completeExceptionally(ControlRequestException(response.string("error") ?: "Unknown control error"))
        } else {
            waiter.complete(response.obj("response") ?: JsonObject(emptyMap()))
        }
    }

    private fun failPending(cause: Throwable) {
        pending.keys.toList().forEach { pending.remove(it)?.completeExceptionally(cause) }
    }

    private suspend fun handleControlRequest(requestId: String, request: JsonObject) {
        try {
            val body = when (val subtype = request.string("subtype")) {
                "can_use_tool" -> handleCanUseTool(request)
                "hook_callback" -> handleHook(request)
                "mcp_message" -> handleMcp(request)
                else -> throw ControlRequestException("Unsupported control request subtype: $subtype")
            }
            transport.write(
                buildJsonObject {
                    put("type", "control_response")
                    putJsonObject("response") {
                        put("subtype", "success")
                        put("request_id", requestId)
                        put("response", body)
                    }
                }.toString(),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching {
                transport.write(
                    buildJsonObject {
                        put("type", "control_response")
                        putJsonObject("response") {
                            put("subtype", "error")
                            put("request_id", requestId)
                            put("error", e.message ?: e::class.simpleName ?: "error")
                        }
                    }.toString(),
                )
            }
        } finally {
            handlers.remove(requestId)
        }
    }

    private suspend fun handleCanUseTool(request: JsonObject): JsonObject {
        val callback = options.canUseTool ?: throw ControlRequestException("canUseTool callback is not provided")
        val toolName = request.string("tool_name") ?: throw ControlRequestException("can_use_tool request has no tool_name")
        val input = request.obj("input") ?: JsonObject(emptyMap())
        val context = ToolPermissionContext(
            suggestions = (request["permission_suggestions"] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList(),
            toolUseId = request.string("tool_use_id"),
            agentId = request.string("agent_id"),
            blockedPath = request.string("blocked_path"),
            decisionReason = request.string("decision_reason"),
            title = request.string("title"),
            displayName = request.string("display_name"),
            description = request.string("description"),
        )
        return when (val decision = callback(toolName, input, context)) {
            is PermissionResult.Allow -> buildJsonObject {
                put("behavior", "allow")
                put("updatedInput", decision.updatedInput ?: input)
                decision.updatedPermissions?.let { put("updatedPermissions", JsonArray(it)) }
            }
            is PermissionResult.Deny -> buildJsonObject {
                put("behavior", "deny")
                put("message", decision.message.ifBlank { "Permission to use $toolName has been denied." })
                if (decision.interrupt) put("interrupt", true)
            }
        }
    }

    private suspend fun handleHook(request: JsonObject): JsonObject {
        val id = request.string("callback_id") ?: throw ControlRequestException("hook_callback has no callback_id")
        val callback = hookCallbacks[id] ?: throw ControlRequestException("No hook callback found for ID: $id")
        val input = request.obj("input") ?: JsonObject(emptyMap())
        return callback(input, request.string("tool_use_id"))
    }

    private suspend fun handleMcp(request: JsonObject): JsonObject {
        val serverName = request.string("server_name")
        val message = request.obj("message")
        if (serverName == null || message == null) throw ControlRequestException("Missing server_name or message for MCP request")
        val server = sdkServers[serverName]
        val response = if (server == null) {
            buildJsonObject {
                put("jsonrpc", "2.0")
                put("id", message["id"] ?: JsonNull)
                putJsonObject("error") {
                    put("code", -32601)
                    put("message", "Server '$serverName' not found")
                }
            }
        } else {
            try {
                server.handle(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                buildJsonObject {
                    put("jsonrpc", "2.0")
                    put("id", message["id"] ?: JsonNull)
                    putJsonObject("error") {
                        put("code", -32603)
                        put("message", e.message ?: e::class.simpleName ?: "error")
                    }
                }
            }
        } ?: buildJsonObject {
            put("jsonrpc", "2.0")
            putJsonObject("result") {}
        }
        return buildJsonObject { put("mcp_response", response) }
    }

    suspend fun sendControl(request: JsonObject, timeout: Duration = options.controlTimeout): JsonObject {
        val id = "req_${requestCounter.incrementAndGet()}_${randomHex()}"
        val waiter = CompletableDeferred<JsonObject>()
        pending[id] = waiter
        try {
            transport.write(
                buildJsonObject {
                    put("type", "control_request")
                    put("request_id", id)
                    put("request", request)
                }.toString(),
            )
            return withTimeout(timeout) { waiter.await() }
        } catch (e: TimeoutCancellationException) {
            throw ControlRequestException("Control request timeout: ${request.string("subtype")}")
        } finally {
            pending.remove(id)
        }
    }

    suspend fun sendUser(prompt: String, sessionId: String = "default") {
        transport.write(
            buildJsonObject {
                put("type", "user")
                putJsonObject("message") {
                    put("role", "user")
                    put("content", prompt)
                }
                put("parent_tool_use_id", JsonNull)
                put("session_id", sessionId)
            }.toString(),
        )
    }

    suspend fun close(graceMillis: Long) {
        try {
            transport.close(graceMillis)
        } finally {
            failPending(ClaudeAgentException("Session closed"))
            scope.cancel()
            inbox.close()
        }
    }

    fun kill() {
        transport.kill()
        scope.cancel()
        inbox.close()
    }

    private fun randomHex(): String {
        val bytes = ByteArray(4)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }
}
