package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.nio.file.Files
import java.nio.file.Path

internal object CliCommand {
    fun build(cli: String, options: ClaudeAgentOptions): List<String> {
        val cmd = mutableListOf(cli, "--output-format", "stream-json", "--verbose")

        when (val prompt = options.systemPrompt) {
            null -> cmd += listOf("--system-prompt", "")
            is SystemPrompt.Text -> cmd += listOf("--system-prompt", prompt.text)
            is SystemPrompt.File -> cmd += listOf("--system-prompt-file", prompt.path.toString())
            is SystemPrompt.ClaudeCode -> if (prompt.append != null) cmd += listOf("--append-system-prompt", prompt.append)
        }

        options.tools?.let { cmd += "--tools=${it.joinToString(",")}" }
        if (options.allowedTools.isNotEmpty()) cmd += listOf("--allowedTools", options.allowedTools.joinToString(","))
        options.maxTurns?.let { cmd += listOf("--max-turns", it.toString()) }
        options.maxBudgetUsd?.let { cmd += listOf("--max-budget-usd", it.toString()) }
        if (options.disallowedTools.isNotEmpty()) cmd += listOf("--disallowedTools", options.disallowedTools.joinToString(","))
        options.model?.let { cmd += listOf("--model", it) }
        options.fallbackModel?.let { cmd += listOf("--fallback-model", it) }

        val promptTool = if (options.canUseTool != null) "stdio" else options.permissionPromptToolName
        promptTool?.let { cmd += listOf("--permission-prompt-tool", it) }
        options.permissionMode?.let { cmd += listOf("--permission-mode", it.wire) }

        if (options.continueConversation) cmd += "--continue"
        options.resume?.let { cmd += "--resume=$it" }
        options.sessionId?.let { cmd += listOf("--session-id", it) }
        options.settingSources?.let { cmd += listOf("--setting-sources", it.joinToString(",")) }
        options.addDirs.forEach { cmd += listOf("--add-dir", it.toString()) }

        if (options.mcpServers.isNotEmpty()) {
            val servers = buildJsonObject {
                options.mcpServers.forEach { (name, config) ->
                    putJsonObject(name) {
                        when (config) {
                            is McpServerConfig.Stdio -> {
                                put("type", "stdio")
                                put("command", config.command)
                                put("args", JsonArray(config.args.map { JsonPrimitive(it) }))
                                if (config.env.isNotEmpty()) {
                                    putJsonObject("env") { config.env.forEach { (k, v) -> put(k, v) } }
                                }
                            }
                            is McpServerConfig.Sse -> {
                                put("type", "sse")
                                put("url", config.url)
                                if (config.headers.isNotEmpty()) {
                                    putJsonObject("headers") { config.headers.forEach { (k, v) -> put(k, v) } }
                                }
                            }
                            is McpServerConfig.Http -> {
                                put("type", "http")
                                put("url", config.url)
                                if (config.headers.isNotEmpty()) {
                                    putJsonObject("headers") { config.headers.forEach { (k, v) -> put(k, v) } }
                                }
                            }
                            is McpServerConfig.Sdk -> {
                                put("type", "sdk")
                                put("name", name)
                            }
                        }
                    }
                }
            }
            cmd += listOf("--mcp-config", JsonObject(mapOf("mcpServers" to servers)).toString())
        }

        if (options.includePartialMessages) cmd += "--include-partial-messages"
        if (options.includeHookEvents) cmd += "--include-hook-events"
        if (options.strictMcpConfig) cmd += "--strict-mcp-config"
        if (options.forkSession) cmd += "--fork-session"

        options.extraArgs.forEach { (flag, value) ->
            cmd += "--$flag"
            if (value != null) cmd += value
        }

        cmd += listOf("--input-format", "stream-json")
        if (options.hooks.isNotEmpty() && (options.resume != null || options.continueConversation)) cmd += "--await-initialize"
        return cmd
    }

    fun locate(options: ClaudeAgentOptions): String {
        options.cliPath?.let {
            if (!Files.isExecutable(it)) throw CliNotFoundException("Claude Code CLI not executable at $it")
            return it.toString()
        }
        val pathDirs = (System.getenv("PATH") ?: "").split(java.io.File.pathSeparator).filter { it.isNotBlank() }
        val home = System.getProperty("user.home")
        val candidates = pathDirs.map { Path.of(it, "claude") } + listOf(
            Path.of(home, ".claude", "local", "claude"),
            Path.of(home, ".local", "bin", "claude"),
            Path.of(home, ".npm-global", "bin", "claude"),
            Path.of("/usr/local/bin/claude"),
            Path.of("/opt/homebrew/bin/claude"),
        )
        candidates.firstOrNull { Files.isRegularFile(it) && Files.isExecutable(it) }?.let { return it.toString() }
        throw CliNotFoundException(
            "Claude Code CLI not found. Install it (npm install -g @anthropic-ai/claude-code) or set ClaudeAgentOptions.cliPath.",
        )
    }
}
