package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

class FakeCliTest {
    private fun options(scenario: String, base: ClaudeAgentOptions = ClaudeAgentOptions()) = base.copy(
        cliPath = Path.of("src/test/resources/fake_claude.py").toAbsolutePath(),
        env = base.env + ("FAKE_SCENARIO" to scenario),
        initializeTimeout = 20.seconds,
        controlTimeout = 20.seconds,
    )

    @Test
    fun queryStreamsTypedMessages() = runBlocking {
        val messages = query("hi", options("basic")).toList()
        val system = messages.filterIsInstance<SystemMessage>().single()
        assertEquals("init", system.subtype)
        assertEquals("s1", system.sessionId)
        val assistant = messages.filterIsInstance<AssistantMessage>().single()
        assertEquals("echo:hi", assistant.text)
        assertEquals("fake-model", assistant.model)
        val result = assertIs<ResultMessage>(messages.last())
        assertEquals("success", result.subtype)
        assertEquals(0.001, result.totalCostUsd)
        assertEquals("done", result.result)
    }

    @Test
    fun cliArgumentsFollowOptions() = runBlocking {
        val opts = options(
            "basic",
            ClaudeAgentOptions(
                model = "m1",
                systemPrompt = SystemPrompt.Text("be brief"),
                allowedTools = listOf("Read", "Grep"),
                disallowedTools = listOf("Bash"),
                permissionMode = PermissionMode.ACCEPT_EDITS,
                maxTurns = 3,
                maxBudgetUsd = 0.5,
                resume = "sess-9",
                includePartialMessages = true,
            ),
        )
        val system = query("x", opts).toList().filterIsInstance<SystemMessage>().single()
        val argv = system.data["argv"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("--output-format", "stream-json", "--verbose"), argv.take(3))
        fun after(flag: String) = argv[argv.indexOf(flag) + 1]
        assertEquals("be brief", after("--system-prompt"))
        assertEquals("Read,Grep", after("--allowedTools"))
        assertEquals("Bash", after("--disallowedTools"))
        assertEquals("acceptEdits", after("--permission-mode"))
        assertEquals("3", after("--max-turns"))
        assertEquals("0.5", after("--max-budget-usd"))
        assertEquals("m1", after("--model"))
        assertTrue("--resume=sess-9" in argv)
        assertTrue("--include-partial-messages" in argv)
        assertEquals(listOf("--input-format", "stream-json"), argv.takeLast(2))
    }

    @Test
    fun permissionCallbackAllowsWithUpdatedInput() = runBlocking {
        var seenTool: String? = null
        val opts = options(
            "permission",
            ClaudeAgentOptions(
                canUseTool = { tool, input, ctx ->
                    seenTool = tool
                    assertEquals("tu1", ctx.toolUseId)
                    assertEquals("ls", input["command"]!!.jsonPrimitive.content)
                    PermissionResult.Allow(updatedInput = buildJsonObject { put("command", "ls -la") })
                },
            ),
        )
        val messages = query("go", opts).toList()
        assertEquals("Bash", seenTool)
        val text = messages.filterIsInstance<AssistantMessage>().single().text
        assertEquals("""perm:{"behavior": "allow", "updatedInput": {"command": "ls -la"}}""", text)
    }

    @Test
    fun permissionCallbackDenies() = runBlocking {
        val opts = options(
            "permission",
            ClaudeAgentOptions(canUseTool = { _, _, _ -> PermissionResult.Deny("no shell", interrupt = true) }),
        )
        val text = query("go", opts).toList().filterIsInstance<AssistantMessage>().single().text
        assertEquals("""perm:{"behavior": "deny", "interrupt": true, "message": "no shell"}""", text)
    }

    @Test
    fun permissionCallbackAddsStdioPromptTool() = runBlocking {
        val opts = options("basic", ClaudeAgentOptions(canUseTool = { _, _, _ -> PermissionResult.Allow() }))
        val system = query("x", opts).toList().filterIsInstance<SystemMessage>().single()
        val argv = system.data["argv"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals("stdio", argv[argv.indexOf("--permission-prompt-tool") + 1])
    }

    @Test
    fun hookCallbackIsInvokedAndRegistered() = runBlocking {
        var seen: JsonObject? = null
        val opts = options(
            "hook",
            ClaudeAgentOptions(
                hooks = mapOf(
                    HookEvent.PRE_TOOL_USE to listOf(
                        HookMatcher(matcher = "Bash", hooks = listOf({ input, toolUseId ->
                            seen = input
                            assertEquals("tu2", toolUseId)
                            buildJsonObject { put("continue", true) }
                        })),
                    ),
                ),
            ),
        )
        val text = query("go", opts).toList().filterIsInstance<AssistantMessage>().single().text
        assertEquals("Bash", seen!!["tool_name"]!!.jsonPrimitive.content)
        assertEquals("""hook:{"continue": true}""", text)
    }

    @Test
    fun inProcessMcpToolsRoundTrip() = runBlocking {
        val server = sdkMcpServer("calc") {
            tool("add", "Add two numbers", "a" to "number", "b" to "number") { args ->
                val sum = args["a"]!!.jsonPrimitive.content.toInt() + args["b"]!!.jsonPrimitive.content.toInt()
                ToolResult.text(sum.toString())
            }
            tool("boom", "Always fails", objectSchema()) { error("kaput") }
        }
        val opts = options("mcp", ClaudeAgentOptions(mcpServers = mapOf("calc" to McpServerConfig.Sdk(server))))
        val messages = query("go", opts).toList()
        val system = messages.filterIsInstance<SystemMessage>().single()
        val argv = system.data["argv"]!!.jsonArray.map { it.jsonPrimitive.content }
        val config = kotlinx.serialization.json.Json.parseToJsonElement(argv[argv.indexOf("--mcp-config") + 1]).jsonObject
        assertEquals("sdk", config["mcpServers"]!!.jsonObject["calc"]!!.jsonObject["type"]!!.jsonPrimitive.content)
        val text = messages.filterIsInstance<AssistantMessage>().single().text.removePrefix("mcp:")
        val replies = kotlinx.serialization.json.Json.parseToJsonElement(text).jsonArray
        assertEquals("calc", replies[0].jsonObject["result"]!!.jsonObject["serverInfo"]!!.jsonObject["name"]!!.jsonPrimitive.content)
        val tools = replies[1].jsonObject["result"]!!.jsonObject["tools"]!!.jsonArray
        assertEquals(listOf("add", "boom"), tools.map { it.jsonObject["name"]!!.jsonPrimitive.content })
        val call = replies[2].jsonObject["result"]!!.jsonObject
        assertEquals("5", call["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
        val failed = replies[3].jsonObject["result"]!!.jsonObject
        assertEquals(JsonPrimitive(true), failed["isError"])
        assertEquals("kaput", failed["content"]!!.jsonArray[0].jsonObject["text"]!!.jsonPrimitive.content)
        assertEquals(JsonObject(emptyMap()), replies[4].jsonObject["result"])
    }

    @Test
    fun clientRunsMultipleTurnsAndControlRequests() = runBlocking {
        ClaudeClient(options("basic")).use { client ->
            client.connect()
            client.query("one")
            val first = client.receiveResponse().toList()
            assertEquals("echo:one", first.filterIsInstance<AssistantMessage>().single { it.text.startsWith("echo") }.text)
            client.query("two")
            val second = client.receiveResponse().toList()
            assertEquals("echo:two", second.filterIsInstance<AssistantMessage>().single().text)
            client.setPermissionMode(PermissionMode.PLAN)
            client.interrupt()
            client.setModel("m2")
            client.query("three")
            val third = client.receiveResponse().toList().filterIsInstance<AssistantMessage>().map { it.text }
            assertEquals(listOf("control:set_permission_mode:plan", "control:interrupt:", "control:set_model:m2", "echo:three"), third)
            client.disconnect()
        }
    }

    @Test
    fun nonZeroExitSurfacesStderr() {
        val failure = assertFailsWith<CliProcessException> {
            runBlocking { query("x", options("crash")).toList() }
        }
        assertEquals(3, failure.exitCode)
        assertTrue("boom" in failure.stderr)
    }

    @Test
    fun missingCliIsReported() {
        assertFailsWith<CliNotFoundException> {
            runBlocking { query("x", ClaudeAgentOptions(cliPath = Path.of("/nonexistent/claude"))).toList() }
        }
    }

    @Test
    fun parserHandlesUnknownTypesAndBlocks() {
        val parsed = MessageParser.parse(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"type":"assistant","message":{"model":"m","content":[{"type":"thinking","thinking":"t","signature":"s"},{"type":"tool_use","id":"1","name":"Read","input":{"p":1}},{"type":"weird"}]}}""",
            ).jsonObject,
        )
        val blocks = assertIs<AssistantMessage>(parsed).content
        assertIs<ThinkingBlock>(blocks[0])
        assertEquals("Read", assertIs<ToolUseBlock>(blocks[1]).name)
        assertIs<UnknownBlock>(blocks[2])
        assertIs<UnknownMessage>(MessageParser.parse(kotlinx.serialization.json.Json.parseToJsonElement("""{"type":"zzz"}""").jsonObject))
    }
}
