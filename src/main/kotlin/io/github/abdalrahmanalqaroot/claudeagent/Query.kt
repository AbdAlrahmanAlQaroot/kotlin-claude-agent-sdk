package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.lastOrNull
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.withContext

public fun query(prompt: String, options: ClaudeAgentOptions = ClaudeAgentOptions()): Flow<Message> = flow {
    val session = AgentSession(options)
    try {
        session.start()
        session.sendUser(prompt)
        for (message in session.messages) {
            emit(message)
            if (message is ResultMessage) break
        }
    } finally {
        withContext(NonCancellable) { session.close(graceMillis = 2_000) }
    }
}

public suspend fun ask(prompt: String, options: ClaudeAgentOptions = ClaudeAgentOptions()): ResultMessage =
    query(prompt, options).filterIsInstance<ResultMessage>().lastOrNull()
        ?: throw ClaudeAgentException("CLI finished without a result message")
