# kotlin-claude-agent-sdk

Unofficial Kotlin client for the Claude Code CLI. Community project: not affiliated with, endorsed by or sponsored by Anthropic.

Status: early and unofficial. Not affiliated with, endorsed by or sponsored by Anthropic. Release `0.1.0`; the API may change. Tested against Claude Code CLI 2.1.341 on 2026-12-10 (one real query, plus a fake CLI in the test suite). Written from the public, MIT-licensed Python SDK source; it does not reuse the TypeScript SDK.

Requires Claude Code installed and logged in (`npm install -g @anthropic-ai/claude-code`), JDK 21 and Kotlin 2.2. The library starts the `claude` CLI as a subprocess and speaks its `stream-json` protocol.

## Installation

Available on Maven Central. Gradle (Kotlin DSL):

```kotlin
dependencies {
    implementation("io.github.abdalrahmanalqaroot:kotlin-claude-agent-sdk:0.1.0")
    implementation("io.github.abdalrahmanalqaroot:kotlin-claude-agent-sdk-spring-boot-starter:0.1.0")
}
```

Maven:

```xml
<dependency>
    <groupId>io.github.abdalrahmanalqaroot</groupId>
    <artifactId>kotlin-claude-agent-sdk</artifactId>
    <version>0.1.0</version>
</dependency>
<dependency>
    <groupId>io.github.abdalrahmanalqaroot</groupId>
    <artifactId>kotlin-claude-agent-sdk-spring-boot-starter</artifactId>
    <version>0.1.0</version>
</dependency>
```

The starter already depends on the library.

Building from source is also possible:

```
git clone https://github.com/AbdAlrahmanAlQaroot/kotlin-claude-agent-sdk.git
cd kotlin-claude-agent-sdk
./gradlew publishToMavenLocal
```

Then add `mavenLocal()` to your repositories.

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
- The control protocol is read from SDK source, not a formal specification, and can change with CLI releases. The test suite uses a fake CLI plus one recorded stream from a real CLI run (`src/test/resources/real_stream_haiku.jsonl`); check your CLI version before depending on it.

## Build

```
./gradlew build
```

JDK 21 toolchain (foojay resolver included). Gradle 8.14.3 wrapper.

## FAQ

**Is there a Kotlin SDK for Claude Code?**
Yes, this is one, but it is unofficial and not affiliated with Anthropic. It is a Kotlin client that starts the Claude Code CLI as a subprocess and speaks its `stream-json` protocol.

**How do I run a Claude Code agent from Kotlin?**
Call `query(prompt, ClaudeAgentOptions(...))`, which returns a `Flow<Message>`; see the Example section. The Claude Code CLI must be installed and logged in.

**How do I add a custom tool for Claude in Kotlin?**
Define an in-process MCP tool with `sdkMcpServer("calc") { tool("add", ...) { ... } }` and register it through `McpServerConfig.Sdk`, as in the Example section.

**How do I have a multi-turn conversation?**
Use `ClaudeClient`: call `connect()`, then `query(...)` and `receiveResponse()` for each turn. See Multi-turn sessions.

**Can I use it with Spring Boot?**
Yes, via `kotlin-claude-agent-sdk-spring-boot-starter`, configured under `claude.agent.*`. The starter is not part of the official SDKs.

**How does this compare to the official Claude Agent SDKs?**
The official SDKs are maintained by Anthropic; this project is not. It lacks some features (for example file rewind and session stores); see Features compared with the official SDKs.

## License

Apache License 2.0, see [LICENSE](LICENSE).
