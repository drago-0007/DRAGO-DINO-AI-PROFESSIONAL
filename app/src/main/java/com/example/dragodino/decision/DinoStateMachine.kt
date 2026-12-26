package com.example.dragodino.decision

import com.example.dragodino.core.EngineState

/**
 * Strict state machine governing DRAGO DINO AI automation lifecycle.
 * Only explicitly permitted transitions are accepted.
 */
class DinoStateMachine(initialState: EngineState = EngineState.IDLE) {
    var currentState: EngineState = initialState
        private set

    fun canTransitionTo(target: EngineState): Boolean {
        if (target == currentState) return true
        return ALLOWED_TRANSITIONS[currentState]?.contains(target) == true
    }

    /**
     * Attempts to transition to [target]. Returns true if transitioned or already in [target].
     */
    fun transitionTo(target: EngineState): Boolean {
        if (target == currentState) return true
        if (!canTransitionTo(target)) return false
        currentState = target
        return true
    }

    /**
     * Forces immediate transition to STOPPING or IDLE for Emergency Stop safety.
     */
    fun forceStop() {
        currentState = EngineState.IDLE
    }

    companion object {
        val ALLOWED_TRANSITIONS: Map<EngineState, Set<EngineState>> = mapOf(
            EngineState.IDLE to setOf(
                EngineState.INITIALIZING,
                EngineState.ERROR
            ),
            EngineState.INITIALIZING to setOf(
                EngineState.CALIBRATING,
                EngineState.WAITING_FOR_GAME,
                EngineState.PAUSED,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.CALIBRATING to setOf(
                EngineState.WAITING_FOR_GAME,
                EngineState.PLAYING,
                EngineState.PAUSED,
                EngineState.GAME_OVER,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.WAITING_FOR_GAME to setOf(
                EngineState.CALIBRATING,
                EngineState.PLAYING,
                EngineState.PAUSED,
                EngineState.GAME_OVER,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.PLAYING to setOf(
                EngineState.PAUSED,
                EngineState.GAME_OVER,
                EngineState.CALIBRATING,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.PAUSED to setOf(
                EngineState.CALIBRATING,
                EngineState.WAITING_FOR_GAME,
                EngineState.PLAYING,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.GAME_OVER to setOf(
                EngineState.RESTARTING,
                EngineState.PLAYING,
                EngineState.WAITING_FOR_GAME,
                EngineState.PAUSED,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.RESTARTING to setOf(
                EngineState.CALIBRATING,
                EngineState.WAITING_FOR_GAME,
                EngineState.PLAYING,
                EngineState.GAME_OVER,
                EngineState.PAUSED,
                EngineState.STOPPING,
                EngineState.ERROR,
                EngineState.IDLE
            ),
            EngineState.STOPPING to setOf(
                EngineState.IDLE,
                EngineState.ERROR
            ),
            EngineState.ERROR to setOf(
                EngineState.IDLE,
                EngineState.INITIALIZING,
                EngineState.STOPPING
            )
        )
    }
}
