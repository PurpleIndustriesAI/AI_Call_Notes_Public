package com.purpleindustries.aicallnotes

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/** A web server for tests. It stands in for OpenAI and for the file host. */
class TinyServer(private val answer: (Request) -> Answer) : Closeable {
    data class Request(val method: String, val target: String, val headers: Map<String, String>, val body: String)
    class Answer(val code: Int, val body: ByteArray, val headers: Map<String, String> = emptyMap()) {
        constructor(code: Int, body: String) : this(code, body.toByteArray())
    }

    val requests = CopyOnWriteArrayList<Request>()
    private val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    val address = "http://127.0.0.1:${server.localPort}"

    init {
        thread(isDaemon = true) {
            while (!server.isClosed) runCatching {
                server.accept().use { socket ->
                    val input = socket.getInputStream().buffered()
                    fun line(): String = buildString { while (true) { val c = input.read(); if (c < 0 || c == 10) break; if (c != 13) append(c.toChar()) } }
                    val first = line().split(' ')
                    val headers = generateSequence { line().ifEmpty { null } }.associate { it.substringBefore(':').lowercase() to it.substringAfter(':').trim() }
                    val body = ByteArray(headers["content-length"]?.toInt() ?: 0).also { java.io.DataInputStream(input).readFully(it) }.decodeToString()
                    val request = Request(first[0], first[1], headers, body)
                    requests += request
                    val reply = answer(request)
                    val extra = reply.headers.entries.joinToString("") { "${it.key}: ${it.value}\r\n" }
                    socket.getOutputStream().apply {
                        write("HTTP/1.1 ${reply.code} X\r\nContent-Length: ${reply.body.size}\r\nConnection: close\r\n$extra\r\n".toByteArray())
                        write(reply.body)
                        flush()
                    }
                }
            }
        }
    }

    override fun close() = server.close()
}
