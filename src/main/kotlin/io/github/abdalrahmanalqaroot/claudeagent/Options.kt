package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.serialization.json.JsonObject
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

public enum class PermissionMode(public val wire: String) {
    DEFAULT("default"),
    ACCEPT_EDITS("acceptEdits"),
    PLAN("plan"),
    BYPASS_PERMISSIONS("bypassPermissions"),
    DONT_ASK("dontAsk"),
}

public sealed interface SystemPrompt {
    public data class Text(val text: String) : SystemPrompt

    public data class File(val path: Path) : SystemPrompt

    public data class ClaudeCode(val append: String? = null) : SystemPrompt
}

public sealed interface PermissionResult {
    public data class Allow(
        val updatedInput: JsonObject? = null,
        val updatedPermissions: List<JsonObject>? = null,
    ) : PermissionResult

    public data class Deny(
        val message: String = "",
        val interrupt: Boolean = false,
    ) : PermissionResult
}

public data class ToolPermissionContext(
    val suggestions: List<JsonObject>,
    val toolUseId: String?,
    val agentId: String?,
    val blockedPath: String?,
    val decisionReason: String?,
    val title: String?,
    val displayName: String?,
    val description: String?,
)

public typealias CanUseTool = suspend (toolName: String, input: JsonObject, context: ToolPermissionContext) -> PermissionResult

public enum class HookEvent(public val wire: String) {
    PRE_TOOL_USE("PreToolUse"),
    POST_TOOL_USE("PostToolUse"),
    POST_TOOL_USE_FAILURE("PostToolUseFailure"),
    USER_PROMPT_SUBMIT("UserPromptSubmit"),
    STOP("Stop"),
    SUBAGENT_START("SubagentStart"),
    SUBAGENT_STOP("SubagentStop"),
    PRE_COMPACT("PreCompact"),
    NOTIFICATION("Notification"),
    PERMISSION_REQUEST("PermissionRequest"),
}

public typealias HookCallback = suspend (input: JsonObject, toolUseId: String?) -> JsonObject

public data class HookMatcher(
    val matcher: String? = null,
    val hooks: List<HookCallback>,
    val timeout: Duration? = null,
)

public sealed interface McpServerConfig {
    public data class Stdio(
        val command: String,
        val args: List<String> = emptyList(),
        val env: Map<String, String> = emptyMap(),
    ) : McpServerConfig

    public data class Sse(val url: String, val headers: Map<String, String> = emptyMap()) : McpServerConfig

    public data class Http(val url: String, val headers: Map<String, String> = emptyMap()) : McpServerConfig

    public data class Sdk(val server: SdkMcpServer) : McpServerConfig
}

public data class ClaudeAgentOptions(
    val model: String? = null,
    val fallbackModel: String? = null,
    val systemPrompt: SystemPrompt? = null,
    val tools: List<String>? = null,
    val allowedTools: List<String> = emptyList(),
    val disallowedTools: List<String> = emptyList(),
    val permissionMode: PermissionMode? = null,
    val permissionPromptToolName: String? = null,
    val maxTurns: Int? = null,
    val maxBudgetUsd: Double? = null,
    val mcpServers: Map<String, McpServerConfig> = emptyMap(),
    val strictMcpConfig: Boolean = false,
    val cwd: Path? = null,
    val addDirs: List<Path> = emptyList(),
    val resume: String? = null,
    val continueConversation: Boolean = false,
    val sessionId: String? = null,
    val forkSession: Boolean = false,
    val settingSources: List<String>? = null,
    val includePartialMessages: Boolean = false,
    val includeHookEvents: Boolean = false,
    val agents: JsonObject? = null,
    val env: Map<String, String> = emptyMap(),
    val extraArgs: Map<String, String?> = emptyMap(),
    val cliPath: Path? = null,
    val canUseTool: CanUseTool? = null,
    val hooks: Map<HookEvent, List<HookMatcher>> = emptyMap(),
    val initializeTimeout: Duration = 60.seconds,
    val controlTimeout: Duration = 60.seconds,
    val onStderr: ((String) -> Unit)? = null,
)
