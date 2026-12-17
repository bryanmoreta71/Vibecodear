package com.vibecodear.database

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** The project's blueprint (architecture, screens, requirements, tasks, security) as one JSON document. */
@Entity(
    tableName = "blueprints",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["project_id"], onDelete = ForeignKey.CASCADE)],
)
data class BlueprintEntity(
    @PrimaryKey @ColumnInfo(name = "project_id") val projectId: String,
    val json: String,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

/** Snapshot of a blueprint, taken on every push to GitHub (and before a restore). */
@Entity(
    tableName = "blueprint_versions",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["project_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("project_id")],
)
data class BlueprintVersionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "project_id") val projectId: String,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    val label: String,
    val json: String,
)

/** Append-only history. Messages never contain secret values. */
@Entity(
    tableName = "audit_events",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["project_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("project_id")],
)
data class AuditEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "project_id") val projectId: String,
    val at: Long,
    val type: String,
    val message: String,
)

/** Last progress report the coding agent left in the repo (.vibecodear/status.json) plus recent commits. */
@Entity(
    tableName = "agent_reports",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["project_id"], onDelete = ForeignKey.CASCADE)],
)
data class AgentReportEntity(
    @PrimaryKey @ColumnInfo(name = "project_id") val projectId: String,
    val repo: String,
    val json: String,
    @ColumnInfo(name = "commits_json") val commitsJson: String,
    @ColumnInfo(name = "fetched_at") val fetchedAt: Long,
)

/** Environment variable / API key of a project. The value is only stored encrypted (AES-256-GCM, Keystore key). */
@Entity(
    tableName = "credentials",
    foreignKeys = [ForeignKey(ProjectEntity::class, ["id"], ["project_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("project_id"), Index(value = ["project_id", "name", "environment"], unique = true)],
)
data class CredentialEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "project_id") val projectId: String,
    val name: String,
    val provider: String,
    val environment: String,
    @ColumnInfo(name = "encrypted_value", typeAffinity = ColumnInfo.BLOB) val encryptedValue: ByteArray,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
) {
    // ByteArray needs content equality; never include the value in toString.
    override fun equals(other: Any?) = other is CredentialEntity && id == other.id && updatedAt == other.updatedAt &&
        encryptedValue.contentEquals(other.encryptedValue)
    override fun hashCode() = id.hashCode()
    override fun toString() = "CredentialEntity(id=$id, name=$name, environment=$environment)"
}

@Dao
interface BlueprintDao {
    @Query("SELECT * FROM blueprints WHERE project_id = :projectId")
    fun observe(projectId: String): Flow<BlueprintEntity?>

    @Query("SELECT * FROM blueprints")
    fun observeAll(): Flow<List<BlueprintEntity>>

    @Query("SELECT * FROM blueprints WHERE project_id = :projectId")
    suspend fun get(projectId: String): BlueprintEntity?

    @Upsert
    suspend fun upsert(blueprint: BlueprintEntity)

    @Query("INSERT INTO blueprints (project_id, json, updated_at) SELECT :to, json, :now FROM blueprints WHERE project_id = :from")
    suspend fun copy(from: String, to: String, now: Long)

    @Insert
    suspend fun insertVersion(version: BlueprintVersionEntity): Long

    @Query("SELECT * FROM blueprint_versions WHERE project_id = :projectId ORDER BY created_at DESC, id DESC")
    fun observeVersions(projectId: String): Flow<List<BlueprintVersionEntity>>

    @Query("SELECT * FROM blueprint_versions WHERE id = :id")
    suspend fun getVersion(id: Long): BlueprintVersionEntity?
}

@Dao
interface AuditDao {
    @Insert
    suspend fun insert(event: AuditEventEntity)

    @Query("SELECT * FROM audit_events WHERE project_id = :projectId ORDER BY at DESC, id DESC LIMIT :limit")
    fun observe(projectId: String, limit: Int = 200): Flow<List<AuditEventEntity>>
}

@Dao
interface AgentReportDao {
    @Upsert
    suspend fun upsert(report: AgentReportEntity)

    @Query("SELECT * FROM agent_reports WHERE project_id = :projectId")
    fun observe(projectId: String): Flow<AgentReportEntity?>

    @Query("SELECT * FROM agent_reports")
    fun observeAll(): Flow<List<AgentReportEntity>>
}

@Dao
interface CredentialDao {
    @Query("SELECT * FROM credentials WHERE project_id = :projectId ORDER BY environment, name")
    fun observe(projectId: String): Flow<List<CredentialEntity>>

    @Query("SELECT * FROM credentials WHERE project_id = :projectId ORDER BY environment, name")
    suspend fun list(projectId: String): List<CredentialEntity>

    @Query("SELECT * FROM credentials WHERE id = :id")
    suspend fun get(id: String): CredentialEntity?

    @Query("SELECT * FROM credentials WHERE project_id = :projectId AND name = :name AND environment = :environment")
    suspend fun find(projectId: String, name: String, environment: String): CredentialEntity?

    @Insert
    suspend fun insert(credential: CredentialEntity)

    @androidx.room.Update
    suspend fun update(credential: CredentialEntity)

    @Query("DELETE FROM credentials WHERE id = :id")
    suspend fun delete(id: String)
}
