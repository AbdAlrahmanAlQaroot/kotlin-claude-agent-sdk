package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RecordedStreamTest {
    private val messages = javaClass.getResourceAsStream("/real_stream_haiku.jsonl")!!
        .bufferedReader().readLines().filter { it.isNotBlank() }
        .map { MessageParser.parse(Json.parseToJsonElement(it).jsonObject) }

    @Test
    fun everyRecordedLineParsesToATypedMessage() {
        assertEquals(7, messages.size)
        assertTrue(messages.none { it is UnknownMessage })
    }

    @Test
    fun systemMessagesCarrySubtypeAndSession() {
        val systems = messages.filterIsInstance<SystemMessage>()
        assertEquals(listOf("hook_started", "hook_response", "init", "ui_status"), systems.map { it.subtype })
        systems.forEach { assertEquals("00000000-0000-4000-8000-000000000001", it.sessionId) }
        assertEquals("claude-haiku-5-5", systems.single { it.subtype == "init" }.data.string("model"))
    }

    @Test
    fun rateLimitEventExposesWindowUtilization() {
        val event = messages.filterIsInstance<RateLimitEvent>().single()
        assertEquals("allowed", event.status)
        assertEquals("five_hour", event.rateLimitType)
        assertEquals(0.1, event.utilization)
        assertNotNull(event.resetsAt)
    }

    @Test
    fun assistantAndResultFieldsMatch() {
        val assistant = messages.filterIsInstance<AssistantMessage>().single()
        assertEquals("OK", assistant.text)
        assertEquals("claude-haiku-5-5", assistant.model)
        assertNotNull(assistant.usage)
        assertNotNull(assistant.messageId)
        val result = assertIs<ResultMessage>(messages.last())
        assertEquals("success", result.subtype)
        assertEquals(false, result.isError)
        assertEquals(1, result.numTurns)
        assertEquals("OK", result.result)
        assertEquals("end_turn", result.stopReason)
        assertNotNull(result.totalCostUsd)
        assertNotNull(result.modelUsage)
        assertNotNull(result.usage)
        assertEquals(0, result.permissionDenials?.size)
    }
}
