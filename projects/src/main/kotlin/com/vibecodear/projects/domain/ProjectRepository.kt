package com.vibecodear.projects.domain

import kotlinx.coroutines.flow.Flow

interface ProjectRepository {
    fun observeProjects(includeArchived: Boolean = false): Flow<List<Project>>
    fun observeProject(id: String): Flow<Project?>
    suspend fun getProject(id: String): Project?

    /** Validates and stores a new project. Returns its id. Throws [InvalidDraftException]. */
    suspend fun create(draft: ProjectDraft): String

    /** Validates and saves edits. Throws [InvalidDraftException] or [NoSuchElementException]. */
    suspend fun update(id: String, draft: ProjectDraft)

    suspend fun setArchived(id: String, archived: Boolean)

    /** Copies a project (and its blueprint) under a new id and "(copia)" name. Returns the new id. */
    suspend fun duplicate(id: String): String

    suspend fun delete(id: String)
}
