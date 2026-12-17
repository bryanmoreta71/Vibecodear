package com.vibecodear.projects.data

import com.vibecodear.core.Clock
import com.vibecodear.database.BlueprintDao
import com.vibecodear.database.ProjectDao
import com.vibecodear.database.ProjectEntity
import com.vibecodear.projects.domain.InvalidDraftException
import com.vibecodear.projects.domain.Project
import com.vibecodear.projects.domain.ProjectDraft
import com.vibecodear.projects.domain.ProjectRepository
import com.vibecodear.projects.domain.ProjectStatus
import com.vibecodear.projects.domain.ProjectType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject

class RoomProjectRepository @Inject constructor(
    private val dao: ProjectDao,
    private val blueprints: BlueprintDao,
    private val clock: Clock,
) : ProjectRepository {

    override fun observeProjects(includeArchived: Boolean): Flow<List<Project>> =
        dao.observeAll(includeArchived).map { list -> list.map { it.toDomain() } }

    override fun observeProject(id: String): Flow<Project?> = dao.observe(id).map { it?.toDomain() }

    override suspend fun getProject(id: String): Project? = dao.get(id)?.toDomain()

    override suspend fun create(draft: ProjectDraft): String {
        val d = checked(draft)
        val now = clock.now()
        val id = UUID.randomUUID().toString()
        dao.insert(d.toEntity(id, archived = false, createdAt = now, updatedAt = now))
        return id
    }

    override suspend fun update(id: String, draft: ProjectDraft) {
        val existing = dao.get(id) ?: throw NoSuchElementException("Proyecto $id no existe")
        dao.update(checked(draft).toEntity(id, existing.archived, existing.createdAt, clock.now()))
    }

    override suspend fun setArchived(id: String, archived: Boolean) {
        if (dao.setArchived(id, archived, clock.now()) == 0) throw NoSuchElementException("Proyecto $id no existe")
    }

    override suspend fun duplicate(id: String): String {
        val source = dao.get(id) ?: throw NoSuchElementException("Proyecto $id no existe")
        val name = "${source.name} (copia)".take(ProjectDraft.MAX_NAME)
        val copyId = create(ProjectDraft.from(source.toDomain()).copy(name = name))
        blueprints.copy(id, copyId, clock.now())
        return copyId
    }

    override suspend fun delete(id: String) {
        dao.delete(id)
    }

    private fun checked(draft: ProjectDraft): ProjectDraft {
        val d = draft.normalized()
        val errors = d.validate()
        if (errors.isNotEmpty()) throw InvalidDraftException(errors)
        return d
    }
}

private fun ProjectDraft.toEntity(id: String, archived: Boolean, createdAt: Long, updatedAt: Long) = ProjectEntity(
    id = id, name = name, description = description, type = type.name, status = status.name,
    objectives = objectives, targetUsers = targetUsers, constraints = constraints, technologies = technologies,
    archived = archived, createdAt = createdAt, updatedAt = updatedAt,
)

// Unknown enum names (e.g. from a newer app version's backup) fall back instead of crashing.
private fun ProjectEntity.toDomain() = Project(
    id = id, name = name, description = description,
    type = ProjectType.entries.firstOrNull { it.name == type } ?: ProjectType.OTHER,
    status = ProjectStatus.entries.firstOrNull { it.name == status } ?: ProjectStatus.IDEA,
    objectives = objectives, targetUsers = targetUsers, constraints = constraints, technologies = technologies,
    archived = archived, createdAt = createdAt, updatedAt = updatedAt,
)
