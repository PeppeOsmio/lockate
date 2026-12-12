package com.peppeosmio.lockate.ui.screens.history

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.exceptions.AGMemberUnauthorizedException
import com.peppeosmio.lockate.exceptions.LocalAGNotFoundException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.utils.ErrorInfo
import com.peppeosmio.lockate.utils.UiText

/** What the time sheet says when the history can't load, and whether trying again can help */
data class HistoryLoadError(val text: UiText, val canRetry: Boolean)

fun historyLoadError(e: Throwable): HistoryLoadError {
    val info = ErrorInfo.fromException(e)
    return when {
        info.isConnectionError ->
            HistoryLoadError(UiText.Res(R.string.history_error_reach), canRetry = true)
        e is AGMemberUnauthorizedException ||
            e is RemoteAGNotFoundException ||
            e is LocalAGNotFoundException -> HistoryLoadError(info.title, canRetry = false)
        else -> HistoryLoadError(UiText.Res(R.string.history_load_error), canRetry = true)
    }
}
