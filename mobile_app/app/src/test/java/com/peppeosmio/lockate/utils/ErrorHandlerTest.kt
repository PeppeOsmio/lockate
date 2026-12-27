package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.exceptions.AGMemberNotAdminException
import com.peppeosmio.lockate.exceptions.AGMemberUnauthorizedException
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.InvalidApiKeyException
import com.peppeosmio.lockate.exceptions.LocalAGNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGMemberNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.exceptions.UnauthorizedException
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import java.net.ConnectException
import java.net.NoRouteToHostException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.SerializationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.fail
import org.junit.Test

class ErrorHandlerTest {

    private suspend fun mockResponse(
        body: String,
        status: HttpStatusCode,
        contentType: String = "application/json",
    ): HttpResponse {
        val mockEngine = MockEngine {
            respond(
                content = body,
                status = status,
                headers = headersOf(HttpHeaders.ContentType, contentType),
            )
        }
        val client =
            HttpClient(mockEngine) {
                install(ContentNegotiation) { json() }
            }
        return client.get("http://test")
    }

    // handleNotFound

    @Test
    fun `handleNotFound for a member that isn't in the group throws RemoteAGMemberNotFoundException`() =
        runTest {
            val response =
                mockResponse("""{"error":"ag_member_not_found"}""", HttpStatusCode.NotFound)

            assertThrows(RemoteAGMemberNotFoundException::class.java) {
                kotlinx.coroutines.runBlocking { ErrorHandler.handleNotFound(response) }
            }
        }

    @Test
    fun `handleNotFound for a group that is gone throws RemoteAGNotFoundException`() = runTest {
        val gone = mockResponse("""{"error":"ag_not_found"}""", HttpStatusCode.NotFound)

        assertThrows(RemoteAGNotFoundException::class.java) {
            kotlinx.coroutines.runBlocking { ErrorHandler.handleNotFound(gone) }
        }
    }

    // failureOf

    @Test
    fun `a 404, 401 or 403 that isn't Lockate's own doesn't say that the group is gone`() =
        runTest {
            val statuses =
                listOf(
                    HttpStatusCode.NotFound,
                    HttpStatusCode.Unauthorized,
                    HttpStatusCode.Forbidden,
                )
            val bodies =
                listOf(
                    "404 page not found" to "text/plain",
                    "<html>Lockate is off</html>" to "text/html",
                    "" to "text/plain",
                    "not json" to "application/json",
                    "{}" to "application/json",
                )

            for (status in statuses) {
                for ((body, contentType) in bodies) {
                    val failure = ErrorHandler.failureOf(mockResponse(body, status, contentType))

                    assertEquals(APIException::class, failure::class)
                    assertEquals(status.value, (failure as APIException).statusCode)
                    assertEquals(body, failure.body)
                }
            }
        }

    @Test
    fun `a 404 for an endpoint the server doesn't have doesn't say that the group is gone`() =
        runTest {
            val response = mockResponse("""{"error":"not_found"}""", HttpStatusCode.NotFound)

            assertEquals(APIException::class, ErrorHandler.failureOf(response)::class)
        }

    @Test
    fun `Lockate's own answers say that the group is gone or that we were removed`() = runTest {
        val gone = mockResponse("""{"error":"ag_not_found"}""", HttpStatusCode.NotFound)
        val removed = mockResponse("""{"error":"unauthorized"}""", HttpStatusCode.Unauthorized)
        val badKey = mockResponse("""{"error":"invalid_api_key"}""", HttpStatusCode.Unauthorized)

        assertEquals(RemoteAGNotFoundException::class, ErrorHandler.failureOf(gone)::class)
        assertEquals(UnauthorizedException::class, ErrorHandler.failureOf(removed)::class)
        assertEquals(InvalidApiKeyException::class, ErrorHandler.failureOf(badKey)::class)
    }

    // handleUnauthorized

    @Test
    fun `handleUnauthorized with invalid_api_key error throws InvalidApiKeyException`() = runTest {
        val response = mockResponse("""{"error":"invalid_api_key"}""", HttpStatusCode.Unauthorized)

        try {
            ErrorHandler.handleUnauthorized(response)
            fail("Expected InvalidApiKeyException")
        } catch (e: InvalidApiKeyException) {
            // expected
        }
    }

    @Test
    fun `handleUnauthorized with missing_api_key error throws InvalidApiKeyException`() = runTest {
        val response = mockResponse("""{"error":"missing_api_key"}""", HttpStatusCode.Unauthorized)

        try {
            ErrorHandler.handleUnauthorized(response)
            fail("Expected InvalidApiKeyException")
        } catch (e: InvalidApiKeyException) {
            // expected
        }
    }

    @Test
    fun `handleUnauthorized with another error string throws UnauthorizedException`() = runTest {
        val response = mockResponse("""{"error":"something_else"}""", HttpStatusCode.Unauthorized)

        try {
            ErrorHandler.handleUnauthorized(response)
            fail("Expected UnauthorizedException")
        } catch (e: UnauthorizedException) {
            // expected
        }
    }

    @Test
    fun `handleUnauthorized with ag_member_not_admin error throws AGMemberNotAdminException`() =
        runTest {
            val response =
                mockResponse("""{"error":"ag_member_not_admin"}""", HttpStatusCode.Forbidden)

            try {
                ErrorHandler.handleUnauthorized(response)
                fail("Expected AGMemberNotAdminException")
            } catch (e: AGMemberNotAdminException) {
                // expected
            }
        }

    // handleGeneric

    @Test
    fun `handleGeneric with a valid JSON body throws APIException with status and body`() =
        runTest {
            val response = mockResponse("""{"error":"boom"}""", HttpStatusCode.InternalServerError)

            try {
                ErrorHandler.handleGeneric(response)
                fail("Expected APIException")
            } catch (e: APIException) {
                assertEquals(500, e.statusCode)
                assertEquals("boom", e.body)
            }
        }

    @Test
    fun `handleGeneric with a body that isn't an error code throws APIException with the text`() =
        runTest {
            val bodies =
                listOf(
                    """{"error":null}""" to "application/json",
                    "{}" to "application/json",
                    "not json" to "application/json",
                    "Bad Gateway" to "text/plain",
                )

            bodies.forEach { (body, contentType) ->
                val response = mockResponse(body, HttpStatusCode.BadGateway, contentType)
                try {
                    ErrorHandler.handleGeneric(response)
                    fail("Expected APIException for $body")
                } catch (e: APIException) {
                    assertEquals(502, e.statusCode)
                    assertEquals(body, e.body)
                }
            }
        }

    // runAndHandleException

    @Test
    fun `runAndHandleException on success returns the value with no errorInfo`() = runTest {
        val result = ErrorHandler.runAndHandleException { "ok" }

        assertEquals("ok", result.value)
        assertEquals(null, result.errorInfo)
    }

    @Test
    fun `runAndHandleException maps RemoteAGNotFoundException to the matching ErrorInfo`() =
        runTest {
            val exception = RemoteAGNotFoundException()

            val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

            assertEquals(
                ErrorInfo(
                    UiText.Res(R.string.error_group_not_found),
                    UiText.Res(R.string.error_group_not_found_body),
                    exception,
                ),
                result.errorInfo,
            )
        }

    @Test
    fun `runAndHandleException maps LocalAGNotFoundException to the matching ErrorInfo`() =
        runTest {
            val exception = LocalAGNotFoundException()

            val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

            assertEquals(
                ErrorInfo(
                    UiText.Res(R.string.error_local_group_not_found),
                    UiText.Res(R.string.error_local_group_not_found_body),
                    exception,
                ),
                result.errorInfo,
            )
        }

    @Test
    fun `runAndHandleException maps ConnectException to the connect ErrorInfo`() = runTest {
        val exception = ConnectException("boom")

        val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

        assertEquals(
            ErrorInfo(
                UiText.Res(R.string.error_connection),
                UiText.Res(R.string.error_connection_body),
                exception,
            ),
            result.errorInfo,
        )
    }

    @Test
    fun `runAndHandleException maps NoRouteToHostException to the connect ErrorInfo`() = runTest {
        val exception = NoRouteToHostException("boom")

        val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

        assertEquals(
            ErrorInfo(
                UiText.Res(R.string.error_connection),
                UiText.Res(R.string.error_connection_body),
                exception,
            ),
            result.errorInfo,
        )
    }

    @Test
    fun `runAndHandleException maps SerializationException to the matching ErrorInfo`() = runTest {
        val exception = SerializationException("boom")

        val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

        assertEquals(
            ErrorInfo(UiText.Res(R.string.error_invalid_response), UiText.Raw("boom"), exception),
            result.errorInfo,
        )
    }

    @Test
    fun `runAndHandleException maps InvalidApiKeyException to the matching ErrorInfo`() = runTest {
        val exception = InvalidApiKeyException()

        val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

        assertEquals(
            ErrorInfo(
                UiText.Res(R.string.error_invalid_api_key),
                UiText.Res(R.string.error_invalid_api_key_body),
                exception,
            ),
            result.errorInfo,
        )
    }

    @Test
    fun `runAndHandleException maps AGMemberUnauthorizedException to the matching ErrorInfo`() =
        runTest {
            val exception = AGMemberUnauthorizedException()

            val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

            assertEquals(
                ErrorInfo(
                    UiText.Res(R.string.error_not_member),
                    UiText.Res(R.string.error_not_member_body),
                    exception,
                ),
                result.errorInfo,
            )
        }

    @Test
    fun `runAndHandleException maps APIException to the matching ErrorInfo`() = runTest {
        val exception = APIException(statusCode = 500, body = "boom")

        val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

        assertEquals(
            ErrorInfo(UiText.Res(R.string.error_server), UiText.Raw("500: \"boom\""), exception),
            result.errorInfo,
        )
    }

    @Test
    fun `runAndHandleException maps a generic exception to the generic ErrorInfo`() = runTest {
        val exception = IllegalStateException("boom")

        val result = ErrorHandler.runAndHandleException<Unit> { throw exception }

        assertEquals(
            ErrorInfo(UiText.Raw("IllegalStateException"), UiText.Raw("boom"), exception),
            result.errorInfo,
        )
    }

    @Test
    fun `runAndHandleException lets a non-null customHandler short-circuit the standard mapping`() =
        runTest {
            val exception = IllegalStateException("boom")
            val customErrorInfo =
                ErrorInfo(UiText.Raw("custom"), UiText.Raw("custom body"), exception)

            val result =
                ErrorHandler.runAndHandleException<Unit>(customHandler = { customErrorInfo }) {
                    throw exception
                }

            assertEquals(customErrorInfo, result.errorInfo)
        }

    @Test
    fun `runAndHandleException with a customHandler returning null yields a null errorInfo`() =
        runTest {
            // NB: despite the KDoc's description ("re-throws e to let it propagate and be handled
            // by the other default handlers"), the implementation always returns immediately with
            // customHandler(e) as errorInfo when customHandler is non-null - it does not fall
            // through to the standard `when` mapping if customHandler returns null. A customHandler
            // must rethrow internally (not return null) to defer to the standard mapping. This
            // documents current behavior, not something this test suite fixes.
            val exception = RemoteAGNotFoundException()

            val result =
                ErrorHandler.runAndHandleException<Unit>(customHandler = { null }) {
                    throw exception
                }

            assertNull(result.errorInfo)
        }

    @Test
    fun `runAndHandleException customHandler that rethrows defers to the standard mapping`() =
        runTest {
            val exception = RemoteAGNotFoundException()

            val result =
                ErrorHandler.runAndHandleException<Unit>(customHandler = { throw it }) {
                    throw exception
                }

            assertEquals(
                ErrorInfo(
                    UiText.Res(R.string.error_group_not_found),
                    UiText.Res(R.string.error_group_not_found_body),
                    exception,
                ),
                result.errorInfo,
            )
        }
}
