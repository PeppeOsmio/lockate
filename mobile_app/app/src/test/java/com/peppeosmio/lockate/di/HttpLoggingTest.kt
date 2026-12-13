package com.peppeosmio.lockate.di

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HttpLoggingTest {

    @Test
    fun `the member token and the API key are not logged`() = runBlocking {
        val lines = mutableListOf<String>()
        val client =
            HttpClient(MockEngine { respondOk() }) {
                installHttpLogging(
                    object : Logger {
                        override fun log(message: String) {
                            lines.add(message)
                        }
                    }
                )
            }

        client.get("https://lockate.test/api/v1/anonymous-groups/g/locations") {
            header(HttpHeaders.Authorization, "AGMember m secret-member-token")
            header("X-API-KEY", "secret-api-key")
        }

        val log = lines.joinToString("\n")
        assertTrue(log.contains("/api/v1/anonymous-groups/g/locations"))
        assertTrue(log.contains("Authorization"))
        assertTrue(log.contains("X-API-KEY"))
        assertFalse(log.contains("secret-member-token"))
        assertFalse(log.contains("secret-api-key"))
    }
}
