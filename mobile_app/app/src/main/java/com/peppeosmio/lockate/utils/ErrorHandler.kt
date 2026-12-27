package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.data.anonymous_group.remote.ErrorResponseDto
import com.peppeosmio.lockate.exceptions.AGMemberNotAdminException
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.InvalidApiKeyException
import com.peppeosmio.lockate.exceptions.RemoteAGMemberNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.exceptions.UnauthorizedException
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import kotlin.coroutines.cancellation.CancellationException

/**
 * The code of an error response, `{"error":"<code>"}`, or null when its body is anything else: a
 * proxy's page while the server restarts, another JSON, nothing
 */
suspend fun HttpResponse.errorCode(): String? =
    try {
        body<ErrorResponseDto>().error
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

/**
 * What an error response means. A reverse proxy can answer for a server that is off, often with a
 * 404 too, so only the server's own error codes say that a group is gone or that we were removed
 * from it: any other answer is an [APIException], a server that can't be used now.
 */
object ErrorHandler {
    @Throws(
        InvalidApiKeyException::class,
        AGMemberNotAdminException::class,
        UnauthorizedException::class,
        APIException::class,
    )
    suspend fun handleUnauthorized(response: HttpResponse): Nothing =
        when (response.errorCode()) {
            "invalid_api_key",
            "missing_api_key" -> throw InvalidApiKeyException()
            "ag_member_not_admin" -> throw AGMemberNotAdminException()
            null -> handleGeneric(response)
            else -> throw UnauthorizedException()
        }

    /**
     * A 404 from a group's endpoint: the member asked about isn't in the group, or the group itself
     * is gone
     */
    @Throws(
        RemoteAGMemberNotFoundException::class,
        RemoteAGNotFoundException::class,
        APIException::class,
    )
    suspend fun handleNotFound(response: HttpResponse): Nothing =
        when (response.errorCode()) {
            "ag_member_not_found" -> throw RemoteAGMemberNotFoundException()
            "ag_not_found" -> throw RemoteAGNotFoundException()
            else -> handleGeneric(response)
        }

    @Throws(APIException::class)
    suspend fun handleGeneric(response: HttpResponse): Nothing =
        throw APIException(
            statusCode = response.status.value,
            body = response.errorCode() ?: response.bodyAsText(),
        )

    /** The exception that says what an error response means */
    suspend fun failureOf(response: HttpResponse): Exception =
        try {
            when (response.status.value) {
                401,
                403 -> handleUnauthorized(response)
                404 -> handleNotFound(response)
                else -> handleGeneric(response)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            e
        }

    /**
     * @param customHandler: a function that returns an `ErrorInfo` for the exceptions it must
     *   handle and re-throws `e` to let it propagate and be handled by the other default handlers
     */
    suspend fun <T> runAndHandleException(
        customHandler: ((e: Throwable) -> ErrorInfo?)? = null,
        callback: suspend () -> T,
    ): ResultWithError<T> {
        try {
            try {
                return ResultWithError(value = callback(), errorInfo = null)
            } catch (e: Exception) {
                if (customHandler != null) {
                    return ResultWithError(value = null, errorInfo = customHandler(e))
                }
                throw e
            }
        } catch (e: Throwable) {
            val errorInfo = ErrorInfo.fromException(e)
            // Only exceptions ErrorInfo doesn't know get a raw title: those are bugs
            if (errorInfo.title is UiText.Raw) e.printStackTrace()
            return ResultWithError(value = null, errorInfo = errorInfo)
        }
    }
}
