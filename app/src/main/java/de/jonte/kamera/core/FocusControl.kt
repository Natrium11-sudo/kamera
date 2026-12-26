package de.jonte.kamera.core

/** Position in the viewfinder, 0..1 on both axes. */
data class FocusPoint(val x: Float, val y: Float)

enum class FocusState { IDLE, FOCUSING, FOCUSED, LOCKED }

data class FocusUiState(
    val state: FocusState = FocusState.IDLE,
    val point: FocusPoint? = null,
)

sealed interface FocusAction {
    /** Start autofocus at [point]. [lock] keeps AF/AE locked when it has converged. */
    data class Focus(val point: FocusPoint, val lock: Boolean) : FocusAction

    /** The focus was locked and the user tapped again: unlock and focus at the new point. */
    data class UnlockAndFocus(val point: FocusPoint) : FocusAction

    data object None : FocusAction
}

/**
 * Tap = focus. Tap again while focusing = lock focus.
 * Tap again while locked = unlock and focus the new point.
 */
object FocusControl {
    fun onTap(current: FocusUiState, tap: FocusPoint): FocusAction {
        return when (current.state) {
            FocusState.FOCUSING, FocusState.FOCUSED -> {
                // Second tap: keep the focused point and lock AF/AE there
                val point = current.point ?: tap
                FocusAction.Focus(point, lock = true)
            }
            FocusState.LOCKED -> FocusAction.UnlockAndFocus(tap)
            FocusState.IDLE -> FocusAction.Focus(tap, lock = false)
        }
    }

    fun apply(current: FocusUiState, action: FocusAction): FocusUiState = when (action) {
        is FocusAction.Focus -> FocusUiState(
            state = if (action.lock) FocusState.LOCKED else FocusState.FOCUSING,
            point = action.point,
        )
        is FocusAction.UnlockAndFocus -> FocusUiState(FocusState.FOCUSING, action.point)
        FocusAction.None -> current
    }

    /** Camera reports that AF/AE finished. */
    fun onFocusDone(current: FocusUiState): FocusUiState = when (current.state) {
        FocusState.FOCUSING -> current.copy(state = FocusState.FOCUSED)
        else -> current
    }

    fun onClear(current: FocusUiState): FocusUiState = FocusUiState()

    fun distanceLabel(state: FocusUiState): String = when (state.state) {
        FocusState.IDLE -> "Tippen zum Fokussieren"
        FocusState.FOCUSING -> "Fokussiert …"
        FocusState.FOCUSED -> "Fokus gesetzt"
        FocusState.LOCKED -> "Fokus gesperrt"
    }
}
