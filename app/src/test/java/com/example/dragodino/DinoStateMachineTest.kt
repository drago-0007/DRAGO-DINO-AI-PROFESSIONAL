package com.example.dragodino

import com.example.dragodino.core.EngineState
import com.example.dragodino.decision.DinoStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DinoStateMachineTest {

    @Test
    fun `valid lifecycle transitions succeed`() {
        val sm = DinoStateMachine()
        assertEquals(EngineState.IDLE, sm.currentState)
        assertTrue(sm.transitionTo(EngineState.INITIALIZING))
        assertTrue(sm.transitionTo(EngineState.CALIBRATING))
        assertTrue(sm.transitionTo(EngineState.WAITING_FOR_GAME))
        assertTrue(sm.transitionTo(EngineState.PLAYING))
        assertTrue(sm.transitionTo(EngineState.GAME_OVER))
        assertTrue(sm.transitionTo(EngineState.RESTARTING))
        assertTrue(sm.transitionTo(EngineState.PLAYING))
        assertTrue(sm.transitionTo(EngineState.PAUSED))
        assertTrue(sm.transitionTo(EngineState.STOPPING))
        assertTrue(sm.transitionTo(EngineState.IDLE))
    }

    @Test
    fun `invalid direct transitions are rejected`() {
        val sm = DinoStateMachine()
        assertFalse(sm.transitionTo(EngineState.PLAYING))
        assertFalse(sm.transitionTo(EngineState.RESTARTING))
        assertFalse(sm.transitionTo(EngineState.GAME_OVER))
        assertEquals(EngineState.IDLE, sm.currentState)
    }

    @Test
    fun `forceStop always resets to IDLE safely`() {
        val sm = DinoStateMachine(EngineState.PLAYING)
        sm.forceStop()
        assertEquals(EngineState.IDLE, sm.currentState)
    }
}
