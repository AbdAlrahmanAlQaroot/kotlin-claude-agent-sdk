package io.github.abdalrahmanalqaroot.claudeagent.spring

import io.github.abdalrahmanalqaroot.claudeagent.ClaudeAgentOptions
import io.github.abdalrahmanalqaroot.claudeagent.ClaudeClient
import io.github.abdalrahmanalqaroot.claudeagent.Message
import io.github.abdalrahmanalqaroot.claudeagent.ResultMessage
import io.github.abdalrahmanalqaroot.claudeagent.ask
import io.github.abdalrahmanalqaroot.claudeagent.query
import kotlinx.coroutines.flow.Flow

public class ClaudeClientFactory(public val options: ClaudeAgentOptions) {
    public fun create(): ClaudeClient = ClaudeClient(options)

    public fun create(customizer: (ClaudeAgentOptions) -> ClaudeAgentOptions): ClaudeClient = ClaudeClient(customizer(options))

    public fun query(prompt: String): Flow<Message> = query(prompt, options)

    public suspend fun ask(prompt: String): ResultMessage = ask(prompt, options)
}
