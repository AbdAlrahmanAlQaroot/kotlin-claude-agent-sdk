package io.github.abdalrahmanalqaroot.claudeagent

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

internal class SubprocessTransport(
    private val options: ClaudeAgentOptions,
    private val scope: CoroutineScope,
) {
    private val output = Channel<JsonObject>(Channel.UNLIMITED)
    private val writeLock = Mutex()
    private val closing = AtomicBoolean(false)
    private val stderrTail = ArrayDeque<String>()
    private var process: Process? = null
    private var writer: BufferedWriter? = null

    val incoming: ReceiveChannel<JsonObject> get() = output

    suspend fun connect() = withContext(Dispatchers.IO) {
        val cli = CliCommand.locate(options)
        val command = CliCommand.build(cli, options)
        val builder = ProcessBuilder(command)
        options.cwd?.let { builder.directory(it.toFile()) }
        val env = builder.environment()
        env["CLAUDE_CODE_ENTRYPOINT"] = env["CLAUDE_CODE_ENTRYPOINT"] ?: "sdk-kt"
        env["CLAUDE_AGENT_SDK_VERSION"] = SDK_VERSION
        env.putAll(options.env)
        val started = try {
            builder.start()
        } catch (e: IOException) {
            throw CliConnectionException("Failed to start Claude Code CLI at $cli: ${e.message}", e)
        }
        process = started
        writer = BufferedWriter(OutputStreamWriter(started.outputStream, Charsets.UTF_8))
        scope.launch(Dispatchers.IO) { drainStderr(started) }
        scope.launch(Dispatchers.IO) { readStdout(started) }
    }

    private fun drainStderr(started: Process) {
        BufferedReader(InputStreamReader(started.errorStream, Charsets.UTF_8)).useLines { lines ->
            lines.forEach { line ->
                synchronized(stderrTail) {
                    stderrTail.addLast(line)
                    if (stderrTail.size > 50) stderrTail.removeFirst()
                }
                options.onStderr?.invoke(line)
            }
        }
    }

    private fun readStdout(started: Process) {
        try {
            BufferedReader(InputStreamReader(started.inputStream, Charsets.UTF_8)).useLines { lines ->
                lines.forEach { line ->
                    val trimmed = line.trim()
                    if (trimmed.startsWith("{")) {
                        val parsed = try {
                            Json.parseToJsonElement(trimmed) as? JsonObject
                        } catch (_: Exception) {
                            null
                        }
                        if (parsed != null) output.trySend(parsed)
                    }
                }
            }
            val exit = started.waitFor()
            if (exit != 0 && !closing.get()) {
                val tail = synchronized(stderrTail) { stderrTail.joinToString("\n") }
                output.close(CliProcessException(exit, tail))
            } else {
                output.close()
            }
        } catch (e: Exception) {
            output.close(if (closing.get()) null else CliConnectionException("Failed reading CLI output: ${e.message}", e))
        }
    }

    suspend fun write(line: String) {
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                val w = writer ?: throw CliConnectionException("Transport is not connected")
                try {
                    w.write(line)
                    w.write("\n")
                    w.flush()
                } catch (e: IOException) {
                    throw CliConnectionException("Failed writing to CLI: ${e.message}", e)
                }
            }
        }
    }

    suspend fun endInput() {
        writeLock.withLock {
            withContext(Dispatchers.IO) {
                try {
                    writer?.close()
                } catch (_: IOException) {
                }
                writer = null
            }
        }
    }

    suspend fun close(graceMillis: Long) = withContext(Dispatchers.IO) {
        closing.set(true)
        endInput()
        val p = process ?: return@withContext
        if (graceMillis > 0 && p.waitFor(graceMillis, TimeUnit.MILLISECONDS)) return@withContext
        p.destroy()
        if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
    }

    fun kill() {
        closing.set(true)
        process?.destroyForcibly()
    }

    internal companion object {
        const val SDK_VERSION: String = "0.1.0"
    }
}
