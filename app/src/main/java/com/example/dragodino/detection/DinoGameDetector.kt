package com.example.dragodino.detection

import kotlin.math.abs

/**
 * Lightweight on-device computer vision detector for the original Google Chrome Dino Game.
 *
 * Works across arbitrary resolutions, aspect ratios, orientations, and Day/Night polarity:
 * 1. Estimates dominant canvas background luminance to detect Day vs Night mode automatically.
 * 2. Excludes top browser URL/status chrome dynamically by scanning for the continuous game horizon line.
 * 3. Locates the Dinosaur sprite in the left ROI and validates aspect ratio and pixel density.
 * 4. Scans ahead along the ground corridor for Cactus obstacles and elevated Bird clusters.
 * 5. Tracks frame-to-frame obstacle delta to estimate normalized approach speed.
 * 6. Detects Game Over + Restart icon presence combined with zero-motion verification.
 * 7. Runs optional lightweight ScoreRecognizer (returns Unavailable if uncertain).
 */
class DinoGameDetector(
    private val scoreRecognizer: ScoreRecognizer = ScoreRecognizer()
) {
    private var lastObstacleDistNorm: Float? = null
    private var lastObstacleTimestampMs: Long = 0L
    private var smoothedSpeedNormPerSec: Float? = null
    private var lastGroundSignature: IntArray? = null
    private var staticFrameStreak: Int = 0
    private var lastScoreCheckMs: Long = 0L
    private var cachedScore: ScoreReading = ScoreReading.Unavailable

    fun reset() {
        lastObstacleDistNorm = null
        lastObstacleTimestampMs = 0L
        smoothedSpeedNormPerSec = null
        lastGroundSignature = null
        staticFrameStreak = 0
        lastScoreCheckMs = 0L
        cachedScore = ScoreReading.Unavailable
    }

    fun analyze(frame: LumaFrame): DetectionResult {
        val w = frame.width
        val h = frame.height
        if (w < 80 || h < 80) {
            return undetectedResult(frame, "Frame geometry too small for reliable detection")
        }

        // Step 1: Ignore top browser status/address bar (10%) and bottom nav bar (6%) during background profiling.
        val searchTop = (h * 0.12f).toInt().coerceIn(0, h - 1)
        val searchBottom = (h * 0.90f).toInt().coerceIn(searchTop + 20, h)

        val bgEstimate = estimateBackgroundLuminance(frame, searchTop, searchBottom)
        val themeMode = if (bgEstimate >= 128) FrameThemeMode.DAY else FrameThemeMode.NIGHT
        val contrastDelta = 52
        val isForeground: (Int) -> Boolean = if (themeMode == FrameThemeMode.DAY) {
            { luma -> luma < (bgEstimate - contrastDelta) }
        } else {
            { luma -> luma > (bgEstimate + contrastDelta) }
        }

        // Reject overly noisy/colorful screens (e.g., normal webpage, launcher, photos)
        val uniformityRatio = measureBackgroundUniformity(frame, searchTop, searchBottom, bgEstimate)
        if (uniformityRatio < 0.72f) {
            resetMotionTracking()
            return undetectedResult(
                frame,
                "Active screen is not a uniform Dino canvas (uniformity ${(uniformityRatio * 100).toInt()}%)"
            )
        }

        // Step 2: Locate the horizontal desert ground line via row projection profile
        val groundY = findGroundLineY(frame, isForeground, searchTop, searchBottom)
        if (groundY < 0) {
            resetMotionTracking()
            return undetectedResult(
                frame,
                "Chrome Dino horizon line not found"
            )
        }

        val estimatedCanvasHeight = (w * 0.36f).toInt().coerceIn(60, h / 2)
        val playfieldTopY = (groundY - estimatedCanvasHeight).coerceAtLeast((h * 0.08f).toInt())
        val playfieldBottomY = (groundY + (h * 0.04f).toInt()).coerceAtMost(h - 1)

        // Step 3: Detect Dino sprite on the left band above the ground line
        val dinoResult = findDino(frame, isForeground, playfieldTopY, groundY)
        if (dinoResult == null) {
            resetMotionTracking()
            return DetectionResult(
                timestampMs = frame.timestampMs,
                frameWidth = w,
                frameHeight = h,
                gameDetected = false,
                calibration = CalibrationState(
                    isCalibrated = false,
                    themeMode = themeMode,
                    backgroundLuma = bgEstimate,
                    playfieldTopY = playfieldTopY,
                    playfieldBottomY = playfieldBottomY,
                    groundY = groundY,
                    confidence = 0.25f
                ),
                nearestObstacle = null,
                approachSpeedNormPerSec = null,
                isGameOver = false,
                isRestartVisible = false,
                restartTapNormX = null,
                restartTapNormY = null,
                isWaitingToStart = false,
                scoreReading = ScoreReading.Unavailable,
                overallConfidence = 0.25f,
                diagnosticNote = "Ground line found, Dinosaur sprite not detected"
            )
        }

        val (dinoBounds, dinoRightX, dinoConf) = dinoResult
        val calibration = CalibrationState(
            isCalibrated = true,
            themeMode = themeMode,
            backgroundLuma = bgEstimate,
            playfieldTopY = playfieldTopY,
            playfieldBottomY = playfieldBottomY,
            groundY = groundY,
            dinoBounds = dinoBounds,
            dinoRightX = dinoRightX,
            confidence = dinoConf
        )

        // Step 4: Detect nearest obstacle ahead of Dino
        val obstacle = findNearestObstacle(
            frame = frame,
            isForeground = isForeground,
            dinoRightX = dinoRightX,
            playfieldTopY = playfieldTopY,
            groundY = groundY
        )

        // Step 5: Track ground motion & obstacle velocity
        val groundChanged = checkGroundMotion(frame, groundY)
        if (!groundChanged) {
            staticFrameStreak++
        } else {
            staticFrameStreak = 0
        }

        val speedNormPerSec = updateApproachSpeed(obstacle, frame.timestampMs)

        // Step 6: Detect Game Over banner + Restart icon (only trusted alongside reduced/zero scroll)
        val (gameOverDetected, restartDetected, restartX, restartY) =
            detectGameOverAndRestart(frame, isForeground, playfieldTopY, groundY, staticFrameStreak)

        // Reset carried velocity on Game Over so the next run doesn't inherit end-game speed
        if (gameOverDetected) {
            lastObstacleDistNorm = null
            smoothedSpeedNormPerSec = null
        }

        val isWaitingToStart = !gameOverDetected && staticFrameStreak >= 4 && obstacle == null

        // Step 7: Score OCR throttled to ~5 Hz to conserve CPU
        val scoreReading = if (frame.timestampMs - lastScoreCheckMs >= 180L) {
            lastScoreCheckMs = frame.timestampMs
            cachedScore = scoreRecognizer.recognize(frame, isForeground, playfieldTopY, groundY)
            cachedScore
        } else {
            cachedScore
        }

        val overallConf = ((uniformityRatio * 0.35f) + (dinoConf * 0.65f)).coerceIn(0f, 1f)
        val note = when {
            gameOverDetected -> "Game Over detected${if (restartDetected) " (restart icon visible)" else ""}"
            obstacle != null -> "Obstacle: ${obstacle.kind.name} at ${(obstacle.distanceFromDinoNorm * 100).toInt()}%"
            isWaitingToStart -> "Chrome Dino canvas ready (waiting for run to start)"
            else -> "Tracking active playfield"
        }

        return DetectionResult(
            timestampMs = frame.timestampMs,
            frameWidth = w,
            frameHeight = h,
            gameDetected = true,
            calibration = calibration,
            nearestObstacle = obstacle,
            approachSpeedNormPerSec = speedNormPerSec,
            isGameOver = gameOverDetected,
            isRestartVisible = restartDetected,
            restartTapNormX = restartX,
            restartTapNormY = restartY,
            isWaitingToStart = isWaitingToStart,
            scoreReading = scoreReading,
            overallConfidence = overallConf,
            diagnosticNote = note
        )
    }

    private fun resetMotionTracking() {
        lastObstacleDistNorm = null
        lastObstacleTimestampMs = 0L
        smoothedSpeedNormPerSec = null
        lastGroundSignature = null
        staticFrameStreak = 0
        cachedScore = ScoreReading.Unavailable
    }

    private fun undetectedResult(frame: LumaFrame, reason: String) = DetectionResult(
        timestampMs = frame.timestampMs,
        frameWidth = frame.width,
        frameHeight = frame.height,
        gameDetected = false,
        calibration = CalibrationState(isCalibrated = false),
        nearestObstacle = null,
        approachSpeedNormPerSec = null,
        isGameOver = false,
        isRestartVisible = false,
        restartTapNormX = null,
        restartTapNormY = null,
        isWaitingToStart = false,
        scoreReading = ScoreReading.Unavailable,
        overallConfidence = 0f,
        diagnosticNote = reason
    )

    private fun estimateBackgroundLuminance(frame: LumaFrame, topY: Int, bottomY: Int): Int {
        val bins = IntArray(32) // 8-unit luminance buckets
        val stepX = (frame.width / 40).coerceAtLeast(1)
        val stepY = ((bottomY - topY) / 40).coerceAtLeast(1)
        var y = topY
        while (y < bottomY) {
            var x = 0
            while (x < frame.width) {
                val b = (frame.lumaAt(x, y) ushr 3).coerceIn(0, 31)
                bins[b]++
                x += stepX
            }
            y += stepY
        }
        var maxIdx = 31
        var maxCount = -1
        for (i in bins.indices) {
            if (bins[i] > maxCount) {
                maxCount = bins[i]
                maxIdx = i
            }
        }
        return (maxIdx * 8 + 4).coerceIn(0, 255)
    }

    private fun measureBackgroundUniformity(
        frame: LumaFrame,
        topY: Int,
        bottomY: Int,
        bgLuma: Int
    ): Float {
        val stepX = (frame.width / 32).coerceAtLeast(1)
        val stepY = ((bottomY - topY) / 32).coerceAtLeast(1)
        var matching = 0
        var total = 0
        var y = topY
        while (y < bottomY) {
            var x = 0
            while (x < frame.width) {
                if (abs(frame.lumaAt(x, y) - bgLuma) <= 32) {
                    matching++
                }
                total++
                x += stepX
            }
            y += stepY
        }
        return if (total == 0) 0f else matching.toFloat() / total.toFloat()
    }

    private fun findGroundLineY(
        frame: LumaFrame,
        isForeground: (Int) -> Boolean,
        searchTop: Int,
        searchBottom: Int
    ): Int {
        val xStart = (frame.width * 0.05f).toInt()
        val xEnd = (frame.width * 0.95f).toInt()
        val span = (xEnd - xStart).coerceAtLeast(1)
        val minDensity = 0.55f

        var bestY = -1
        var bestScore = 0f

        for (y in searchTop until searchBottom) {
            var fg = 0
            for (x in xStart until xEnd) {
                if (isForeground(frame.lumaAt(x, y))) fg++
            }
            val density = fg.toFloat() / span.toFloat()
            if (density >= minDensity) {
                // Scale sky-clearance probe proportionally to frame height across 240/320/400px modes
                val probeOffset = (frame.height * 0.06f).toInt().coerceAtLeast(8)
                val aboveY = (y - probeOffset).coerceAtLeast(searchTop)
                var fgAbove = 0
                var x = xStart
                while (x < xEnd) {
                    if (isForeground(frame.lumaAt(x, aboveY))) fgAbove++
                    x += 2
                }
                val aboveDensity = fgAbove.toFloat() / ((span / 2f).coerceAtLeast(1f))
                if (aboveDensity < 0.35f && density > bestScore) {
                    bestScore = density
                    bestY = y
                }
            }
        }
        return bestY
    }

    private fun findDino(
        frame: LumaFrame,
        isForeground: (Int) -> Boolean,
        playfieldTopY: Int,
        groundY: Int
    ): Triple<NormalizedRect, Int, Float>? {
        val searchLeft = (frame.width * 0.03f).toInt()
        val searchRight = (frame.width * 0.34f).toInt()
        val bandTop = (groundY - ((groundY - playfieldTopY) * 0.85f).toInt()).coerceAtLeast(playfieldTopY)
        val bandBottom = (groundY - 2).coerceAtLeast(bandTop + 4)

        val colWidth = searchRight - searchLeft + 1
        if (colWidth < 5) return null
        val colCounts = IntArray(colWidth)
        for (x in searchLeft..searchRight) {
            var count = 0
            for (y in bandTop..bandBottom) {
                if (isForeground(frame.lumaAt(x, y))) count++
            }
            colCounts[x - searchLeft] = count
        }

        // Extract individual horizontal clusters so GAME OVER text or nearby cacti
        // do not merge with the Dinosaur sprite bounding box.
        var i = 0
        while (i < colWidth) {
            if (colCounts[i] < 1) {
                i++
                continue
            }
            val clusterStart = i
            var gap = 0
            var fgPixels = 0
            while (i < colWidth && gap <= 2) {
                if (colCounts[i] >= 1) {
                    fgPixels += colCounts[i]
                    gap = 0
                } else {
                    gap++
                }
                i++
            }
            val clusterEnd = (i - gap - 1).coerceAtLeast(clusterStart)
            if (fgPixels < 12) continue

            val minX = searchLeft + clusterStart
            val maxX = searchLeft + clusterEnd
            var minY = bandBottom
            var maxY = bandTop
            for (y in bandTop..bandBottom) {
                for (x in minX..maxX) {
                    if (isForeground(frame.lumaAt(x, y))) {
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }

            val dw = maxX - minX + 1
            val dh = maxY - minY + 1
            if (dw < 5 || dh < 8) continue

            // Sanity check for Dino sprite proportions
            val aspect = dw.toFloat() / dh.toFloat()
            if (aspect < 0.35f || aspect > 2.2f) continue

            val fillRatio = fgPixels.toFloat() / (dw * dh).toFloat()
            if (fillRatio < 0.14f || fillRatio > 0.88f) continue

            val bounds = NormalizedRect(
                left = minX.toFloat() / frame.width,
                top = minY.toFloat() / frame.height,
                right = (maxX + 1).toFloat() / frame.width,
                bottom = (maxY + 1).toFloat() / frame.height
            )
            val confidence = (0.55f + (fillRatio.coerceIn(0.14f, 0.65f) * 0.65f)).coerceIn(0f, 0.99f)
            return Triple(bounds, maxX + 1, confidence)
        }
        return null
    }

    private fun findNearestObstacle(
        frame: LumaFrame,
        isForeground: (Int) -> Boolean,
        dinoRightX: Int,
        playfieldTopY: Int,
        groundY: Int
    ): ObstacleDetection? {
        val scanStart = (dinoRightX + 4).coerceAtMost(frame.width - 2)
        val scanEnd = (frame.width * 0.94f).toInt().coerceAtLeast(scanStart + 1)
        val playfieldH = (groundY - playfieldTopY).coerceAtLeast(24)
        val scanTop = (groundY - (playfieldH * 0.68f).toInt()).coerceAtLeast(playfieldTopY)
        val scanBottom = (groundY - 2).coerceAtLeast(scanTop + 4)

        val colWidth = scanEnd - scanStart
        if (colWidth <= 4) return null

        val colCounts = IntArray(colWidth)
        for (x in scanStart until scanEnd) {
            var count = 0
            for (y in scanTop..scanBottom) {
                if (isForeground(frame.lumaAt(x, y))) count++
            }
            colCounts[x - scanStart] = count
        }

        // Find the first foreground cluster to the right of the Dino
        var i = 0
        while (i < colWidth) {
            if (colCounts[i] < 2) {
                i++
                continue
            }
            val clusterStart = i
            var gap = 0
            var totalFg = 0
            while (i < colWidth && gap <= 2) {
                if (colCounts[i] >= 1) {
                    totalFg += colCounts[i]
                    gap = 0
                } else {
                    gap++
                }
                i++
            }
            val clusterEnd = (i - gap - 1).coerceAtLeast(clusterStart)
            val widthPx = clusterEnd - clusterStart + 1
            if (widthPx >= 2 && totalFg >= 6) {
                val absLeft = scanStart + clusterStart
                val absRight = scanStart + clusterEnd + 1
                var minY = scanBottom
                var maxY = scanTop
                for (y in scanTop..scanBottom) {
                    for (x in absLeft until absRight) {
                        if (isForeground(frame.lumaAt(x, y))) {
                            if (y < minY) minY = y
                            if (y > maxY) maxY = y
                        }
                    }
                }

                val clearancePx = (groundY - 1) - maxY
                val clearanceNorm = (clearancePx.toFloat() / playfieldH.toFloat()).coerceIn(0f, 1f)
                val heightPx = (maxY - minY + 1).coerceAtLeast(1)
                val kind = when {
                    clearanceNorm >= 0.24f && widthPx >= heightPx * 0.7f -> ObstacleKind.BIRD_ELEVATED
                    clearanceNorm < 0.20f -> ObstacleKind.CACTUS_GROUND
                    else -> ObstacleKind.UNKNOWN
                }

                val usableSpan = (frame.width - dinoRightX).coerceAtLeast(1).toFloat()
                val distNorm = ((absLeft - dinoRightX).coerceAtLeast(0).toFloat() / usableSpan)
                    .coerceIn(0f, 1f)
                val widthNorm = (widthPx.toFloat() / usableSpan).coerceIn(0f, 1f)
                val density = (totalFg.toFloat() / (widthPx * heightPx).toFloat()).coerceIn(0f, 1f)
                val confidence = (0.50f + density * 0.45f).coerceIn(0f, 0.98f)

                return ObstacleDetection(
                    kind = kind,
                    bounds = NormalizedRect(
                        left = absLeft.toFloat() / frame.width,
                        top = minY.toFloat() / frame.height,
                        right = absRight.toFloat() / frame.width,
                        bottom = (maxY + 1).toFloat() / frame.height
                    ),
                    distanceFromDinoNorm = distNorm,
                    widthNorm = widthNorm,
                    clearanceAboveGroundNorm = clearanceNorm,
                    confidence = confidence
                )
            }
        }
        return null
    }

    private fun updateApproachSpeed(obstacle: ObstacleDetection?, nowMs: Long): Float? {
        if (obstacle == null) {
            // Keep brief decay memory across missed single frames
            if (nowMs - lastObstacleTimestampMs > 600L) {
                lastObstacleDistNorm = null
                smoothedSpeedNormPerSec = null
            }
            return smoothedSpeedNormPerSec
        }

        val prevDist = lastObstacleDistNorm
        val prevTime = lastObstacleTimestampMs
        lastObstacleDistNorm = obstacle.distanceFromDinoNorm
        lastObstacleTimestampMs = nowMs

        if (prevDist != null && nowMs > prevTime) {
            val dtSec = (nowMs - prevTime) / 1000f
            val deltaDist = prevDist - obstacle.distanceFromDinoNorm
            // Only accept plausible forward approach (ignore new obstacle spawning far away)
            if (dtSec in 0.01f..0.45f && deltaDist in 0.005f..0.60f) {
                val instantSpeed = (deltaDist / dtSec).coerceIn(0.10f, 3.0f)
                smoothedSpeedNormPerSec = if (smoothedSpeedNormPerSec == null) {
                    instantSpeed
                } else {
                    smoothedSpeedNormPerSec!! * 0.65f + instantSpeed * 0.35f
                }
            }
        }
        return smoothedSpeedNormPerSec
    }

    private fun checkGroundMotion(frame: LumaFrame, groundY: Int): Boolean {
        val sampleY = (groundY + 1).coerceAtMost(frame.height - 1)
        val count = 24
        val current = IntArray(count)
        for (i in 0 until count) {
            val x = ((i + 1) * frame.width) / (count + 1)
            current[i] = frame.lumaAt(x, sampleY)
        }
        val previous = lastGroundSignature
        lastGroundSignature = current
        if (previous == null) return true

        var diffs = 0
        for (i in 0 until count) {
            if (abs(current[i] - previous[i]) > 18) diffs++
        }
        return diffs >= 2
    }

    private fun detectGameOverAndRestart(
        frame: LumaFrame,
        isForeground: (Int) -> Boolean,
        playfieldTopY: Int,
        groundY: Int,
        staticStreak: Int
    ): GameOverCheck {
        // Requires sustained non-scrolling screen before asserting Game Over
        if (staticStreak < 3) {
            return GameOverCheck(false, false, null, null)
        }

        val playfieldH = (groundY - playfieldTopY).coerceAtLeast(30)
        // Center band where "GAME OVER" text appears
        val textLeft = (frame.width * 0.25f).toInt()
        val textRight = (frame.width * 0.75f).toInt()
        val textTop = (playfieldTopY + playfieldH * 0.25f).toInt()
        val textBottom = (playfieldTopY + playfieldH * 0.52f).toInt().coerceAtLeast(textTop + 4)

        var textFg = 0
        var textTotal = 0
        for (y in textTop until textBottom) {
            for (x in textLeft until textRight) {
                if (isForeground(frame.lumaAt(x, y))) textFg++
                textTotal++
            }
        }
        val textDensity = if (textTotal == 0) 0f else textFg.toFloat() / textTotal.toFloat()

        // Center lower band where circular restart button icon sits
        val iconLeft = (frame.width * 0.43f).toInt()
        val iconRight = (frame.width * 0.57f).toInt()
        val iconTop = (playfieldTopY + playfieldH * 0.53f).toInt()
        val iconBottom = (playfieldTopY + playfieldH * 0.80f).toInt().coerceAtLeast(iconTop + 4)

        var iconFg = 0
        var iconTotal = 0
        for (y in iconTop until iconBottom) {
            for (x in iconLeft until iconRight) {
                if (isForeground(frame.lumaAt(x, y))) iconFg++
                iconTotal++
            }
        }
        val iconDensity = if (iconTotal == 0) 0f else iconFg.toFloat() / iconTotal.toFloat()

        val restartVisible = iconDensity in 0.10f..0.72f
        val gameOver = textDensity in 0.06f..0.55f && restartVisible

        val tapX = if (restartVisible) ((iconLeft + iconRight) * 0.5f) / frame.width else null
        val tapY = if (restartVisible) ((iconTop + iconBottom) * 0.5f) / frame.height else null

        return GameOverCheck(gameOver, restartVisible, tapX, tapY)
    }

    private data class GameOverCheck(
        val isGameOver: Boolean,
        val isRestartVisible: Boolean,
        val tapNormX: Float?,
        val tapNormY: Float?
    )
}
