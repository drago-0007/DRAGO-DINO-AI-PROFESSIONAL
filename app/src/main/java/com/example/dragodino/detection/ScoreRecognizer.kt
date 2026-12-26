package com.example.dragodino.detection

import kotlin.math.abs

/**
 * Lightweight local digit recognizer for the Chrome Dino score display (top-right of playfield).
 * Uses normalized 5x7 bitmap correlation against monospace pixel-style digits 0..9.
 * Strictly rejects uncertain glyphs rather than inventing digits.
 */
class ScoreRecognizer(
    private val minDigitConfidence: Float = 0.68f,
    private val maxScoreAllowed: Int = 999_999
) {
    fun recognize(
        frame: LumaFrame,
        isForeground: (Int) -> Boolean,
        playfieldTopY: Int,
        groundY: Int
    ): ScoreReading {
        val playfieldHeight = groundY - playfieldTopY
        if (playfieldHeight < 40 || frame.width < 120) return ScoreReading.Unavailable

        // Chrome Dino places the running score in the upper-right band of the game canvas.
        val roiLeft = (frame.width * 0.60f).toInt().coerceIn(0, frame.width - 1)
        val roiRight = (frame.width * 0.96f).toInt().coerceIn(roiLeft + 1, frame.width)
        val roiTop = (playfieldTopY + (playfieldHeight * 0.04f)).toInt()
            .coerceIn(0, frame.height - 1)
        val roiBottom = (playfieldTopY + (playfieldHeight * 0.34f)).toInt()
            .coerceIn(roiTop + 1, frame.height)

        // Find horizontal spans containing foreground pixels
        val activeColumns = BooleanArray(roiRight - roiLeft)
        for (x in roiLeft until roiRight) {
            var count = 0
            for (y in roiTop until roiBottom) {
                if (isForeground(frame.lumaAt(x, y))) count++
            }
            activeColumns[x - roiLeft] = count >= 1
        }

        val spans = extractSpans(activeColumns, roiLeft, minWidth = 2, maxWidth = 18)
        if (spans.isEmpty() || spans.size > 12) return ScoreReading.Unavailable

        // Keep only the rightmost contiguous group of digit-sized spans (ignores "HI" prefix gap)
        val scoreSpans = takeRightmostDigitGroup(spans)
        if (scoreSpans.size < 2 || scoreSpans.size > 6) return ScoreReading.Unavailable

        val sb = StringBuilder()
        var confSum = 0f

        for ((xStart, xEnd) in scoreSpans) {
            var minY = roiBottom
            var maxY = roiTop
            for (y in roiTop until roiBottom) {
                for (x in xStart..xEnd) {
                    if (isForeground(frame.lumaAt(x, y))) {
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            val digitH = maxY - minY + 1
            val digitW = xEnd - xStart + 1
            if (digitH < 5 || digitW < 2) return ScoreReading.Unavailable
            val aspect = digitW.toFloat() / digitH.toFloat()
            if (aspect < 0.25f || aspect > 1.25f) return ScoreReading.Unavailable

            val normalized = resampleTo5x7(frame, isForeground, xStart, minY, digitW, digitH)
            val (digit, conf) = matchDigit(normalized)
            if (digit < 0 || conf < minDigitConfidence) return ScoreReading.Unavailable
            sb.append(digit)
            confSum += conf
        }

        val parsed = sb.toString().toIntOrNull() ?: return ScoreReading.Unavailable
        if (parsed < 0 || parsed > maxScoreAllowed) return ScoreReading.Unavailable

        val avgConf = (confSum / scoreSpans.size).coerceIn(0f, 1f)
        return ScoreReading.Verified(score = parsed, confidence = avgConf)
    }

    private fun extractSpans(
        active: BooleanArray,
        offsetX: Int,
        minWidth: Int,
        maxWidth: Int
    ): List<Pair<Int, Int>> {
        val result = mutableListOf<Pair<Int, Int>>()
        var i = 0
        while (i < active.size) {
            if (!active[i]) {
                i++
                continue
            }
            val start = i
            while (i < active.size && active[i]) i++
            val end = i - 1
            val w = end - start + 1
            if (w in minWidth..maxWidth) {
                result.add((offsetX + start) to (offsetX + end))
            }
        }
        return result
    }

    private fun takeRightmostDigitGroup(spans: List<Pair<Int, Int>>): List<Pair<Int, Int>> {
        if (spans.isEmpty()) return emptyList()
        val group = mutableListOf<Pair<Int, Int>>()
        group.add(spans.last())
        for (idx in spans.lastIndex - 1 downTo 0) {
            val prev = spans[idx]
            val curr = group.last()
            val gap = curr.first - prev.second
            val avgWidth = ((prev.second - prev.first + 1) + (curr.second - curr.first + 1)) * 0.5f
            if (gap <= (avgWidth * 1.4f + 3f)) {
                group.add(prev)
            } else {
                break
            }
        }
        group.reverse()
        return group
    }

    private fun resampleTo5x7(
        frame: LumaFrame,
        isForeground: (Int) -> Boolean,
        x0: Int,
        y0: Int,
        w: Int,
        h: Int
    ): IntArray {
        val out = IntArray(35)
        for (gy in 0 until 7) {
            val sy = y0 + ((gy * h) / 7).coerceIn(0, h - 1)
            for (gx in 0 until 5) {
                val sx = x0 + ((gx * w) / 5).coerceIn(0, w - 1)
                out[gy * 5 + gx] = if (isForeground(frame.lumaAt(sx, sy))) 1 else 0
            }
        }
        return out
    }

    private fun matchDigit(sample: IntArray): Pair<Int, Float> {
        var bestDigit = -1
        var bestScore = -1f
        var secondBest = -1f

        for (digit in 0..9) {
            val template = DIGIT_TEMPLATES[digit]
            var matches = 0
            for (i in 0 until 35) {
                if (sample[i] == template[i]) matches++
            }
            val score = matches / 35f
            if (score > bestScore) {
                secondBest = bestScore
                bestScore = score
                bestDigit = digit
            } else if (score > secondBest) {
                secondBest = score
            }
        }

        // Penalize ambiguous matches where two digits look nearly identical
        val margin = abs(bestScore - secondBest)
        val adjustedConfidence = if (margin < 0.03f) bestScore * 0.85f else bestScore
        return bestDigit to adjustedConfidence
    }

    companion object {
        // 5x7 crisp monospace pixel templates for digits 0..9
        private val DIGIT_TEMPLATES: Array<IntArray> = arrayOf(
            // 0
            intArrayOf(
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 0
            ),
            // 1
            intArrayOf(
                0, 0, 1, 0, 0,
                0, 1, 1, 0, 0,
                0, 0, 1, 0, 0,
                0, 0, 1, 0, 0,
                0, 0, 1, 0, 0,
                0, 0, 1, 0, 0,
                0, 1, 1, 1, 0
            ),
            // 2
            intArrayOf(
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                0, 0, 0, 0, 1,
                0, 0, 1, 1, 0,
                0, 1, 0, 0, 0,
                1, 0, 0, 0, 0,
                1, 1, 1, 1, 1
            ),
            // 3
            intArrayOf(
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                0, 0, 0, 0, 1,
                0, 0, 1, 1, 0,
                0, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 0
            ),
            // 4
            intArrayOf(
                0, 0, 0, 1, 0,
                0, 0, 1, 1, 0,
                0, 1, 0, 1, 0,
                1, 0, 0, 1, 0,
                1, 1, 1, 1, 1,
                0, 0, 0, 1, 0,
                0, 0, 0, 1, 0
            ),
            // 5
            intArrayOf(
                1, 1, 1, 1, 1,
                1, 0, 0, 0, 0,
                1, 1, 1, 1, 0,
                0, 0, 0, 0, 1,
                0, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 0
            ),
            // 6
            intArrayOf(
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 0,
                1, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 0
            ),
            // 7
            intArrayOf(
                1, 1, 1, 1, 1,
                0, 0, 0, 0, 1,
                0, 0, 0, 1, 0,
                0, 0, 1, 0, 0,
                0, 1, 0, 0, 0,
                0, 1, 0, 0, 0,
                0, 1, 0, 0, 0
            ),
            // 8
            intArrayOf(
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 0
            ),
            // 9
            intArrayOf(
                0, 1, 1, 1, 0,
                1, 0, 0, 0, 1,
                1, 0, 0, 0, 1,
                0, 1, 1, 1, 1,
                0, 0, 0, 0, 1,
                0, 0, 0, 0, 1,
                0, 1, 1, 1, 0
            )
        )
    }
}
