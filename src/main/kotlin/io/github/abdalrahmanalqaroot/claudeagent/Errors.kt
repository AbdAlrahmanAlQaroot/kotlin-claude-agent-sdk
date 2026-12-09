package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.serialization.json.JsonObject

public open class ClaudeAgentException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

public class CliNotFoundException(message: String) : ClaudeAgentException(message)

public class CliConnectionException(message: String, cause: Throwable? = null) : ClaudeAgentException(message, cause)

public class CliProcessException(
    public val exitCode: Int,
    public val stderr: String,
) : ClaudeAgentException("Claude Code CLI exited with code $exitCode" + if (stderr.isBlank()) "" else ": ${stderr.trim()}")

public class ControlRequestException(message: String) : ClaudeAgentException(message)

public class MessageParseException(message: String, public val raw: JsonObject? = null) : ClaudeAgentException(message)
