package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val toolId: String,
    val sourcePath: String,
    val primaryOutputPath: String,
    val secondaryOutputPath: String? = null,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val waveformCsv: String,
    val processedWaveformCsv: String,
    val engineUsed: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "processing_jobs")
data class ProcessingJobEntity(
    @PrimaryKey val id: String = "active_job",
    val title: String,
    val toolId: String,
    val subMode: String,
    val sourcePath: String,
    val pcmPath: String,
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val status: String, // "IN_PROGRESS", "COMPLETED", "CANCELLED", "FAILED"
    val progressPercent: Int,
    val updatedAt: Long = System.currentTimeMillis()
)
