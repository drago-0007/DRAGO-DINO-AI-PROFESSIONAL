package com.example.dragodino.storage

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "dino_sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val startedAtMs: Long,
    val durationMs: Long,
    /** Nullable: stored only when local OCR confidence passed verification threshold. */
    val finalScore: Int?,
    val scoreConfidence: Float?,
    val autoRestartEnabled: Boolean,
    val completionStatus: String,
    val avgFps: Float?,
    val avgProcessingMs: Float?,
    val droppedFrames: Long,
    val jumpCount: Int,
    val errorSummary: String?
)
