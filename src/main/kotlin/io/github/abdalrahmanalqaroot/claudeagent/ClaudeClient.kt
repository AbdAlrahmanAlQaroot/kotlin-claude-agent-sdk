package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

public class ClaudeClient(private val options: ClaudeAgentOptions = ClaudeAgentOptions()) : AutoCloseable {
    private val lifecycle = Mutex()
    private var session: AgentSession? = null

    public val serverInfo: JsonObject get() = session?.initializeResponse ?: JsonObject(emptyMap())

    public suspend fun connect() {
        lifecycle.withLock {
            if (session != null) return
            val created = AgentSession(options)
            created.start()
            session = created
        }
    }

    public suspend fun query(prompt: String, sessionId: String = "default") {
        active().sendUser(prompt, sessionId)
    }

    public fun receiveMessages(): Flow<Message> = flow {
        for (message in active().messages) emit(message)
    }

    public fun receiveResponse(): Flow<Message> = flow {
        for (message in active().messages) {
            emit(message)
            if (message is ResultMessage) return@flow
        }
    }

    public suspend fun interrupt() {
        active().sendControl(buildJsonObject { put("subtype", "interrupt") })
    }

    public suspend fun setPermissionMode(mode: PermissionMode) {
        active().sendControl(
            buildJsonObject {
                put("subtype", "set_permission_mode")
                put("mode", mode.wire)
            },
        )
    }

    public suspend fun setModel(model: String?) {
        active().sendControl(
            buildJsonObject {
                put("subtype", "set_model")
                if (model != null) put("model", model) else put("model", JsonNull)
            },
        )
    }

    public suspend fun mcpStatus(): JsonObject = active().sendControl(buildJsonObject { put("subtype", "mcp_status") })

    public suspend fun disconnect() {
        val current = lifecycle.withLock {
            val s = session
            session = null
            s
        }
        if (current != null) withContext(NonCancellable) { current.close(graceMillis = 2_000) }
    }

    override fun close() {
        val current = session
        session = null
        current?.kill()
    }

    private fun active(): AgentSession = session ?: throw ClaudeAgentException("Client is not connected; call connect() first")
}
