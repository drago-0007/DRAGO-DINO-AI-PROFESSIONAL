package com.example.dragodino.storage

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM dino_sessions ORDER BY startedAtMs DESC")
    fun observeAllSessions(): Flow<List<SessionEntity>>

    @Query("SELECT MAX(finalScore) FROM dino_sessions WHERE finalScore IS NOT NULL")
    fun observePersonalBestScore(): Flow<Int?>

    @Query("SELECT COUNT(*) FROM dino_sessions")
    fun observeSessionCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: SessionEntity): Long

    @Query("DELETE FROM dino_sessions WHERE id = :sessionId")
    suspend fun deleteSessionById(sessionId: Long)

    @Query("DELETE FROM dino_sessions")
    suspend fun clearAllSessions()
}
