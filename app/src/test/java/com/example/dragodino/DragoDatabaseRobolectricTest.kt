package com.example.dragodino

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.dragodino.history.HistoryRepository
import com.example.dragodino.storage.DragoDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DragoDatabaseRobolectricTest {
    private lateinit var db: DragoDatabase
    private lateinit var repo: HistoryRepository

    @Before
    fun setup() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, DragoDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = HistoryRepository(db.sessionDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `stores only verified scores and computes personal best accurately`() = runTest {
        assertNull(repo.personalBestScore.first())

        // High-confidence score is stored
        repo.recordSession(
            startedAtMs = 1000L,
            durationMs = 15_000L,
            verifiedScore = 342,
            scoreConfidence = 0.88f,
            autoRestartEnabled = false,
            completionStatus = "Stopped by user",
            avgFps = 19.5f,
            avgProcessingMs = 8.2f,
            droppedFrames = 2,
            jumpCount = 14
        )

        // Low-confidence score must be rejected (stored as null)
        repo.recordSession(
            startedAtMs = 2000L,
            durationMs = 5_000L,
            verifiedScore = 9999,
            scoreConfidence = 0.30f,
            autoRestartEnabled = false,
            completionStatus = "Emergency stop",
            avgFps = 18.0f,
            avgProcessingMs = 9.0f,
            droppedFrames = 0,
            jumpCount = 3
        )

        val all = repo.sessions.first()
        assertEquals(2, all.size)
        assertEquals(342, repo.personalBestScore.first())
        assertNull(all.first { it.startedAtMs == 2000L }.finalScore)

        repo.clearAll()
        assertEquals(0, repo.sessions.first().size)
        assertNull(repo.personalBestScore.first())
    }
}
