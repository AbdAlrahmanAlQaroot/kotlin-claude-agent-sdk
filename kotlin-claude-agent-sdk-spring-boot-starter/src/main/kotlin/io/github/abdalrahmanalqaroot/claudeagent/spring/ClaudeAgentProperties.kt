package io.github.abdalrahmanalqaroot.claudeagent.spring

import io.github.abdalrahmanalqaroot.claudeagent.PermissionMode
import org.springframework.boot.context.properties.ConfigurationProperties
import java.nio.file.Path
import java.time.Duration

@ConfigurationProperties(prefix = "claude.agent")
public class ClaudeAgentProperties {
    public var enabled: Boolean = true
    public var cliPath: Path? = null
    public var cwd: Path? = null
    public var model: String? = null
    public var fallbackModel: String? = null
    public var systemPrompt: String? = null
    public var appendSystemPrompt: String? = null
    public var allowedTools: List<String> = emptyList()
    public var disallowedTools: List<String> = emptyList()
    public var permissionMode: PermissionMode? = null
    public var maxTurns: Int? = null
    public var maxBudgetUsd: Double? = null
    public var settingSources: List<String>? = null
    public var includePartialMessages: Boolean = false
    public var env: Map<String, String> = emptyMap()
    public var initializeTimeout: Duration = Duration.ofSeconds(60)
    public var controlTimeout: Duration = Duration.ofSeconds(60)
}
