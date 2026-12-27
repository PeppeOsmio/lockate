package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.exceptions.AGMemberUnauthorizedException
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.InvalidApiKeyException
import com.peppeosmio.lockate.exceptions.LocalAGNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGMemberNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlinx.serialization.SerializationException

data class ErrorInfo(val title: UiText, val body: UiText, val exception: Throwable?) {

    val isConnectionError: Boolean
        get() =
            exception is ConnectException ||
                exception is NoRouteToHostException ||
                exception is UnknownHostException

    companion object {
        fun fromException(e: Throwable): ErrorInfo =
            when (e) {
                is RemoteAGNotFoundException ->
                    of(R.string.error_group_not_found, R.string.error_group_not_found_body, e)
                is RemoteAGMemberNotFoundException ->
                    of(R.string.error_member_not_found, R.string.error_member_not_found_body, e)
                is LocalAGNotFoundException ->
                    of(
                        R.string.error_local_group_not_found,
                        R.string.error_local_group_not_found_body,
                        e,
                    )
                is ConnectException,
                is NoRouteToHostException,
                is UnknownHostException ->
                    of(R.string.error_connection, R.string.error_connection_body, e)
                is SerializationException ->
                    ErrorInfo(
                        UiText.Res(R.string.error_invalid_response),
                        UiText.Raw(e.message ?: ""),
                        e,
                    )
                is InvalidApiKeyException ->
                    of(R.string.error_invalid_api_key, R.string.error_invalid_api_key_body, e)
                is AGMemberUnauthorizedException ->
                    of(R.string.error_not_member, R.string.error_not_member_body, e)
                is APIException ->
                    ErrorInfo(
                        UiText.Res(R.string.error_server),
                        UiText.Raw("${e.statusCode}: \"${e.body}\""),
                        e,
                    )
                else ->
                    ErrorInfo(
                        e::class.simpleName?.let { UiText.Raw(it) }
                            ?: UiText.Res(R.string.error_unknown),
                        e.message?.let { UiText.Raw(it) } ?: UiText.Res(R.string.error_no_details),
                        e,
                    )
            }

        private fun of(title: Int, body: Int, e: Throwable) =
            ErrorInfo(UiText.Res(title), UiText.Res(body), e)
    }
}
