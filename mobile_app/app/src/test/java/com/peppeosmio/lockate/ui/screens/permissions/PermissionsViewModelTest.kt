package com.peppeosmio.lockate.ui.screens.permissions

import com.peppeosmio.lockate.service.PermissionsService
import com.peppeosmio.lockate.utils.LockatePermission
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PermissionsViewModelTest {
    private var precise = false
    private var onlyApproximate = false
    private val permissionsService =
        mockk<PermissionsService> {
            every { granted() } returns LockatePermission.entries.associateWith { false }
            every { isPreciseLocationGranted() } answers { precise }
            every { isOnlyApproximateLocationGranted() } answers { onlyApproximate }
        }
    private val viewModel = PermissionsViewModel(permissionsService, mockk())

    @Test
    fun `location all the time is asked anew once precise location is on`() {
        viewModel.start(null)
        viewModel.onAsked(LockatePermission.Location)
        viewModel.onAsked(LockatePermission.Notifications)
        assertFalse(viewModel.state.value.preciseLocation)

        precise = true
        viewModel.refresh()

        assertTrue(viewModel.state.value.preciseLocation)
        assertEquals(setOf(LockatePermission.Notifications), viewModel.state.value.asked)
    }

    @Test
    fun `an approximate location is told apart from a refused one`() {
        viewModel.start(null)
        viewModel.onAsked(LockatePermission.Location)
        viewModel.refresh()
        assertFalse(viewModel.state.value.onlyApproximateLocation)

        onlyApproximate = true
        viewModel.refresh()

        assertTrue(viewModel.state.value.onlyApproximateLocation)
        assertEquals(setOf(LockatePermission.Location), viewModel.state.value.asked)
    }

    @Test
    fun `location stays asked while precise location is refused`() {
        viewModel.start(null)
        viewModel.onAsked(LockatePermission.Location)
        viewModel.refresh()
        assertEquals(setOf(LockatePermission.Location), viewModel.state.value.asked)
    }

    @Test
    fun `location all the time stays asked when it was refused`() {
        precise = true
        viewModel.start(null)
        viewModel.onAsked(LockatePermission.Location)
        viewModel.refresh()
        assertEquals(setOf(LockatePermission.Location), viewModel.state.value.asked)
    }
}
