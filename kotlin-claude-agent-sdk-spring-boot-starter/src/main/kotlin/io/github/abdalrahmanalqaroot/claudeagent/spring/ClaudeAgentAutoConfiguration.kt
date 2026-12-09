package io.github.abdalrahmanalqaroot.claudeagent.spring

import io.github.abdalrahmanalqaroot.claudeagent.ClaudeAgentOptions
import io.github.abdalrahmanalqaroot.claudeagent.McpServerConfig
import io.github.abdalrahmanalqaroot.claudeagent.SdkMcpServer
import io.github.abdalrahmanalqaroot.claudeagent.SystemPrompt
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.annotation.Bean
import kotlin.time.toKotlinDuration

@AutoConfiguration
@ConditionalOnProperty(prefix = "claude.agent", name = ["enabled"], havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(ClaudeAgentProperties::class)
public class ClaudeAgentAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public fun claudeAgentOptions(
        properties: ClaudeAgentProperties,
        servers: ObjectProvider<SdkMcpServer>,
        customizers: ObjectProvider<ClaudeAgentOptionsCustomizer>,
    ): ClaudeAgentOptions {
        val systemPrompt = when {
            properties.systemPrompt != null -> SystemPrompt.Text(properties.systemPrompt!!)
            properties.appendSystemPrompt != null -> SystemPrompt.ClaudeCode(properties.appendSystemPrompt)
            else -> null
        }
        val base = ClaudeAgentOptions(
            model = properties.model,
            fallbackModel = properties.fallbackModel,
            systemPrompt = systemPrompt,
            allowedTools = properties.allowedTools,
            disallowedTools = properties.disallowedTools,
            permissionMode = properties.permissionMode,
            maxTurns = properties.maxTurns,
            maxBudgetUsd = properties.maxBudgetUsd,
            mcpServers = servers.orderedStream().toList().associate { it.name to McpServerConfig.Sdk(it) },
            cwd = properties.cwd,
            settingSources = properties.settingSources,
            includePartialMessages = properties.includePartialMessages,
            env = properties.env,
            cliPath = properties.cliPath,
            initializeTimeout = properties.initializeTimeout.toKotlinDuration(),
            controlTimeout = properties.controlTimeout.toKotlinDuration(),
        )
        return customizers.orderedStream().toList().fold(base) { options, customizer -> customizer.customize(options) }
    }

    @Bean
    @ConditionalOnMissingBean
    public fun claudeClientFactory(options: ClaudeAgentOptions): ClaudeClientFactory = ClaudeClientFactory(options)
}
