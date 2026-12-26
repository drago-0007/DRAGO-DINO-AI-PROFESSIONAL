package com.example.dragodino.ui

import android.Manifest
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dragodino.DragoApplication
import com.example.dragodino.accessibility.AccessibilityController
import com.example.dragodino.accessibility.DinoAccessibilityService
import com.example.dragodino.automation.ChromeLauncher
import com.example.dragodino.capture.DinoCaptureService
import com.example.dragodino.core.AccessibilityLinkState
import com.example.dragodino.core.AppSettings
import com.example.dragodino.core.AppThemePreset
import com.example.dragodino.core.CapabilitySnapshot
import com.example.dragodino.core.CapabilityStatus
import com.example.dragodino.core.DiagnosticLogEntry
import com.example.dragodino.core.EngineState
import com.example.dragodino.core.LiveGameSnapshot
import com.example.dragodino.core.LogSeverity
import com.example.dragodino.core.PerformanceMode
import com.example.dragodino.core.PerformanceSnapshot
import com.example.dragodino.core.StartupStepItem
import com.example.dragodino.core.StartupStepState
import com.example.dragodino.storage.SessionEntity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class AppTab {
    HOME,
    HISTORY,
    SETTINGS
}

sealed interface UiEvent {
    data object RequestMediaProjectionConsent : UiEvent
    data class ShowMessage(val message: String) : UiEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val container = (application as DragoApplication).container
    private val bridge = container.sessionBridge
    private val settingsRepo = container.settingsRepository
    private val historyRepo = container.historyRepository
    private val feedback = container.feedbackPlayer

    private val _selectedTab = MutableStateFlow(AppTab.HOME)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _capabilities = MutableStateFlow(CapabilitySnapshot())
    val capabilities: StateFlow<CapabilitySnapshot> = _capabilities.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private val _awaitingChromeBeforeProjection = MutableStateFlow(false)
    val awaitingChromeBeforeProjection: StateFlow<Boolean> = _awaitingChromeBeforeProjection.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val engineState: StateFlow<EngineState> = bridge.engineState
    val isCaptureRunning: StateFlow<Boolean> = bridge.isCaptureServiceRunning
    val liveGame: StateFlow<LiveGameSnapshot> = bridge.liveGame
    val performance: StateFlow<PerformanceSnapshot> = bridge.performance
    val startupSteps: StateFlow<List<StartupStepItem>> = bridge.startupSteps
    val logs: StateFlow<List<DiagnosticLogEntry>> = bridge.logs
    val lastError: StateFlow<String?> = bridge.lastError

    val sessions: StateFlow<List<SessionEntity>> = historyRepo.sessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
    val personalBestScore: StateFlow<Int?> = historyRepo.personalBestScore
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val accessibilityConnected: StateFlow<Boolean> = AccessibilityController.isConnected
    val chromeInForeground: StateFlow<Boolean> = AccessibilityController.chromeInForeground

    init {
        viewModelScope.launch {
            settings.collect { latest ->
                bridge.latestSettings = latest
            }
        }
        viewModelScope.launch {
            accessibilityConnected.collect { refreshCapabilities() }
        }
        viewModelScope.launch {
            AccessibilityController.linkState.collect { refreshCapabilities() }
        }
        viewModelScope.launch {
            isCaptureRunning.collect { refreshCapabilities() }
        }
        refreshCapabilities()
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
        if (tab == AppTab.HOME || tab == AppTab.SETTINGS) {
            refreshCapabilities()
        }
    }

    fun refreshCapabilities() {
        val ctx = getApplication<Application>()
        val linkState = AccessibilityController.evaluateLinkState(ctx)

        val (accStatus, accDetail) = when (linkState) {
            AccessibilityLinkState.UNAVAILABLE ->
                CapabilityStatus.UNAVAILABLE to "Android 7.0+ (API 24+) required"
            AccessibilityLinkState.CONNECTED ->
                CapabilityStatus.READY to "Connected and ready for chrome://dino taps"
            AccessibilityLinkState.CONNECTING ->
                CapabilityStatus.CHECKING to "Enabled in Settings — waiting for system binding"
            AccessibilityLinkState.DISCONNECTED ->
                CapabilityStatus.PERMISSION_REQUIRED to "Service disconnected — re-enable in Accessibility Settings"
            AccessibilityLinkState.ERROR ->
                CapabilityStatus.ERROR to (AccessibilityController.lastError.value ?: "Accessibility error")
            AccessibilityLinkState.PERMISSION_REQUIRED ->
                CapabilityStatus.PERMISSION_REQUIRED to "Enable Drago Dino AI in Accessibility Settings"
        }

        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                ctx,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val (notifStatus, notifDetail) = if (notifGranted) {
            CapabilityStatus.READY to "Ongoing notification & stop control enabled"
        } else {
            CapabilityStatus.PERMISSION_REQUIRED to "Recommended on Android 13+ for foreground Stop control"
        }

        val chromeCheck = ChromeLauncher.checkAvailability(ctx)
        val chromeStatus = if (chromeCheck.isInstalled) {
            CapabilityStatus.READY
        } else {
            CapabilityStatus.UNAVAILABLE
        }

        val captureActive = bridge.isCaptureServiceRunning.value
        val (capStatus, capDetail) = if (captureActive) {
            val state = bridge.engineState.value
            if (state == EngineState.PAUSED) {
                CapabilityStatus.PAUSED to "Capture active — automation paused"
            } else {
                CapabilityStatus.RUNNING to "MediaProjection active locally"
            }
        } else {
            CapabilityStatus.PERMISSION_REQUIRED to "Consent requested per session when starting"
        }

        _capabilities.value = CapabilitySnapshot(
            accessibilityStatus = accStatus,
            accessibilityLinkState = linkState,
            accessibilityDetail = accDetail,
            captureStatus = capStatus,
            captureDetail = capDetail,
            notificationStatus = notifStatus,
            notificationDetail = notifDetail,
            chromeStatus = chromeStatus,
            chromeDetail = chromeCheck.statusMessage,
            chromePackageName = chromeCheck.packageName,
            chromeVersionName = chromeCheck.versionName
        )
    }

    /**
     * Executes the transparent, verified 10-step START DINO startup sequence.
     * Halts honestly at the exact failing step if any requirement is missing.
     */
    fun onStartDinoPressed() {
        if (bridge.isCaptureServiceRunning.value) {
            _events.tryEmit(UiEvent.ShowMessage("Session already running. Use Pause or Stop first."))
            return
        }
        val ctx = getApplication<Application>()
        val cfg = settings.value
        refreshCapabilities()
        bridge.resetStartupSteps()
        bridge.setLastError(null)
        feedback.playTapHaptic(cfg.hapticEnabled)

        // STEP 1: Check Accessibility Service
        bridge.updateStartupStep(1, StartupStepState.ACTIVE, "Checking AccessibilityService...")
        if (!AccessibilityController.isConnected.value) {
            val enabled = AccessibilityController.isEnabledInSettings(ctx)
            val msg = if (enabled) {
                "Accessibility is toggled ON but not yet connected. Re-toggle it in Settings."
            } else {
                "Accessibility permission is required to detect Chrome and dispatch tap gestures."
            }
            bridge.updateStartupStep(1, StartupStepState.FAILED, msg)
            bridge.setLastError(msg)
            bridge.setEngineState(EngineState.ERROR)
            bridge.log(LogSeverity.ERROR, TAG, msg)
            feedback.playErrorCue(cfg.soundEnabled, cfg.hapticEnabled)
            _events.tryEmit(UiEvent.ShowMessage(msg))
            return
        }
        bridge.updateStartupStep(1, StartupStepState.PASSED, "Accessibility bound")

        // STEP 2: Check Chrome availability
        bridge.updateStartupStep(2, StartupStepState.ACTIVE, "Verifying Google Chrome...")
        val chromeCheck = ChromeLauncher.checkAvailability(ctx)
        if (!chromeCheck.isInstalled) {
            val msg = "Google Chrome is not installed. Original chrome://dino requires Chrome."
            bridge.updateStartupStep(2, StartupStepState.FAILED, msg)
            bridge.setLastError(msg)
            bridge.setEngineState(EngineState.ERROR)
            bridge.log(LogSeverity.ERROR, TAG, msg)
            feedback.playErrorCue(cfg.soundEnabled, cfg.hapticEnabled)
            _events.tryEmit(UiEvent.ShowMessage(msg))
            return
        }
        bridge.updateStartupStep(
            2,
            StartupStepState.PASSED,
            "Chrome ${chromeCheck.versionName ?: "installed"}"
        )

        // STEP 3: Prepare Chrome launch (we ask MediaProjection consent while in-app so Android's
        // dialog renders reliably, then immediately hand off to Chrome).
        bridge.updateStartupStep(3, StartupStepState.PASSED, "Ready to open chrome://dino")
        bridge.updateStartupStep(4, StartupStepState.ACTIVE, "Waiting after consent grant")
        bridge.updateStartupStep(5, StartupStepState.ACTIVE, "Requesting screen capture consent...")
        _awaitingChromeBeforeProjection.value = true
        bridge.log(LogSeverity.INFO, TAG, "Requesting official Android MediaProjection consent")
        _events.tryEmit(UiEvent.RequestMediaProjectionConsent)
    }

    fun onMediaProjectionConsentResult(resultCode: Int, data: Intent?) {
        val ctx = getApplication<Application>()
        val cfg = settings.value
        _awaitingChromeBeforeProjection.value = false

        if (data == null || resultCode != android.app.Activity.RESULT_OK) {
            val msg = "Screen capture permission was denied. No automation started."
            bridge.updateStartupStep(5, StartupStepState.FAILED, "Consent denied by user")
            bridge.setLastError(msg)
            bridge.setEngineState(EngineState.IDLE)
            bridge.log(LogSeverity.WARN, TAG, msg)
            feedback.playErrorCue(cfg.soundEnabled, cfg.hapticEnabled)
            return
        }

        bridge.updateStartupStep(5, StartupStepState.PASSED, "Consent granted for this session")

        // Start foreground MediaProjection capture service
        val startIntent = Intent(ctx, DinoCaptureService::class.java).apply {
            action = DinoCaptureService.ACTION_START
            putExtra(DinoCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(DinoCaptureService.EXTRA_RESULT_DATA, data)
        }
        try {
            ContextCompat.startForegroundService(ctx, startIntent)
            feedback.playStartCue(cfg.soundEnabled, cfg.hapticEnabled)
        } catch (ex: Exception) {
            val msg = "Could not start capture service: ${ex.message ?: "Restricted by OS"}"
            bridge.updateStartupStep(6, StartupStepState.FAILED, msg)
            bridge.setLastError(msg)
            bridge.setEngineState(EngineState.ERROR)
            bridge.log(LogSeverity.ERROR, TAG, msg)
            return
        }

        // Launch the real Google Chrome Dino page right away
        val (launched, msg) = ChromeLauncher.launchRealChromeDino(ctx)
        if (launched) {
            bridge.updateStartupStep(4, StartupStepState.PASSED, "Chrome launch requested")
            bridge.log(LogSeverity.SUCCESS, TAG, msg)
            _events.tryEmit(UiEvent.ShowMessage(msg))
        } else {
            bridge.updateStartupStep(3, StartupStepState.FAILED, msg)
            bridge.setLastError(msg)
            bridge.log(LogSeverity.ERROR, TAG, msg)
            _events.tryEmit(UiEvent.ShowMessage(msg))
        }
    }

    fun onPausePressed() {
        val ctx = getApplication<Application>()
        feedback.playTapHaptic(settings.value.hapticEnabled)
        val intent = Intent(ctx, DinoCaptureService::class.java).apply {
            action = DinoCaptureService.ACTION_PAUSE
        }
        ctx.startService(intent)
    }

    fun onResumePressed() {
        val ctx = getApplication<Application>()
        feedback.playTapHaptic(settings.value.hapticEnabled)
        val intent = Intent(ctx, DinoCaptureService::class.java).apply {
            action = DinoCaptureService.ACTION_RESUME
        }
        ctx.startService(intent)
        if (!AccessibilityController.chromeInForeground.value) {
            val (_, msg) = ChromeLauncher.launchRealChromeDino(ctx)
            _events.tryEmit(UiEvent.ShowMessage(msg))
        }
    }

    fun onEmergencyStopPressed() {
        val ctx = getApplication<Application>()
        val cfg = settings.value
        feedback.playStopCue(cfg.soundEnabled, cfg.hapticEnabled)
        if (bridge.isCaptureServiceRunning.value) {
            val intent = Intent(ctx, DinoCaptureService::class.java).apply {
                action = DinoCaptureService.ACTION_EMERGENCY_STOP
            }
            ctx.startService(intent)
        } else {
            bridge.setEngineState(EngineState.IDLE)
            bridge.setLastError(null)
            bridge.log(LogSeverity.WARN, TAG, "Emergency stop pressed — already idle")
        }
    }

    fun openChromeDinoManually() {
        val ctx = getApplication<Application>()
        feedback.playTapHaptic(settings.value.hapticEnabled)
        val (_, msg) = ChromeLauncher.launchRealChromeDino(ctx)
        bridge.log(LogSeverity.INFO, TAG, msg)
        _events.tryEmit(UiEvent.ShowMessage(msg))
    }

    fun copyDinoUrl() {
        val ctx = getApplication<Application>()
        feedback.playTapHaptic(settings.value.hapticEnabled)
        if (ChromeLauncher.copyDinoUrl(ctx)) {
            _events.tryEmit(UiEvent.ShowMessage("Copied chrome://dino to clipboard"))
        } else {
            _events.tryEmit(UiEvent.ShowMessage("Clipboard unavailable"))
        }
    }

    fun openAccessibilitySettings() {
        val ctx = getApplication<Application>()
        feedback.playTapHaptic(settings.value.hapticEnabled)
        if (!AccessibilityController.openAccessibilitySettings(ctx)) {
            _events.tryEmit(UiEvent.ShowMessage("Could not open Accessibility Settings"))
        }
    }

    fun openNotificationSettings() {
        val ctx = getApplication<Application>()
        feedback.playTapHaptic(settings.value.hapticEnabled)
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${ctx.packageName}".toUri()
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            ctx.startActivity(intent)
        } catch (_: Exception) {
            _events.tryEmit(UiEvent.ShowMessage("Could not open notification settings"))
        }
    }

    fun dismissError() {
        bridge.setLastError(null)
        if (bridge.engineState.value == EngineState.ERROR && !bridge.isCaptureServiceRunning.value) {
            bridge.setEngineState(EngineState.IDLE)
        }
    }

    fun setThemePreset(preset: AppThemePreset) {
        viewModelScope.launch { settingsRepo.setThemePreset(preset) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setSoundEnabled(enabled) }
    }

    fun setHapticEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setHapticEnabled(enabled) }
    }

    fun setAutoRestartEnabled(enabled: Boolean) {
        viewModelScope.launch {
            settingsRepo.setAutoRestartEnabled(enabled)
            bridge.log(
                LogSeverity.INFO,
                TAG,
                "Auto Restart ${if (enabled) "ENABLED" else "DISABLED"}"
            )
        }
    }

    fun setPerformanceMode(mode: PerformanceMode) {
        viewModelScope.launch { settingsRepo.setPerformanceMode(mode) }
    }

    fun deleteSession(sessionId: Long) {
        viewModelScope.launch {
            try {
                historyRepo.deleteSession(sessionId)
            } catch (ex: Exception) {
                _events.tryEmit(UiEvent.ShowMessage("Delete failed: ${ex.message}"))
            }
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            try {
                historyRepo.clearAll()
                bridge.log(LogSeverity.INFO, TAG, "Cleared local session history")
                _events.tryEmit(UiEvent.ShowMessage("Local history cleared"))
            } catch (ex: Exception) {
                _events.tryEmit(UiEvent.ShowMessage("Clear failed: ${ex.message}"))
            }
        }
    }

    companion object {
        private const val TAG = "DragoVM"
    }
}
