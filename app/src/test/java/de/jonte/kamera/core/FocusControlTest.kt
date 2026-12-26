package de.jonte.kamera.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FocusControlTest {

    private val p1 = FocusPoint(0.2f, 0.3f)
    private val p2 = FocusPoint(0.7f, 0.6f)

    @Test
    fun `first tap focuses at the tapped point`() {
        val action = FocusControl.onTap(FocusUiState(), p1)
        assertEquals(FocusAction.Focus(p1, lock = false), action)
        val state = FocusControl.apply(FocusUiState(), action)
        assertEquals(FocusState.FOCUSING, state.state)
        assertEquals(p1, state.point)
    }

    @Test
    fun `focus done moves from focusing to focused`() {
        val state = FocusUiState(FocusState.FOCUSING, p1)
        assertEquals(FocusState.FOCUSED, FocusControl.onFocusDone(state).state)
    }

    @Test
    fun `second tap while focusing locks the focus at the first point`() {
        val focusing = FocusUiState(FocusState.FOCUSING, p1)
        val action = FocusControl.onTap(focusing, p2)
        assertEquals(FocusAction.Focus(p1, lock = true), action)
        val locked = FocusControl.apply(focusing, action)
        assertEquals(FocusState.LOCKED, locked.state)
        assertEquals(p1, locked.point)
        // Focus-finished event must not unlock
        assertEquals(FocusState.LOCKED, FocusControl.onFocusDone(locked).state)
    }

    @Test
    fun `second tap while focused locks too`() {
        val focused = FocusUiState(FocusState.FOCUSED, p1)
        val action = FocusControl.onTap(focused, p1)
        assertTrue(action is FocusAction.Focus && action.lock)
        assertEquals(FocusState.LOCKED, FocusControl.apply(focused, action).state)
    }

    @Test
    fun `tap while locked unlocks and focuses the new point`() {
        val locked = FocusUiState(FocusState.LOCKED, p1)
        val action = FocusControl.onTap(locked, p2)
        assertEquals(FocusAction.UnlockAndFocus(p2), action)
        val state = FocusControl.apply(locked, action)
        assertEquals(FocusState.FOCUSING, state.state)
        assertEquals(p2, state.point)
    }

    @Test
    fun `clear resets focus`() {
        assertEquals(FocusUiState(), FocusControl.onClear(FocusUiState(FocusState.LOCKED, p1)))
    }
}
