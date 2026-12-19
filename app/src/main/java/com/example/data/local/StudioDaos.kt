package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {
    @Query("SELECT * FROM projects ORDER BY updatedAt DESC")
    fun getAllProjects(): Flow<List<ProjectEntity>>

    @Query("SELECT * FROM projects WHERE id = :id LIMIT 1")
    suspend fun getProjectById(id: Long): ProjectEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProject(project: ProjectEntity): Long

    @Update
    suspend fun updateProject(project: ProjectEntity)

    @Query("UPDATE projects SET title = :newTitle, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameProject(id: Long, newTitle: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProjectById(id: Long)
}

@Dao
interface ProcessingJobDao {
    @Query("SELECT * FROM processing_jobs WHERE id = 'active_job' LIMIT 1")
    fun observeActiveJob(): Flow<ProcessingJobEntity?>

    @Query("SELECT * FROM processing_jobs WHERE id = 'active_job' LIMIT 1")
    suspend fun getActiveJob(): ProcessingJobEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: ProcessingJobEntity)

    @Query("DELETE FROM processing_jobs WHERE id = 'active_job'")
    suspend fun clearActiveJob()
}
