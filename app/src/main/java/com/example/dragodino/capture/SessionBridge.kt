package com.example.dragodino.capture

import com.example.dragodino.core.AppSettings
import com.example.dragodino.core.DiagnosticLogEntry
import com.example.dragodino.core.EngineState
import com.example.dragodino.core.LiveGameSnapshot
import com.example.dragodino.core.LogSeverity
import com.example.dragodino.core.PerformanceSnapshot
import com.example.dragodino.core.StartupStepItem
import com.example.dragodino.core.StartupStepState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

/**
 * Thread-safe reactive state coordinator connecting DinoCaptureService, AccessibilityController,
 * ViewModel, and Compose UI without holding Activity references.
 */
class SessionBridge {
    private val logIdGen = AtomicLong(1L)

    private val _engineState = MutableStateFlow(EngineState.IDLE)
    val engineState: StateFlow<EngineState> = _engineState.asStateFlow()

    private val _isCaptureServiceRunning = MutableStateFlow(false)
    val isCaptureServiceRunning: StateFlow<Boolean> = _isCaptureServiceRunning.asStateFlow()

    private val _liveGame = MutableStateFlow(LiveGameSnapshot())
    val liveGame: StateFlow<LiveGameSnapshot> = _liveGame.asStateFlow()

    private val _performance = MutableStateFlow(PerformanceSnapshot())
    val performance: StateFlow<PerformanceSnapshot> = _performance.asStateFlow()

    private val _startupSteps = MutableStateFlow(defaultStartupSteps())
    val startupSteps: StateFlow<List<StartupStepItem>> = _startupSteps.asStateFlow()

    private val _logs = MutableStateFlow<List<DiagnosticLogEntry>>(emptyList())
    val logs: StateFlow<List<DiagnosticLogEntry>> = _logs.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    @Volatile
    var latestSettings: AppSettings = AppSettings()

    fun setEngineState(state: EngineState) {
        _engineState.value = state
    }

    fun setCaptureServiceRunning(running: Boolean) {
        _isCaptureServiceRunning.value = running
    }

    fun updateLiveGame(snapshot: LiveGameSnapshot) {
        _liveGame.value = snapshot
    }

    fun updatePerformance(snapshot: PerformanceSnapshot) {
        _performance.value = snapshot
    }

    fun setLastError(message: String?) {
        _lastError.value = message
    }

    fun resetStartupSteps() {
        _startupSteps.value = defaultStartupSteps()
    }

    fun updateStartupStep(index: Int, state: StartupStepState, detail: String = "") {
        _startupSteps.update { list ->
            list.map { item ->
                if (item.index == index) item.copy(state = state, detail = detail) else item
            }
        }
    }

    fun log(severity: LogSeverity, tag: String, message: String) {
        val entry = DiagnosticLogEntry(
            id = logIdGen.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            severity = severity,
            tag = tag,
            message = message
        )
        _logs.update { current ->
            (listOf(entry) + current).take(MAX_LOG_ENTRIES)
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }

    companion object {
        private const val MAX_LOG_ENTRIES = 60

        fun defaultStartupSteps(): List<StartupStepItem> = listOf(
            StartupStepItem(1, "Check permissions & Accessibility"),
            StartupStepItem(2, "Check Google Chrome installation"),
            StartupStepItem(3, "Open chrome://dino in Chrome"),
            StartupStepItem(4, "Wait for Chrome foreground window"),
            StartupStepItem(5, "Request MediaProjection consent"),
            StartupStepItem(6, "Start screen-capture service"),
            StartupStepItem(7, "Verify real Dino Game visibility"),
            StartupStepItem(8, "Calibrate ground & Dino ROI"),
            StartupStepItem(9, "Validate detection confidence"),
            StartupStepItem(10, "Activate safe automated control")
        )
    }
}
