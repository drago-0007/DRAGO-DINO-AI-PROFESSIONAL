package com.example.dragodino.performance

import com.example.dragodino.core.PerformanceSnapshot

/**
 * Measures genuine runtime performance metrics using rolling windows.
 * Never fabricates values: reports null / "Unavailable" when no frames are captured.
 */
class PerformanceMonitor(
    private val windowSize: Int = 30,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val memoryProvider: () -> Pair<Float, Float> = ::defaultJvmHeapMb
) {
    private val lock = Any()
    private val frameTimestampsMs = ArrayDeque<Long>(windowSize + 1)
    private val processingSamplesMs = ArrayDeque<Float>(windowSize + 1)
    private val captureLatencySamplesMs = ArrayDeque<Float>(windowSize + 1)
    private val gestureLatencySamplesMs = ArrayDeque<Float>(windowSize + 1)

    private var droppedFrames = 0L
    private var processedFrames = 0L
    private var errorCount = 0L
    private var lastProcessingMs: Float? = null
    private var thermalLabel = "Unavailable"
    private var throttled = false

    fun reset() = synchronized(lock) {
        frameTimestampsMs.clear()
        processingSamplesMs.clear()
        captureLatencySamplesMs.clear()
        gestureLatencySamplesMs.clear()
        droppedFrames = 0L
        processedFrames = 0L
        errorCount = 0L
        lastProcessingMs = null
        throttled = false
    }

    fun recordFrameProcessed(
        captureTimestampMs: Long,
        detectionStartMs: Long,
        detectionEndMs: Long
    ) = synchronized(lock) {
        val now = detectionEndMs
        frameTimestampsMs.addLast(now)
        while (frameTimestampsMs.size > windowSize) {
            frameTimestampsMs.removeFirst()
        }

        val procMs = (detectionEndMs - detectionStartMs).coerceAtLeast(0L).toFloat()
        lastProcessingMs = procMs
        pushSample(processingSamplesMs, procMs)

        if (captureTimestampMs in 1..detectionEndMs) {
            val capLatency = (detectionEndMs - captureTimestampMs).toFloat()
            // Ignore nonsensical skewed clock deltas above 10 seconds
            if (capLatency in 0f..10_000f) {
                pushSample(captureLatencySamplesMs, capLatency)
            }
        }
        processedFrames++
    }

    fun recordGestureDispatched(detectionEndMs: Long, dispatchMs: Long = clockMs()) =
        synchronized(lock) {
            val delta = (dispatchMs - detectionEndMs).toFloat()
            if (delta in 0f..5_000f) {
                pushSample(gestureLatencySamplesMs, delta)
            }
        }

    fun recordDroppedFrame() = synchronized(lock) {
        droppedFrames++
    }

    fun recordError() = synchronized(lock) {
        errorCount++
    }

    fun updateThermalState(label: String, shouldThrottle: Boolean) = synchronized(lock) {
        thermalLabel = label
        throttled = shouldThrottle
    }

    fun snapshot(): PerformanceSnapshot = synchronized(lock) {
        val fps = computeFpsLocked()
        val (usedMb, maxMb) = memoryProvider()
        return PerformanceSnapshot(
            hasLiveMetrics = processedFrames > 0L,
            captureFps = fps,
            avgProcessingMs = processingSamplesMs.averageOrNull(),
            lastProcessingMs = lastProcessingMs,
            captureToDetectionLatencyMs = captureLatencySamplesMs.averageOrNull(),
            detectionToGestureLatencyMs = gestureLatencySamplesMs.averageOrNull(),
            droppedFrames = droppedFrames,
            processedFrames = processedFrames,
            errorCount = errorCount,
            usedMemoryMb = usedMb,
            maxMemoryMb = maxMb,
            thermalStatusLabel = thermalLabel,
            isThrottled = throttled
        )
    }

    private fun computeFpsLocked(): Float? {
        if (frameTimestampsMs.size < 2) return null
        val spanMs = frameTimestampsMs.last() - frameTimestampsMs.first()
        if (spanMs <= 0L) return null
        val intervals = frameTimestampsMs.size - 1
        return ((intervals * 1000f) / spanMs).coerceIn(0f, 240f)
    }

    private fun pushSample(deque: ArrayDeque<Float>, value: Float) {
        deque.addLast(value)
        while (deque.size > windowSize) {
            deque.removeFirst()
        }
    }

    private fun ArrayDeque<Float>.averageOrNull(): Float? {
        if (isEmpty()) return null
        var sum = 0f
        for (v in this) sum += v
        return sum / size
    }

    companion object {
        fun defaultJvmHeapMb(): Pair<Float, Float> {
            val rt = Runtime.getRuntime()
            val used = (rt.totalMemory() - rt.freeMemory()).coerceAtLeast(0L) / (1024f * 1024f)
            val max = rt.maxMemory().coerceAtLeast(1L) / (1024f * 1024f)
            return used to max
        }
    }
}
