package com.example.dragodino.capture

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.PowerManager
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.dragodino.DragoApplication
import com.example.dragodino.accessibility.AccessibilityController
import com.example.dragodino.core.EngineState
import com.example.dragodino.core.LiveGameSnapshot
import com.example.dragodino.core.LogSeverity
import com.example.dragodino.core.StartupStepState
import com.example.dragodino.decision.DecisionAction
import com.example.dragodino.decision.JumpDecisionEngine
import com.example.dragodino.detection.DinoGameDetector
import com.example.dragodino.detection.FrameThemeMode
import com.example.dragodino.detection.ImageToLumaConverter
import com.example.dragodino.detection.ScoreReading
import com.example.dragodino.performance.PerformanceMonitor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Foreground service hosting MediaProjection screen capture and the local on-device
 * Dino detection + decision loop. Complies with Android 14+ mediaProjection rules:
 * - startForeground() with FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION before getMediaProjection()
 * - Registers MediaProjection.Callback before createVirtualDisplay()
 * - Full resource cleanup on Stop, Revocation, Error, and onDestroy()
 */
class DinoCaptureService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // Independent persistence scope prevents onDestroy() from cancelling an in-flight Room insert.
    private val persistScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val captureLock = Any()

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null
    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private val converter = ImageToLumaConverter(targetWidth = 320)
    private val detector = DinoGameDetector()
    private val decisionEngine = JumpDecisionEngine()
    private val performanceMonitor = PerformanceMonitor()

    @Volatile private var screenWidthPx = 1080
    @Volatile private var screenHeightPx = 2400
    @Volatile private var screenDensityDpi = 420
    private var captureWidthPx = 0
    private var captureHeightPx = 0

    private var sessionStartedAtMs = 0L
    private var lastProcessedMs = 0L
    private var bestVerifiedScoreThisSession: Int? = null
    private var bestScoreConfidenceThisSession: Float? = null
    private var jumpCount = 0
    private var sessionSaved = false
    private var lastNotifUpdateMs = 0L
    private var hasCalibratedOnce = false
    @Volatile private var isStopping = false
    private var completionStatus = "Stopped by user"
    private var errorSummary: String? = null

    private val bridge: SessionBridge
        get() = (application as DragoApplication).container.sessionBridge

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            bridge.log(LogSeverity.WARN, TAG, "MediaProjection stopped or revoked by Android")
            completionStatus = "Capture revoked"
            stopSessionSafely(fromRevocation = true)
        }
    }

    private var thermalListener: Any? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        registerThermalListenerIfSupported()
        // Immediately auto-pause when Chrome leaves foreground even if no new frame arrives.
        serviceScope.launch {
            AccessibilityController.chromeInForeground
                .collect { inChrome ->
                    if (!inChrome && bridge.isCaptureServiceRunning.value &&
                        decisionEngine.stateMachine.currentState == EngineState.PLAYING
                    ) {
                        decisionEngine.stateMachine.transitionTo(EngineState.PAUSED)
                        AccessibilityController.setSessionActive(false)
                        bridge.setEngineState(EngineState.PAUSED)
                        bridge.log(
                            LogSeverity.WARN,
                            TAG,
                            "Chrome left foreground — automation paused immediately"
                        )
                        updateNotification("Auto-paused — Chrome left foreground")
                    }
                }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val dataIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(EXTRA_RESULT_DATA)
                }
                if (resultCode != Activity.RESULT_OK || dataIntent == null) {
                    bridge.setLastError("MediaProjection consent was not granted.")
                    bridge.setEngineState(EngineState.ERROR)
                    bridge.updateStartupStep(5, StartupStepState.FAILED, "Consent denied")
                    stopSelf()
                    return START_NOT_STICKY
                }
                startCaptureSession(resultCode, dataIntent)
            }

            ACTION_PAUSE -> {
                if (decisionEngine.stateMachine.transitionTo(EngineState.PAUSED)) {
                    AccessibilityController.setSessionActive(false)
                    bridge.setEngineState(EngineState.PAUSED)
                    bridge.log(LogSeverity.INFO, TAG, "Automation paused")
                    updateNotification("Paused — tap Resume to continue")
                }
            }

            ACTION_RESUME -> {
                if (!AccessibilityController.chromeInForeground.value) {
                    AccessibilityController.setSessionActive(false)
                    bridge.log(
                        LogSeverity.WARN,
                        TAG,
                        "Cannot resume: bring Google Chrome (chrome://dino) to the foreground first"
                    )
                    bridge.setLastError("Open Google Chrome (chrome://dino) before resuming.")
                } else if (decisionEngine.stateMachine.transitionTo(EngineState.CALIBRATING)) {
                    AccessibilityController.setSessionActive(true)
                    bridge.setLastError(null)
                    bridge.setEngineState(EngineState.CALIBRATING)
                    bridge.log(LogSeverity.INFO, TAG, "Resuming — revalidating Chrome Dino screen")
                    updateNotification("Resuming — calibrating Chrome Dino")
                }
            }

            ACTION_EMERGENCY_STOP -> {
                completionStatus = "Emergency stop"
                bridge.log(LogSeverity.WARN, TAG, "Emergency stop triggered")
                val settings = bridge.latestSettings
                (application as DragoApplication).container.feedbackPlayer
                    .playStopCue(settings.soundEnabled, settings.hapticEnabled)
                stopSessionSafely(fromRevocation = false)
            }
        }
        return START_NOT_STICKY
    }

    private fun startCaptureSession(resultCode: Int, resultData: Intent) {
        if (bridge.isCaptureServiceRunning.value) {
            bridge.log(LogSeverity.INFO, TAG, "Capture service already running")
            return
        }

        isStopping = false
        sessionSaved = false
        hasCalibratedOnce = false
        jumpCount = 0
        bestVerifiedScoreThisSession = null
        bestScoreConfidenceThisSession = null
        completionStatus = "Stopped by user"
        errorSummary = null
        sessionStartedAtMs = System.currentTimeMillis()
        lastProcessedMs = 0L

        detector.reset()
        decisionEngine.reset()
        decisionEngine.stateMachine.transitionTo(EngineState.INITIALIZING)
        performanceMonitor.reset()

        bridge.setLastError(null)
        bridge.setEngineState(EngineState.INITIALIZING)
        bridge.setCaptureServiceRunning(true)
        bridge.updateStartupStep(6, StartupStepState.ACTIVE, "Promoting foreground service")

        // MUST call startForeground with mediaProjection type BEFORE getMediaProjection (Android 14+)
        try {
            val initialNotif = buildNotification("Initializing screen capture...")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    initialNotif,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                )
            } else {
                startForeground(NOTIFICATION_ID, initialNotif)
            }
        } catch (ex: Exception) {
            failStart("Foreground service failed: ${ex.message ?: "API restriction"}", 6)
            return
        }

        readCurrentDisplayMetrics()

        try {
            val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpm.getMediaProjection(resultCode, resultData)
            if (projection == null) {
                failStart("Android returned null MediaProjection session", 6)
                return
            }
            mediaProjection = projection

            val thread = HandlerThread("DragoCaptureThread").apply { start() }
            val handler = Handler(thread.looper)
            captureThread = thread
            captureHandler = handler

            // Required on Android 14+ before createVirtualDisplay()
            projection.registerCallback(projectionCallback, handler)

            val settings = bridge.latestSettings
            converter.setTargetWidth(settings.performanceMode.sampleWidth)

            // Capture at half resolution to cut CPU/RAM usage drastically while keeping crisp silhouettes
            val capW = (screenWidthPx / 2).coerceAtLeast(360)
            val capH = (screenHeightPx / 2).coerceAtLeast(360)
            configureVirtualDisplaySurface(projection, capW, capH, handler)

            decisionEngine.stateMachine.transitionTo(EngineState.CALIBRATING)
            AccessibilityController.setSessionActive(true)
            bridge.setEngineState(EngineState.CALIBRATING)
            bridge.updateStartupStep(6, StartupStepState.PASSED, "Capturing ${capW}x${capH}")
            bridge.updateStartupStep(7, StartupStepState.ACTIVE, "Waiting for Chrome Dino screen")
            bridge.log(LogSeverity.SUCCESS, TAG, "MediaProjection active (${capW}x${capH})")
            updateNotification("Waiting for Chrome Dino (chrome://dino)...")
        } catch (ex: Exception) {
            failStart("Capture initialization failed: ${ex.message ?: "Unknown error"}", 6)
        }
    }

    private fun onFrameAvailable(reader: ImageReader) {
        if (isStopping) return

        val image = try {
            reader.acquireLatestImage()
        } catch (_: IllegalStateException) {
            performanceMonitor.recordDroppedFrame()
            null
        } ?: return

        val nowMs = System.currentTimeMillis()
        try {
            val settings = bridge.latestSettings
            val perfSnapshotBefore = performanceMonitor.snapshot()
            val effectiveIntervalMs = if (perfSnapshotBefore.isThrottled) {
                (settings.performanceMode.minFrameIntervalMs * 2L).coerceAtLeast(120L)
            } else {
                settings.performanceMode.minFrameIntervalMs
            }

            // Intentional FPS pacing skips frames cleanly without inflating genuine drop count
            if (nowMs - lastProcessedMs < effectiveIntervalMs) {
                return
            }
            lastProcessedMs = nowMs

            // Detect screen rotation / resize and reconfigure VirtualDisplay + ImageReader to match
            val prevW = screenWidthPx
            val prevH = screenHeightPx
            readCurrentDisplayMetrics()
            if (screenWidthPx != prevW || screenHeightPx != prevH) {
                handleGeometryChange()
                return
            }

            converter.setTargetWidth(settings.performanceMode.sampleWidth)
            val lumaFrame = converter.convert(image, timestampMs = nowMs)
            if (lumaFrame == null) {
                performanceMonitor.recordDroppedFrame()
                return
            }

            val detStart = System.currentTimeMillis()
            val detection = detector.analyze(lumaFrame)
            val detEnd = System.currentTimeMillis()
            performanceMonitor.recordFrameProcessed(
                captureTimestampMs = nowMs,
                detectionStartMs = detStart,
                detectionEndMs = detEnd
            )

            val chromeInFg = AccessibilityController.chromeInForeground.value
            val perfSnap = performanceMonitor.snapshot()
            val pipelineLatencyMs = (perfSnap.captureToDetectionLatencyMs ?: 30f) +
                (perfSnap.detectionToGestureLatencyMs ?: 15f)

            val action = decisionEngine.evaluate(
                detection = detection,
                nowMs = detEnd,
                chromeInForeground = chromeInFg,
                autoRestartEnabled = settings.autoRestartEnabled,
                estimatedPipelineLatencyMs = pipelineLatencyMs
            )

            // Update startup steps truthfully on first valid detection
            if (detection.gameDetected && !hasCalibratedOnce) {
                hasCalibratedOnce = true
                bridge.updateStartupStep(7, StartupStepState.PASSED, "Real Dino canvas detected")
                bridge.updateStartupStep(
                    8,
                    StartupStepState.PASSED,
                    "${detection.calibration.themeMode.name} mode, ground y=${detection.calibration.groundY}"
                )
                bridge.updateStartupStep(
                    9,
                    StartupStepState.PASSED,
                    "Confidence ${(detection.overallConfidence * 100).toInt()}%"
                )
                bridge.updateStartupStep(10, StartupStepState.PASSED, "Automation armed")
                bridge.log(
                    LogSeverity.SUCCESS,
                    TAG,
                    "Dino Game calibrated (${detection.calibration.themeMode.name} mode)"
                )
            }

            // Track verified score safely
            val scoreReading = detection.scoreReading
            val currentScore: Int?
            val currentScoreConf: Float
            if (scoreReading is ScoreReading.Verified) {
                currentScore = scoreReading.score
                currentScoreConf = scoreReading.confidence
                val prevBest = bestVerifiedScoreThisSession
                if (prevBest == null || scoreReading.score > prevBest) {
                    bestVerifiedScoreThisSession = scoreReading.score
                    bestScoreConfidenceThisSession = scoreReading.confidence
                }
            } else {
                currentScore = null
                currentScoreConf = 0f
            }

            val reason = executeDecisionAction(action, detEnd)
            val newState = decisionEngine.stateMachine.currentState
            bridge.setEngineState(newState)

            bridge.updateLiveGame(
                LiveGameSnapshot(
                    gameDetected = detection.gameDetected,
                    isDayMode = if (detection.calibration.isCalibrated) {
                        detection.calibration.themeMode == FrameThemeMode.DAY
                    } else {
                        null
                    },
                    detectionConfidence = detection.overallConfidence,
                    score = currentScore,
                    scoreConfidence = currentScoreConf,
                    obstacleDistanceNorm = detection.nearestObstacle?.distanceFromDinoNorm,
                    obstacleType = detection.nearestObstacle?.kind?.name ?: "None",
                    approachSpeedNormPerSec = detection.approachSpeedNormPerSec,
                    isGameOver = detection.isGameOver,
                    isRestartVisible = detection.isRestartVisible,
                    chromeInForeground = chromeInFg,
                    jumpCount = jumpCount,
                    restartAttempts = decisionEngine.restartAttempts,
                    sessionDurationMs = (detEnd - sessionStartedAtMs).coerceAtLeast(0L),
                    lastDecisionReason = reason
                )
            )
            bridge.updatePerformance(performanceMonitor.snapshot())

            if (detEnd - lastNotifUpdateMs >= 1_200L) {
                lastNotifUpdateMs = detEnd
                val scoreLabel = currentScore?.toString() ?: "Score --"
                val statusLabel = when (newState) {
                    EngineState.PLAYING -> "Running · $scoreLabel · Jumps: $jumpCount"
                    EngineState.PAUSED -> "Paused · Chrome not active"
                    EngineState.GAME_OVER -> "Game Over · $scoreLabel"
                    EngineState.RESTARTING -> "Auto-restarting..."
                    EngineState.WAITING_FOR_GAME -> "Ready · Waiting for Dino run"
                    else -> "Calibrating Chrome Dino..."
                }
                updateNotification(statusLabel)
            }
        } catch (ex: Exception) {
            performanceMonitor.recordError()
            bridge.log(LogSeverity.ERROR, TAG, "Frame processing error: ${ex.message ?: "unknown"}")
        } finally {
            try {
                image.close()
            } catch (_: Exception) {
            }
        }
    }

    private fun executeDecisionAction(action: DecisionAction, detectionEndMs: Long): String {
        return when (action) {
            is DecisionAction.None -> action.reason
            is DecisionAction.Jump -> {
                val tx = action.tapNormX * screenWidthPx
                val ty = action.tapNormY * screenHeightPx
                val sent = AccessibilityController.dispatchSafeTap(tx, ty)
                if (sent) {
                    jumpCount++
                    performanceMonitor.recordGestureDispatched(detectionEndMs)
                    action.reason
                } else {
                    "Jump skipped — accessibility gesture busy or Chrome unfocused"
                }
            }

            is DecisionAction.TapRestart -> {
                val tx = action.tapNormX * screenWidthPx
                val ty = action.tapNormY * screenHeightPx
                val sent = AccessibilityController.dispatchSafeTap(tx, ty)
                if (sent) {
                    performanceMonitor.recordGestureDispatched(detectionEndMs)
                    bridge.log(LogSeverity.INFO, TAG, action.reason)
                    action.reason
                } else {
                    "Restart tap blocked — Chrome unfocused or gesture busy"
                }
            }

            is DecisionAction.AutoPause -> {
                AccessibilityController.setSessionActive(false)
                bridge.log(LogSeverity.WARN, TAG, action.reason)
                updateNotification("Auto-paused — Chrome left foreground")
                action.reason
            }

            is DecisionAction.StopUncertain -> {
                bridge.log(LogSeverity.WARN, TAG, action.reason)
                bridge.setLastError(action.reason)
                updateNotification("Paused — Auto Restart uncertain")
                action.reason
            }
        }
    }

    private fun readCurrentDisplayMetrics() {
        try {
            val dm = getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            display?.getRealMetrics(metrics)
            if (metrics.widthPixels > 0 && metrics.heightPixels > 0) {
                screenWidthPx = metrics.widthPixels
                screenHeightPx = metrics.heightPixels
                screenDensityDpi = metrics.densityDpi
            }
        } catch (_: Exception) {
            val resMetrics = resources.displayMetrics
            screenWidthPx = resMetrics.widthPixels
            screenHeightPx = resMetrics.heightPixels
            screenDensityDpi = resMetrics.densityDpi
        }
    }

    private fun registerThermalListenerIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                val mapThermal: (Int) -> Pair<String, Boolean> = { status ->
                    when (status) {
                        PowerManager.THERMAL_STATUS_NONE -> "Nominal" to false
                        PowerManager.THERMAL_STATUS_LIGHT -> "Light" to false
                        PowerManager.THERMAL_STATUS_MODERATE -> "Moderate" to true
                        PowerManager.THERMAL_STATUS_SEVERE -> "Severe" to true
                        PowerManager.THERMAL_STATUS_CRITICAL -> "Critical" to true
                        else -> "Elevated" to true
                    }
                }
                val (initialLabel, initialThrottle) = mapThermal(pm.currentThermalStatus)
                performanceMonitor.updateThermalState(initialLabel, initialThrottle)

                val listener = PowerManager.OnThermalStatusChangedListener { status ->
                    val (label, throttle) = mapThermal(status)
                    performanceMonitor.updateThermalState(label, throttle)
                    if (status >= PowerManager.THERMAL_STATUS_CRITICAL) {
                        decisionEngine.stateMachine.transitionTo(EngineState.PAUSED)
                        bridge.setEngineState(EngineState.PAUSED)
                        bridge.log(
                            LogSeverity.WARN,
                            TAG,
                            "Device thermal status critical — paused for safety"
                        )
                    }
                }
                pm.addThermalStatusListener(listener)
                thermalListener = listener
            } catch (_: Exception) {
                performanceMonitor.updateThermalState("Unavailable", false)
            }
        }
    }

    private fun unregisterThermalListenerIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val listener = thermalListener as? PowerManager.OnThermalStatusChangedListener ?: return
            try {
                val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.removeThermalStatusListener(listener)
            } catch (_: Exception) {
            }
            thermalListener = null
        }
    }

    private fun failStart(message: String, stepIndex: Int) {
        errorSummary = message
        completionStatus = "Failed"
        bridge.setLastError(message)
        bridge.setEngineState(EngineState.ERROR)
        bridge.updateStartupStep(stepIndex, StartupStepState.FAILED, message)
        bridge.log(LogSeverity.ERROR, TAG, message)
        stopSessionSafely(fromRevocation = false)
    }

    private fun stopSessionSafely(fromRevocation: Boolean) {
        if (isStopping) return
        isStopping = true
        AccessibilityController.setSessionActive(false)
        decisionEngine.stateMachine.forceStop()
        saveSessionHistoryIfNeeded()
        cleanupCaptureResources()
        bridge.setCaptureServiceRunning(false)
        if (!fromRevocation && errorSummary == null) {
            bridge.setEngineState(EngineState.IDLE)
        } else if (fromRevocation) {
            bridge.setEngineState(EngineState.IDLE)
            bridge.setLastError("Screen capture permission ended. Tap START DINO to begin a new session.")
        }
        bridge.updateLiveGame(
            bridge.liveGame.value.copy(
                lastDecisionReason = if (fromRevocation) "Capture revoked" else completionStatus
            )
        )
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                stopForeground(STOP_FOREGROUND_REMOVE)
            } else {
                @Suppress("DEPRECATION")
                stopForeground(true)
            }
        } catch (_: Exception) {
        }
        stopSelf()
    }

    private fun saveSessionHistoryIfNeeded() {
        if (sessionSaved || sessionStartedAtMs <= 0L) return
        sessionSaved = true
        val durationMs = (System.currentTimeMillis() - sessionStartedAtMs).coerceAtLeast(0L)
        val perf = performanceMonitor.snapshot()
        // Only record meaningful sessions (at least 1 frame processed or an explicit failure)
        if (perf.processedFrames == 0L && errorSummary == null) return

        val appContainer = (application as DragoApplication).container
        val autoRestart = bridge.latestSettings.autoRestartEnabled
        val status = completionStatus
        val score = bestVerifiedScoreThisSession
        val scoreConf = bestScoreConfidenceThisSession
        val jumps = jumpCount
        val err = errorSummary

        persistScope.launch {
            try {
                appContainer.historyRepository.recordSession(
                    startedAtMs = sessionStartedAtMs,
                    durationMs = durationMs,
                    verifiedScore = score,
                    scoreConfidence = scoreConf,
                    autoRestartEnabled = autoRestart,
                    completionStatus = status,
                    avgFps = perf.captureFps,
                    avgProcessingMs = perf.avgProcessingMs,
                    droppedFrames = perf.droppedFrames,
                    jumpCount = jumps,
                    errorSummary = err
                )
            } catch (ex: Exception) {
                bridge.log(
                    LogSeverity.ERROR,
                    TAG,
                    "Failed to save local session history: ${ex.message}"
                )
            }
        }
    }

    private fun configureVirtualDisplaySurface(
        projection: MediaProjection,
        capW: Int,
        capH: Int,
        handler: Handler
    ) = synchronized(captureLock) {
        captureWidthPx = capW
        captureHeightPx = capH
        val reader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        reader.setOnImageAvailableListener({ ir -> onFrameAvailable(ir) }, handler)
        imageReader = reader
        virtualDisplay = projection.createVirtualDisplay(
            "DragoDinoCapture",
            capW,
            capH,
            screenDensityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader.surface,
            null,
            handler
        )
    }

    private fun handleGeometryChange() = synchronized(captureLock) {
        if (isStopping) return@synchronized
        val proj = mediaProjection ?: return@synchronized
        val handler = captureHandler ?: return@synchronized
        val newCapW = (screenWidthPx / 2).coerceAtLeast(360)
        val newCapH = (screenHeightPx / 2).coerceAtLeast(360)
        if (newCapW == captureWidthPx && newCapH == captureHeightPx) return@synchronized

        try {
            val oldReader = imageReader
            val newReader = ImageReader.newInstance(newCapW, newCapH, PixelFormat.RGBA_8888, 2)
            newReader.setOnImageAvailableListener({ ir -> onFrameAvailable(ir) }, handler)
            virtualDisplay?.resize(newCapW, newCapH, screenDensityDpi)
            virtualDisplay?.surface = newReader.surface
            imageReader = newReader
            captureWidthPx = newCapW
            captureHeightPx = newCapH
            oldReader?.setOnImageAvailableListener(null, null)
            oldReader?.close()
            detector.reset()
            hasCalibratedOnce = false
            bridge.log(
                LogSeverity.INFO,
                TAG,
                "Display rotated — recalibrating capture (${newCapW}x${newCapH})"
            )
        } catch (ex: Exception) {
            bridge.log(LogSeverity.WARN, TAG, "VirtualDisplay resize failed: ${ex.message}")
            try {
                virtualDisplay?.release()
                imageReader?.setOnImageAvailableListener(null, null)
                imageReader?.close()
                configureVirtualDisplaySurface(proj, newCapW, newCapH, handler)
                detector.reset()
                hasCalibratedOnce = false
            } catch (recreateEx: Exception) {
                bridge.log(
                    LogSeverity.ERROR,
                    TAG,
                    "VirtualDisplay recreate failed: ${recreateEx.message}"
                )
            }
        }
    }

    private fun cleanupCaptureResources() = synchronized(captureLock) {
        try {
            virtualDisplay?.release()
        } catch (_: Exception) {
        }
        virtualDisplay = null

        try {
            imageReader?.setOnImageAvailableListener(null, null)
            imageReader?.close()
        } catch (_: Exception) {
        }
        imageReader = null

        try {
            mediaProjection?.unregisterCallback(projectionCallback)
            mediaProjection?.stop()
        } catch (_: Exception) {
        }
        mediaProjection = null

        try {
            captureThread?.quitSafely()
        } catch (_: Exception) {
        }
        captureThread = null
        captureHandler = null
        captureWidthPx = 0
        captureHeightPx = 0
    }

    override fun onDestroy() {
        AccessibilityController.setSessionActive(false)
        unregisterThermalListenerIfSupported()
        if (!isStopping) {
            stopSessionSafely(fromRevocation = false)
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(content: String) {
        try {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            nm.notify(NOTIFICATION_ID, buildNotification(content))
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied — foreground service remains safe without crashing
        }
    }

    private fun buildNotification(content: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, DinoCaptureService::class.java).apply { action = ACTION_EMERGENCY_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val isPaused = bridge.engineState.value == EngineState.PAUSED
        val toggleAction = if (isPaused) {
            NotificationCompat.Action(
                0,
                getString(R.string.notif_resume_action),
                PendingIntent.getService(
                    this,
                    2,
                    Intent(this, DinoCaptureService::class.java).apply { action = ACTION_RESUME },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        } else {
            NotificationCompat.Action(
                0,
                getString(R.string.notif_pause_action),
                PendingIntent.getService(
                    this,
                    3,
                    Intent(this, DinoCaptureService::class.java).apply { action = ACTION_PAUSE },
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
            )
        }

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_drago)
            .setContentTitle(getString(R.string.brand_title))
            .setContentText(content)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(toggleAction)
            .addAction(0, getString(R.string.notif_stop_action), stopIntent)
            .build()
    }

    companion object {
        private const val TAG = "DragoCapture"
        const val CHANNEL_ID = "drago_dino_capture_channel"
        const val NOTIFICATION_ID = 7401

        const val ACTION_START = "com.drago.dinoai.action.START"
        const val ACTION_PAUSE = "com.drago.dinoai.action.PAUSE"
        const val ACTION_RESUME = "com.drago.dinoai.action.RESUME"
        const val ACTION_EMERGENCY_STOP = "com.drago.dinoai.action.EMERGENCY_STOP"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
    }
}
