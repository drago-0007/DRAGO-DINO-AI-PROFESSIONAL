package com.example.dragodino.history

import com.example.dragodino.storage.SessionDao
import com.example.dragodino.storage.SessionEntity
import kotlinx.coroutines.flow.Flow

/**
 * Abstracts local session history operations and enforces score verification integrity.
 */
class HistoryRepository(private val sessionDao: SessionDao) {
    val sessions: Flow<List<SessionEntity>> = sessionDao.observeAllSessions()
    val personalBestScore: Flow<Int?> = sessionDao.observePersonalBestScore()
    val sessionCount: Flow<Int> = sessionDao.observeSessionCount()

    suspend fun recordSession(
        startedAtMs: Long,
        durationMs: Long,
        verifiedScore: Int?,
        scoreConfidence: Float?,
        autoRestartEnabled: Boolean,
        completionStatus: String,
        avgFps: Float?,
        avgProcessingMs: Float?,
        droppedFrames: Long,
        jumpCount: Int,
        errorSummary: String? = null
    ): Long {
        val sanitizedScore = if (verifiedScore != null && verifiedScore >= 0 &&
            (scoreConfidence == null || scoreConfidence >= MIN_STORED_SCORE_CONFIDENCE)
        ) {
            verifiedScore
        } else {
            null
        }
        val entity = SessionEntity(
            startedAtMs = startedAtMs,
            durationMs = durationMs.coerceAtLeast(0L),
            finalScore = sanitizedScore,
            scoreConfidence = if (sanitizedScore != null) scoreConfidence else null,
            autoRestartEnabled = autoRestartEnabled,
            completionStatus = completionStatus,
            avgFps = avgFps?.takeIf { it.isFinite() && it >= 0f },
            avgProcessingMs = avgProcessingMs?.takeIf { it.isFinite() && it >= 0f },
            droppedFrames = droppedFrames.coerceAtLeast(0L),
            jumpCount = jumpCount.coerceAtLeast(0),
            errorSummary = errorSummary?.take(200)
        )
        return sessionDao.insertSession(entity)
    }

    suspend fun deleteSession(sessionId: Long) = sessionDao.deleteSessionById(sessionId)

    suspend fun clearAll() = sessionDao.clearAllSessions()

    companion object {
        const val MIN_STORED_SCORE_CONFIDENCE = 0.68f

        /**
         * Pure helper for computing personal best solely from verified non-null scores.
         */
        fun computeBestScore(entries: List<SessionEntity>): Int? {
            return entries.mapNotNull { it.finalScore }.maxOrNull()
        }
    }
}
