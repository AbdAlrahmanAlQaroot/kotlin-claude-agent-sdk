package io.github.abdalrahmanalqaroot.claudeagent.spring

import io.github.abdalrahmanalqaroot.claudeagent.AssistantMessage
import io.github.abdalrahmanalqaroot.claudeagent.ClaudeAgentOptions
import io.github.abdalrahmanalqaroot.claudeagent.McpServerConfig
import io.github.abdalrahmanalqaroot.claudeagent.PermissionMode
import io.github.abdalrahmanalqaroot.claudeagent.SdkMcpServer
import io.github.abdalrahmanalqaroot.claudeagent.SystemPrompt
import io.github.abdalrahmanalqaroot.claudeagent.sdkMcpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.springframework.boot.autoconfigure.AutoConfigurations
import org.springframework.boot.test.context.runner.ApplicationContextRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClaudeAgentAutoConfigurationTest {
    private val runner = ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(ClaudeAgentAutoConfiguration::class.java))

    @Configuration(proxyBeanMethods = false)
    class ServerConfig {
        @Bean
        fun calc(): SdkMcpServer = sdkMcpServer("calc") {}

        @Bean
        fun customizer(): ClaudeAgentOptionsCustomizer = ClaudeAgentOptionsCustomizer { it.copy(maxTurns = 9) }
    }

    @Test
    fun bindsPropertiesIntoOptions() {
        runner.withPropertyValues(
            "claude.agent.model=m1",
            "claude.agent.system-prompt=be brief",
            "claude.agent.allowed-tools=Read,Grep",
            "claude.agent.permission-mode=ACCEPT_EDITS",
            "claude.agent.max-turns=4",
            "claude.agent.max-budget-usd=1.5",
            "claude.agent.initialize-timeout=30s",
        ).run { context ->
            val options = context.getBean(ClaudeAgentOptions::class.java)
            assertEquals("m1", options.model)
            assertEquals(SystemPrompt.Text("be brief"), options.systemPrompt)
            assertEquals(listOf("Read", "Grep"), options.allowedTools)
            assertEquals(PermissionMode.ACCEPT_EDITS, options.permissionMode)
            assertEquals(4, options.maxTurns)
            assertEquals(1.5, options.maxBudgetUsd)
            assertEquals(30, options.initializeTimeout.inWholeSeconds)
            assertSame(options, context.getBean(ClaudeClientFactory::class.java).options)
        }
    }

    @Test
    fun collectsMcpServersAndCustomizers() {
        runner.withUserConfiguration(ServerConfig::class.java).run { context ->
            val options = context.getBean(ClaudeAgentOptions::class.java)
            assertIs<McpServerConfig.Sdk>(options.mcpServers["calc"])
            assertEquals(9, options.maxTurns)
        }
    }

    @Test
    fun disabledRegistersNothing() {
        runner.withPropertyValues("claude.agent.enabled=false").run { context ->
            assertTrue(context.getBeansOfType(ClaudeClientFactory::class.java).isEmpty())
        }
    }

    @Test
    fun userOptionsBeanWins() {
        val custom = ClaudeAgentOptions(model = "mine")
        runner.withBean(ClaudeAgentOptions::class.java, { custom }).run { context ->
            assertSame(custom, context.getBean(ClaudeAgentOptions::class.java))
        }
    }

    @Test
    fun factoryQueriesThroughFakeCli() {
        val fake = Path.of("../src/test/resources/fake_claude.py").toAbsolutePath().normalize()
        runner.withPropertyValues(
            "claude.agent.cli-path=$fake",
            "claude.agent.env.FAKE_SCENARIO=basic",
        ).run { context ->
            val factory = context.getBean(ClaudeClientFactory::class.java)
            val text = runBlocking { factory.query("hello").toList() }.filterIsInstance<AssistantMessage>().single().text
            assertEquals("echo:hello", text)
            assertEquals("done", runBlocking { factory.ask("again") }.result)
        }
    }
}
