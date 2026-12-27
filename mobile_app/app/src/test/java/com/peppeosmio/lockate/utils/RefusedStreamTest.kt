package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.di.installHttpLogging
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.exceptions.UnauthorizedException
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.plugins.sse.sse
import io.ktor.serialization.kotlinx.json.json
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlin.reflect.KClass
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Over a real connection: whether an error's body outlives the failed stream is up to the engine
 */
class RefusedStreamTest {

    private fun failureOfStream(status: String, contentType: String, body: String): KClass<*> {
        val server = ServerSocket(0, 1, InetAddress.getLoopbackAddress())
        thread(isDaemon = true) {
            server.accept().use { socket ->
                val request = socket.getInputStream().bufferedReader()
                while (!request.readLine().isNullOrEmpty()) continue
                val answer =
                    "HTTP/1.1 $status\r\nContent-Type: $contentType\r\n" +
                        "Content-Length: ${body.length}\r\nConnection: close\r\n\r\n$body"
                socket.getOutputStream().write(answer.toByteArray())
            }
        }
        val client =
            HttpClient(OkHttp) {
                install(SSE)
                install(HttpTimeout)
                install(ContentNegotiation) { json() }
                installHttpLogging(
                    object : Logger {
                        override fun log(message: String) = Unit
                    }
                )
            }
        return try {
            runBlocking {
                try {
                    client.sse("http://127.0.0.1:${server.localPort}/stream") {}
                    error("the stream was accepted")
                } catch (e: SSEClientException) {
                    ErrorHandler.failureOf(e.response!!)::class
                }
            }
        } finally {
            client.close()
            server.close()
        }
    }

    @Test
    fun `a stream refused by Lockate says that the group is gone or that we were removed`() {
        assertEquals(
            RemoteAGNotFoundException::class,
            failureOfStream("404 Not Found", "application/json", """{"error":"ag_not_found"}"""),
        )
        assertEquals(
            UnauthorizedException::class,
            failureOfStream("401 Unauthorized", "application/json", """{"error":"unauthorized"}"""),
        )
    }

    @Test
    fun `a stream refused by a proxy is a server error`() {
        assertEquals(
            APIException::class,
            failureOfStream("404 Not Found", "text/plain", "404 page not found"),
        )
    }
}
