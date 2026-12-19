package com.example.ui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.IRMusicStudioApp
import com.example.data.local.ProjectEntity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ProjectsViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as IRMusicStudioApp
    private val searchQuery = MutableStateFlow("")

    val query: StateFlow<String> = searchQuery

    val projects: StateFlow<List<ProjectEntity>> = combine(
        app.projectRepository.allProjects,
        searchQuery
    ) { list, q ->
        if (q.isBlank()) list
        else list.filter { it.title.contains(q.trim(), ignoreCase = true) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun updateSearchQuery(value: String) {
        searchQuery.value = value
    }

    fun renameProject(projectId: Long, newTitle: String) {
        if (newTitle.isBlank()) return
        viewModelScope.launch {
            app.projectRepository.renameProject(projectId, newTitle)
        }
    }

    fun deleteProject(project: ProjectEntity) {
        viewModelScope.launch {
            app.projectRepository.deleteProject(project)
        }
    }
}
