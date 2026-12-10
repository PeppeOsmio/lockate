package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.data.anonymous_group.remote.ErrorResponseDto
import com.peppeosmio.lockate.exceptions.AGMemberNotAdminException
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.InvalidApiKeyException
import com.peppeosmio.lockate.exceptions.RemoteAGMemberNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.exceptions.UnauthorizedException
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.serialization.JsonConvertException
import kotlinx.serialization.SerializationException

object ErrorHandler {
    @Throws(
        InvalidApiKeyException::class,
        AGMemberNotAdminException::class,
        UnauthorizedException::class,
    )
    suspend fun handleUnauthorized(response: HttpResponse) {
        try {
            val errorResponseBody = response.body<ErrorResponseDto>()
            if (
                errorResponseBody.error == "invalid_api_key" ||
                    errorResponseBody.error == "missing_api_key"
            ) {
                throw InvalidApiKeyException()
            } else if (errorResponseBody.error == "ag_member_not_admin") {
                throw AGMemberNotAdminException()
            } else {
                throw UnauthorizedException()
            }
        } catch (e: SerializationException) {
            throw UnauthorizedException()
        }
    }

    /**
     * A 404 from a group's endpoint: the member asked about isn't in the group, or the group itself
     * is gone
     */
    @Throws(RemoteAGMemberNotFoundException::class, RemoteAGNotFoundException::class)
    suspend fun handleNotFound(response: HttpResponse): Nothing {
        val error =
            try {
                response.body<ErrorResponseDto>().error
            } catch (e: SerializationException) {
                null
            } catch (e: JsonConvertException) {
                null
            } catch (e: NoTransformationFoundException) {
                null
            }
        if (error == "ag_member_not_found") throw RemoteAGMemberNotFoundException()
        throw RemoteAGNotFoundException()
    }

    @Throws(APIException::class)
    suspend fun handleGeneric(response: HttpResponse) {
        var body: String
        try {
            val errorResponseBody = response.body<ErrorResponseDto>()
            body = errorResponseBody.error
        } catch (e: SerializationException) {
            body = response.bodyAsText()
        }
        throw APIException(
            statusCode = response.status.value,
            body = body,
        )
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
