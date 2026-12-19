package com.example.data.local

import kotlinx.coroutines.flow.Flow
import java.io.File

class ProjectRepository(
    private val projectDao: ProjectDao,
    private val jobDao: ProcessingJobDao
) {
    val allProjects: Flow<List<ProjectEntity>> = projectDao.getAllProjects()
    val activeJob: Flow<ProcessingJobEntity?> = jobDao.observeActiveJob()

    suspend fun saveProject(project: ProjectEntity): Long {
        return projectDao.insertProject(project)
    }

    suspend fun getProjectById(id: Long): ProjectEntity? = projectDao.getProjectById(id)

    suspend fun renameProject(id: Long, newTitle: String) {
        projectDao.renameProject(id, newTitle.trim())
    }

    suspend fun deleteProject(project: ProjectEntity) {
        runCatching {
            File(project.primaryOutputPath).takeIf { it.exists() }?.delete()
            project.secondaryOutputPath?.let { path ->
                File(path).takeIf { it.exists() }?.delete()
            }
        }
        projectDao.deleteProjectById(project.id)
    }

    suspend fun saveJobCheckpoint(job: ProcessingJobEntity) {
        jobDao.upsertJob(job)
    }

    suspend fun getInterruptedJob(): ProcessingJobEntity? {
        val job = jobDao.getActiveJob()
        return if (job != null && job.status == "IN_PROGRESS" && File(job.pcmPath).exists()) {
            job
        } else {
            null
        }
    }

    suspend fun clearJobCheckpoint() {
        jobDao.clearActiveJob()
    }
}
