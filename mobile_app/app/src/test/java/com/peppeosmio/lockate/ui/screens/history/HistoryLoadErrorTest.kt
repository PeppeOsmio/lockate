package com.peppeosmio.lockate.ui.screens.history

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.exceptions.AGMemberUnauthorizedException
import com.peppeosmio.lockate.exceptions.APIException
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import com.peppeosmio.lockate.utils.UiText
import java.net.ConnectException
import org.junit.Assert.assertEquals
import org.junit.Test

class HistoryLoadErrorTest {
    @Test
    fun `an unreachable server says so and can be retried`() {
        assertEquals(
            HistoryLoadError(UiText.Res(R.string.history_error_reach), canRetry = true),
            historyLoadError(ConnectException()),
        )
    }

    @Test
    fun `a server error says the history can't load and can be retried`() {
        assertEquals(
            HistoryLoadError(UiText.Res(R.string.history_load_error), canRetry = true),
            historyLoadError(APIException(500, "")),
        )
    }

    @Test
    fun `a removed member is told so, with nothing to retry`() {
        assertEquals(
            HistoryLoadError(UiText.Res(R.string.error_not_member), canRetry = false),
            historyLoadError(AGMemberUnauthorizedException()),
        )
    }

    @Test
    fun `a deleted group is told so, with nothing to retry`() {
        assertEquals(
            HistoryLoadError(UiText.Res(R.string.error_group_not_found), canRetry = false),
            historyLoadError(RemoteAGNotFoundException()),
        )
    }
}
