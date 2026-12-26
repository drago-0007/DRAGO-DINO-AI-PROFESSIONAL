package com.example.dragodino

import com.example.dragodino.detection.LumaFrame
import com.example.dragodino.detection.ScoreReading
import com.example.dragodino.detection.ScoreRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScoreRecognizerTest {

    @Test
    fun `returns Unavailable on blank or noisy score region`() {
        val w = 320
        val h = 220
        val blank = LumaFrame(w, h, ByteArray(w * h) { 247.toByte() }, 1000L)
        val recognizer = ScoreRecognizer()
        val result = recognizer.recognize(blank, { it < 180 }, playfieldTopY = 20, groundY = 180)
        assertTrue(result is ScoreReading.Unavailable)
    }

    @Test
    fun `recognizes clean pixel-template score digits`() {
        val w = 320
        val h = 220
        val bg = 247
        val fg = 60
        val pixels = ByteArray(w * h) { bg.toByte() }

        val zero = arrayOf(
            "01110",
            "10001",
            "10001",
            "10001",
            "10001",
            "10001",
            "01110"
        )
        val one = arrayOf(
            "00100",
            "01100",
            "00100",
            "00100",
            "00100",
            "00100",
            "01110"
        )
        val two = arrayOf(
            "01110",
            "10001",
            "00001",
            "00110",
            "01000",
            "10000",
            "11111"
        )

        fun drawGlyph(glyph: Array<String>, startX: Int, startY: Int, scale: Int = 2) {
            for (r in glyph.indices) {
                for (c in glyph[r].indices) {
                    if (glyph[r][c] == '1') {
                        for (dy in 0 until scale) {
                            for (dx in 0 until scale) {
                                pixels[(startY + r * scale + dy) * w + (startX + c * scale + dx)] =
                                    fg.toByte()
                            }
                        }
                    }
                }
            }
        }

        // Draw "012" in top-right score band (playfieldTopY=20, groundY=180 => roiTop~26..74, roiLeft~192..307)
        drawGlyph(zero, 250, 40)
        drawGlyph(one, 264, 40)
        drawGlyph(two, 278, 40)

        val recognizer = ScoreRecognizer()
        val reading = recognizer.recognize(
            LumaFrame(w, h, pixels, 1000L),
            { it < 180 },
            playfieldTopY = 20,
            groundY = 180
        )
        assertTrue("Expected verified score reading, got $reading", reading is ScoreReading.Verified)
        val verified = reading as ScoreReading.Verified
        assertEquals(12, verified.score)
        assertTrue(verified.confidence >= 0.8f)
    }
}
