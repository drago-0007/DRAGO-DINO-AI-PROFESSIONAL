package com.example.dragodino

import com.example.dragodino.detection.DinoGameDetector
import com.example.dragodino.detection.FrameThemeMode
import com.example.dragodino.detection.LumaFrame
import com.example.dragodino.detection.ObstacleKind
import com.example.dragodino.performance.PerformanceMonitor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DinoGameDetectorAndPerfTest {

    private fun buildSyntheticDinoFrame(
        bg: Int,
        fg: Int,
        width: Int = 320,
        height: Int = 220,
        groundY: Int = 150,
        dinoLeftX: Int = 42,
        cactusLeftX: Int? = 140
    ): LumaFrame {
        val pixels = ByteArray(width * height) { bg.toByte() }
        fun fillRect(x0: Int, y0: Int, x1: Int, y1: Int, v: Int) {
            for (y in y0.coerceIn(0, height - 1)..y1.coerceIn(0, height - 1)) {
                for (x in x0.coerceIn(0, width - 1)..x1.coerceIn(0, width - 1)) {
                    pixels[y * width + x] = v.toByte()
                }
            }
        }
        // Horizontal ground line
        fillRect(10, groundY, width - 10, groundY, fg)
        // Realistic Dino sprite silhouette (tail, torso, head, legs) on left ROI
        fillRect(dinoLeftX + 8, groundY - 28, dinoLeftX + 20, groundY - 20, fg) // head
        fillRect(dinoLeftX + 4, groundY - 20, dinoLeftX + 15, groundY - 9, fg)  // torso
        fillRect(dinoLeftX, groundY - 16, dinoLeftX + 4, groundY - 12, fg)      // tail
        fillRect(dinoLeftX + 5, groundY - 9, dinoLeftX + 7, groundY - 2, fg)    // left leg
        fillRect(dinoLeftX + 11, groundY - 9, dinoLeftX + 13, groundY - 2, fg)  // right leg
        // Optional ground cactus silhouette (stem + two arms)
        if (cactusLeftX != null) {
            fillRect(cactusLeftX + 4, groundY - 26, cactusLeftX + 6, groundY - 2, fg) // trunk
            fillRect(cactusLeftX, groundY - 18, cactusLeftX + 2, groundY - 11, fg)    // left arm
            fillRect(cactusLeftX + 2, groundY - 13, cactusLeftX + 4, groundY - 11, fg)
            fillRect(cactusLeftX + 8, groundY - 20, cactusLeftX + 10, groundY - 13, fg) // right arm
            fillRect(cactusLeftX + 6, groundY - 15, cactusLeftX + 8, groundY - 13, fg)
        }
        return LumaFrame(width, height, pixels, timestampMs = 1000L)
    }

    @Test
    fun `detects Day mode Dino canvas and ground cactus`() {
        val detector = DinoGameDetector()
        val frame = buildSyntheticDinoFrame(bg = 247, fg = 83, cactusLeftX = 140)
        val result = detector.analyze(frame)
        assertTrue(result.gameDetected)
        assertEquals(FrameThemeMode.DAY, result.calibration.themeMode)
        assertNotNull(result.nearestObstacle)
        assertEquals(ObstacleKind.CACTUS_GROUND, result.nearestObstacle?.kind)
    }

    @Test
    fun `detects Night mode Dino canvas automatically`() {
        val detector = DinoGameDetector()
        val frame = buildSyntheticDinoFrame(bg = 18, fg = 220, cactusLeftX = 165)
        val result = detector.analyze(frame)
        assertTrue(result.gameDetected)
        assertEquals(FrameThemeMode.NIGHT, result.calibration.themeMode)
        assertNotNull(result.nearestObstacle)
    }

    @Test
    fun `rejects noisy non-game screen`() {
        val width = 200
        val height = 200
        val noisy = ByteArray(width * height) { i -> ((i * 37) % 255).toByte() }
        val detector = DinoGameDetector()
        val result = detector.analyze(LumaFrame(width, height, noisy, 1000L))
        assertFalse(result.gameDetected)
        assertEquals(0f, result.overallConfidence, 0.001f)
    }

    @Test
    fun `PerformanceMonitor reports null before real frames and computes FPS accurately`() {
        val monitor = PerformanceMonitor(memoryProvider = { 42f to 256f })
        val empty = monitor.snapshot()
        assertFalse(empty.hasLiveMetrics)
        assertNull(empty.captureFps)
        assertNull(empty.avgProcessingMs)

        // 5 frames spaced 50ms apart => 20 FPS
        for (i in 0 until 5) {
            val t = 1000L + i * 50L
            monitor.recordFrameProcessed(captureTimestampMs = t - 10L, detectionStartMs = t - 5L, detectionEndMs = t)
        }
        monitor.recordDroppedFrame()
        val snap = monitor.snapshot()
        assertTrue(snap.hasLiveMetrics)
        assertEquals(20f, snap.captureFps ?: 0f, 0.5f)
        assertEquals(5f, snap.avgProcessingMs ?: 0f, 0.1f)
        assertEquals(10f, snap.captureToDetectionLatencyMs ?: 0f, 0.1f)
        assertEquals(1L, snap.droppedFrames)
    }
}
