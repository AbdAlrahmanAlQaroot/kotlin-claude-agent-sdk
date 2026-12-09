# kotlin-claude-agent-sdk

Unofficial Kotlin client for the Claude Code CLI. Community project: not affiliated with, endorsed by or sponsored by Anthropic.

Status: pre-release, `0.1.0`, not published. The API will change. Written from the public, MIT-licensed Python SDK source; it does not reuse the TypeScript SDK.

Requires Claude Code installed and logged in (`npm install -g @anthropic-ai/claude-code`), JDK 21 and Kotlin 2.2. The library starts the `claude` CLI as a subprocess and speaks its `stream-json` protocol.

## Installation

```kotlin
dependencies {
    implementation("io.github.abdalrahmanalqaroot:kotlin-claude-agent-sdk:0.1.0")
    implementation("io.github.abdalrahmanalqaroot:kotlin-claude-agent-sdk-spring-boot-starter:0.1.0")
}
```

The starter already depends on the library. Not on Maven Central yet; build from source with `./gradlew publishToMavenLocal`.

## Example

```kotlin
import io.github.abdalrahmanalqaroot.claudeagent.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonPrimitive

fun main() = runBlocking {
    val calc = sdkMcpServer("calc") {
        tool("add", "Add two numbers", "a" to "number", "b" to "number") { args ->
            val sum = args.getValue("a").jsonPrimitive.content.toDouble() + args.getValue("b").jsonPrimitive.content.toDouble()
            ToolResult.text(sum.toString())
        }
    }
    val options = ClaudeAgentOptions(
        allowedTools = listOf("mcp__calc__add"),
        mcpServers = mapOf("calc" to McpServerConfig.Sdk(calc)),
        canUseTool = { _, _, _ -> PermissionResult.Allow() },
    )
    query("What is 2 + 3? Use the add tool.", options).collect { message ->
        when (message) {
            is AssistantMessage -> print(message.text)
            is ResultMessage -> println("\ncost: ${message.totalCostUsd}")
            else -> Unit
        }
    }
}
```

## Multi-turn sessions

```kotlin
ClaudeClient(ClaudeAgentOptions(model = "sonnet")).use { client ->
    client.connect()
    client.query("Summarise build.gradle.kts")
    client.receiveResponse().collect { println(it) }
    client.query("Now list its dependencies")
    client.receiveResponse().collect { println(it) }
    client.setPermissionMode(PermissionMode.PLAN)
    client.interrupt()
}
```

`receiveResponse()` completes after the next `ResultMessage`. Use one consumer per client.

## Spring Boot

```yaml
claude:
  agent:
    model: sonnet
    allowed-tools: Read,Grep
    permission-mode: ACCEPT_EDITS
    max-turns: 5
```

- `ClaudeAgentOptions` bean built from `claude.agent.*`, replaceable with your own bean
- `SdkMcpServer` beans are registered as in-process MCP servers automatically
- `ClaudeAgentOptionsCustomizer` beans adjust the options (for example to set `canUseTool` or hooks)
- `ClaudeClientFactory` bean: `query(prompt)` as a `Flow`, `ask(prompt)`, and `create()` for multi-turn clients

## Features compared with the official SDKs

- Streaming query: Kotlin `Flow<Message>`; Python async iterator; TypeScript async generator
- Typed messages: sealed Kotlin classes (user, assistant, system, result, stream event, rate limit event; text, thinking, tool use, tool result blocks); Python dataclasses; TypeScript types
- Multi-turn client: `ClaudeClient` with `query`, `receiveResponse`, `interrupt`, `setPermissionMode`, `setModel`, `mcpStatus`
- Permission callback: `canUseTool` suspend lambda
- Hooks: callbacks per `HookEvent` with matcher and timeout
- In-process MCP tools: Kotlin lambdas served over the control channel
- External MCP servers: stdio, SSE, HTTP
- Options: model, system prompt, tools, permission mode, turns, budget, cwd, resume, session id, fork, setting sources, env, extra CLI args
- Spring Boot starter: included here; not in the official SDKs
- Not implemented yet: file rewind, `mcp_reconnect` and `mcp_toggle`, `stop_task`, session stores, structured output options, thinking and effort options (pass them through `extraArgs`)
- Official SDKs are maintained by Anthropic; this project is not

## Behaviour notes

- Without a `systemPrompt`, the CLI is started with an empty system prompt, as the Python SDK does. Use `SystemPrompt.ClaudeCode(append = "...")` for the Claude Code prompt.
- Setting `canUseTool` makes the library pass `--permission-prompt-tool stdio`.
- `query()` closes the CLI after the first `ResultMessage`.
- The control protocol is read from SDK source, not a formal specification, and can change with CLI releases. Tested against recorded stream-json from a fake CLI; check your CLI version before depending on it.

## Build

```
./gradlew build
```

JDK 21 toolchain (foojay resolver included). Gradle 8.14.3 wrapper.

## License

Apache-2.0.
