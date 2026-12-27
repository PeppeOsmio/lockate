package com.peppeosmio.lockate.utils

import com.peppeosmio.lockate.R
import com.peppeosmio.lockate.exceptions.RemoteAGNotFoundException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErrorInfoTest {

    @Test
    fun `isConnectionError is true for ConnectException`() {
        assertTrue(ErrorInfo.fromException(ConnectException()).isConnectionError)
    }

    @Test
    fun `isConnectionError is true for NoRouteToHostException`() {
        assertTrue(ErrorInfo.fromException(NoRouteToHostException()).isConnectionError)
    }

    @Test
    fun `a server whose address doesn't resolve is a connection error`() {
        val info = ErrorInfo.fromException(UnknownHostException("api.example.org"))
        assertTrue(info.isConnectionError)
        assertEquals(UiText.Res(R.string.error_connection), info.title)
        assertEquals(UiText.Res(R.string.error_connection_body), info.body)
    }

    @Test
    fun `isConnectionError is false for other exceptions`() {
        assertFalse(ErrorInfo.fromException(RemoteAGNotFoundException()).isConnectionError)
        assertFalse(ErrorInfo.fromException(IllegalStateException("x")).isConnectionError)
    }
}
