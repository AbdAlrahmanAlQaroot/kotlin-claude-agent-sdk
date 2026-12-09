package io.github.abdalrahmanalqaroot.claudeagent.spring

import io.github.abdalrahmanalqaroot.claudeagent.ClaudeAgentOptions

public fun interface ClaudeAgentOptionsCustomizer {
    public fun customize(options: ClaudeAgentOptions): ClaudeAgentOptions
}
